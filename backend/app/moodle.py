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
import json
import logging
import mimetypes
import re
import shutil
import time
from collections import OrderedDict
from datetime import datetime, timedelta
from pathlib import Path
from typing import Any
from html.parser import HTMLParser
from urllib.parse import parse_qs, unquote, urlsplit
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
SNAPSHOT_VERSION = 2  # neue Aufbereitung: gespiegelte Kurse beim nächsten Abruf ganz neu holen
UPLOAD_CAP = 95 * 1024 * 1024  # Cloudflare nimmt höchstens 100 MB je Anfrage an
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

    async def upload(self, name: str, data: bytes, draft: int = 0) -> int:
        """Legt eine Datei in einen Entwurfsbereich von Moodle (0: neuer Bereich). Gibt die Bereichs-ID zurück."""
        try:
            resp = await self._http.post(
                f"{self.base}/webservice/upload.php",
                data={"token": self.token, "filearea": "draft", "itemid": str(draft)},
                files={"file_1": (name, data, "application/octet-stream")},
                timeout=httpx.Timeout(300, connect=10),
            )
        except httpx.HTTPError as exc:
            raise MoodleError("Moodle ist gerade nicht erreichbar.", "net") from exc
        result = _json(resp)
        if isinstance(result, dict):
            if result.get("errorcode") in AUTH_CODES:
                raise MoodleError("Die Moodle-Anmeldung ist abgelaufen. Bitte neu verbinden.", "auth")
            raise MoodleError(str(result.get("error") or "Hochladen fehlgeschlagen"), "server")
        if not isinstance(result, list) or not result or not result[0].get("itemid"):
            raise MoodleError("Moodle hat das Hochladen nicht bestätigt.", "server")
        return int(result[0]["itemid"])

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
            "cmid": _cmid(str(ev.get("url") or "")),
        })
    items.sort(key=lambda d: d["due"])
    return items


class _Html(HTMLParser):
    """Text und Links aus Moodle-HTML (Seiten, Hinweise, Aufgabentexte)."""

    BLOCKS = {"p", "div", "br", "li", "tr", "h1", "h2", "h3", "h4", "h5", "h6", "table", "ul", "ol"}

    def __init__(self) -> None:
        super().__init__(convert_charrefs=True)
        self.parts: list[str] = []
        self.links: list[tuple[str, str]] = []
        self.media: list[str] = []
        self._href: str | None = None
        self._label: list[str] = []
        self._skip = 0

    def handle_starttag(self, tag: str, attrs: list[tuple[str, str | None]]) -> None:
        values = dict(attrs)
        if tag in ("script", "style"):
            self._skip += 1
        elif tag in self.BLOCKS:
            self.parts.append("\n")
        if tag == "li":
            self.parts.append("• ")
        if tag == "a" and values.get("href"):
            self._href, self._label = str(values["href"]), []
        if tag in ("img", "source", "video", "audio", "embed") and values.get("src"):
            self.media.append(str(values["src"]))

    def handle_endtag(self, tag: str) -> None:
        if tag in ("script", "style"):
            self._skip = max(0, self._skip - 1)
        elif tag in self.BLOCKS:
            self.parts.append("\n")
        if tag == "a" and self._href:
            self.links.append((" ".join("".join(self._label).split()), self._href))
            self._href = None

    def handle_data(self, data: str) -> None:
        if self._skip:
            return
        self.parts.append(data)
        if self._href is not None:
            self._label.append(data)


def rich_text(value: Any, limit: int = 4000) -> tuple[str, list[tuple[str, str]], list[str]]:
    """(Text, [(Linktext, Adresse)], [Medienadressen]) aus HTML."""
    parser = _Html()
    try:
        parser.feed(str(value or ""))
        parser.close()
    except Exception:  # noqa: BLE001 - kaputtes HTML aus Moodle: dann eben nur der einfache Text
        return plain_text(value, limit), [], []
    lines = [" ".join(line.split()) for line in "".join(parser.parts).splitlines()]
    text = "\n".join(line for line in lines if line and line != "•")
    if len(text) > limit:
        text = text[: limit - 1].rstrip() + "…"
    return text, parser.links, parser.media


class _Course:
    """Sammelt beim Aufbereiten eines Kurses Dateien und Links."""

    def __init__(self, course_id: int, base: str, tz: ZoneInfo) -> None:
        self.course_id = course_id
        self.base = base
        self.tz = tz
        self.files: dict[str, dict[str, Any]] = {}

    def is_moodle_file(self, url: str) -> bool:
        mine, other = urlsplit(self.base), urlsplit(url)
        return other.netloc == mine.netloc and "/pluginfile.php/" in other.path

    def file(self, raw: dict[str, Any], module: str, folder: str = "") -> dict[str, Any] | None:
        url = str(raw.get("fileurl") or "")
        if not url or not self.is_moodle_file(url):
            return None
        fid = file_id(self.course_id, url)
        mtime = _local(raw.get("timemodified"), self.tz)
        name = plain_text(raw.get("filename"), 200) or unquote(urlsplit(url).path.rsplit("/", 1)[-1]) or "Datei"
        info = {
            "id": fid,
            "name": name,
            "folder": folder,
            "size": int(raw.get("filesize") or 0),
            "mtime": mtime.isoformat(timespec="minutes") if mtime else None,
            "mime": str(raw.get("mimetype") or mimetypes.guess_type(name)[0] or "application/octet-stream"),
        }
        self.files[fid] = {**info, "url": url, "module": module}
        return info

    def html(self, value: Any, module: str, limit: int = 4000) -> dict[str, Any]:
        """Text, Links nach außen und eingebettete Moodle-Dateien eines HTML-Texts."""
        text, links, media = rich_text(value, limit)
        out_links: list[dict[str, str]] = []
        files: list[dict[str, Any]] = []
        seen: set[str] = set()
        for label, href in links + [("", m) for m in media]:
            href = html.unescape(href)
            if self.is_moodle_file(href):
                info = self.file({"fileurl": href, "filename": unquote(urlsplit(href).path.rsplit("/", 1)[-1])}, module)
                if info and info["id"] not in seen:
                    seen.add(info["id"])
                    files.append(info)
            elif href not in seen and (_external_link(href) or _web_link(self.base, href)):
                seen.add(href)
                out_links.append({"label": label or href, "url": href})
        return {"text": text, "links": out_links, "files": files}


def _assign_info(raw: dict[str, Any], tz: ZoneInfo) -> dict[str, Any]:
    configs = {(c.get("plugin"), c.get("name")): c.get("value") for c in raw.get("configs") or []
               if c.get("subtype") == "assignsubmission"}
    due = _local(raw.get("duedate"), tz)
    cutoff = _local(raw.get("cutoffdate"), tz)
    start = _local(raw.get("allowsubmissionsfromdate"), tz)
    return {
        "id": int(raw.get("id") or 0),
        "due": due.isoformat(timespec="minutes") if due else None,
        "cutoff": cutoff.isoformat(timespec="minutes") if cutoff else None,
        "opens": start.isoformat(timespec="minutes") if start else None,
        "file_enabled": configs.get(("file", "enabled")) == "1",
        "max_files": int(configs.get(("file", "maxfilesubmissions")) or 0),
        "max_bytes": int(configs.get(("file", "maxsubmissionsizebytes")) or 0),
        "types": str(configs.get(("file", "filetypeslist")) or ""),
        "text_enabled": configs.get(("onlinetext", "enabled")) == "1",
        "text_limit": int(configs.get(("onlinetext", "wordlimit")) or 0),
        "drafts": bool(raw.get("submissiondrafts")),
        "statement": plain_text(raw.get("submissionstatement"), 1000) if raw.get("requiresubmissionstatement") else "",
        "nosubmissions": bool(raw.get("nosubmissions")),
    }


def norm_contents(raw: Any, course_id: int, base: str, tz: ZoneInfo,
                  pages: dict[int, dict[str, Any]] | None = None,
                  assigns: dict[int, dict[str, Any]] | None = None) -> tuple[list[dict[str, Any]], dict[str, dict[str, Any]]]:
    """Abschnitte mit Modulen, Texten, Links und Dateien, dazu die Dateiliste {Datei-ID: Moodle-Angaben} nur für
    den Server. Unterabschnitte (Moodle 4.5) stehen verschachtelt an der Stelle ihres Moduls."""
    pages = pages or {}
    assigns = assigns or {}
    course = _Course(course_id, base, tz)
    all_sections = [s for s in (raw if isinstance(raw, list) else []) if isinstance(s, dict)]
    by_id = {int(s.get("id") or 0): s for s in all_sections}

    def visible(item: dict[str, Any]) -> bool:
        return bool(item.get("uservisible", True)) and item.get("visible", 1) != 0

    def module(mod: dict[str, Any], depth: int) -> dict[str, Any] | None:
        modname = str(mod.get("modname") or "")
        name = plain_text(mod.get("name"), 200)
        cmid = int(mod.get("id") or 0)
        entry: dict[str, Any] = {"id": cmid, "name": name, "type": modname, "url": _web_link(base, mod.get("url")),
                                 "text": "", "links": [], "link": "", "files": []}
        if modname == "subsection":
            try:
                target = by_id.get(int(json.loads(mod.get("customdata") or "{}").get("sectionid") or 0))
            except (ValueError, TypeError, AttributeError):
                target = None
            if target is None or not visible(target) or depth > 2:
                return None
            body = section(target, depth + 1)
            if not body:
                return None
            entry.update(text=body["summary"], links=body["links"], modules=body["modules"])
            return entry
        if modname == "label":
            rich = course.html(mod.get("description"), name, 1500)
            entry.update(text=rich["text"], links=rich["links"], files=rich["files"])
            return entry if (entry["text"] or entry["links"] or entry["files"]) else None
        if modname == "page" and cmid in pages:
            rich = course.html(pages[cmid].get("content"), name)
            intro = course.html(pages[cmid].get("intro"), name, 600)
            entry.update(text="\n".join(t for t in (intro["text"], rich["text"]) if t),
                         links=intro["links"] + rich["links"], files=intro["files"] + rich["files"])
            return entry
        if modname == "assign" and cmid in assigns:
            info = assigns[cmid]
            rich = course.html(info.get("intro"), name, 2000)
            attachments = [course.file(f, name) for f in info.get("introattachments") or []]
            entry.update(text=rich["text"], links=rich["links"],
                         files=rich["files"] + [f for f in attachments if f], assign=_assign_info(info, tz))
            return entry
        for content in mod.get("contents") or []:
            kind = content.get("type")
            if modname == "url" and kind == "url":
                entry["link"] = _external_link(content.get("fileurl"))
            elif modname in FILE_MODULES and kind == "file":
                info = course.file(content, name, str(content.get("filepath") or "/").strip("/"))
                if info:
                    entry["files"].append(info)
        if mod.get("description") and modname in ("url", "resource", "folder", "forum"):
            rich = course.html(mod.get("description"), name, 600)
            entry.update(text=rich["text"], links=rich["links"])
            entry["files"] += [f for f in rich["files"] if f["id"] not in {x["id"] for x in entry["files"]}]
        return entry

    def section(raw_section: dict[str, Any], depth: int) -> dict[str, Any] | None:
        modules = [m for m in (module(mod, depth) for mod in raw_section.get("modules") or [] if visible(mod)) if m]
        rich = course.html(raw_section.get("summary"), plain_text(raw_section.get("name"), 200), 1500)
        if not (modules or rich["text"] or rich["links"]):
            return None
        if rich["files"]:
            modules.insert(0, {"id": 0, "name": "", "type": "files", "url": "", "text": "", "links": [], "link": "",
                               "files": rich["files"]})
        return {"name": plain_text(raw_section.get("name"), 200), "summary": rich["text"], "links": rich["links"],
                "modules": modules}

    sections = []
    for raw_section in all_sections:
        if raw_section.get("component") == "mod_subsection" or not visible(raw_section):
            continue  # Unterabschnitte erscheinen in ihrem Modul
        body = section(raw_section, 0)
        if body:
            sections.append(body)
    return sections, course.files


def _mark(modules: list[dict[str, Any]], stored: dict[str, dict[str, Any]]) -> list[dict[str, Any]]:
    """Setzt bei jeder Datei, ob sie gespiegelt ist (auch in Unterabschnitten)."""
    out = []
    for m in modules:
        files = [{**f, "stored": bool((stored.get(f["id"]) or {}).get("stored")),
                  "skip": (stored.get(f["id"]) or {}).get("skip")} for f in m.get("files") or []]
        entry = {**m, "files": files}
        if m.get("modules"):
            entry["modules"] = _mark(m["modules"], stored)
        out.append(entry)
    return out


def _cmid(url: str) -> int:
    try:
        return int((parse_qs(urlsplit(url).query).get("id") or ["0"])[0])
    except ValueError:
        return 0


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
        self._extra: dict[int, dict[str, dict[str, Any]]] = {}  # abgegebene Dateien geöffneter Aufgaben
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
            full_due = (not snap or snap.get("v") != SNAPSHOT_VERSION
                        or started - int(snap.get("fetched_ts") or 0) >= FULL_MINUTES * 60)
            if not force and not full_due and self._has("core_course_get_updates_since"):
                updates = await self._call("core_course_get_updates_since", courseid=course_id,
                                           since=int(snap.get("checked_ts") or 0) - 60)
                if not (updates or {}).get("instances"):
                    snap["checked_at"] = now_iso()
                    snap["checked_ts"] = started
                    self.db.set(key, snap)
                    return False
            sections, files = await self._course_data(course_id)
            if course_id not in self.selected():
                return False  # während des Abrufs abgewählt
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
                "v": SNAPSHOT_VERSION,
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
            stored = snap.get("files") or {}
            sections = [{**sec, "modules": _mark(sec["modules"], stored)} for sec in snap.get("sections") or []]
            return {"course": {**course, "selected": True}, "sections": sections,
                    "checked_at": snap.get("checked_at"), "fetched_at": snap.get("fetched_at")}
        cached = self._live.get(course_id)
        if cached is None or refresh or time.monotonic() - cached[0] > LIVE_CACHE_SECONDS:
            sections, files = await self._course_data(course_id)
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
            info = self._extra.get(course_id, {}).get(fid)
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

    async def _course_data(self, course_id: int) -> tuple[list[dict[str, Any]], dict[str, dict[str, Any]]]:
        """Kursinhalt plus Texte der Seiten und Angaben der Aufgaben (je ein Aufruf für den ganzen Kurs)."""
        raw = await self._call("core_course_get_contents", courseid=course_id)
        kinds = {m.get("modname") for sec in raw if isinstance(sec, dict) for m in sec.get("modules") or []} \
            if isinstance(raw, list) else set()
        pages: dict[int, dict[str, Any]] = {}
        assigns: dict[int, dict[str, Any]] = {}
        try:
            if "page" in kinds and self._has("mod_page_get_pages_by_courses"):
                data = await self._call("mod_page_get_pages_by_courses", courseids=[course_id])
                pages = {int(pg["coursemodule"]): pg for pg in (data or {}).get("pages") or []}
            if "assign" in kinds and self._has("mod_assign_get_assignments"):
                data = await self._call("mod_assign_get_assignments", courseids=[course_id])
                assigns = {int(a["cmid"]): a for c in (data or {}).get("courses") or [] for a in c.get("assignments") or []}
        except MoodleError as exc:
            if exc.kind == "auth":
                raise
            log.info("Moodle: Zusatzangaben für Kurs %s fehlen: %s", course_id, exc)
        return norm_contents(raw, course_id, self.base, self.tz, pages, assigns)

    # ── Aufgaben und Abgabe ──────────────────────────────────────────

    def _find_module(self, sections: list[dict[str, Any]], cmid: int) -> dict[str, Any] | None:
        def walk(modules: list[dict[str, Any]]) -> dict[str, Any] | None:
            for m in modules:
                if m["id"] == cmid and m["type"] == "assign":
                    return m
                found = walk(m.get("modules") or [])
                if found:
                    return found
            return None
        for sec in sections:
            found = walk(sec["modules"])
            if found:
                return found
        return None

    async def assignment(self, course_id: int, cmid: int) -> dict[str, Any]:
        """Aufgabe mit Text, Material, eigener Abgabe und Bewertung."""
        data = await self.course(course_id)
        module = self._find_module(data["sections"], cmid)
        if module is None or not module.get("assign"):
            data = await self.course(course_id, refresh=True)
            module = self._find_module(data["sections"], cmid)
        if module is None or not module.get("assign"):
            raise LookupError(cmid)
        info = module["assign"]
        status = await self._call("mod_assign_get_submission_status", assignid=info["id"])
        last = (status or {}).get("lastattempt") or {}
        submission = last.get("submission") or last.get("teamsubmission") or {}
        files: list[dict[str, Any]] = []
        text = ""
        extra = self._extra.setdefault(course_id, {})
        for plugin in submission.get("plugins") or []:
            for area in plugin.get("fileareas") or []:
                if area.get("area") != "submission_files":
                    continue
                for raw in area.get("files") or []:
                    url = str(raw.get("fileurl") or "")
                    if not url:
                        continue
                    fid = file_id(course_id, url)
                    entry = {"id": fid, "name": plain_text(raw.get("filename"), 200), "size": int(raw.get("filesize") or 0),
                             "mime": str(raw.get("mimetype") or "application/octet-stream")}
                    extra[fid] = {**entry, "url": url, "module": module["name"]}
                    files.append(entry)
            for field in plugin.get("editorfields") or []:
                if field.get("name") == "onlinetext":
                    text = plain_text(field.get("text"), 20000)
        feedback = (status or {}).get("feedback") or {}
        comments = ""
        for plugin in feedback.get("plugins") or []:
            for field in plugin.get("editorfields") or []:
                comments = "\n".join(t for t in (comments, plain_text(field.get("text"), 3000)) if t)
        state = str(submission.get("status") or "new")
        modified = _local(submission.get("timemodified"), self.tz) if state != "new" else None
        extension = _local(last.get("extensionduedate"), self.tz)
        return {
            "course": data["course"],
            "cmid": cmid,
            "name": module["name"],
            "text": module["text"],
            "links": module["links"],
            "files": module["files"],
            "url": module["url"],
            "assign": info,
            "status": state,
            "modified": modified.isoformat(timespec="minutes") if modified else None,
            "submitted_files": files,
            "submitted_text": text,
            "can_edit": bool(last.get("canedit")),
            "can_submit": bool(last.get("cansubmit")),
            "locked": bool(last.get("locked")),
            "grading": str(last.get("gradingstatus") or ""),
            "grade": plain_text(feedback.get("gradefordisplay"), 200),
            "feedback": comments,
            "extension": extension.isoformat(timespec="minutes") if extension else None,
        }

    async def upload_draft(self, name: str, data: bytes, draft: int = 0) -> int:
        if not self.connected:
            raise MoodleError("Moodle ist nicht verbunden.", "auth")
        name = " ".join(name.replace("/", "_").replace("\\", "_").split())[:200] or "Datei"
        try:
            return await self.client().upload(name, data, draft)
        except MoodleError as exc:
            if exc.kind == "auth":
                await self._lost_login()
            raise

    async def submit(self, course_id: int, cmid: int, draft: int, keep: list[str], text: str | None,
                     final: bool, accept: bool) -> dict[str, Any]:
        """Abgabe speichern: neue Dateien liegen schon im Entwurf `draft`, behaltene alte Dateien kommen dazu.
        Dateien, die nicht in `keep` stehen, sind danach aus der Abgabe entfernt."""
        current = await self.assignment(course_id, cmid)
        info = current["assign"]
        if not current["can_edit"]:
            raise MoodleError("Diese Abgabe lässt sich nicht mehr ändern.", "denied")
        plugindata: dict[str, Any] = {}
        if info["file_enabled"]:
            keep_set = set(keep)
            for f in current["submitted_files"]:
                if f["id"] not in keep_set:
                    continue
                resp = await self.client().open_file(self._extra[course_id][f["id"]]["url"])
                try:
                    data = await resp.aread()
                finally:
                    await resp.aclose()
                draft = await self.upload_draft(f["name"], data, draft)
            if not draft and self._has("core_files_get_unused_draft_itemid"):
                draft = int((await self._call("core_files_get_unused_draft_itemid")).get("itemid") or 0)
            plugindata["files_filemanager"] = draft
        if info["text_enabled"] and text is not None:
            text_draft = 0
            if self._has("core_files_get_unused_draft_itemid"):
                text_draft = int((await self._call("core_files_get_unused_draft_itemid")).get("itemid") or 0)
            body = "".join(f"<p>{html.escape(line)}</p>" for line in text.splitlines()) or ""
            plugindata["onlinetext_editor"] = {"text": body, "format": 1, "itemid": text_draft}
        if not plugindata:
            raise MoodleError("Diese Aufgabe nimmt in der App keine Abgabe an.", "denied")
        warnings = await self._call("mod_assign_save_submission", assignmentid=info["id"], plugindata=plugindata)
        problems = [plain_text(w.get("message"), 300) for w in warnings or [] if isinstance(w, dict)]
        if problems:
            raise MoodleError("Moodle hat die Abgabe nicht angenommen: " + " ".join(problems), "denied")
        if final and info["drafts"]:
            if info["statement"] and not accept:
                raise MoodleError("Bitte die Erklärung bestätigen.", "denied")
            warnings = await self._call("mod_assign_submit_for_grading", assignmentid=info["id"],
                                        acceptsubmissionstatement=bool(accept))
            problems = [plain_text(w.get("message"), 300) for w in warnings or [] if isinstance(w, dict)]
            if problems:
                raise MoodleError("Gespeichert, aber nicht abgegeben: " + " ".join(problems), "denied")
        try:
            await self.refresh_overview(push=False)  # die Frist verschwindet aus der Liste
        except MoodleError as exc:
            log.info("Moodle: Fristen nach Abgabe nicht aktualisiert: %s", exc)
        return await self.assignment(course_id, cmid)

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
