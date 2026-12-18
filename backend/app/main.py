"""HTTP-Schnittstelle und Auslieferung der PWA."""

from __future__ import annotations

import contextvars
import hashlib
import hmac
import logging
import os
import re
import secrets
import time
from collections import defaultdict
from contextlib import asynccontextmanager
from datetime import date
from pathlib import Path
from typing import Any
from urllib.parse import quote

from fastapi import Depends, FastAPI, HTTPException, Request
from fastapi.responses import FileResponse, HTMLResponse, JSONResponse, Response, StreamingResponse
from fastapi.staticfiles import StaticFiles
from starlette.middleware.sessions import SessionMiddleware

from . import apk, bell, bus, config, ical, own
from .friends import FriendError
from . import moodle as moodle_mod
from .moodle import MoodleError
from .scheduler import Scheduler
from .schulmanager import SchulmanagerError
from .service import AppService, FileTooLarge, NotAllowed, SendRefused, TooManyMessages

logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(name)s: %(message)s")
log = logging.getLogger("schule")

cfg = config.load()
owner = AppService(cfg)
scheduler = Scheduler(owner)

# Jede angemeldete Anfrage arbeitet mit "ihrem" Konto: der Besitzer mit seinem, ein Freund mit eigener
# Oberfläche mit seinem. `require_auth` setzt es, ohne Anmeldung (öffentliche Seiten) gilt der Besitzer.
_current: contextvars.ContextVar[AppService] = contextvars.ContextVar("service", default=owner)


class _CurrentService:
    def __getattr__(self, name: str) -> Any:
        return getattr(_current.get(), name)

    def __setattr__(self, name: str, value: Any) -> None:
        setattr(_current.get(), name, value)


service: Any = _CurrentService()


@asynccontextmanager
async def lifespan(_app: FastAPI):
    scheduler.start()
    log.info("Gestartet%s, Zeitzone %s", " im DEMO-Modus" if cfg.demo else "", cfg.tz.key)
    yield
    await scheduler.stop()
    await service.sync.close()
    await owner.friends.close()
    await owner.moodle.close()


app = FastAPI(title="Schul-Briefing", lifespan=lifespan, docs_url=None, redoc_url=None, openapi_url=None)
app.add_middleware(
    SessionMiddleware,
    secret_key=cfg.secret_key,
    session_cookie="schule_session",
    max_age=180 * 24 * 3600,
    same_site="lax",
    https_only=cfg.https,
)


NO_CACHE_PATHS = {"/", "/index.html", "/sw.js", "/manifest.webmanifest"}


def _build_id() -> str:
    """Prüfsumme über alle Frontend-Dateien: ändert sich mit jedem Update."""
    digest = hashlib.sha1()
    for path in sorted(cfg.static_dir.rglob("*")):
        if path.is_file():
            digest.update(path.relative_to(cfg.static_dir).as_posix().encode())
            digest.update(path.read_bytes())
    return digest.hexdigest()[:10]


# CSS, JS und Schriften werden unter /a/<build>/… ausgeliefert. Cloudflare und der
# Browser dürfen sie dann beliebig lange cachen, weil jedes Update neue URLs erzeugt.
# Relative Imports in den JS-Modulen erben das Präfix automatisch.
BUILD_ID = _build_id()
ASSET_PREFIX = f"/a/{BUILD_ID}"
APP_COMMIT = os.environ.get("APP_COMMIT", "")[:7]


def _page_html(name: str) -> str:
    html = (cfg.static_dir / name).read_text(encoding="utf-8")
    for marker in ('href="/css/', 'src="/js/', 'href="/fonts/'):
        html = html.replace(marker, marker.replace('"/', f'"{ASSET_PREFIX}/'))
    return html


INDEX_HTML = _page_html("index.html")
GUEST_HTML = _page_html("gast.html")  # Einladung und Seite der Freunde, ohne Anmeldung
ANDROID_HTML = _page_html("android.html")  # Download-Seite der Android-App, ohne Anmeldung


@app.middleware("http")
async def cache_headers(request: Request, call_next):
    response = await call_next(request)
    path = request.url.path
    if path.startswith("/a/"):
        pass  # Versionierte Dateien setzen ihren Cache-Header selbst
    elif path.startswith(("/api/", "/js/", "/css/")) or path in NO_CACHE_PATHS:
        response.headers.setdefault("Cache-Control", "no-cache")  # setdefault: Anhänge sagen selbst "no-store"
    elif path.startswith(("/fonts/", "/icons/")):
        response.headers["Cache-Control"] = "public, max-age=2592000"
    response.headers["X-Content-Type-Options"] = "nosniff"
    response.headers["Referrer-Policy"] = "same-origin"
    return response


# ── Anmeldung am Dashboard ───────────────────────────────────────────

_failed_logins: dict[str, list[float]] = defaultdict(list)


def _identity(request: Request) -> tuple[str, AppService] | None:
    """(Rolle, Konto) der angemeldeten Sitzung, None ohne gültige Anmeldung."""
    if not request.session.get("auth"):
        return None
    who = request.session.get("who") or "owner"  # Sitzungen von vor den Freunden haben kein "who" und sind die des Besitzers
    if who == "owner":
        return "owner", owner
    entry = owner.friends.entry(who)
    if entry is None or entry.get("ui") != "on":
        return None  # Oberfläche abgeschaltet oder Freund gelöscht: die Sitzung gilt sofort nicht mehr
    if request.session.get("gen") != entry.get("ui_gen"):
        return None  # Passwort geändert oder vom Besitzer zurückgesetzt: alte Sitzungen enden
    try:
        return "friend", owner.friends.app_for(entry)
    except FriendError:
        return None


async def require_auth(request: Request) -> None:
    found = _identity(request)
    if found is None:
        raise HTTPException(status_code=401, detail="Nicht angemeldet")
    request.state.role = found[0]
    _current.set(found[1])


async def require_owner(request: Request) -> None:
    await require_auth(request)
    if request.state.role != "owner":
        raise HTTPException(status_code=403, detail="Das darf nur der Besitzer")


def _client_ip(request: Request) -> str:
    # Cloudflare setzt CF-Connecting-IP selbst und überschreibt jeden Wert des Besuchers. X-Forwarded-For
    # dagegen beginnt mit dem, was der Besucher mitschickt, und taugt nicht für die Sperre nach Fehlversuchen.
    cloudflare = request.headers.get("cf-connecting-ip")
    if cloudflare:
        return cloudflare.strip()
    forwarded = request.headers.get("x-forwarded-for")
    return forwarded.split(",")[0].strip() if forwarded else (request.client.host if request.client else "?")


@app.post("/api/login")
async def login(request: Request, body: dict[str, Any]) -> dict[str, Any]:
    ip = _client_ip(request)
    attempts = [t for t in _failed_logins[ip] if time.time() - t < 900]
    _failed_logins[ip] = attempts
    if len(attempts) >= 5:
        raise HTTPException(status_code=429, detail="Zu viele Versuche. Bitte 15 Minuten warten.")
    password = str(body.get("password", ""))
    if hmac.compare_digest(password.encode(), cfg.app_password.encode()):
        who = "owner"
    else:
        friend = owner.friends.by_login(password)  # Freunde mit Oberfläche melden sich mit ihrem eigenen Passwort an
        if friend is None:
            attempts.append(time.time())
            raise HTTPException(status_code=401, detail="Falsches Passwort oder falscher Zugangscode")
        who = friend["id"]
    request.session.clear()
    request.session["auth"] = True
    request.session["who"] = who
    request.session["since"] = int(time.time())
    if who != "owner":
        request.session["gen"] = friend.get("ui_gen")
    return {"ok": True}


@app.post("/api/logout")
async def logout(request: Request) -> dict[str, Any]:
    request.session.clear()
    return {"ok": True}


@app.get("/api/me")
async def me(request: Request) -> dict[str, Any]:
    found = _identity(request)
    label = None
    if found and found[0] == "friend":
        label = (owner.friends.entry(request.session.get("who", "")) or {}).get("label")
    return {
        "authenticated": found is not None,
        "role": found[0] if found else None,
        "label": label,
        "demo": cfg.demo,
        "build": BUILD_ID,
        "commit": APP_COMMIT,
    }


# ── Daten ────────────────────────────────────────────────────────────

def _parse_date(value: str | None) -> date | None:
    if not value:
        return None
    try:
        return date.fromisoformat(value)
    except ValueError as exc:
        raise HTTPException(status_code=400, detail="Ungültiges Datum") from exc


@app.get("/api/overview", dependencies=[Depends(require_auth)])
async def overview(date: str | None = None) -> dict[str, Any]:
    return service.overview(_parse_date(date))


@app.get("/api/week", dependencies=[Depends(require_auth)])
async def week(start: str | None = None) -> dict[str, Any]:
    monday = _parse_date(start) or service.today()
    try:
        return await service.week(monday)
    except Exception as exc:
        raise HTTPException(status_code=502, detail=f"Stundenplan konnte nicht geladen werden: {exc}") from exc


@app.get("/api/eva", dependencies=[Depends(require_auth)])
async def eva() -> dict[str, Any]:
    return service.eva_stats()


def _eva_entry(name: str, app_service: AppService, me: bool) -> dict[str, Any]:
    result = app_service.eva_stats(periods=False)
    totals = result["totals"]
    return {
        "name": name, "me": me, "since": result["since"], "estimated": bool(result["estimated_until"]),
        "eva_hours": totals["eva_hours"], "planned_hours": totals["planned_hours"],
        "eva_percent": totals["eva_percent"], "avg_per_week": totals["avg_per_week"],
    }


@app.get("/api/eva/compare", dependencies=[Depends(require_auth)])
async def eva_compare() -> dict[str, Any]:
    """Vergleich der EVA-Zahlen, nur für Konten, die selbst mitmachen. Wer nicht mitmacht, sieht und zeigt nichts."""
    mine = _current.get()
    if not mine.db.settings()["eva_compare"]:
        return {"enabled": False, "items": []}
    items = []
    if owner.db.settings()["eva_compare"]:
        name = owner.sync.account()["name"] or "Besitzer"
        items.append(_eva_entry(name, owner, mine is owner))
    for entry in owner.friends.entries():
        if entry.get("ui") != "on" or entry.get("needs_login"):
            continue
        try:
            friend_app = owner.friends.app_for(entry)
        except FriendError:
            continue
        if friend_app.db.settings()["eva_compare"]:
            items.append(_eva_entry(entry["label"], friend_app, mine is friend_app))
    items.sort(key=lambda i: (-i["eva_percent"], i["name"]))
    return {"enabled": True, "items": items}


@app.put("/api/eva/compare", dependencies=[Depends(require_auth)])
async def eva_compare_set(body: dict[str, Any]) -> dict[str, Any]:
    service.db.update_settings({"eva_compare": bool(body.get("enabled"))})
    return await eva_compare()


@app.get("/api/homework", dependencies=[Depends(require_auth)])
async def homework() -> dict[str, Any]:
    done = service.db.homework_done_ids()
    items = [dict(h, done=h["id"] in done) for h in service.homework_items()]
    return {"today": service.today().isoformat(), "items": items}


@app.post("/api/homework/{hw_id}", dependencies=[Depends(require_auth)])
async def homework_done(hw_id: str, body: dict[str, Any]) -> dict[str, Any]:
    service.db.set_homework_done(hw_id, bool(body.get("done")))
    return {"ok": True}


@app.get("/api/absences", dependencies=[Depends(require_auth)])
async def absences() -> dict[str, Any]:
    return service.absences()


@app.get("/api/exams", dependencies=[Depends(require_auth)])
async def exams() -> dict[str, Any]:
    return {"today": service.today().isoformat(), "items": service.exams()}


# ── Eigene Einträge: Klausuren und Beurlaubungen ─────────────────────

OWN_CLEANERS = {"homework": own.clean_homework, "exams": own.clean_exam, "leaves": own.clean_leave, "courses": own.clean_course}


def _own_cleaner(kind: str):
    if kind not in OWN_CLEANERS:
        raise HTTPException(status_code=404)
    return OWN_CLEANERS[kind]


def _own_clean(kind: str, body: dict[str, Any]) -> dict[str, Any]:
    try:
        return _own_cleaner(kind)(body)
    except ValueError as exc:
        raise HTTPException(status_code=400, detail=str(exc)) from exc


@app.get("/api/own", dependencies=[Depends(require_auth)])
async def own_entries() -> dict[str, Any]:
    return {
        "today": service.today().isoformat(),
        "exams": service.own("exams"),
        "homework": service.own("homework"),
        "leaves": service.own("leaves"),
        "courses": [
            dict(c, label=own.course_label(c),
                 next=own.next_course_date(c, service.today(), service.calendar.in_official_holiday))
            for c in service.own("courses")
        ],
        "subjects": service.subjects(),
        "hours": [{"hour": h, "start": s, "end": e} for h, (s, e) in bell.CLASS_HOURS.items()],
    }


@app.post("/api/own/{kind}", dependencies=[Depends(require_auth)])
async def own_create(kind: str, body: dict[str, Any]) -> dict[str, Any]:
    item = {"id": own.new_id(), **_own_clean(kind, body)}
    items = service.own(kind)
    if len(items) >= own.MAX_ENTRIES:
        raise HTTPException(status_code=400, detail="Zu viele Einträge. Bitte alte löschen.")
    service.db.set(f"own_{kind}", items + [item])
    return item


@app.put("/api/own/{kind}/{item_id}", dependencies=[Depends(require_auth)])
async def own_update(kind: str, item_id: str, body: dict[str, Any]) -> dict[str, Any]:
    cleaned = _own_clean(kind, body)
    items = service.own(kind)
    if not any(i["id"] == item_id for i in items):
        raise HTTPException(status_code=404, detail="Eintrag nicht gefunden")
    updated = {"id": item_id, **cleaned}
    previous = next(i for i in items if i["id"] == item_id)
    if kind == "courses" and previous.get("cancelled_dates"):
        updated["cancelled_dates"] = previous["cancelled_dates"]  # Bearbeiten lässt die Ausfälle stehen
    service.db.set(f"own_{kind}", [updated if i["id"] == item_id else i for i in items])
    return updated


@app.post("/api/own/courses/{item_id}/cancel", dependencies=[Depends(require_auth)])
async def own_course_cancel(item_id: str, body: dict[str, Any]) -> dict[str, Any]:
    """Eigenen Unterricht an einem Tag ausfallen lassen (`cancelled: true`) oder wieder stattfinden lassen."""
    try:
        day = own._day(body.get("date"), "Datum")
    except ValueError as error:
        raise HTTPException(status_code=400, detail=str(error)) from None
    items = service.own("courses")
    course = next((i for i in items if i["id"] == item_id), None)
    if course is None:
        raise HTTPException(status_code=404, detail="Eintrag nicht gefunden")
    updated = own.set_course_cancelled(course, day, bool(body.get("cancelled", True)), service.today())
    service.db.set("own_courses", [updated if i["id"] == item_id else i for i in items])
    return updated


@app.delete("/api/own/{kind}/{item_id}", dependencies=[Depends(require_auth)])
async def own_delete(kind: str, item_id: str) -> dict[str, Any]:
    _own_cleaner(kind)
    items = service.own(kind)
    if not any(i["id"] == item_id for i in items):
        raise HTTPException(status_code=404, detail="Eintrag nicht gefunden")
    service.db.set(f"own_{kind}", [i for i in items if i["id"] != item_id])
    return {"ok": True}


# ── Bus ──────────────────────────────────────────────────────────────

@app.get("/api/bus", dependencies=[Depends(require_auth)])
async def bus_status() -> dict[str, Any]:
    return await service.bus_status()


@app.get("/api/bus/stops", dependencies=[Depends(require_auth)])
async def bus_stops(q: str = "") -> dict[str, Any]:
    try:
        return {"items": await service.bus.search(q)}
    except bus.BusError as exc:
        raise HTTPException(status_code=502, detail=str(exc)) from exc


@app.get("/api/bus/choices", dependencies=[Depends(require_auth)])
async def bus_choices(stop: str = "", hour: str = "", dest: str = "") -> dict[str, Any]:
    """Abfahrten (mit `dest`: Verbindungen) vor Beginn einer Stunde, zum Auswählen je erster Stunde."""
    if not stop.strip():
        raise HTTPException(status_code=400, detail="Bitte zuerst eine Haltestelle wählen.")
    try:
        return await service.bus_choices(stop.strip(), hour.strip(), dest.strip())
    except ValueError as exc:
        raise HTTPException(status_code=400, detail=str(exc)) from exc
    except bus.BusError as exc:
        raise HTTPException(status_code=502, detail=str(exc)) from exc


@app.post("/api/bus/test", dependencies=[Depends(require_auth)])
async def bus_test() -> dict[str, Any]:
    """Schickt die Bus-Meldung jetzt, auch wenn alles pünktlich ist."""
    return await service.send_bus_alert(force=True)


@app.get("/api/inbox", dependencies=[Depends(require_auth)])
async def inbox() -> dict[str, Any]:
    return {"letters": service.snap("letters"), "threads": service.snap("threads")}


@app.get("/api/thread/{subscription_id}", dependencies=[Depends(require_auth)])
async def thread(subscription_id: str, before: str | None = None) -> dict[str, Any]:
    """Nachrichten einer Unterhaltung lesen (Besitzer oder Freund mit Oberfläche, jeder im eigenen Konto)."""
    if before is not None and not before.isdigit():
        raise HTTPException(status_code=400, detail="Ungültige Nachrichten-ID")
    try:
        return await service.thread(subscription_id, before)
    except LookupError as exc:
        raise HTTPException(status_code=404, detail="Unterhaltung nicht gefunden") from exc
    except SchulmanagerError as exc:
        log.warning("Nachrichten laden fehlgeschlagen: %s", exc)
        raise HTTPException(status_code=502, detail=f"Nachrichten konnten nicht geladen werden: {exc}") from exc


# Nur diese Typen zeigt der Browser direkt an, und nur, wenn der Anfang der Datei zum Typ passt. Alles andere
# (auch SVG und HTML, die Skripte enthalten können) kommt als Download und nie als Seite dieser App.
INLINE_TYPES = {
    "image/jpeg": (b"\xff\xd8\xff",),
    "image/png": (b"\x89PNG\r\n\x1a\n",),
    "image/gif": (b"GIF87a", b"GIF89a"),
    "image/webp": (b"RIFF",),
    "application/pdf": (b"%PDF",),
}


def _shows_inline(mime: str, data: bytes) -> bool:
    starts = INLINE_TYPES.get(mime)
    if not starts or not data.startswith(starts):
        return False
    return mime != "image/webp" or data[8:12] == b"WEBP"


# ── Moodle ───────────────────────────────────────────────────────────

MOODLE_STATUS = {"auth": 401, "denied": 403, "missing": 404, "net": 502, "server": 502}


def _moodle_error(exc: MoodleError) -> HTTPException:
    # 401 würde die App abmelden: eine abgelaufene Moodle-Anmeldung ist 409
    status = MOODLE_STATUS.get(exc.kind, 502)
    return HTTPException(status_code=409 if status == 401 else status, detail=str(exc))


def _moodle_overview() -> dict[str, Any]:
    moodle = service.moodle
    return {
        "today": service.today().isoformat(),
        "now": service.now().isoformat(timespec="minutes"),
        "status": moodle.status(),
        "deadlines": moodle.deadlines(),
        "courses": moodle.courses(),
    }


@app.get("/api/moodle", dependencies=[Depends(require_auth)])
async def moodle_overview() -> dict[str, Any]:
    return _moodle_overview()


@app.post("/api/moodle/connect", dependencies=[Depends(require_auth)])
async def moodle_connect(body: dict[str, Any]) -> dict[str, Any]:
    try:
        await service.moodle.connect(str(body.get("username") or ""), str(body.get("password") or ""))
    except MoodleError as exc:
        raise HTTPException(status_code=400 if exc.kind in ("auth", "denied") else 502, detail=str(exc)) from exc
    return _moodle_overview()


@app.post("/api/moodle/disconnect", dependencies=[Depends(require_auth)])
async def moodle_disconnect() -> dict[str, Any]:
    await service.moodle.disconnect()
    return _moodle_overview()


@app.post("/api/moodle/refresh", dependencies=[Depends(require_auth)])
async def moodle_refresh() -> dict[str, Any]:
    wait = service.moodle.pause_left("all")
    if wait:
        raise HTTPException(status_code=429, detail=f"Gerade erst aktualisiert. Bitte {wait} Sekunden warten.")
    try:
        await service.moodle.refresh_now()
    except MoodleError as exc:
        raise _moodle_error(exc) from exc
    return _moodle_overview()


@app.put("/api/moodle/courses/{course_id}", dependencies=[Depends(require_auth)])
async def moodle_select(course_id: int, body: dict[str, Any]) -> dict[str, Any]:
    try:
        return await service.moodle.set_selected(course_id, bool(body.get("selected")))
    except LookupError as exc:
        raise HTTPException(status_code=404, detail="Kurs nicht gefunden") from exc
    except MoodleError as exc:
        raise _moodle_error(exc) from exc


@app.get("/api/moodle/courses/{course_id}", dependencies=[Depends(require_auth)])
async def moodle_course(course_id: int, refresh: bool = False) -> dict[str, Any]:
    if refresh:
        wait = service.moodle.pause_left(f"course-{course_id}")
        if wait:
            raise HTTPException(status_code=429, detail=f"Gerade erst aktualisiert. Bitte {wait} Sekunden warten.")
    try:
        return await service.moodle.course(course_id, refresh=refresh)
    except LookupError as exc:
        raise HTTPException(status_code=404, detail="Kurs nicht gefunden") from exc
    except MoodleError as exc:
        raise _moodle_error(exc) from exc


@app.get("/api/moodle/assign/{course_id}/{cmid}", dependencies=[Depends(require_auth)])
async def moodle_assignment(course_id: int, cmid: int) -> dict[str, Any]:
    try:
        return await service.moodle.assignment(course_id, cmid)
    except LookupError as exc:
        raise HTTPException(status_code=404, detail="Aufgabe nicht gefunden") from exc
    except MoodleError as exc:
        raise _moodle_error(exc) from exc


@app.post("/api/moodle/assign/{course_id}/{cmid}/upload", dependencies=[Depends(require_auth)])
async def moodle_upload(course_id: int, cmid: int, request: Request, name: str, draft: int = 0) -> dict[str, Any]:
    """Eine Datei für die Abgabe (roher Inhalt im Body). Landet erst im Entwurf, abgegeben wird mit /submit."""
    size = int(request.headers.get("content-length") or 0)
    if size > moodle_mod.UPLOAD_CAP:
        raise HTTPException(status_code=413, detail="Die Datei ist zu groß für die App (höchstens 95 MB).")
    data = bytearray()
    async for chunk in request.stream():
        data.extend(chunk)
        if len(data) > moodle_mod.UPLOAD_CAP:
            raise HTTPException(status_code=413, detail="Die Datei ist zu groß für die App (höchstens 95 MB).")
    if not data:
        raise HTTPException(status_code=400, detail="Die Datei ist leer.")
    try:
        service.moodle._known_course(course_id)
        return {"draft": await service.moodle.upload_draft(name, bytes(data), max(0, draft))}
    except LookupError as exc:
        raise HTTPException(status_code=404, detail="Kurs nicht gefunden") from exc
    except MoodleError as exc:
        raise _moodle_error(exc) from exc


@app.post("/api/moodle/assign/{course_id}/{cmid}/submit", dependencies=[Depends(require_auth)])
async def moodle_submit(course_id: int, cmid: int, body: dict[str, Any]) -> dict[str, Any]:
    keep = [str(k) for k in body.get("keep") or [] if re.fullmatch(r"[0-9a-f]{24}", str(k))]
    text = body.get("text")
    try:
        return await service.moodle.submit(course_id, cmid, max(0, int(body.get("draft") or 0)), keep,
                                           str(text)[:20000] if isinstance(text, str) else None,
                                           bool(body.get("final", True)), bool(body.get("accept")))
    except LookupError as exc:
        raise HTTPException(status_code=404, detail="Aufgabe nicht gefunden") from exc
    except MoodleError as exc:
        raise _moodle_error(exc) from exc


@app.get("/api/moodle/files/{course_id}/{file_id}", dependencies=[Depends(require_auth)])
async def moodle_file(course_id: int, file_id: str, download: bool = False) -> Response:
    """Datei aus Moodle: gespiegelt aus dem Speicher, sonst direkt durchgereicht. PDFs und Bilder zum Ansehen,
    alles andere (HTML, SVG, Office, …) nur zum Speichern, damit nichts davon im Kontext der App läuft."""
    if not re.fullmatch(r"[0-9a-f]{24}", file_id):
        raise HTTPException(status_code=400, detail="Ungültige Angabe")
    try:
        info, source = await service.moodle.file(course_id, file_id)
    except LookupError as exc:
        raise HTTPException(status_code=404, detail="Datei nicht gefunden. Bitte den Kurs neu laden.") from exc
    except MoodleError as exc:
        raise _moodle_error(exc) from exc
    mime = str(info.get("mime") or "application/octet-stream")
    if isinstance(source, Path):
        with source.open("rb") as fh:
            head = fh.read(16)
    else:
        head = b""
        chunks = source.aiter_bytes(64 * 1024)
        try:
            head = await chunks.__anext__()
        except StopAsyncIteration:
            pass
    inline = not download and _shows_inline(mime, head)
    headers = {
        "Content-Disposition": f"{'inline' if inline else 'attachment'}; filename*=UTF-8''{quote(info['name'], safe='')}",
        "Cache-Control": "private, no-store",
    }
    if inline and mime.startswith("image/"):
        headers["Content-Security-Policy"] = "default-src 'none'; style-src 'unsafe-inline'; sandbox"
    media_type = mime if inline else "application/octet-stream"
    if isinstance(source, Path):
        return FileResponse(source, media_type=media_type, headers=headers)

    async def body():
        try:
            if head:
                yield head
            async for chunk in chunks:
                yield chunk
        finally:
            await source.aclose()

    length = source.headers.get("content-length")
    if length and length.isdigit():
        headers["Content-Length"] = length
    return StreamingResponse(body(), media_type=media_type, headers=headers)


@app.get("/api/thread/{subscription_id}/file/{message_id}/{attachment_id}", dependencies=[Depends(require_auth)])
async def thread_file(subscription_id: str, message_id: str, attachment_id: str, download: bool = False) -> Response:
    """Anhang einer Nachricht: Bilder und PDFs zum Ansehen, alles andere (oder `?download=1`) zum Speichern."""
    if not message_id.isdigit() or not re.fullmatch(r"[A-Za-z0-9_-]{1,40}", attachment_id):
        raise HTTPException(status_code=400, detail="Ungültige Angabe")
    try:
        data, info = await service.attachment(subscription_id, message_id, attachment_id)
    except LookupError as exc:
        raise HTTPException(status_code=404, detail="Anhang nicht gefunden") from exc
    except FileTooLarge as exc:
        raise HTTPException(status_code=413, detail="Der Anhang ist zu groß für die App. Bitte in Schulmanager öffnen.") from exc
    except SchulmanagerError as exc:
        log.warning("Anhang laden fehlgeschlagen: %s", exc)
        raise HTTPException(status_code=502, detail=f"Anhang konnte nicht geladen werden: {exc}") from exc
    inline = not download and _shows_inline(info["type"], data)
    headers = {
        "Content-Disposition": f"{'inline' if inline else 'attachment'}; filename*=UTF-8''{quote(info['name'], safe='')}",
        "Cache-Control": "private, no-store",  # Anhänge bleiben nicht im Browser-Cache liegen
    }
    if inline and info["type"].startswith("image/"):
        headers["Content-Security-Policy"] = "default-src 'none'; style-src 'unsafe-inline'; sandbox"
    return Response(data, media_type=info["type"] if inline else "application/octet-stream", headers=headers)


@app.post("/api/thread/{subscription_id}/send", dependencies=[Depends(require_auth)])
async def thread_send(subscription_id: str, body: dict[str, Any]) -> dict[str, Any]:
    """Auf eine Unterhaltung antworten. `request_id` kommt vom Browser und sorgt dafür, dass derselbe Versuch
    (Doppeltipp, erneutes Absenden) nie zweimal sendet."""
    text, request_id = body.get("text"), str(body.get("request_id") or "")
    if not isinstance(text, str) or not re.fullmatch(r"[A-Za-z0-9_-]{8,64}", request_id):
        raise HTTPException(status_code=400, detail="Ungültige Angabe")
    try:
        return await service.send_message(subscription_id, text, request_id)
    except ValueError as exc:
        raise HTTPException(status_code=400, detail=str(exc)) from exc
    except LookupError as exc:
        raise HTTPException(status_code=404, detail="Unterhaltung nicht gefunden") from exc
    except NotAllowed as exc:
        raise HTTPException(status_code=403, detail="In dieser Unterhaltung sind keine Antworten erlaubt.") from exc
    except TooManyMessages as exc:
        raise HTTPException(status_code=429, detail="Zu viele Nachrichten hintereinander. Bitte kurz warten.") from exc
    except SendRefused as exc:
        log.warning("Nachricht nicht gesendet: %s", exc)
        raise HTTPException(status_code=502, detail=str(exc)) from exc
    except SchulmanagerError as exc:
        log.warning("Nachricht senden fehlgeschlagen: %s", exc)
        raise HTTPException(status_code=502, detail=f"Die Nachricht wurde nicht gesendet: {exc}") from exc


@app.post("/api/thread/{subscription_id}/read", dependencies=[Depends(require_auth)])
async def thread_read(subscription_id: str, body: dict[str, Any]) -> dict[str, Any]:
    """Unterhaltung in Schulmanager als gelesen markieren (die Ansicht ruft das nach dem Anzeigen auf)."""
    message_id = str(body.get("message_id") or "")
    if not message_id.isdigit():
        raise HTTPException(status_code=400, detail="Ungültige Nachrichten-ID")
    try:
        return await service.mark_thread_read(subscription_id, message_id)
    except LookupError as exc:
        raise HTTPException(status_code=404, detail="Unterhaltung nicht gefunden") from exc
    except SchulmanagerError as exc:
        log.warning("Als gelesen markieren fehlgeschlagen: %s", exc)
        raise HTTPException(status_code=502, detail=f"Konnte nicht als gelesen markiert werden: {exc}") from exc


@app.get("/api/events", dependencies=[Depends(require_auth)])
async def events(before: int | None = None, limit: int = 40) -> dict[str, Any]:
    return {"items": service.db.events(min(limit, 100), before), "unseen": service.db.unseen_count()}


@app.post("/api/events/seen", dependencies=[Depends(require_auth)])
async def events_seen() -> dict[str, Any]:
    service.db.mark_all_seen()
    return {"ok": True}


@app.get("/api/status", dependencies=[Depends(require_auth)])
async def status() -> dict[str, Any]:
    return {**service.status(), "syncs": service.db.last_syncs(8)}


@app.post("/api/sync", dependencies=[Depends(require_auth)])
async def sync_now() -> dict[str, Any]:
    last = service.db.get("manual_sync_at", 0) or 0
    if time.time() - last < 60:
        raise HTTPException(status_code=429, detail="Bitte eine Minute warten, bevor du erneut abrufst.")
    service.db.set("manual_sync_at", time.time())
    return await service.sync.run("manual")


# ── Einstellungen ────────────────────────────────────────────────────

@app.get("/api/settings", dependencies=[Depends(require_auth)])
async def get_settings() -> dict[str, Any]:
    return service.db.settings()


@app.get("/api/bell", dependencies=[Depends(require_auth)])
async def bell_schedule() -> dict[str, Any]:
    return {"hours": [{"hour": h, "start": s, "end": e} for h, (s, e) in bell.CLASS_HOURS.items()]}


@app.put("/api/settings", dependencies=[Depends(require_auth)])
async def put_settings(body: dict[str, Any]) -> dict[str, Any]:
    try:
        return service.db.update_settings(body)
    except (ValueError, TypeError) as exc:
        raise HTTPException(status_code=400, detail=str(exc)) from exc


# ── Briefing ─────────────────────────────────────────────────────────

@app.get("/api/briefing/{kind}", dependencies=[Depends(require_auth)])
async def briefing_preview(kind: str) -> dict[str, Any]:
    if kind not in ("morning", "evening"):
        raise HTTPException(status_code=404)
    return service.briefing(kind)


@app.post("/api/briefing/{kind}/send", dependencies=[Depends(require_auth)])
async def briefing_send(kind: str) -> dict[str, Any]:
    if kind not in ("morning", "evening"):
        raise HTTPException(status_code=404)
    result = await service.send_briefing(kind)
    return {"delivered": result["delivered"], "push": result["push"]}


# ── Push ─────────────────────────────────────────────────────────────

@app.get("/api/push/key")
async def push_key(request: Request) -> dict[str, Any]:
    found = _identity(request)  # jedes Konto hat seinen eigenen Push-Schlüssel
    return {"key": (found[1] if found else owner).pusher.public_key}


@app.post("/api/push/subscribe", dependencies=[Depends(require_auth)])
async def push_subscribe(request: Request, body: dict[str, Any]) -> dict[str, Any]:
    try:
        service.pusher.subscribe(body, request.headers.get("user-agent"))
    except ValueError as exc:
        raise HTTPException(status_code=400, detail=str(exc)) from exc
    return {"ok": True}


@app.post("/api/push/unsubscribe", dependencies=[Depends(require_auth)])
async def push_unsubscribe(body: dict[str, Any]) -> dict[str, Any]:
    service.pusher.unsubscribe(str(body.get("endpoint", "")))
    return {"ok": True}


@app.post("/api/push/fcm/register", dependencies=[Depends(require_auth)])
async def push_fcm_register(body: dict[str, Any]) -> dict[str, Any]:
    # The Android app sends its FCM token. It goes to the account of this session (owner or friend).
    try:
        service.pusher.fcm.register(body.get("token"))
    except ValueError as exc:
        raise HTTPException(status_code=400, detail=str(exc)) from exc
    return {"ok": True, "enabled": service.pusher.fcm.enabled}


@app.post("/api/push/fcm/unregister", dependencies=[Depends(require_auth)])
async def push_fcm_unregister(body: dict[str, Any]) -> dict[str, Any]:
    try:
        service.pusher.fcm.unregister(body.get("token"))
    except ValueError as exc:
        raise HTTPException(status_code=400, detail=str(exc)) from exc
    return {"ok": True}


@app.post("/api/push/test", dependencies=[Depends(require_auth)])
async def push_test() -> dict[str, Any]:
    delivered = await service.pusher.send(
        "Testnachricht", "Wenn du das liest, funktionieren die Benachrichtigungen.", "/#/einstellungen", tag="test"
    )
    return {"delivered": delivered}


@app.get("/api/push/devices", dependencies=[Depends(require_auth)])
async def push_devices() -> dict[str, Any]:
    return {"devices": service.pusher.devices()}


# ── Kalender-Abo ─────────────────────────────────────────────────────

def _ical_token(regenerate: bool = False) -> str:
    token = service.db.get("ical_token")
    if regenerate or not token:
        token = secrets.token_urlsafe(24)
        service.db.set("ical_token", token)
    return token


def _ical_links(token: str, termine: bool = False) -> dict[str, str]:
    url = f"{cfg.public_url}/cal/{token}.ics" + ("?termine=1" if termine else "")
    return {"url": url, "webcal": url.replace("https://", "webcal://", 1).replace("http://", "webcal://", 1)}


@app.get("/api/ical", dependencies=[Depends(require_auth)])
async def ical_url(request: Request) -> dict[str, Any]:
    if request.state.role == "friend":
        # Der Kalender-Link eines Freundes bleibt, wie er war (ohne den getrennten Schultermine-Kalender)
        friend = owner.friends.entry(request.session["who"])
        return _ical_links(friend["ical_token"])
    token = _ical_token()
    # Der Stundenplan-Kalender enthält keine Schultermine aus dem Schulmanager-Kalender, die gibt es getrennt
    events = _ical_links(token, termine=True)
    return {**_ical_links(token), "events_url": events["url"], "events_webcal": events["webcal"]}


@app.post("/api/ical/regenerate", dependencies=[Depends(require_auth)])
async def ical_regenerate(request: Request) -> dict[str, Any]:
    if request.state.role == "friend":
        owner.friends.regenerate_ical(request.session["who"])
    else:
        _ical_token(regenerate=True)
    return await ical_url(request)


@app.get("/cal/{token}.ics")
async def ical_feed(token: str, lessons: int = 1, termine: int = 0) -> Response:
    expected = service.db.get("ical_token")
    if expected and hmac.compare_digest(token.encode(), str(expected).encode()):
        events = [e for e in service.snap("calendar") if not e["is_holiday"]]
        if termine:
            # Schultermine aus dem Schulmanager-Kalender: eigener, optionaler Kalender
            body = ical.build([], [], events, cfg.tz, False, None, "Schultermine")
        else:
            body = ical.build(service.lessons(), service.exams(), [], cfg.tz, bool(lessons), service.own("leaves"))
    else:
        friend = owner.friends.by_ical_token(token)
        if friend is None:
            raise HTTPException(status_code=404)
        try:
            body = owner.friends.ical(friend, bool(lessons))
        except FriendError as exc:
            raise HTTPException(status_code=503, detail=str(exc)) from exc
    return Response(body, media_type="text/calendar; charset=utf-8",
                    headers={"Content-Disposition": 'inline; filename="schule.ics"'})


# ── Freunde: Kalender mit eigenem Login ──────────────────────────────

def _friend_error(exc: FriendError) -> HTTPException:
    return HTTPException(status_code=400, detail=str(exc))


@app.get("/api/friends", dependencies=[Depends(require_owner)])
async def friends_list() -> dict[str, Any]:
    friends = owner.friends
    return {
        "friends": [friends.view(e) for e in friends.entries()],
        "invites": [
            {"token": i["token"], "label": i["label"], "expires": i["expires"],
             "url": f"{cfg.public_url}/einladung/{i['token']}"}
            for i in friends.invites()
        ],
    }


@app.post("/api/friends/invite", dependencies=[Depends(require_owner)])
async def friends_invite(body: dict[str, Any]) -> dict[str, Any]:
    try:
        invite = owner.friends.create_invite(body.get("label", ""))
    except FriendError as exc:
        raise _friend_error(exc) from exc
    return {"token": invite["token"], "label": invite["label"], "expires": invite["expires"],
            "url": f"{cfg.public_url}/einladung/{invite['token']}"}


@app.delete("/api/friends/invite/{token}", dependencies=[Depends(require_owner)])
async def friends_revoke_invite(token: str) -> dict[str, Any]:
    if not owner.friends.revoke_invite(token):
        raise HTTPException(status_code=404, detail="Einladung nicht gefunden")
    return {"ok": True}


@app.post("/api/friends/{friend_id}/ui", dependencies=[Depends(require_owner)])
async def friends_offer_ui(friend_id: str, body: dict[str, Any]) -> dict[str, Any]:
    """Besitzer bietet die Oberfläche an oder zieht sie zurück. Aktiv wird sie erst, wenn der Freund zustimmt."""
    try:
        await owner.friends.offer_ui(friend_id, bool(body.get("offered")))
    except FriendError as exc:
        raise _friend_error(exc) from exc
    return owner.friends.view(owner.friends.entry(friend_id))


@app.post("/api/friends/{friend_id}/reset-access", dependencies=[Depends(require_owner)])
async def friends_reset_access(friend_id: str) -> dict[str, Any]:
    """Besitzer setzt den Zugang eines Freundes zurück, wenn der das Passwort vergessen hat. Der neue Code
    erscheint nur auf der Seite des Freundes, nicht beim Besitzer."""
    try:
        owner.friends.reset_access(friend_id)
    except FriendError as exc:
        raise _friend_error(exc) from exc
    return owner.friends.view(owner.friends.entry(friend_id))


@app.get("/api/friends/{friend_id}/page-link", dependencies=[Depends(require_owner)])
async def friends_page_link(friend_id: str) -> dict[str, Any]:
    """Der Seiten-Link des Freundes, nur auf Abruf. Wer ihn hat, kann dort Login ändern und alles löschen."""
    entry = owner.friends.entry(friend_id)
    if entry is None:
        raise HTTPException(status_code=404, detail="Freund nicht gefunden")
    return {"url": f"{cfg.public_url}/freund/{entry['manage_token']}"}


@app.post("/api/friends/{friend_id}/sync", dependencies=[Depends(require_owner)])
async def friends_sync(friend_id: str) -> dict[str, Any]:
    try:
        result = await owner.friends.sync_now(friend_id)
    except FriendError as exc:
        raise _friend_error(exc) from exc
    return {"ok": bool(result.get("ok")), "error": result.get("error")}


@app.delete("/api/friends/{friend_id}", dependencies=[Depends(require_owner)])
async def friends_delete(friend_id: str) -> dict[str, Any]:
    if not await owner.friends.delete(friend_id):
        raise HTTPException(status_code=404, detail="Freund nicht gefunden")
    return {"ok": True}


# Öffentliche Seiten für die Freunde. Der geheime Link in der Adresse ist die einzige Zugangsbeschränkung,
# deshalb zählen Fehlversuche je Adresse, damit niemand Links durchprobieren oder Passwörter raten kann.

_guest_failures: dict[str, list[float]] = defaultdict(list)


def _guest_guard(request: Request) -> str:
    ip = _client_ip(request)
    recent = [t for t in _guest_failures[ip] if time.time() - t < 900]
    _guest_failures[ip] = recent
    if len(recent) >= 12:
        raise HTTPException(status_code=429, detail="Zu viele Versuche. Bitte 15 Minuten warten.")
    return ip


def _guest_failed(ip: str) -> None:
    _guest_failures[ip].append(time.time())


def _friend_for(request: Request, token: str) -> dict[str, Any]:
    ip = _guest_guard(request)
    entry = owner.friends.by_manage_token(token)
    if entry is None:
        _guest_failed(ip)
        raise HTTPException(status_code=404, detail="Dieser Link ist ungültig.")
    return entry


def _friend_page(entry: dict[str, Any]) -> dict[str, Any]:
    entry = owner.friends.entry(entry["id"]) or entry
    page = {**owner.friends.view(entry), **_ical_links(entry["ical_token"])}
    if entry.get("ui") == "on":
        page["has_password"] = bool(entry.get("ui_pw_hash"))
        # Den Zugangscode sieht der Freund nur, bis er sein eigenes Passwort gesetzt hat
        page["code"] = None if page["has_password"] else owner.friends.code_of(entry)
        page["app_url"] = f"{cfg.public_url}/"
        if apk.latest(cfg.data_dir) is not None:
            page["android_url"] = f"{cfg.public_url}/app"
    return page


GUEST_HEADERS = {"Cache-Control": "no-store", "X-Robots-Tag": "noindex, nofollow"}


@app.get("/einladung/{token}")
@app.get("/freund/{token}")
async def guest_page(token: str) -> HTMLResponse:
    return HTMLResponse(GUEST_HTML, headers=GUEST_HEADERS)


@app.get("/api/invite/{token}")
async def invite_info(request: Request, token: str) -> dict[str, Any]:
    ip = _guest_guard(request)
    invite = owner.friends.invite(token)
    if invite is None:
        _guest_failed(ip)
        raise HTTPException(status_code=404, detail="Der Einladungslink ist ungültig oder abgelaufen.")
    return {"label": invite["label"]}


@app.post("/api/invite/{token}")
async def invite_redeem(request: Request, token: str, body: dict[str, Any]) -> dict[str, Any]:
    ip = _guest_guard(request)
    if body.get("consent") is not True:
        raise HTTPException(status_code=400, detail="Bitte stimme der Speicherung zu.")
    try:
        entry = await owner.friends.redeem(token, str(body.get("email", "")), str(body.get("password", "")))
    except FriendError as exc:
        _guest_failed(ip)
        raise _friend_error(exc) from exc
    return {"manage": f"/freund/{entry['manage_token']}"}


@app.get("/api/friend/{token}")
async def friend_info(request: Request, token: str) -> dict[str, Any]:
    return _friend_page(_friend_for(request, token))


@app.post("/api/friend/{token}/login")
async def friend_login(request: Request, token: str, body: dict[str, Any]) -> dict[str, Any]:
    entry = _friend_for(request, token)
    try:
        fresh = await owner.friends.renew(entry, str(body.get("email", "")), str(body.get("password", "")))
    except FriendError as exc:
        _guest_failed(_client_ip(request))
        raise _friend_error(exc) from exc
    return _friend_page(fresh)


@app.post("/api/friend/{token}/ui")
async def friend_ui(request: Request, token: str, body: dict[str, Any]) -> dict[str, Any]:
    """Der Freund nimmt das Angebot der Oberfläche an, schaltet sie ab oder erzeugt einen neuen Zugangscode."""
    entry = _friend_for(request, token)
    action = str(body.get("action", ""))
    try:
        if action == "activate":
            await owner.friends.activate_ui(entry)
        elif action == "deactivate":
            await owner.friends.disable_ui(entry)
        elif action == "new-code":
            owner.friends.regenerate_code(entry)
        elif action == "set-password":
            owner.friends.set_password(owner.friends.entry(entry["id"]) or entry, str(body.get("password", "")))
        else:
            raise HTTPException(status_code=400, detail="Unbekannte Aktion")
    except FriendError as exc:
        raise _friend_error(exc) from exc
    return _friend_page(entry)


@app.post("/api/friend/{token}/regenerate")
async def friend_regenerate(request: Request, token: str) -> dict[str, Any]:
    entry = _friend_for(request, token)
    owner.friends.regenerate_ical(entry["id"])
    return _friend_page(owner.friends.entry(entry["id"]) or entry)


@app.delete("/api/friend/{token}")
async def friend_delete(request: Request, token: str) -> dict[str, Any]:
    entry = _friend_for(request, token)
    await owner.friends.delete(entry["id"])
    return {"ok": True}


# ── Android-App zum Herunterladen ────────────────────────────────────
# Öffentlich: Die App fragt hier auch ohne Sitzung nach Updates, und Freunde laden sie vor der Anmeldung.

@app.get("/app")
@app.get("/app/")
async def android_page() -> HTMLResponse:
    return HTMLResponse(ANDROID_HTML, headers={"Cache-Control": "no-cache", "X-Robots-Tag": "noindex, nofollow"})


@app.get("/api/app/version")
async def android_version() -> dict[str, Any]:
    info = apk.latest(cfg.data_dir)
    if info is None:
        raise HTTPException(status_code=404, detail="Die Android-App gibt es gerade nicht zum Herunterladen.")
    return info


@app.get("/app/schule-{code}.apk")
async def android_apk(code: int) -> FileResponse:
    path = apk.apk_path(cfg.data_dir, code)
    if code <= 0 or not path.is_file():
        raise HTTPException(status_code=404)
    info = apk.latest(cfg.data_dir)
    name = info["versionName"] if info and info["versionCode"] == code else str(code)
    return FileResponse(
        path,
        media_type="application/vnd.android.package-archive",
        filename=f"Schule-{name}.apk",
        # Jede Version hat ihre eigene Adresse, der Inhalt ändert sich also nie
        headers={"Cache-Control": "public, max-age=31536000, immutable", "X-Robots-Tag": "noindex"},
    )


# ── Fehlersuche ──────────────────────────────────────────────────────

@app.get("/api/debug/raw/{module}", dependencies=[Depends(require_owner)])
async def debug_raw(module: str) -> Response:
    if not module.isalpha():
        raise HTTPException(status_code=400)
    path = cfg.data_dir / "raw" / f"{module}.json"
    if not path.exists():
        raise HTTPException(status_code=404)
    return FileResponse(path, media_type="application/json")


@app.get("/healthz")
async def health() -> JSONResponse:
    return JSONResponse({"ok": True, "last_success": service.status()["last_success"]})


# ── Frontend ─────────────────────────────────────────────────────────

@app.get("/")
@app.get("/index.html")
async def index() -> HTMLResponse:
    return HTMLResponse(INDEX_HTML)


@app.get("/a/{build}/{path:path}")
async def asset(build: str, path: str) -> FileResponse:
    target = (cfg.static_dir / path).resolve()
    if not target.is_relative_to(cfg.static_dir) or not target.is_file():
        raise HTTPException(status_code=404)
    # Fragt eine alte Seite nach einer alten Version, gibt es die aktuelle Datei, aber ungecacht
    cache = "public, max-age=31536000, immutable" if build == BUILD_ID else "no-cache"
    return FileResponse(target, headers={"Cache-Control": cache})


@app.get("/sw.js")
async def service_worker() -> FileResponse:
    return FileResponse(cfg.static_dir / "sw.js", media_type="text/javascript",
                        headers={"Service-Worker-Allowed": "/"})


app.mount("/", StaticFiles(directory=cfg.static_dir, html=True), name="static")
