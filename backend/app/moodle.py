"""Moodle: Fristen, Kurse und Dateien über die offizielle Web-Service-API (derselbe Weg wie die Moodle-App).

Anmeldung: POST /login/token.php mit service=moodle_mobile_app gibt ein Token. Die App speichert nur das
Token, nie das Passwort. Ist das Token ungültig, muss man sich in der App neu verbinden. Die App meldet sich
nie selbst erneut an, denn Moodle sperrt Konten nach Fehlversuchen.

Aufrufe: POST /webservice/rest/server.php, das Token steht im Body und nie in einer URL.
Dateien: GET <fileurl>?token=… (pluginfile). Moodle-Adressen und Token verlassen den Server nie. Die
Oberfläche bekommt nur eigene Kennungen (Kurs-ID und Datei-ID).

Ausgewählte Kurse spiegelt die App: Inhalt und Dateien liegen unter `data/moodle/<kurs>/`. Der Abruf prüft
sie regelmäßig mit core_course_get_updates_since und lädt nur bei einer Änderung neu. Alle anderen Kurse lädt
die App erst beim Öffnen, Dateien daraus reicht sie beim Antippen direkt von Moodle durch.
"""

from __future__ import annotations

import asyncio
import hashlib
import html
import logging
import re
import shutil
import time
from collections import OrderedDict
from datetime import datetime, timedelta
from pathlib import Path
from typing import Any
from urllib.parse import urlsplit
from zoneinfo import ZoneInfo

import httpx

from .db import Database, now_iso

log = logging.getLogger(__name__)
# httpx schreibt jede URL ins Log. Datei-URLs von Moodle enthalten das Token, deshalb nur Warnungen.
logging.getLogger("httpx").setLevel(logging.WARNING)

USER_AGENT = "SchulBriefing/1.0 (privat; Moodle-Web-Service wie die Moodle-App)"
SERVICE = "moodle_mobile_app"

MAX_SELECTED = 10  # so viele Kurse lassen sich zum Spiegeln auswählen
FILE_CAP = 50 * 1024 * 1024  # größere Dateien werden nicht gespiegelt, sondern beim Antippen durchgereicht
ACCOUNT_CAP = 1024 * 1024 * 1024  # Spiegel je Konto höchstens 1 GB
OVERVIEW_MINUTES = 30  # Kurse und Fristen
COURSE_MINUTES = 10  # ausgewählte Kurse an Schultagen
COURSE_MINUTES_OFF = 60  # ausgewählte Kurse am Wochenende und in den Ferien
FULL_MINUTES = 60  # spätestens so oft der ganze Kursinhalt (updates_since meldet nicht jede Freischaltung)
LIVE_CACHE_SECONDS = 300  # nicht ausgewählte Kurse: so lange gilt ein geöffneter Kurs als aktuell
LIVE_CACHE_SIZE = 20
MANUAL_PAUSE = 20  # Sekunden zwischen zwei manuellen Aktualisierungen
CONNECT_ATTEMPTS = 5  # Fehlversuche je 15 Minuten, danach Pause (schützt das Moodle-Konto vor der Sperre)
DEADLINE_PAST_DAYS = 14
FILE_MODULES = ("resource", "folder")  # nur hier sind die Dateien echte Unterlagen (Seiten und Bücher sind HTML)
AUTH_CODES = {"invalidtoken", "invalidlogin"}


class MoodleError(Exception):
    """Fehler mit einer Meldung für Nutzer. kind: auth, net, server, denied, missing."""

    def __init__(self, message: str, kind: str = "server") -> None:
        super().__init__(message)
        self.kind = kind


# ── Client ───────────────────────────────────────────────────────────

def _flatten(params: dict[str, Any], prefix: str = "") -> dict[str, str]:
    """Moodle erwartet Listen und Objekte als `courseids[0]=5&options[0][name]=x`."""
    out: dict[str, str] = {}
    for key, value in params.items():
        name = f"{prefix}[{key}]" if prefix else str(key)
        if isinstance(value, dict):
            out.update(_flatten(value, name))
        elif isinstance(value, (list, tuple)):
            out.update(_flatten(dict(enumerate(value)), name))
        elif isinstance(value, bool):
            out[name] = "1" if value else "0"
        elif value is not None:
            out[name] = str(value)
    return out


def _json(resp: httpx.Response) -> Any:
    if resp.status_code >= 500:
        raise MoodleError(f"Moodle antwortet nicht (HTTP {resp.status_code}).", "net")
    try:
        return resp.json()
    except ValueError as exc:
        raise MoodleError(f"Unerwartete Antwort von Moodle (HTTP {resp.status_code}).", "server") from exc


class MoodleClient:
    def __init__(self, base_url: str, token: str = "", transport: httpx.AsyncBaseTransport | None = None) -> None:
        self.base = base_url.rstrip("/")
        self.token = token
        self._http = httpx.AsyncClient(
            timeout=httpx.Timeout(30, connect=10),
            headers={"User-Agent": USER_AGENT},
            transport=transport,
            follow_redirects=False,
        )

    async def close(self) -> None:
        await self._http.aclose()

    async def _post(self, path: str, data: dict[str, str]) -> Any:
        try:
            resp = await self._http.post(f"{self.base}{path}", data=data)
        except httpx.HTTPError as exc:
            raise MoodleError("Moodle ist gerade nicht erreichbar.", "net") from exc
        return _json(resp)

    async def login(self, username: str, password: str) -> str:
        data = await self._post("/login/token.php", {"username": username, "password": password, "service": SERVICE})
        if isinstance(data, dict) and data.get("token"):
            return str(data["token"])
        code = data.get("errorcode") if isinstance(data, dict) else None
        if code == "invalidlogin":
            raise MoodleError("Benutzername oder Passwort stimmt nicht.", "auth")
        message = data.get("error") if isinstance(data, dict) else None
        raise MoodleError(message or "Moodle hat die Anmeldung abgelehnt.", "denied")

    async def call(self, function: str, **params: Any) -> Any:
        body = {"wstoken": self.token, "wsfunction": function, "moodlewsrestformat": "json", **_flatten(params)}
        data = await self._post("/webservice/rest/server.php", body)
        if isinstance(data, dict) and data.get("exception"):
            code = str(data.get("errorcode") or "")
            if code in AUTH_CODES:
                raise MoodleError("Die Moodle-Anmeldung ist abgelaufen. Bitte neu verbinden.", "auth")
            raise MoodleError(str(data.get("message") or code or "Moodle-Fehler"), "server")
        return data

    def owns(self, url: str) -> bool:
        """Nur Dateien vom eigenen Moodle bekommen das Token, nie eine fremde Adresse."""
        mine, other = urlsplit(self.base), urlsplit(url)
        return other.scheme == mine.scheme and other.netloc == mine.netloc and "/pluginfile.php/" in other.path

    async def open_file(self, url: str) -> httpx.Response:
        """Öffnet eine Datei als Stream. Der Aufrufer schließt die Antwort mit `aclose()`."""
        if not self.owns(url):
            raise MoodleError("Diese Datei liegt nicht auf dem Moodle der Schule.", "denied")
        parts = urlsplit(url)
        path = parts.path
        if not path.startswith("/webservice/") and "/pluginfile.php/" in path:
            path = path.replace("/pluginfile.php/", "/webservice/pluginfile.php/", 1)
        target = httpx.URL(f"{parts.scheme}://{parts.netloc}{path}").copy_merge_params({"token": self.token})
        try:
            resp = await self._http.send(self._http.build_request("GET", target), stream=True)
        except httpx.HTTPError as exc:
            raise MoodleError("Moodle ist gerade nicht erreichbar.", "net") from exc
        if resp.status_code != 200:
            await resp.aclose()
            if resp.status_code in (301, 302, 303, 307, 401, 403):
                raise MoodleError("Moodle gibt diese Datei nicht heraus.", "denied")
            if resp.status_code == 404:
                raise MoodleError("Die Datei gibt es in Moodle nicht mehr.", "missing")
            raise MoodleError(f"Moodle antwortet mit HTTP {resp.status_code}.", "net")
        if "application/json" in resp.headers.get("content-type", ""):
            # Fehler kommen bei pluginfile als JSON mit HTTP 200
            await resp.aread()
            await resp.aclose()
            raise MoodleError("Moodle gibt diese Datei nicht heraus.", "denied")
        return resp


# ── Aufbereitung (ohne Netz, getestet) ───────────────────────────────

_TAG = re.compile(r"<[^>]+>")
_BREAK = re.compile(r"<\s*(br|/p|/div|/li|/h\d)\s*/?>", re.I)


def plain_text(value: Any, limit: int = 600) -> str:
    """HTML aus Moodle als einfacher Text (Absätze bleiben als Zeilenumbruch)."""
    text = _BREAK.sub("\n", str(value or ""))
    text = html.unescape(_TAG.sub("", text))
    lines = [" ".join(line.split()) for line in text.splitlines()]
    text = "\n".join(line for line in lines if line)
    return text if len(text) <= limit else text[: limit - 1].rstrip() + "…"


def file_id(course_id: int, url: str) -> str:
    """Eigene Kennung einer Datei: gleich bei jedem Abruf, ohne Moodle-Adresse oder Token."""
    path = urlsplit(url).path.replace("/webservice/pluginfile.php/", "/pluginfile.php/")
    return hashlib.sha256(f"{course_id}|{path}".encode()).hexdigest()[:24]


def _web_link(base: str, url: Any) -> str:
    """Link zur Moodle-Seite: nur auf das eigene Moodle."""
    url = str(url or "")
    mine, other = urlsplit(base), urlsplit(url)
    return url if other.scheme == mine.scheme and other.netloc == mine.netloc else ""


def _external_link(url: Any) -> str:
    url = str(url or "")
    return url if urlsplit(url).scheme in ("http", "https") else ""


def _local(ts: Any, tz: ZoneInfo) -> datetime | None:
    try:
        value = int(ts)
    except (TypeError, ValueError):
        return None
    return datetime.fromtimestamp(value, tz) if value > 0 else None


def norm_courses(raw: Any) -> list[dict[str, Any]]:
    courses = []
    for c in raw if isinstance(raw, list) else []:
        if not isinstance(c, dict) or "id" not in c:
            continue
        courses.append({
            "id": int(c["id"]),
            "name": plain_text(c.get("fullname") or c.get("displayname") or c.get("shortname"), 200),
            "short": plain_text(c.get("shortname"), 100),
            "favourite": bool(c.get("isfavourite")),
            "hidden": bool(c.get("hidden")),
        })
    courses.sort(key=lambda c: (not c["favourite"], c["hidden"], c["name"].lower()))
    return courses


def norm_deadlines(raw: Any, base: str, tz: ZoneInfo) -> list[dict[str, Any]]:
    events = raw.get("events", []) if isinstance(raw, dict) else []
    items = []
    for ev in events:
        due = _local(ev.get("timesort") or ev.get("timestart"), tz)
        if due is None:
            continue
        course = ev.get("course") or {}
        action = ev.get("action") or {}
        items.append({
            "id": str(ev.get("id")),
            "name": plain_text(ev.get("activityname") or ev.get("name"), 200),
            "course_id": int(course.get("id") or ev.get("courseid") or 0),
            "course": plain_text(course.get("fullname") or course.get("shortname"), 200),
            "module": str(ev.get("modulename") or ""),
            "due": due.isoformat(timespec="minutes"),
            "date": due.date().isoformat(),
            "time": due.strftime("%H:%M"),
            "overdue": bool(ev.get("overdue")),
            "action": plain_text(action.get("name"), 80) if action else "",
            "url": _web_link(base, ev.get("url") or action.get("url")),
        })
    items.sort(key=lambda d: d["due"])
    return items


def norm_contents(raw: Any, course_id: int, base: str, tz: ZoneInfo) -> tuple[list[dict[str, Any]], dict[str, dict[str, Any]]]:
    """Abschnitte mit Modulen und Dateien, dazu die Dateiliste {Datei-ID: Moodle-Angaben} nur für den Server."""
    sections: list[dict[str, Any]] = []
    files: dict[str, dict[str, Any]] = {}
    for section in raw if isinstance(raw, list) else []:
        if not section.get("uservisible", True) or section.get("visible", 1) == 0:
            continue
        modules = []
        for mod in section.get("modules") or []:
            if not mod.get("uservisible", True) or mod.get("visible", 1) == 0:
                continue
            modname = str(mod.get("modname") or "")
            entry: dict[str, Any] = {
                "id": int(mod.get("id") or 0),
                "name": plain_text(mod.get("name"), 200),
                "type": modname,
                "url": _web_link(base, mod.get("url")),
                "text": plain_text(mod.get("description"), 600) if modname == "label" else "",
                "link": "",
                "files": [],
            }
            for content in mod.get("contents") or []:
                kind = content.get("type")
                if modname == "url" and kind == "url":
                    entry["link"] = _external_link(content.get("fileurl"))
                if modname not in FILE_MODULES or kind != "file" or not content.get("fileurl"):
                    continue
                url = str(content["fileurl"])
                fid = file_id(course_id, url)
                folder = str(content.get("filepath") or "/").strip("/")
                name = plain_text(content.get("filename"), 200) or "Datei"
                mtime = _local(content.get("timemodified"), tz)
                info = {
                    "id": fid,
                    "name": name,
                    "folder": folder,
                    "size": int(content.get("filesize") or 0),
                    "mtime": mtime.isoformat(timespec="minutes") if mtime else None,
                    "mime": str(content.get("mimetype") or "application/octet-stream"),
                }
                entry["files"].append(info)
                files[fid] = {**info, "url": url, "module": entry["name"]}
            if modname == "label" and not entry["text"]:
                continue
            modules.append(entry)
        summary = plain_text(section.get("summary"), 400)
        if modules or summary:
            sections.append({"name": plain_text(section.get("name"), 200), "summary": summary, "modules": modules})
    return sections, files


def _change_key(info: dict[str, Any]) -> tuple[Any, ...]:
    return (info.get("url"), info.get("mtime"), info.get("size"))


# ── Dienst je Konto ──────────────────────────────────────────────────

class MoodleService:
    """Moodle für ein Konto (Besitzer oder Freund mit Oberfläche): eigene Anmeldung, eigener Spiegel."""

    def __init__(self, db: Database, data_dir: Path, base_url: str, tz: ZoneInfo, pusher: Any,
                 transport: httpx.AsyncBaseTransport | None = None) -> None:
        self.db = db
        self.dir = data_dir / "moodle"
        self.base = base_url.rstrip("/")
        self.tz = tz
        self.pusher = pusher
        self._transport = transport
        self._client: MoodleClient | None = None
        self._lock = asyncio.Lock()
        self._live: OrderedDict[int, tuple[float, dict[str, Any], dict[str, dict[str, Any]]]] = OrderedDict()
        self._next_overview = 0.0
        self._next_courses = 0.0
        self._manual: dict[str, float] = {}
        self._attempts: list[float] = []
        self._task: asyncio.Task | None = None
        self._background: set[asyncio.Task] = set()
        self._download_lock = asyncio.Lock()

    # ── Zustand ──────────────────────────────────────────────────────

    @property
    def available(self) -> bool:
        return bool(self.base)

    def state(self) -> dict[str, Any]:
        return self.db.get("moodle", {}) or {}

    def _update(self, **changes: Any) -> None:
        state = self.state()
        state.update(changes)
        self.db.set("moodle", state)

    @property
    def connected(self) -> bool:
        state = self.state()
        return bool(self.available and state.get("token") and not state.get("needs_login"))

    def status(self) -> dict[str, Any]:
        state = self.state()
        return {
            "available": self.available,
            "connected": bool(state.get("token")),
            "needs_login": bool(state.get("needs_login")),
            "site": state.get("site") or "",
            "user": state.get("user") or "",
            "username": state.get("username") or "",
            "last_success": state.get("last_success"),
            "last_error": state.get("last_error"),
            "mirror_bytes": self._mirror_bytes(),
            "mirror_cap": ACCOUNT_CAP,
            "max_selected": MAX_SELECTED,
        }

    def _has(self, function: str) -> bool:
        functions = self.state().get("functions") or []
        return not functions or function in functions

    def client(self) -> MoodleClient:
        token = self.state().get("token") or ""
        if self._client is None or self._client.token != token:
            if self._client is not None:
                asyncio.ensure_future(self._client.close())
            self._client = MoodleClient(self.base, token, self._transport)
        return self._client

    async def close(self) -> None:
        if self._task and not self._task.done():
            self._task.cancel()
        for task in list(self._background):
            task.cancel()
        if self._client is not None:
            await self._client.close()
            self._client = None

    async def _call(self, function: str, **params: Any) -> Any:
        if not self.connected:
            raise MoodleError("Moodle ist nicht verbunden.", "auth")
        try:
            return await self.client().call(function, **params)
        except MoodleError as exc:
            if exc.kind == "auth":
                await self._lost_login()
            raise

    async def _lost_login(self) -> None:
        if self.state().get("needs_login"):
            return
        self._update(needs_login=True, last_error="Anmeldung abgelaufen")
        title, body = "Moodle neu verbinden", "Die Moodle-Anmeldung ist abgelaufen. Bitte in der App unter Moodle neu verbinden."
        self.db.add_event("system", "error", title, body, "/#/moodle")
        await self.pusher.send(title, body, "/#/moodle", tag="moodle-login")

    def pause_left(self, key: str, seconds: int = MANUAL_PAUSE) -> int:
        """Sekunden bis zur nächsten erlaubten manuellen Aktualisierung (0: jetzt erlaubt, und zählt als erfolgt)."""
        now = time.monotonic()
        left = self._manual.get(key, -1e9) + seconds - now
        if left > 0:
            return int(left) + 1
        self._manual[key] = now
        return 0

    # ── Verbinden ────────────────────────────────────────────────────

    async def connect(self, username: str, password: str) -> dict[str, Any]:
        if not self.available:
            raise MoodleError("Für diese App ist kein Moodle eingerichtet.", "denied")
        username = username.strip()
        if not username or not password or len(username) > 100 or len(password) > 200:
            raise MoodleError("Bitte Benutzername und Passwort eingeben.", "denied")
        now = time.monotonic()
        self._attempts = [t for t in self._attempts if now - t < 900]
        if len(self._attempts) >= CONNECT_ATTEMPTS:
            raise MoodleError("Zu viele Fehlversuche. Bitte 15 Minuten warten, sonst sperrt Moodle das Konto.", "denied")
        probe = MoodleClient(self.base, transport=self._transport)
        try:
            try:
                token = await probe.login(username, password)
            except MoodleError as exc:
                if exc.kind == "auth":
                    self._attempts.append(now)
                raise
            probe.token = token
            info = await probe.call("core_webservice_get_site_info")
        finally:
            await probe.close()
        if not isinstance(info, dict) or not info.get("userid"):
            raise MoodleError("Moodle hat keine Kontodaten geliefert.", "server")
        previous = self.state()
        if previous.get("userid") and previous.get("userid") != info["userid"]:
            self._wipe()  # anderes Moodle-Konto: Spiegel und Auswahl des alten Kontos weg
        self._update(
            token=token,
            userid=int(info["userid"]),
            username=username,
            user=plain_text(info.get("fullname"), 120),
            site=plain_text(info.get("sitename"), 200),
            functions=[f.get("name") for f in info.get("functions") or [] if isinstance(f, dict)],
            connected_at=now_iso(),
            needs_login=False,
            last_error=None,
        )
        self._next_overview = self._next_courses = 0.0
        try:
            await self.refresh_overview(push=False)
        except MoodleError as exc:
            log.warning("Moodle: erster Abruf fehlgeschlagen: %s", exc)
        return self.status()

    def _wipe(self) -> None:
        for key in [r["key"] for r in self.db.query("SELECT key FROM kv WHERE key LIKE 'moodle%'")]:
            self.db.delete(key)
        shutil.rmtree(self.dir, ignore_errors=True)
        self._live.clear()

    async def disconnect(self) -> None:
        """Verbindung trennen: Token, Auswahl, Fristen und gespiegelte Dateien sind danach weg."""
        await self.close()
        self._wipe()

    # ── Kurse und Fristen ────────────────────────────────────────────

    def courses(self) -> list[dict[str, Any]]:
        selected = set(self.selected())
        out = []
        for course in self.db.get("moodle_courses", []) or []:
            snap = self.db.get(f"moodle_course_{course['id']}") if course["id"] in selected else None
            out.append({
                **course,
                "selected": course["id"] in selected,
                "checked_at": (snap or {}).get("checked_at"),
                "files": sum(1 for f in ((snap or {}).get("files") or {}).values() if f.get("stored")),
            })
        return out

    def deadlines(self) -> list[dict[str, Any]]:
        return self.db.get("moodle_deadlines", []) or []

    def selected(self) -> list[int]:
        return [int(c) for c in self.db.get("moodle_selected", []) or []]

    def _known_course(self, course_id: int) -> dict[str, Any]:
        course = next((c for c in self.db.get("moodle_courses", []) or [] if c["id"] == course_id), None)
        if course is None:
            raise LookupError(course_id)
        return course

    async def refresh_overview(self, push: bool = True) -> None:
        state = self.state()
        raw_courses = await self._call("core_enrol_get_users_courses", userid=state["userid"])
        courses = norm_courses(raw_courses)
        self.db.set("moodle_courses", courses)
        known = {c["id"] for c in courses}
        selected = self.selected()
        if any(c not in known for c in selected):  # aus einem Kurs abgemeldet: Spiegel weg
            for course_id in [c for c in selected if c not in known]:
                self._drop_course(course_id)
            self.db.set("moodle_selected", [c for c in selected if c in known])

        if self._has("core_calendar_get_action_events_by_timesort"):
            since = int((datetime.now(self.tz) - timedelta(days=DEADLINE_PAST_DAYS)).timestamp())
            raw = await self._call("core_calendar_get_action_events_by_timesort",
                                   timesortfrom=since, limitnum=50, limittononsuspendedevents=True)
            deadlines = norm_deadlines(raw, self.base, self.tz)
            had = self.db.get("moodle_deadlines")
            self.db.set("moodle_deadlines", deadlines)
            if push and had is not None:
                old = {d["id"] for d in had}
                await self._announce_deadlines([d for d in deadlines if d["id"] not in old and not d["overdue"]])
        self._update(last_success=now_iso(), last_error=None)

    async def _announce_deadlines(self, new: list[dict[str, Any]]) -> None:
        for d in new[:5]:
            when = datetime.fromisoformat(d["due"]).strftime("%d.%m. %H:%M")
            title = f"Moodle: {d['name']}"
            body = f"{d['course']} · fällig {when} Uhr"
            self.db.add_event("moodle", "deadline", title, body, "/#/moodle", d["date"])
            if self.db.settings().get("notify_moodle", True):
                await self.pusher.send(title, body, "/#/moodle", tag=f"moodle-d-{d['id']}")

    def due_between(self, start: datetime, end: datetime) -> list[dict[str, Any]]:
        """Offene Fristen in diesem Zeitraum (für das Briefing)."""
        out = []
        for d in self.deadlines():
            due = datetime.fromisoformat(d["due"])
            if start <= due <= end:
                out.append(d)
        return out

    # ── Auswahl und Spiegel ──────────────────────────────────────────

    async def set_selected(self, course_id: int, on: bool) -> dict[str, Any]:
        self._known_course(course_id)
        selected = self.selected()
        if on and course_id not in selected:
            if len(selected) >= MAX_SELECTED:
                raise MoodleError(f"Höchstens {MAX_SELECTED} Kurse lassen sich automatisch aktualisieren.", "denied")
            self.db.set("moodle_selected", selected + [course_id])
            self._live.pop(course_id, None)
            try:
                # Nur der Inhalt (ein Aufruf). Die Dateien lädt der Hintergrund, sonst bricht Cloudflare
                # bei großen Kursen die Anfrage ab.
                await self.sync_course(course_id, push=False, force=True, download=False)
            except MoodleError as exc:
                log.warning("Moodle: Kurs %s laden fehlgeschlagen: %s", course_id, exc)
            self._spawn(self.mirror_pending(course_id))
        elif not on and course_id in selected:
            self.db.set("moodle_selected", [c for c in selected if c != course_id])
            self._drop_course(course_id)
        return next(c for c in self.courses() if c["id"] == course_id)

    def _spawn(self, coro: Any) -> None:
        task = asyncio.create_task(self._quiet(coro), name="moodle-mirror")
        self._background.add(task)
        task.add_done_callback(self._background.discard)

    async def _quiet(self, coro: Any) -> None:
        try:
            await coro
        except MoodleError as exc:
            log.info("Moodle: Spiegeln fehlgeschlagen: %s", exc)
        except Exception:  # noqa: BLE001
            log.exception("Moodle: Spiegeln fehlgeschlagen")

    def _drop_course(self, course_id: int) -> None:
        self.db.delete(f"moodle_course_{course_id}")
        shutil.rmtree(self.dir / str(course_id), ignore_errors=True)

    def _mirror_bytes(self) -> int:
        if not self.dir.exists():
            return 0
        return sum(p.stat().st_size for p in self.dir.rglob("*") if p.is_file())

    async def sync_course(self, course_id: int, push: bool = True, force: bool = False, download: bool = True) -> bool:
        """Ausgewählten Kurs abgleichen. True, wenn sich etwas geändert hat.

        Zwischen zwei vollen Abrufen reicht core_course_get_updates_since. Sichtbar geschaltete Module oder
        abgelaufene Sperren meldet es aber nicht immer, deshalb kommt spätestens nach FULL_MINUTES ein voller Abruf."""
        async with self._lock:
            key = f"moodle_course_{course_id}"
            snap = self.db.get(key)
            started = int(time.time())
            full_due = not snap or started - int(snap.get("fetched_ts") or 0) >= FULL_MINUTES * 60
            if not force and not full_due and self._has("core_course_get_updates_since"):
                updates = await self._call("core_course_get_updates_since", courseid=course_id,
                                           since=int(snap.get("checked_ts") or 0) - 60)
                if not (updates or {}).get("instances"):
                    snap["checked_at"] = now_iso()
                    snap["checked_ts"] = started
                    self.db.set(key, snap)
                    return False
            raw = await self._call("core_course_get_contents", courseid=course_id)
            if course_id not in self.selected():
                return False  # während des Abrufs abgewählt
            sections, files = norm_contents(raw, course_id, self.base, self.tz)
            old_files: dict[str, dict[str, Any]] = (snap or {}).get("files") or {}
            folder = self.dir / str(course_id)
            merged: dict[str, dict[str, Any]] = {}
            for fid, info in files.items():
                previous = old_files.get(fid)
                kept = bool(previous and previous.get("stored") and _change_key(previous) == _change_key(info)
                            and (folder / fid).exists())
                merged[fid] = {**info, "stored": kept}
                if info["size"] > FILE_CAP:
                    merged[fid]["skip"] = "zu groß"
            new_names = [f["name"] for fid, f in merged.items() if fid not in old_files
                         or _change_key(old_files[fid]) != _change_key(f)]
            self.db.set(key, {
                "sections": sections,
                "files": merged,
                "checked_at": now_iso(),
                "checked_ts": started,
                "fetched_at": now_iso(),
                "fetched_ts": started,
            })
            if folder.exists():  # in Moodle entfernte Dateien auch aus dem Spiegel
                for stale in folder.iterdir():
                    if stale.name not in merged:
                        stale.unlink(missing_ok=True)
        if push and snap is not None and new_names:
            await self._announce_files(course_id, new_names)
        if download:
            await self.mirror_pending(course_id)
        return bool(new_names) or snap is None

    async def mirror_pending(self, course_id: int) -> int:
        """Lädt die noch nicht gespiegelten Dateien eines ausgewählten Kurses. Gibt die Anzahl zurück."""
        count = 0
        async with self._download_lock:
            key = f"moodle_course_{course_id}"
            snap = self.db.get(key) or {}
            pending = [fid for fid, f in (snap.get("files") or {}).items() if not f.get("stored") and not f.get("skip")]
            if not pending:
                return 0
            folder = self.dir / str(course_id)
            folder.mkdir(parents=True, exist_ok=True)
            used = self._mirror_bytes()
            for fid in pending:
                snap = self.db.get(key)
                if snap is None or course_id not in self.selected():
                    shutil.rmtree(folder, ignore_errors=True)  # inzwischen abgewählt
                    return count
                info = (snap.get("files") or {}).get(fid)
                if info is None or info.get("stored"):
                    continue
                result: dict[str, Any] = {"stored": False}
                if used + info["size"] > ACCOUNT_CAP:
                    result["skip"] = "Speicher voll"
                else:
                    try:
                        used += await self._download(info["url"], folder / fid)  # nur die Kennung als Dateiname
                        result = {"stored": True}
                        count += 1
                    except MoodleError as exc:
                        if exc.kind == "auth":
                            await self._lost_login()
                            raise
                        log.info("Moodle: Datei nicht gespiegelt (%s)", exc)
                        result["skip"] = str(exc)
                snap = self.db.get(key)
                if snap is None or fid not in (snap.get("files") or {}):
                    (folder / fid).unlink(missing_ok=True)
                    continue
                entry = snap["files"][fid]
                entry.pop("skip", None)
                entry.update(result)
                self.db.set(key, snap)
        return count

    async def _download(self, url: str, path: Path) -> int:
        resp = await self.client().open_file(url)
        tmp = path.with_suffix(".part")
        size = 0
        try:
            with tmp.open("wb") as fh:
                async for chunk in resp.aiter_bytes(256 * 1024):
                    size += len(chunk)
                    if size > FILE_CAP:
                        raise MoodleError("zu groß", "denied")
                    fh.write(chunk)
        except httpx.HTTPError as exc:
            tmp.unlink(missing_ok=True)
            raise MoodleError("Download abgebrochen", "net") from exc
        except MoodleError:
            tmp.unlink(missing_ok=True)
            raise
        finally:
            await resp.aclose()
        tmp.replace(path)
        return size

    async def _announce_files(self, course_id: int, names: list[str]) -> None:
        course = next((c for c in self.db.get("moodle_courses", []) or [] if c["id"] == course_id), {"name": "Moodle"})
        n = len(names)
        title = f"{course['name']}: {'neue Datei' if n == 1 else f'{n} neue Dateien'}"
        body = "\n".join(names[:5]) + (f"\n+ {n - 5} weitere" if n > 5 else "")
        url = f"/#/moodle?course={course_id}"
        self.db.add_event("moodle", "files", title, body, url)
        if self.db.settings().get("notify_moodle", True):
            await self.pusher.send(title, body, url, tag=f"moodle-c-{course_id}")

    # ── Kurs öffnen und Dateien ──────────────────────────────────────

    async def course(self, course_id: int, refresh: bool = False) -> dict[str, Any]:
        course = self._known_course(course_id)
        if course_id in self.selected():
            snap = self.db.get(f"moodle_course_{course_id}")
            if snap is None or refresh:
                # Manuell: immer den ganzen Inhalt holen (der Lehrer hat gerade etwas freigeschaltet)
                await self.sync_course(course_id, push=False, force=True, download=False)
                self._spawn(self.mirror_pending(course_id))
                snap = self.db.get(f"moodle_course_{course_id}") or {}
            stored = {fid: (f.get("stored"), f.get("skip")) for fid, f in (snap.get("files") or {}).items()}
            sections = [
                {**s, "modules": [
                    {**m, "files": [{**f, "stored": bool(stored.get(f["id"], (False,))[0]),
                                     "skip": stored.get(f["id"], (False, None))[1]} for f in m["files"]]}
                    for m in s["modules"]]}
                for s in snap.get("sections") or []
            ]
            return {"course": {**course, "selected": True}, "sections": sections,
                    "checked_at": snap.get("checked_at"), "fetched_at": snap.get("fetched_at")}
        cached = self._live.get(course_id)
        if cached is None or refresh or time.monotonic() - cached[0] > LIVE_CACHE_SECONDS:
            raw = await self._call("core_course_get_contents", courseid=course_id)
            sections, files = norm_contents(raw, course_id, self.base, self.tz)
            cached = (time.monotonic(), {"sections": sections, "fetched_at": now_iso()}, files)
            self._live[course_id] = cached
            self._live.move_to_end(course_id)
            while len(self._live) > LIVE_CACHE_SIZE:
                self._live.popitem(last=False)
        data = cached[1]
        return {"course": {**course, "selected": False}, "sections": data["sections"],
                "checked_at": data["fetched_at"], "fetched_at": data["fetched_at"]}

    async def file(self, course_id: int, fid: str) -> tuple[dict[str, Any], Path | httpx.Response]:
        """Eine Datei: gespiegelt aus dem Speicher, sonst direkt aus Moodle (Stream, der Aufrufer schließt ihn)."""
        self._known_course(course_id)
        info: dict[str, Any] | None = None
        if course_id in self.selected():
            info = ((self.db.get(f"moodle_course_{course_id}") or {}).get("files") or {}).get(fid)
            path = self.dir / str(course_id) / fid
            if info and info.get("stored") and path.exists():
                return info, path
        if info is None:
            cached = self._live.get(course_id)
            info = cached[2].get(fid) if cached else None
        if info is None:
            # Nach einem Neustart ist der Kurs nicht mehr im Speicher: einmal neu laden
            await self.course(course_id, refresh=True)
            cached = self._live.get(course_id)
            info = cached[2].get(fid) if cached else None
            if info is None:
                info = ((self.db.get(f"moodle_course_{course_id}") or {}).get("files") or {}).get(fid)
        if info is None:
            raise LookupError(fid)
        try:
            return info, await self.client().open_file(info["url"])
        except MoodleError as exc:
            if exc.kind == "auth":
                await self._lost_login()
            raise

    # ── Takt ─────────────────────────────────────────────────────────

    def tick(self, school_day: bool, in_window: bool, first_in: float = 0.0) -> None:
        """Vom Taktgeber jede Minute: startet einen fälligen Abruf im Hintergrund, damit lange Downloads
        weder Briefing noch andere Konten aufhalten."""
        if not self.connected or not in_window:
            return
        if self._task and not self._task.done():
            return
        now = time.monotonic()
        if self._next_overview == 0.0:
            self._next_overview = self._next_courses = now + first_in
        due_overview = now >= self._next_overview
        due_courses = now >= self._next_courses and bool(self.selected())
        if not (due_overview or due_courses):
            return
        if due_overview:
            self._next_overview = now + OVERVIEW_MINUTES * 60
        if due_courses:
            self._next_courses = now + (COURSE_MINUTES if school_day else COURSE_MINUTES_OFF) * 60
        self._task = asyncio.create_task(self._run(due_overview, due_courses), name="moodle")

    async def _run(self, overview: bool, courses: bool) -> None:
        try:
            if overview:
                await self.refresh_overview()
            if courses:
                for course_id in self.selected():
                    await self.sync_course(course_id)
            self._update(last_success=now_iso(), last_error=None)
        except MoodleError as exc:
            self._update(last_error=str(exc))
            log.info("Moodle-Abruf fehlgeschlagen: %s", exc)
        except Exception:  # noqa: BLE001 - ein Moodle-Fehler darf den Takt nie beenden
            log.exception("Moodle-Abruf fehlgeschlagen")
            self._update(last_error="Interner Fehler beim Moodle-Abruf")

    async def refresh_now(self) -> None:
        """Manuell: Kurse, Fristen und alle ausgewählten Kurse sofort. Downloads laufen im Hintergrund weiter."""
        await self.refresh_overview()
        for course_id in self.selected():
            await self.sync_course(course_id, force=True, download=False)
            self._spawn(self.mirror_pending(course_id))
        self._next_overview = time.monotonic() + OVERVIEW_MINUTES * 60
