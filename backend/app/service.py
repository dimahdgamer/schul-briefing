"""Bündelt alle Bausteine und bereitet Daten für API und Push auf."""

from __future__ import annotations

import asyncio
import base64
import logging
import time
from collections import OrderedDict
from datetime import date, datetime, timedelta
from typing import Any
from urllib.parse import urlsplit

import httpx

from . import bell, briefing, bus, fmt, normalize, own, stats
from .moodle import MoodleService
from .config import Config
from .db import Database
from .friends import Friends
from .holidays import SchoolCalendar
from .push import FcmSender, MultiPusher, Pusher
from .schulmanager import USER_AGENT, RpcCall, SchulmanagerError
from .sync import LESSON_LOG_KEY, MODULES, SyncService

log = logging.getLogger(__name__)

FILE_LIMIT = 25 * 1024 * 1024  # größer als das wird nicht geladen (die Datei liegt kurz im Speicher)
FILE_MEMORY = 400  # so viele Anhänge merkt sich die App (siehe `_remember_files`)


MESSAGE_LIMIT = 3000  # so lang darf eine Nachricht bei Schulmanager höchstens sein
SEND_BURST = 6  # so viele Nachrichten darf die App pro Minute senden
SENT_MEMORY = 50  # so viele gesendete Anfragen merkt sie sich gegen doppeltes Senden


class FileTooLarge(Exception):
    pass


class NotAllowed(Exception):
    """In dieser Unterhaltung sind keine Antworten erlaubt."""


class TooManyMessages(Exception):
    pass


class SendRefused(SchulmanagerError):
    """Schulmanager hat die Nachricht nicht angenommen (oder es ist unklar, ob sie ankam). Der Text ist für Nutzer gedacht."""

    def __init__(self, message: str, kind: str = "refused") -> None:
        super().__init__(message, 0, kind)


LATE_STEP_MINUTES = 3  # erneute Meldung erst, wenn die Verspätung um so viele Minuten gewachsen ist


class AppService:
    """Alles für ein Konto: Datenbank, Abruf, Push und Aufbereitung für die Ansichten.

    Der Besitzer hat eine eigene Instanz (`standalone`, mit der Verwaltung der Freunde). Jeder Freund mit
    Oberfläche bekommt ebenfalls eine, mit eigener Datenbank, eigenen Push-Geräten und weniger Modulen."""

    def __init__(
        self,
        cfg: Config,
        modules: tuple[str, ...] = MODULES,
        standalone: bool = True,
        sync_pusher: Any = None,
    ) -> None:
        self.cfg = cfg
        self.db = Database(cfg.data_dir / "schule.db")
        self.calendar = SchoolCalendar(self.db, cfg.subdivision)
        self.pusher = MultiPusher(Pusher(self.db, cfg.data_dir, cfg.vapid_subject),
                                  FcmSender(self.db, cfg.fcm_service_account))
        self.sync = SyncService(cfg, self.db, self.calendar, sync_pusher or self.pusher,
                                modules=modules, keep_raw=standalone)
        self.bus = bus.Bus(cfg.bus_api_url, cfg.tz, demo=cfg.demo)
        self.friends: Friends | None = Friends(cfg, self.db, self.pusher) if standalone else None
        self.moodle = MoodleService(self.db, cfg.data_dir, cfg.moodle_url, cfg.tz, self.pusher)
        self._files: OrderedDict[tuple[str, str, str], str] = OrderedDict()  # Anhänge der zuletzt geöffneten Nachrichten
        self._storage_url: str | None = None
        self._sent: OrderedDict[tuple[str, str], dict[str, Any] | None] = OrderedDict()  # (Unterhaltung, request_id) -> Nachricht
        self._send_times: list[float] = []
        self._send_lock = asyncio.Lock()
        cal_events = self.db.snapshot("calendar")
        if cal_events:
            self.calendar.set_calendar_holidays(cal_events)

    def now(self) -> datetime:
        return datetime.now(self.cfg.tz)

    def today(self) -> date:
        return self.now().date()

    def snap(self, module: str) -> list[dict[str, Any]]:
        return self.db.snapshot(module) or []

    # ── Eigene Einträge: Klausuren und Beurlaubungen ─────────────────

    def own(self, kind: str) -> list[dict[str, Any]]:
        return self.db.get(f"own_{kind}", []) or []

    def exams(self) -> list[dict[str, Any]]:
        """Klassenarbeiten aus Schulmanager (nur die der schriftlichen Fächer, wenn angegeben) plus selbst eingetragene Klausuren."""
        mine = [own.exam_item(e) for e in self.own("exams")]
        written = normalize.written_only(self.snap("exams"), self.db.settings().get("written_subjects"))
        return sorted(written + mine, key=lambda e: (e["date"], e.get("start") or ""))

    def homework_items(self) -> list[dict[str, Any]]:
        """Hausaufgaben aus Schulmanager plus selbst eingetragene."""
        mine = self.own("homework")
        items = self.snap("homework")
        if mine:
            days = normalize.lesson_days(self.snap("lessons"))
            items = items + [own.homework_item(e, days, self.calendar.next_school_day) for e in mine]
            items.sort(key=lambda h: (h["due"], h["subject"]))
        return items

    def with_own(
        self, lessons: list[dict[str, Any]], first: date | None = None, last: date | None = None
    ) -> list[dict[str, Any]]:
        """Stundenplan mit Klausuren und Beurlaubungen darüber, dazu eigener wiederkehrender Unterricht
        (den eine Beurlaubung ebenfalls betrifft).

        Der Zeitraum (first bis last) bestimmt, für welche Tage der wiederkehrende Unterricht
        erzeugt wird. Ohne Angabe gilt das Fenster des Stundenplan-Abrufs."""
        leaves = self.own("leaves")
        shown = own.overlay(lessons, self.exams(), leaves)
        courses = self.own("courses")
        if courses:
            if first is None or last is None:
                first, last = self.sync.lesson_window(self.today())
            extra = own.course_lessons(courses, first, last, self.calendar.in_official_holiday)
            shown = shown + own.mark_leave(extra, leaves)
            shown.sort(key=lambda l: (l["date"], l.get("start") or "99:99"))
        # Doppelstunden erscheinen als eine Zeile. Die Rohdaten (Änderungserkennung, Hausaufgaben) bleiben je Stunde.
        return normalize.merge_double_lessons(shown)

    def lessons(self, first: date | None = None, last: date | None = None) -> list[dict[str, Any]]:
        return self.with_own(self.snap("lessons"), first, last)

    def subjects(self) -> list[str]:
        """Fächer aus dem Stundenplan, als Vorschläge für die Eingabe."""
        names = {l["subject"] for l in self.snap("lessons") if l.get("subject") and l["state"] != "event"}
        names |= {c["subject"] for c in self.own("courses")}
        return sorted(names)

    # ── Tagesansicht ─────────────────────────────────────────────────

    def day(self, day: date) -> dict[str, Any]:
        summary = briefing.day_summary(
            day,
            self.lessons(day, day),
            self.homework_items(),
            self.exams(),
            self.snap("calendar"),
            self.db.homework_done_ids(),
            self.calendar,
            self.own("leaves"),
        )
        start, end = self.sync.lesson_window(self.today())
        summary["in_window"] = start <= day <= end
        return summary

    def default_day(self) -> date:
        """Nach Schulschluss (bzw. ab 16 Uhr) springt die Startansicht auf den nächsten Schultag."""
        now = self.now()
        today = now.date()
        if not self.calendar.is_school_day(today):
            return self.calendar.next_school_day(today)
        summary = self.day(today)
        end = summary["end"] or "16:00"
        if now.strftime("%H:%M") >= max(end, "16:00"):
            return self.calendar.next_school_day(today)
        return today

    async def thread(self, subscription_id: str, before: str | None = None) -> dict[str, Any]:
        """Eine Unterhaltung mit ihren Nachrichten: die neuesten 20, mit `before` (Nachrichten-ID) die davor.

        Nur lesend: `get-messages-by-subscription` ändert den Gelesen-Status nicht (live geprüft). Gelesen wird
        erst mit `mark_thread_read` markiert, das die Ansicht nach dem Anzeigen aufruft. Es gibt nur
        Unterhaltungen aus dem letzten Abruf (`LookupError` sonst), keine frei gewählte Nummer."""
        thread = self._known_thread(subscription_id)
        raw, own_id = await self._fetch_messages(subscription_id, int(before) if before else None)
        self._remember_files(subscription_id, raw)
        meta = {key: thread.get(key) for key in ("subscription_id", "subject", "sender", "recipients", "url", "unread", "can_answer")}
        return {"thread": meta, **normalize.messages(raw, own_id)}

    def _known_thread(self, subscription_id: str) -> dict[str, Any]:
        thread = next((t for t in self.snap("threads") if t.get("subscription_id") == subscription_id), None)
        if thread is None:
            raise LookupError(subscription_id)
        return thread

    async def _fetch_messages(self, subscription_id: str, before: int | None) -> tuple[Any, Any]:
        """Rohantwort von `get-messages-by-subscription` und die eigene Nutzer-ID."""
        if self.sync.demo is not None:
            return self.sync.demo.messages(subscription_id, str(before) if before else None), self.sync.demo.user["id"]
        client = self.sync.client
        if client is None:
            raise SchulmanagerError("Kein Schulmanager-Konto verbunden.", 0)
        parameters = {"subscriptionId": subscription_id, "before": before, "loadAll": False}
        (result,) = await client.calls([RpcCall("messenger", "get-messages-by-subscription", parameters)])
        if not result.ok:
            raise SchulmanagerError(f"Schulmanager lieferte die Nachrichten nicht (HTTP {result.status}).", result.status)
        return result.data, client.user.get("id")

    # ── Anhänge ──────────────────────────────────────────────────────

    def _remember_files(self, subscription_id: str, raw: Any) -> None:
        """Merkt sich im Speicher, woraus sich die Anhänge der gerade gelieferten Nachrichten laden lassen.
        So kostet jedes Bild in der Ansicht nur den Download und keinen weiteren Abruf bei Schulmanager."""
        for (message_id, attachment_id), text in normalize.attachment_files(raw).items():
            self._files[(subscription_id, message_id, attachment_id)] = text
            self._files.move_to_end((subscription_id, message_id, attachment_id))
        while len(self._files) > FILE_MEMORY:
            self._files.popitem(last=False)

    async def attachment(self, subscription_id: str, message_id: str, attachment_id: str) -> tuple[bytes, dict[str, Any]]:
        """Inhalt eines Anhangs und seine Angaben (Name, Typ, Größe). Nur für Anhänge von Nachrichten in
        Unterhaltungen aus dem letzten Abruf. `LookupError`: gibt es nicht, `FileTooLarge`: über dem Limit."""
        self._known_thread(subscription_id)
        key = (subscription_id, message_id, attachment_id)
        if key not in self._files:  # nach einem Neustart: die Nachricht kurz neu laden (`before` ist exklusiv)
            raw, _ = await self._fetch_messages(subscription_id, int(message_id) + 1)
            self._remember_files(subscription_id, raw)
        text = self._files.get(key)
        if text is None:
            raise LookupError(attachment_id)
        info = normalize.attachment_info({"id": attachment_id, "file": text})
        if info["size"] > FILE_LIMIT:
            raise FileTooLarge(info["size"])
        return await self._download(text), info

    async def _storage(self) -> str:
        """Adresse, unter der Schulmanager die Dateien ausliefert (`get-remote-storage-url`). Nur https und nur
        Schulmanager, damit eine unerwartete Antwort die App nicht zu fremden Servern schickt."""
        if self._storage_url is None:
            client = self.sync.client
            if client is None:
                raise SchulmanagerError("Kein Schulmanager-Konto verbunden.", 0)
            (result,) = await client.calls([RpcCall("messenger", "get-remote-storage-url", {})])
            parts = urlsplit(result.data) if result.ok and isinstance(result.data, str) else None
            host = (parts.hostname or "") if parts else ""
            if not parts or parts.scheme != "https" or not (host == "schulmanager-online.de" or host.endswith(".schulmanager-online.de")):
                raise SchulmanagerError("Schulmanager nannte keine gültige Adresse für Dateien.", 0)
            self._storage_url = result.data.rstrip("/")
        return self._storage_url

    async def _download(self, text: str) -> bytes:
        """Datei laden: Die Adresse enthält die Beschreibung der Datei samt Schlüssel (wie bei der Website),
        eine Anmeldung ist dafür nicht nötig und wird deshalb auch nicht mitgeschickt."""
        if self.sync.demo is not None:
            return self.sync.demo.file_bytes(normalize.attachment_info({"file": text})["type"])
        url = f"{await self._storage()}/download-file/{base64.b64encode(text.encode('utf-8')).decode('ascii')}"
        chunks: list[bytes] = []
        total = 0
        try:
            async with httpx.AsyncClient(timeout=httpx.Timeout(60.0, connect=10.0), headers={"User-Agent": USER_AGENT}) as http:
                async with http.stream("GET", url) as response:
                    if response.status_code != 200:
                        raise SchulmanagerError(f"Die Datei ist bei Schulmanager nicht abrufbar (HTTP {response.status_code}).", response.status_code)
                    async for chunk in response.aiter_bytes():
                        total += len(chunk)
                        if total > FILE_LIMIT:
                            raise FileTooLarge(total)
                        chunks.append(chunk)
        except httpx.HTTPError as exc:
            raise SchulmanagerError(f"Netzwerkfehler beim Laden der Datei: {exc}", 0, "network") from exc
        return b"".join(chunks)

    async def mark_thread_read(self, subscription_id: str, message_id: str) -> dict[str, Any]:
        """Eine Unterhaltung in Schulmanager als gelesen markieren, so wie es die Website beim Öffnen tut:
        `set-subscription-read` bis zur neuesten angezeigten Nachricht (`scope: multiple`).

        Das ist das Einzige, was die App bei den Nachrichten schreibt. Ist nichts ungelesen, wird nichts gesendet.
        Danach steht die Unterhaltung auch im lokalen Stand auf gelesen, damit Liste und Zähler sofort stimmen."""
        threads = self.snap("threads")
        thread = next((t for t in threads if t.get("subscription_id") == subscription_id), None)
        if thread is None:
            raise LookupError(subscription_id)
        if not thread.get("unread"):
            return {"unread": 0, "changed": False}
        if self.sync.demo is not None:
            self.sync.demo.mark_read(subscription_id)
        else:
            client = self.sync.client
            if client is None:
                raise SchulmanagerError("Kein Schulmanager-Konto verbunden.", 0)
            parameters = {"subscription": {"id": subscription_id}, "message": {"id": message_id}, "scope": "multiple"}
            (result,) = await client.calls([RpcCall("messenger", "set-subscription-read", parameters)])
            if not result.ok:
                raise SchulmanagerError(f"Schulmanager hat die Unterhaltung nicht als gelesen markiert (HTTP {result.status}).", result.status)
        self.db.save_snapshot("threads", [dict(t, unread=0) if t is thread else t for t in threads])
        return {"unread": 0, "changed": True}

    async def send_message(self, subscription_id: str, text: str, request_id: str) -> dict[str, Any]:
        """Auf eine Unterhaltung antworten (`send-message`): nur Text, keine Anhänge, nie als dringlich.

        Eine gesendete Nachricht lässt sich nicht zurückholen, deshalb mehrfach abgesichert:
        - gesendet wird nur, wo Schulmanager es erlaubt (frisch geprüft, wie die Website: Administrator der
          Unterhaltung oder `allowAnswers`) und nur an Unterhaltungen aus dem letzten Abruf
        - dieselbe `request_id` sendet nie zweimal (Doppeltipp, erneutes Absenden, Wiederholung nach Zeitüberschreitung)
        - höchstens `SEND_BURST` Nachrichten pro Minute, falls irgendwo eine Schleife läuft
        - Länge wie bei Schulmanager (3000 Zeichen), Zeilenumbrüche bleiben erhalten"""
        thread = self._known_thread(subscription_id)
        if self.sync.demo is not None and not thread.get("can_answer"):
            raise NotAllowed(subscription_id)  # echt wird das frisch bei Schulmanager geprüft (in `_deliver`)
        text = text.replace("\r\n", "\n").replace("\r", "\n").strip()
        if not text:
            raise ValueError("Die Nachricht ist leer.")
        if len(text) > MESSAGE_LIMIT:
            raise ValueError(f"Die Nachricht ist mit {len(text)} Zeichen zu lang. Erlaubt sind höchstens {MESSAGE_LIMIT}.")
        async with self._send_lock:  # nacheinander, damit ein doppelter Aufruf wirklich den ersten sieht
            key = (subscription_id, request_id)
            if key in self._sent:
                return {"message": self._sent[key], "duplicate": True}
            now = time.monotonic()
            self._send_times = [t for t in self._send_times if now - t < 60]
            if len(self._send_times) >= SEND_BURST:
                raise TooManyMessages()
            message = await self._deliver(subscription_id, text)
            self._send_times.append(now)
            self._sent[key] = message
            while len(self._sent) > SENT_MEMORY:
                self._sent.popitem(last=False)
        return {"message": message, "duplicate": False}

    async def _deliver(self, subscription_id: str, text: str) -> dict[str, Any] | None:
        if self.sync.demo is not None:
            raw, own_id = self.sync.demo.send_message(subscription_id, text), self.sync.demo.user["id"]
        else:
            client = self.sync.client
            if client is None:
                raise SchulmanagerError("Kein Schulmanager-Konto verbunden.", 0)
            # Frisch laden: aktuelle Rechte, und die Unterhaltung genau so, wie die Website sie mitschickt
            (listing,) = await client.calls([RpcCall("messenger", "get-subscriptions", {"all": True, "includeArchived": False})])
            if not listing.ok:
                raise SchulmanagerError(f"Schulmanager lieferte die Unterhaltungen nicht (HTTP {listing.status}).", listing.status)
            sub = next((s for s in listing.data or [] if isinstance(s, dict) and str(s.get("id")) == subscription_id), None)
            if sub is None:
                raise LookupError(subscription_id)
            thread = sub.get("thread") if isinstance(sub.get("thread"), dict) else {}
            if not (sub.get("isAdministrator") or thread.get("allowAnswers")):
                raise NotAllowed(subscription_id)
            try:
                (result,) = await client.calls([RpcCall("messenger", "send-message", {"thread": thread, "text": text, "attachments": []})])
            except SchulmanagerError as exc:
                if exc.kind == "network":  # die Anfrage ging womöglich raus
                    raise SendRefused("Die Verbindung brach ab. Ob die Nachricht angekommen ist, ist unklar. "
                                      "Bitte die Unterhaltung neu laden und nachsehen, bevor du erneut sendest.", "unknown") from exc
                raise
            if not result.ok:
                error = result.error or {}
                kind = str(error.get("errorType") or "")
                if kind == "quiet_hours_active":
                    raise SendRefused("Die Ruhezeit der Schule hat begonnen. Die Nachricht wurde nicht gesendet.", kind)
                raise SendRefused(str(error.get("germanErrorMessage") or "")
                                  or f"Schulmanager hat die Nachricht nicht angenommen (HTTP {result.status}).", kind or "refused")
            raw, own_id = result.data, client.user.get("id")
        items = normalize.messages({"messages": [raw] if isinstance(raw, dict) else []}, own_id)["items"]
        return items[0] if items else None  # unerwartete Antwort: die Ansicht lädt die Unterhaltung dann neu

    def unread_counts(self) -> tuple[int, int]:
        letters = sum(1 for l in self.snap("letters") if l.get("unread"))
        messages = sum(int(t.get("unread") or 0) for t in self.snap("threads"))
        return letters, messages

    def overview(self, day: date | None = None) -> dict[str, Any]:
        today = self.today()
        target = day or self.default_day()
        letters, messages = self.unread_counts()
        exams = [e for e in self.exams() if e["date"] >= today.isoformat()]
        done = self.db.homework_done_ids()
        open_hw = [h for h in self.homework_items() if h["due"] >= today.isoformat() and h["id"] not in done]
        return {
            "today": today.isoformat(),
            "now": self.now().strftime("%H:%M"),
            "day": self.day(target),
            "next_school_day": self.calendar.next_school_day(today).isoformat(),
            "prev_school_day": self._prev_school_day(target).isoformat(),
            "following_school_day": self.calendar.next_school_day(target).isoformat(),
            "next_exam": exams[0] if exams else None,
            "open_homework": len(open_hw),
            "has_courses": bool(self.own("courses")),
            "unexcused_absences": int((self.db.snapshot("absences") or {}).get("unexcused_entries") or 0),
            "unread_letters": letters,
            "unread_messages": messages,
            "unseen_events": self.db.unseen_count(),
            "holidays": self.calendar.upcoming(today),
            "status": self.status(),
        }

    def _prev_school_day(self, day: date) -> date:
        current = day - timedelta(days=1)
        for _ in range(60):
            if self.calendar.is_school_day(current):
                return current
            current -= timedelta(days=1)
        return day - timedelta(days=1)

    @staticmethod
    def _exam_span(exam: dict[str, Any]) -> str:
        """Stunden einer Klausur für die Wochenansicht: '3–5'. Leer, wenn sie in kein Stundenraster passt."""
        return bell.hour_span(exam.get("start") or "", exam.get("end") or "")

    async def week(self, monday: date) -> dict[str, Any]:
        monday = monday - timedelta(days=monday.weekday())
        friday = monday + timedelta(days=4)
        start, end = self.sync.lesson_window(self.today())
        source = "snapshot"
        if start <= monday and friday <= end:
            lessons = self.lessons(monday, friday)
        else:
            lessons = self.with_own(await self.sync.lessons_for(monday, friday), monday, friday)
            source = "live"
        days = []
        events = self.snap("calendar")
        exams = self.exams()
        leaves = self.own("leaves")
        for offset in range(5):
            d = monday + timedelta(days=offset)
            iso = d.isoformat()
            holiday = self.calendar.holiday(d)
            days.append({
                "date": iso,
                "label": fmt.long_date(d),
                "short": fmt.short_date(d),
                "holiday": holiday.name if holiday else None,
                # Die Klausur steht als eigene Zeile bei den Arbeiten, nicht noch einmal bei den Stunden
                "lessons": [l for l in lessons if l["date"] == iso and l["state"] != "exam"],
                "leaves": own.leaves_on(leaves, iso),
                "exams": [dict(e, span=self._exam_span(e)) for e in exams if e["date"] == iso],
                "events": [e for e in events if not e["is_holiday"] and e["start"][:10] <= iso <= (e["end"] or e["start"])[:10]],
            })
        return {"monday": monday.isoformat(), "days": days, "source": source, "today": self.today().isoformat(),
                "has_courses": bool(self.own("courses"))}

    # ── EVA-Statistik ────────────────────────────────────────────────

    def _plan_template(self, today: date) -> dict[int, list[tuple[str, str]]]:
        """Wochentag -> (Stunde, Fach) aus dem Stundenplan nahe heute, als Vorlage für die Zeit davor.

        Das Fach steht ursprünglich in der ID (`Datum#Stunde#Fach`), auch wenn die Stunde ausfiel oder vertreten wurde."""
        by_day: dict[str, list[tuple[str, str]]] = {}
        for lesson in self.snap("lessons"):
            if lesson["state"] in ("event", "exam", "extra"):
                continue
            _, hour, subject = (lesson["id"].split("#") + ["", ""])[:3]
            by_day.setdefault(lesson["date"], []).append((hour, subject))
        template: dict[int, list[tuple[str, str]]] = {}
        for iso in sorted(by_day, key=lambda d: abs((date.fromisoformat(d) - today).days)):
            day = date.fromisoformat(iso)
            if day.weekday() < 5 and day.weekday() not in template and self.calendar.is_school_day(day):
                template[day.weekday()] = by_day[iso]
        return template

    def eva_stats(self, periods: bool = True) -> dict[str, Any]:
        """EVA-Zähler pro Schulhalbjahr: Oben stehen die Zahlen des laufenden Halbjahres, so beginnt der Zähler
        mit jedem Halbjahr bei null. `periods` enthält zusätzlich die Halbjahre dieses Schuljahres und "Alle"."""
        today = self.today()
        lessons, tracked_from, counted_from, estimated = self._eva_lessons(today)
        switches = self.db.get(stats.SWITCH_KEY, {}) or {}
        year, half = stats.half_year(today, switches)
        start, end = stats.half_year_range(year, half, switches)
        result = self._eva_period(lessons, today, start, end, tracked_from, counted_from, estimated)
        result["period"] = f"{year}-{half}"
        if periods:
            options = []
            for h in range(1, half + 1):
                first, last = stats.half_year_range(year, h, switches)
                # Kopie: result bekommt gleich selbst die Liste und darf sich nicht enthalten
                data = dict(result) if h == half else self._eva_period(
                    lessons, today, first, last, tracked_from, counted_from, estimated)
                options.append({"id": f"{year}-{h}", "label": f"{h}. Hj", "stats": data})
            everything = self._eva_period(lessons, today, None, None, tracked_from, counted_from, estimated)
            options.append({"id": "all", "label": "Alle", "stats": everything})
            result["periods"] = options
        return result

    def _eva_period(
        self, lessons: dict[str, dict[str, Any]], today: date, start: date | None, end: date | None,
        tracked_from: str, counted_from: str, estimated: int,
    ) -> dict[str, Any]:
        """EVA-Zahlen für einen Zeitraum (inklusiv). Ohne start/end: alles."""
        first = start.isoformat() if start else "0000-00-00"
        last = end.isoformat() if end else "9999-99-99"
        rows = [l for l in lessons.values() if first <= l["date"] <= last]
        until = min(today, end) if end else today
        result = stats.eva_stats(rows, until, counted_from, self.calendar.is_school_day)
        known = [l["date"] for l in rows if l["date"] <= until.isoformat()]
        result["since"] = min(known, default=first if start else today.isoformat())
        result["estimated_until"] = tracked_from if estimated and tracked_from > first else None
        result["from"] = start.isoformat() if start else None
        result["until"] = end.isoformat() if end else None
        return result

    def _eva_lessons(self, today: date) -> tuple[dict[str, dict[str, Any]], str, str, int]:
        """Alle bekannten Stunden für den EVA-Zähler. Schulmanager liefert keine alten Wochen, deshalb zählt die App
        ab dem ersten Abruf selbst mit (`SyncService._log_lessons`). Für die Zeit davor (seit dem Start der App)
        kommen die EVA-Stunden aus dem Verlauf und die übrigen Stunden aus dem heutigen Stundenplan, hochgerechnet
        auf jeden Schultag."""
        logged = self.db.get(LESSON_LOG_KEY, {}) or {}
        lessons = {key: {"date": v[0], "subject": v[1], "state": v[2]} for key, v in logged.items()}
        tracked_from = min((v[0] for v in logged.values()), default=today.isoformat())
        history = [dict(r) for r in self.db.query(
            "SELECT body, ref_date FROM events WHERE category = 'lessons' AND body LIKE '%EVA%'")]
        known = stats.eva_from_events(history)
        for key, v in known.items():
            lessons.setdefault(key, {"date": v[0], "subject": v[1], "state": v[2]})
        # Hochrechnung: jeder Schultag seit dem Start der App bekommt die Stunden der Vorlage
        start_row = self.db.query_one("SELECT MIN(created_at) AS first FROM events")
        start = (start_row["first"] or "")[:10] if start_row else ""
        template = self._plan_template(today)
        estimated = 0
        if start and template:
            day = date.fromisoformat(start)
            while day.isoformat() < tracked_from and day <= today:
                if day.weekday() in template and self.calendar.is_school_day(day):
                    for hour, subject in template[day.weekday()]:
                        key = f"{day.isoformat()}#{hour}#{subject}"
                        if key not in lessons:
                            lessons[key] = {"date": day.isoformat(), "subject": subject, "state": "regular"}
                            estimated += 1
                day += timedelta(days=1)
        for lesson in self.snap("lessons"):
            lessons.setdefault(lesson["id"], lesson)
        counted_from = start if estimated else tracked_from
        return lessons, tracked_from, counted_from, estimated

    # ── Briefing ─────────────────────────────────────────────────────

    def briefing_time_for(self, day: date) -> dict[str, Any]:
        """Uhrzeit des Morgen-Briefings an einem Tag.

        Im Modus "auto" zählt die früheste Stunde, die an dem Tag im Plan steht,
        auch wenn sie ausfällt: Gerade dann soll das Briefing rechtzeitig kommen."""
        settings = self.db.settings()
        fixed = {"time": settings["briefing_time"], "first_hour": None, "mode": "fixed"}
        if settings["briefing_mode"] != "auto":
            return fixed
        iso = day.isoformat()
        # Eine eigene Klausur hat keine Stundennummer: die Stunde kommt aus ihrer Uhrzeit
        hours = [
            bell.first_number(l["hour"]) or bell.hour_at(l.get("start") or "")
            for l in self.lessons(day, day) if l["date"] == iso
        ]
        hours = sorted({int(h) for h in hours if h})
        if not hours:
            return {**fixed, "mode": "auto-fallback"}
        first = str(hours[0])
        by_hour = settings["briefing_by_hour"]
        at = by_hour.get(first) or by_hour[max(by_hour, key=int)]
        return {"time": at, "first_hour": first, "mode": "auto"}

    def briefing_target(self, kind: str) -> date:
        """Morgens: der Tag des nächsten Briefings. Abends: der nächste Schultag."""
        if kind == "morning":
            return date.fromisoformat(self.next_briefing()["date"])
        return self.calendar.next_school_day(self.today())

    def briefing(self, kind: str, target: date | None = None) -> dict[str, Any]:
        today = self.today()
        target = target or self.briefing_target(kind)
        summary = self.day(target)
        letters, messages = self.unread_counts()
        push = briefing.build_push(kind, summary, today, letters, messages, self.moodle_due(target))
        return {"kind": kind, "target": target.isoformat(), "push": push, "summary": summary,
                "scheduled": self.briefing_time_for(target) if kind == "morning" else None}

    def moodle_due(self, target: date) -> list[dict[str, Any]]:
        """Moodle-Abgaben von jetzt bis zum Ende des Zieltags (für das Briefing)."""
        if not self.moodle.connected:
            return []
        end = datetime.combine(target, datetime.max.time(), tzinfo=self.cfg.tz)
        return self.moodle.due_between(self.now(), end)

    def briefing_skipped(self, day: date) -> bool:
        """An Tagen, an denen man komplett beurlaubt ist, gibt es kein Morgen-Briefing."""
        summary = self.day(day)
        return summary["full_leave"] or (
            summary["all_cancelled"] and any(l["state"] == "leave" for l in summary["lessons"])
        )

    def next_briefing(self) -> dict[str, Any]:
        """Wann das nächste Morgen-Briefing kommt (für die Anzeige in den Einstellungen)."""
        now = self.now()
        today = now.date()
        day = today if self.calendar.is_school_day(today) else self.calendar.next_school_day(today)
        if day == today:
            planned = self.briefing_time_for(today)
            if self.db.get("sent_briefing") == today.isoformat() or now.strftime("%H:%M") > planned["time"]:
                day = self.calendar.next_school_day(today)
        for _ in range(60):  # beurlaubte Tage überspringen
            if not self.briefing_skipped(day):
                break
            day = self.calendar.next_school_day(day)
        return {"date": day.isoformat(), **self.briefing_time_for(day)}

    async def send_briefing(self, kind: str, target: date | None = None) -> dict[str, Any]:
        result = self.briefing(kind, target)
        push = result["push"]
        self.db.add_event("briefing", kind, push["title"], push["body"], push["url"], result["target"])
        delivered = await self.pusher.send(push["title"], push["body"], push["url"], tag=f"briefing-{kind}")
        return {**result, "delivered": delivered}

    # ── Bus ──────────────────────────────────────────────────────────

    def bus_plan(self, day: date) -> dict[str, Any] | None:
        """Welcher Bus am Tag gilt.

        None: Bus-Check aus oder nichts eingerichtet. Mit "at": Haltestelle, Linie und gewünschte Abfahrt.
        Sonst {"state", "text"}: heute kein Bus nötig ("none") oder für die erste Stunde nichts gewählt ("unset")."""
        settings = self.db.settings()
        if not settings["bus_enabled"]:
            return None
        if settings["bus_mode"] != "by_hour":
            if not settings["bus_stop_id"]:
                return None
            at = self.bus_departure(day)
            if at is None:
                return {"state": "none", "text": "Kein Unterricht, kein Bus nötig."}
            return {"stop_id": settings["bus_stop_id"], "stop_name": settings["bus_stop_name"],
                    "line": settings["bus_line"], "at": at}
        by_hour = settings["bus_by_hour"]
        if not by_hour:
            return None
        summary = self.day(day)
        if not summary.get("start"):
            return {"state": "none", "text": "Kein Unterricht, kein Bus nötig."}
        first = summary.get("first_lesson") or {}
        hour = bell.first_number(str(first.get("hour") or "")) or bell.hour_at(summary["start"])
        entry = by_hour.get(hour)
        if not entry:
            return {"state": "unset", "hour": hour,
                    "text": f"Für Beginn zur {hour}. Stunde ist keine Verbindung gewählt."}
        hh, mm = map(int, entry["time"].split(":"))
        return {"stop_id": entry["stop_id"], "stop_name": entry["stop_name"], "line": entry["line"], "hour": hour,
                "direction": entry.get("direction", ""), "legs": entry.get("legs") or [],
                "at": datetime(day.year, day.month, day.day, hh, mm, tzinfo=self.cfg.tz)}

    async def bus_choices(self, stop_id: str, hour: str, dest_id: str = "") -> dict[str, Any]:
        """Abfahrten an einer Haltestelle vor Beginn der Stunde `hour`, am nächsten Schultag.
        Mit Ziel: Verbindungen (auch mit Umstieg), die spätestens 5 Minuten vor Stundenbeginn ankommen."""
        if hour not in bell.CLASS_HOURS:
            raise ValueError("Unbekannte Stunde")
        day = self.calendar.next_school_day(self.today(), include_today=True)
        hh, mm = map(int, bell.CLASS_HOURS[hour][0].split(":"))
        lesson = datetime(day.year, day.month, day.day, hh, mm, tzinfo=self.cfg.tz)
        if dest_id:
            items = await self.bus.journeys(stop_id, dest_id, lesson - timedelta(minutes=5))
        else:
            items = await self.bus.choices(stop_id, lesson - timedelta(minutes=90), lesson - timedelta(minutes=5))
        return {"date": day.isoformat(), "hour": hour, "start": bell.CLASS_HOURS[hour][0], "items": items,
                "journeys": bool(dest_id)}

    def bus_departure(self, day: date) -> datetime | None:
        """Gewünschte Abfahrt am Tag: feste Uhrzeit oder X Minuten vor der ersten Stunde."""
        settings = self.db.settings()
        if settings["bus_mode"] == "auto":
            start = self.day(day).get("start")
            if not start:
                return None
            hour, minute = map(int, start.split(":"))
            at = datetime(day.year, day.month, day.day, hour, minute, tzinfo=self.cfg.tz) - timedelta(minutes=settings["bus_offset"])
        else:
            hour, minute = map(int, settings["bus_time"].split(":"))
            at = datetime(day.year, day.month, day.day, hour, minute, tzinfo=self.cfg.tz)
        return at

    async def bus_status(self, day: date | None = None) -> dict[str, Any]:
        """Status des Busses für den Tag. `enabled` ist False, solange keine Haltestelle gewählt ist."""
        day = day or self.today()
        plan = self.bus_plan(day)
        if plan is None:
            return {"enabled": False}
        if "at" not in plan:
            return {"enabled": True, "date": day.isoformat(), **plan}
        at = plan["at"]
        if plan.get("legs"):
            status = await self.bus.journey_status(plan["legs"], day)
        else:
            status = await self.bus.status(plan["stop_id"], plan["line"], at, plan.get("direction", ""))
        return {"enabled": True, "date": day.isoformat(), "stop": plan["stop_name"],
                "wanted": at.strftime("%H:%M"), **({"hour": plan["hour"]} if plan.get("hour") else {}), **status}

    async def send_bus_alert(self, day: date | None = None, force: bool = False) -> dict[str, Any]:
        """Meldung zum Bus. Je nach Einstellung immer oder nur bei Verspätung/Ausfall. `force` für den Test."""
        settings = self.db.settings()
        status = await self.bus_status(day)
        if not status.get("enabled") or status.get("state") in (None, "none", "unset"):
            return {**status, "sent": False}
        mode = settings["bus_push"]
        problem = status["state"] in ("late", "cancelled", "missed")
        if not force and (mode == "off" or (mode == "problems" and not problem)):
            return {**status, "sent": False}
        return {**status, "sent": True, "delivered": await self._push_bus(status)}

    async def _push_bus(self, status: dict[str, Any], title: str = "") -> int:
        if not title:
            title = {"ontime": "Bus pünktlich", "late": "Bus verspätet", "cancelled": "Bus fällt aus",
                     "missed": "Bus: Anschluss verpasst", "error": "Bus: Auskunft nicht erreichbar",
                     "unknown": "Bus: keine passende Abfahrt"}.get(status["state"], "Bus")
        body = status["text"]
        self.db.add_event("bus", status["state"], title, body, "/", status.get("date"))
        return await self.pusher.send(title, body, "/", tag="bus")

    def bus_watch_window(self, day: date) -> tuple[datetime, datetime, datetime] | None:
        """(Beginn der Überwachung, erste Abfahrt, letzte Abfahrt der Verbindung) oder None."""
        plan = self.bus_plan(day)
        if not plan or "at" not in plan:
            return None
        first = plan["at"]
        last = first
        if plan.get("legs"):
            hh, mm = map(int, plan["legs"][-1]["dep"].split(":"))
            last = max(first, datetime(day.year, day.month, day.day, hh, mm, tzinfo=self.cfg.tz))
        return first - timedelta(minutes=self.db.settings()["bus_watch"]), first, last

    async def watch_bus(self, now: datetime) -> dict[str, Any] | None:
        """Bus überwachen (der Scheduler ruft das jede Minute). Verspätung, Ausfall oder verpasster Anschluss
        kommen sofort als Meldung, danach nur bei einer Änderung: anderer Zustand, andere Linie oder
        mindestens 3 Minuten mehr Verspätung. Wird es wieder pünktlich, kommt auch das. Bei "always" kommt
        zusätzlich zur Vorlaufzeit einmal "pünktlich"."""
        settings = self.db.settings()
        if not settings["bus_enabled"] or settings["bus_push"] == "off":
            return None
        day = now.date()
        window = self.bus_watch_window(day)
        if window is None:
            return None
        start, first, last = window
        if not start <= now <= last:
            return None
        lead_due = settings["bus_push"] == "always" and self.db.get("sent_bus") != day.isoformat() \
            and first - timedelta(minutes=settings["bus_lead"]) <= now <= first
        if now.minute % 2 and not lead_due:
            return None  # alle 2 Minuten reicht, das schont die Auskunft
        status = await self.bus_status(day)
        state = status.get("state")
        if state in ("error", "unknown", "none", "unset", None):
            return None
        iso = day.isoformat()
        previous = self.db.get("bus_alert") or {}
        if previous.get("date") != iso:
            previous = {}
        problem = state in ("late", "cancelled", "missed")
        delay = int(status.get("delay") or 0)
        sent = None
        if problem and (not previous or previous.get("state") != state or previous.get("line") != status.get("line")
                        or (state == "late" and delay >= int(previous.get("delay") or 0) + LATE_STEP_MINUTES)):
            sent = await self._push_bus(status)
        elif not problem and previous.get("state") in ("late", "cancelled", "missed"):
            sent = await self._push_bus(status, "Bus wieder pünktlich")
        elif lead_due and not problem:
            self.db.set("sent_bus", iso)
            sent = await self._push_bus(status)
        if sent is not None:
            self.db.set("bus_alert", {"date": iso, "state": state, "line": status.get("line"), "delay": delay})
        return {**status, "sent": sent is not None}

    async def send_exam_reminders(self) -> int:
        settings = self.db.settings()
        today = self.today()
        reminded: list[str] = self.db.get("reminded", []) or []
        sent = 0
        exams = self.exams()
        for exam in exams:
            days = (fmt.parse(exam["date"]) - today).days
            if days not in settings["reminder_days"]:
                continue
            key = f"{exam['id']}:{days}"
            if key in reminded:
                continue
            reminded.append(key)
            title = f"{exam['subject']}: {exam['type']} {fmt.in_days(exam['date'], today)}"
            details = [fmt.short_date(exam["date"])]
            if exam.get("hour"):
                details.append(f"{exam['hour']}. Stunde")
            elif exam.get("start"):
                details.append(f"{exam['start']}–{exam['end']} Uhr" if exam.get("end") else f"{exam['start']} Uhr")
            body = ", ".join(details) + (f"\n{exam['comment']}" if exam.get("comment") else "")
            self.db.add_event("reminder", "exam", title, body, "/#/aufgaben?tab=klausuren", exam["date"])
            await self.pusher.send(title, body, "/#/aufgaben?tab=klausuren", tag=f"reminder-{exam['id']}")
            sent += 1
        # Erinnerungen an vergangene Klausuren vergessen
        valid = {e["id"] for e in exams if e["date"] >= today.isoformat()}
        self.db.set("reminded", [k for k in reminded if k.split(":")[0] in valid])
        return sent

    # ── Fehlzeiten ───────────────────────────────────────────────────

    def absences(self) -> dict[str, Any]:
        """Fehlzeiten für die Ansicht, mit dem Grund, falls (noch) keine da sind."""
        data = self.db.snapshot("absences")
        status = self.db.get("status", {}) or {}
        if data is not None:
            reason = None
        elif "absences" in self.disabled_modules():
            reason = "disabled"
        elif (status.get("module_errors") or {}).get("absences"):
            reason = "error"
        else:
            reason = "waiting"
        return {
            "today": self.today().isoformat(),
            "available": data is not None,
            "reason": reason,
            "error": (status.get("module_errors") or {}).get("absences"),
            "fetched_at": self.db.snapshot_time("absences"),
            **(data or {"items": [], "by_subject": [], "totals": {"absent": 0, "unexcused": 0, "total": 0},
                        "unexcused_entries": 0, "late_entries": 0, "has_list": False, "has_statistics": False}),
        }

    # ── Status ───────────────────────────────────────────────────────

    def disabled_modules(self) -> list[str]:
        return list(self.db.get("disabled_modules", []) or [])

    def status(self) -> dict[str, Any]:
        status = self.db.get("status", {}) or {}
        return {
            "last_success": status.get("last_success"),
            "last_attempt": status.get("last_attempt"),
            "last_error": status.get("last_error"),
            "module_errors": status.get("module_errors") or {},
            "disabled_modules": self.disabled_modules(),
            "account": status.get("account") or self.sync.account(),
            "running": self.sync.running,
            "demo": self.cfg.demo,
            "devices": len(self.pusher.devices()),
            "next_briefing": self.next_briefing(),
        }
