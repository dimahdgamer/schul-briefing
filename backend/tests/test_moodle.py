from __future__ import annotations

import asyncio
import importlib
import time
from datetime import date, datetime, timedelta
from urllib.parse import parse_qs
from zoneinfo import ZoneInfo

import httpx
import pytest

from app import briefing, moodle
from app.db import Database

BASE = "https://moodle.example.org"
TZ = ZoneInfo("Europe/Berlin")
PDF = b"%PDF-1.4 testdatei"


class FakeMoodle:
    """Kleines Moodle: Login, Web-Service-Funktionen und pluginfile."""

    def __init__(self) -> None:
        self.password = "richtig"
        self.token = "tok123"
        self.calls: list[str] = []
        self.downloads: list[str] = []
        self.updates: list[dict] = []
        self.files = {
            "/webservice/pluginfile.php/11/mod_resource/content/1/blatt.pdf": PDF,
            "/webservice/pluginfile.php/12/mod_folder/content/0/seite.html": b"<script>alert(1)</script>",
        }
        due = int((datetime.now(TZ) + timedelta(hours=5)).timestamp())
        self.events = [{
            "id": 501, "name": "Abgabe Referat ist fällig", "activityname": "Abgabe Referat",
            "modulename": "assign", "timesort": due, "overdue": False,
            "course": {"id": 7, "fullname": "Mathematik Q1"},
            "url": f"{BASE}/mod/assign/view.php?id=99", "action": {"name": "Abgabe hinzufügen"},
        }]
        self.mtime = 1_700_000_000

    def contents(self) -> list:
        files = [{"type": "file", "filename": name.rsplit("/", 1)[1], "filepath": "/", "filesize": len(data),
                  "fileurl": f"{BASE}{name}?forcedownload=1", "timemodified": self.mtime,
                  "mimetype": "application/pdf" if name.endswith(".pdf") else "text/html"}
                 for name, data in self.files.items()]
        return [
            {"id": 1, "name": "Allgemeines", "summary": "<p>Willkommen</p>", "visible": 1, "uservisible": True,
             "modules": [
                 {"id": 99, "name": "Abgabe Referat", "modname": "assign", "url": f"{BASE}/mod/assign/view.php?id=99"},
                 {"id": 100, "name": "Material", "modname": "resource", "url": f"{BASE}/mod/resource/view.php?id=100",
                  "contents": files},
                 {"id": 101, "name": "Link", "modname": "url", "contents": [{"type": "url", "fileurl": "javascript:alert(1)"}]},
                 {"id": 102, "name": "Versteckt", "modname": "resource", "uservisible": False, "contents": files},
                 {"id": 103, "name": "Hinweis", "modname": "label", "description": "<p>Bitte <b>lesen</b></p>"},
             ]},
        ]

    def handler(self, request: httpx.Request) -> httpx.Response:
        path = request.url.path
        if path == "/login/token.php":
            form = parse_qs(request.content.decode())
            if form["password"][0] != self.password:
                return httpx.Response(200, json={"error": "Ungültige Anmeldung", "errorcode": "invalidlogin"})
            return httpx.Response(200, json={"token": self.token})
        if path == "/webservice/rest/server.php":
            form = {k: v[0] for k, v in parse_qs(request.content.decode()).items()}
            if form["wstoken"] != self.token:
                return httpx.Response(200, json={"exception": "moodle_exception", "errorcode": "invalidtoken", "message": "x"})
            fn = form["wsfunction"]
            self.calls.append(fn)
            if fn == "core_webservice_get_site_info":
                return httpx.Response(200, json={"userid": 42, "fullname": "Max Muster", "sitename": "Testschule", "functions": []})
            if fn == "core_enrol_get_users_courses":
                return httpx.Response(200, json=[{"id": 7, "fullname": "Mathematik Q1", "shortname": "M-Q1"},
                                                 {"id": 8, "fullname": "Englisch Q1", "shortname": "E-Q1", "isfavourite": True}])
            if fn == "core_calendar_get_action_events_by_timesort":
                return httpx.Response(200, json={"events": self.events})
            if fn == "core_course_get_contents":
                return httpx.Response(200, json=self.contents())
            if fn == "core_course_get_updates_since":
                return httpx.Response(200, json={"instances": self.updates, "warnings": []})
            return httpx.Response(200, json={"exception": "x", "errorcode": "invalidrecord", "message": "unbekannt"})
        if path in self.files:
            if request.url.params.get("token") != self.token:
                return httpx.Response(403)
            self.downloads.append(path)
            return httpx.Response(200, content=self.files[path], headers={"content-type": "application/octet-stream"})
        return httpx.Response(404)


class Pusher:
    def __init__(self) -> None:
        self.sent: list[tuple[str, str]] = []

    async def send(self, title, body, url="/", tag=None):
        self.sent.append((title, body))
        return 1


@pytest.fixture()
def fake():
    return FakeMoodle()


@pytest.fixture()
def svc(tmp_path, fake):
    db = Database(tmp_path / "schule.db")
    service = moodle.MoodleService(db, tmp_path, BASE, TZ, Pusher(), transport=httpx.MockTransport(fake.handler))
    yield service
    asyncio.run(service.close())
    db.close()


def run(coro):
    return asyncio.run(coro)


def test_flatten():
    assert moodle._flatten({"courseids": [5, 6], "opt": {"a": True}, "x": None}) == {
        "courseids[0]": "5", "courseids[1]": "6", "opt[a]": "1"}


def test_plain_text():
    assert moodle.plain_text("<p>Hallo&nbsp;<b>Welt</b></p><p>Zwei</p>") == "Hallo Welt\nZwei"
    assert len(moodle.plain_text("x" * 1000, 50)) == 50


def test_wrong_password_counts_and_locks(svc, fake):
    for _ in range(moodle.CONNECT_ATTEMPTS):
        with pytest.raises(moodle.MoodleError) as err:
            run(svc.connect("max", "falsch"))
        assert err.value.kind == "auth"
    with pytest.raises(moodle.MoodleError, match="Zu viele"):
        run(svc.connect("max", "richtig"))


def test_connect_stores_token_not_password(svc, fake):
    status = run(svc.connect("max", "richtig"))
    assert status["connected"] and status["user"] == "Max Muster"
    raw = svc.db.query("SELECT value FROM kv WHERE key = 'moodle'")[0]["value"]
    assert "tok123" in raw and "richtig" not in raw
    assert [c["id"] for c in svc.courses()] == [8, 7]  # Favorit zuerst
    deadline = svc.deadlines()[0]
    assert deadline["name"] == "Abgabe Referat" and deadline["course"] == "Mathematik Q1"
    assert deadline["url"].startswith(BASE)


def test_contents_filtering(fake):
    sections, files = moodle.norm_contents(fake.contents(), 7, BASE, TZ)
    names = [m["name"] for m in sections[0]["modules"]]
    assert "Versteckt" not in names
    link = next(m for m in sections[0]["modules"] if m["type"] == "url")
    assert link["link"] == ""  # javascript: wird nie ein Link
    assert next(m for m in sections[0]["modules"] if m["type"] == "label")["text"] == "Bitte lesen"
    assert len(files) == 2 and all(len(fid) == 24 for fid in files)
    assert sections[0]["summary"] == "Willkommen"


def test_select_mirrors_and_detects_new_files(svc, fake):
    run(svc.connect("max", "richtig"))
    async def pick():
        course = await svc.set_selected(7, True)
        downloaded = len(fake.downloads)  # Auswahl antwortet sofort, die Dateien lädt der Hintergrund
        await svc.mirror_pending(7)
        return course, downloaded

    course, downloaded = run(pick())
    assert course["selected"] and course["files"] == 0  # zählt nur, was schon offline liegt
    assert downloaded == 0
    assert next(c for c in svc.courses() if c["id"] == 7)["files"] == 2
    assert len(fake.downloads) == 2
    stored = list((svc.dir / "7").iterdir())
    assert len(stored) == 2 and all(len(p.name) == 24 for p in stored)  # nie der Name aus Moodle

    # Nichts geändert: nur updates_since, kein Download
    fake.calls.clear()
    assert run(svc.sync_course(7)) is False
    assert fake.calls == ["core_course_get_updates_since"] and len(fake.downloads) == 2

    # Lehrer schaltet eine Datei frei
    fake.updates = [{"contextlevel": "module", "id": 100, "updates": [{"name": "configuration"}]}]
    fake.files["/webservice/pluginfile.php/11/mod_resource/content/1/neu.pdf"] = PDF
    assert run(svc.sync_course(7)) is True
    assert len(fake.downloads) == 3  # nur die neue Datei
    assert svc.pusher.sent[-1][0] == "Mathematik Q1: neue Datei" and "neu.pdf" in svc.pusher.sent[-1][1]

    # Datei verschwindet in Moodle: auch aus dem Spiegel
    del fake.files["/webservice/pluginfile.php/11/mod_resource/content/1/neu.pdf"]
    run(svc.sync_course(7, force=True))
    assert len(list((svc.dir / "7").iterdir())) == 2

    run(svc.set_selected(7, False))
    assert not (svc.dir / "7").exists() and svc.db.get("moodle_course_7") is None


def test_file_from_mirror_and_live(svc, fake):
    run(svc.connect("max", "richtig"))
    data = run(svc.course(8))  # nicht ausgewählt: live
    fid = data["sections"][0]["modules"][1]["files"][0]["id"]
    info, source = run(svc.file(8, fid))
    assert isinstance(source, httpx.Response)
    run(source.aclose())

    run(svc.set_selected(7, True))
    run(svc.mirror_pending(7))
    fid7 = moodle.file_id(7, f"{BASE}/webservice/pluginfile.php/11/mod_resource/content/1/blatt.pdf")
    info, source = run(svc.file(7, fid7))
    assert source.read_bytes() == PDF
    with pytest.raises(LookupError):
        run(svc.file(7, "0" * 24))
    with pytest.raises(LookupError):
        run(svc.file(999, fid7))  # fremder Kurs


def test_unhidden_module_found_by_full_fetch(svc, fake):
    """Ein Lehrer schaltet eine versteckte Datei frei: updates_since meldet das nicht immer."""
    run(svc.connect("max", "richtig"))
    hidden = fake.contents

    def with_hidden():
        sections = hidden()
        sections[0]["modules"][3]["name"] = "Lösungen"
        sections[0]["modules"][3]["contents"] = [{
            "type": "file", "filename": "loesung.pdf", "filepath": "/", "filesize": 4, "timemodified": 1,
            "fileurl": f"{BASE}/webservice/pluginfile.php/13/mod_resource/content/1/loesung.pdf", "mimetype": "application/pdf"}]
        return sections

    fake.contents = with_hidden
    run(svc.set_selected(7, True))
    run(svc.mirror_pending(7))
    names = lambda: [m["name"] for m in run(svc.course(7))["sections"][0]["modules"]]
    assert "Lösungen" not in names()

    fake.files["/webservice/pluginfile.php/13/mod_resource/content/1/loesung.pdf"] = PDF
    original = with_hidden

    def unhidden():
        sections = original()
        sections[0]["modules"][3]["uservisible"] = True
        return sections

    fake.contents = unhidden
    fake.updates = []
    assert run(svc.sync_course(7)) is False  # kurz danach: nur updates_since, sieht nichts
    snap = svc.db.get("moodle_course_7")
    snap["fetched_ts"] -= moodle.FULL_MINUTES * 60 + 1
    svc.db.set("moodle_course_7", snap)
    assert run(svc.sync_course(7)) is True  # voller Abruf nach einer Stunde
    assert "Lösungen" in names()
    assert any(p.endswith("loesung.pdf") for p in fake.downloads)
    assert "loesung.pdf" in svc.pusher.sent[-1][1]


def test_encoded_file_names(svc, fake):
    encoded = "/webservice/pluginfile.php/11/mod_resource/content/1/%C3%9Cbung%20Nr.%203.pdf"
    seen = []
    handler = fake.handler

    def spy(request):
        if "pluginfile" in request.url.path:
            seen.append(request.url.raw_path.decode())
            return httpx.Response(200, content=PDF)
        return handler(request)

    svc._transport = httpx.MockTransport(spy)
    run(svc.connect("max", "richtig"))
    fid = moodle.file_id(8, f"{BASE}{encoded}?forcedownload=1")
    assert fid == moodle.file_id(8, f"{BASE}{encoded}")
    svc._live[8] = (time.monotonic(), {"sections": [], "fetched_at": None},
                    {fid: {"url": f"{BASE}{encoded}?forcedownload=1", "name": "Übung Nr. 3.pdf"}})
    info, resp = run(svc.file(8, fid))
    run(resp.aclose())
    assert seen == [encoded + "?token=tok123"]  # nicht doppelt kodiert


def test_token_only_for_own_host():
    client = moodle.MoodleClient(BASE, "tok")
    assert client.owns(f"{BASE}/webservice/pluginfile.php/1/x.pdf")
    assert not client.owns("https://evil.example/webservice/pluginfile.php/1/x.pdf")
    assert not client.owns(f"{BASE}/login/index.php")
    with pytest.raises(moodle.MoodleError):
        run(client.open_file("https://evil.example/pluginfile.php/1/x.pdf"))
    run(client.close())


def test_expired_token_needs_login(svc, fake):
    run(svc.connect("max", "richtig"))
    fake.token = "neu"
    with pytest.raises(moodle.MoodleError):
        run(svc.refresh_overview())
    assert svc.status()["needs_login"] and not svc.connected
    assert svc.pusher.sent[-1][0] == "Moodle neu verbinden"
    svc.tick(True, True)  # versucht es nicht weiter
    assert svc._task is None


def test_new_deadline_pushes(svc, fake):
    run(svc.connect("max", "richtig"))
    assert not svc.pusher.sent  # beim Verbinden keine Flut
    fake.events.append({**fake.events[0], "id": 502, "activityname": "Quiz 3", "modulename": "quiz"})
    run(svc.refresh_overview())
    assert svc.pusher.sent == [("Moodle: Quiz 3", svc.pusher.sent[0][1])]
    assert "Mathematik Q1" in svc.pusher.sent[0][1]


def test_disconnect_wipes(svc, fake):
    run(svc.connect("max", "richtig"))
    run(svc.set_selected(7, True))
    run(svc.disconnect())
    assert not svc.dir.exists()
    assert svc.db.query("SELECT key FROM kv WHERE key LIKE 'moodle%'") == []


def test_briefing_line():
    summary = {
        "date": "2026-12-07", "full_leave": False, "lessons": [], "all_cancelled": False, "changes": [],
        "late_start": False, "early_end": False, "leaves": [], "eva": [], "exams_today": [],
        "homework_due": [], "exams_upcoming": [], "events": [],
    }
    due = [{"name": "Referat", "course": "Mathe", "date": "2026-12-07", "time": "23:59"},
           {"name": "Quiz", "course": "Englisch", "date": "2026-12-07", "time": "23:59"}]
    push = briefing.build_push("morning", summary, date(2026, 12, 7), 0, 0, due)
    assert "Moodle: Referat (Mathe) bis heute 23:59 + 1 weitere Abgabe" in push["body"]


# ── API ──────────────────────────────────────────────────────────────

@pytest.fixture()
def api(tmp_path, monkeypatch, fake):
    monkeypatch.setenv("DEMO_MODE", "1")
    monkeypatch.setenv("APP_PASSWORD", "geheim")
    monkeypatch.setenv("DATA_DIR", str(tmp_path))
    monkeypatch.setenv("MOODLE_URL", BASE)
    from fastapi.testclient import TestClient

    import app.main as main

    main = importlib.reload(main)
    main.owner.moodle._transport = httpx.MockTransport(fake.handler)
    http = TestClient(main.app)
    http.post("/api/login", json={"password": "geheim"})
    return http, main


def test_api_flow(api, fake):
    http, main = api
    overview = http.get("/api/moodle").json()
    assert overview["status"]["available"] and not overview["status"]["connected"]
    assert http.post("/api/moodle/connect", json={"username": "max", "password": "falsch"}).status_code == 400
    overview = http.post("/api/moodle/connect", json={"username": "max", "password": "richtig"}).json()
    assert overview["status"]["connected"] and len(overview["courses"]) == 2
    assert "tok123" not in str(overview)

    course = http.get("/api/moodle/courses/7").json()
    files = course["sections"][0]["modules"][1]["files"]
    assert all("url" not in f for f in files)  # keine Moodle-Adresse im Browser
    pdf = next(f for f in files if f["name"] == "blatt.pdf")
    html = next(f for f in files if f["name"] == "seite.html")

    resp = http.get(f"/api/moodle/files/7/{pdf['id']}")
    assert resp.status_code == 200 and resp.content == PDF
    assert resp.headers["content-disposition"].startswith("inline")
    resp = http.get(f"/api/moodle/files/7/{html['id']}")
    assert resp.headers["content-disposition"].startswith("attachment")  # HTML nie im Kontext der App
    assert resp.headers["content-type"] == "application/octet-stream"
    assert http.get("/api/moodle/files/7/xyz").status_code == 400

    assert http.put("/api/moodle/courses/7", json={"selected": True}).json()["selected"] is True
    resp = http.get(f"/api/moodle/files/7/{pdf['id']}?download=1")
    assert resp.content == PDF and resp.headers["content-disposition"].startswith("attachment")
    assert http.get("/api/moodle/courses/7?refresh=1").status_code == 200
    assert http.get("/api/moodle/courses/7?refresh=1").status_code == 429  # Pause gegen Dauerklicks
    assert http.put("/api/moodle/courses/555", json={"selected": True}).status_code == 404

    fake.token = "anders"
    resp = http.post("/api/moodle/refresh")
    assert resp.status_code == 409  # nicht 401, sonst meldet die App ab
    assert http.get("/api/moodle").json()["status"]["needs_login"]

    assert http.post("/api/moodle/disconnect").json()["status"]["connected"] is False


def test_api_needs_auth(api):
    http, _ = api
    http.post("/api/logout")
    assert http.get("/api/moodle").status_code == 401
    assert http.get("/api/moodle/files/7/" + "0" * 24).status_code == 401


# ── Seiten, Unterabschnitte, Aufgaben und Abgabe ─────────────────────

ASSIGN_RAW = {
    "id": 77, "cmid": 99, "course": 7, "name": "Abgabe Referat", "duedate": 1_900_000_000, "submissiondrafts": 0,
    "requiresubmissionstatement": 0, "intro": '<p>Bitte <a href="https://example.org/info">hier</a> lesen.</p>',
    "introattachments": [{"filename": "Auftrag.pdf", "filesize": 4, "timemodified": 1,
                          "fileurl": f"{BASE}/webservice/pluginfile.php/5/mod_assign/introattachment/0/Auftrag.pdf"}],
    "configs": [{"plugin": "file", "subtype": "assignsubmission", "name": "enabled", "value": "1"},
                {"plugin": "file", "subtype": "assignsubmission", "name": "maxfilesubmissions", "value": "2"},
                {"plugin": "file", "subtype": "assignsubmission", "name": "filetypeslist", "value": ".pdf"}],
}


class FakeMoodle2(FakeMoodle):
    def __init__(self) -> None:
        super().__init__()
        self.uploads: list[tuple[str, str]] = []
        self.saved: list[dict] = []
        self.submitted = []
        self.files["/webservice/pluginfile.php/9/assignsubmission_file/submission_files/1/alt.pdf"] = PDF

    def contents(self) -> list:
        sections = super().contents()
        sections[0]["modules"].append({"id": 120, "name": "Lesetext", "modname": "page"})
        sections[0]["modules"].append({"id": 121, "name": "Teil 2", "modname": "subsection",
                                       "customdata": '{"sectionid":"55"}'})
        sections.append({"id": 55, "name": "Teil 2", "component": "mod_subsection", "summary": "",
                         "modules": [{"id": 122, "name": "Blatt 2", "modname": "url",
                                      "contents": [{"type": "url", "fileurl": "https://example.org/b2"}]}]})
        return sections

    def handler(self, request: httpx.Request) -> httpx.Response:
        path = request.url.path
        if path == "/webservice/upload.php":
            body = request.content.decode("latin-1")
            item = body.split('name="itemid"')[1].split("\r\n")[2]
            name = body.split('filename="')[1].split('"')[0]
            draft = int(item) or 900
            self.uploads.append((name, str(draft)))
            return httpx.Response(200, json=[{"itemid": draft, "filename": name}])
        if path == "/webservice/rest/server.php":
            form = {k: v[0] for k, v in parse_qs(request.content.decode()).items()}
            fn = form.get("wsfunction")
            if fn == "mod_page_get_pages_by_courses":
                return httpx.Response(200, json={"pages": [{"coursemodule": 120, "content":
                    f'<p>Lies das.</p><ul><li><a href="https://example.org/x">Quelle</a></li></ul>'
                    f'<img src="{BASE}/pluginfile.php/8/mod_page/content/1/bild.png">'}]})
            if fn == "mod_assign_get_assignments":
                return httpx.Response(200, json={"courses": [{"id": 7, "assignments": [ASSIGN_RAW]}]})
            if fn == "mod_assign_get_submission_status":
                files = [] if not self.saved else [{"filename": "neu.pdf", "filesize": 4, "fileurl":
                         f"{BASE}/webservice/pluginfile.php/9/assignsubmission_file/submission_files/1/neu.pdf"}]
                if not self.saved:
                    files = [{"filename": "alt.pdf", "filesize": 4, "fileurl":
                              f"{BASE}/webservice/pluginfile.php/9/assignsubmission_file/submission_files/1/alt.pdf"}]
                return httpx.Response(200, json={"lastattempt": {
                    "submission": {"status": "submitted" if self.saved else "draft", "timemodified": 1_800_000_000,
                                   "plugins": [{"type": "file", "fileareas": [{"area": "submission_files", "files": files}]}]},
                    "canedit": True, "cansubmit": False, "gradingstatus": "notgraded"}})
            if fn == "mod_assign_save_submission":
                self.saved.append(form)
                return httpx.Response(200, json=[])
            if fn == "core_files_get_unused_draft_itemid":
                return httpx.Response(200, json={"itemid": 555})
        return super().handler(request)


@pytest.fixture()
def svc2(tmp_path):
    fake = FakeMoodle2()
    db = Database(tmp_path / "schule.db")
    service = moodle.MoodleService(db, tmp_path, BASE, TZ, Pusher(), transport=httpx.MockTransport(fake.handler))
    yield service, fake
    asyncio.run(service.close())
    db.close()


def test_rich_text_links():
    text, links, media = moodle.rich_text('<p>A <a href="https://x.org">Link</a></p><ul><li>eins</li></ul><img src="/b.png"><script>x</script>')
    assert text == "A Link\n• eins" and links == [("Link", "https://x.org")] and media == ["/b.png"]


def test_course_with_page_subsection_and_assign(svc2):
    svc, fake = svc2
    run(svc.connect("max", "richtig"))
    data = run(svc.course(7))
    mods = {m["name"]: m for m in data["sections"][0]["modules"]}
    assert [s["name"] for s in data["sections"]] == ["Allgemeines"]  # Unterabschnitt nicht doppelt oben
    assert mods["Teil 2"]["modules"][0]["link"] == "https://example.org/b2"
    assert mods["Lesetext"]["text"] == "Lies das.\n• Quelle"
    assert mods["Lesetext"]["links"] == [{"label": "Quelle", "url": "https://example.org/x"}]
    assert mods["Lesetext"]["files"][0]["name"] == "bild.png"
    assign = mods["Abgabe Referat"]
    assert assign["text"] == "Bitte hier lesen." and assign["files"][0]["name"] == "Auftrag.pdf"
    assert assign["assign"]["file_enabled"] and assign["assign"]["max_files"] == 2 and assign["assign"]["types"] == ".pdf"


def test_selected_course_marks_nested_files(svc2):
    svc, fake = svc2
    run(svc.connect("max", "richtig"))
    fake.files["/webservice/pluginfile.php/8/mod_page/content/1/bild.png"] = b"\x89PNG\r\n\x1a\n"
    run(svc.set_selected(7, True))
    run(svc.mirror_pending(7))
    data = run(svc.course(7))
    page = next(m for m in data["sections"][0]["modules"] if m["name"] == "Lesetext")
    assert page["files"][0]["stored"] is True


def test_deadline_has_cmid(svc, fake):
    run(svc.connect("max", "richtig"))
    assert svc.deadlines()[0]["cmid"] == 99


def test_submit_keeps_and_adds_files(svc2):
    svc, fake = svc2
    run(svc.connect("max", "richtig"))
    view = run(svc.assignment(7, 99))
    assert view["status"] == "draft" and view["submitted_files"][0]["name"] == "alt.pdf"
    old = view["submitted_files"][0]["id"]
    draft = run(svc.upload_draft("neu.pdf", PDF))
    result = run(svc.submit(7, 99, draft, [old], None, True, False))
    assert fake.uploads == [("neu.pdf", "900"), ("alt.pdf", "900")]  # alte Datei in denselben Entwurf
    assert fake.saved[0]["plugindata[files_filemanager]"] == "900"
    assert result["status"] == "submitted"


def test_submit_without_keep_removes_old(svc2):
    svc, fake = svc2
    run(svc.connect("max", "richtig"))
    run(svc.assignment(7, 99))
    run(svc.submit(7, 99, 0, [], None, True, False))
    assert fake.uploads == [] and fake.saved[0]["plugindata[files_filemanager]"] == "555"


def test_api_assignment_upload(api, fake):
    http, main = api
    fake2 = FakeMoodle2()
    main.owner.moodle._transport = httpx.MockTransport(fake2.handler)
    http.post("/api/moodle/connect", json={"username": "max", "password": "richtig"})
    view = http.get("/api/moodle/assign/7/99").json()
    assert view["name"] == "Abgabe Referat" and "url" not in view["submitted_files"][0]
    draft = http.post("/api/moodle/assign/7/99/upload?name=neu.pdf", content=PDF).json()["draft"]
    assert http.post("/api/moodle/assign/7/99/upload?name=leer.pdf", content=b"").status_code == 400
    done = http.post("/api/moodle/assign/7/99/submit", json={"draft": draft, "keep": []}).json()
    assert done["status"] == "submitted"
    assert http.get("/api/moodle/assign/7/12345").status_code == 404
