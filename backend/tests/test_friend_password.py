"""Freunde wählen ihr eigenes Anmelde-Passwort statt des generierten Zugangscodes."""

from __future__ import annotations

from fastapi.testclient import TestClient

from test_friend_ui import activate, friend_id, offer, ready  # noqa: F401
from test_friends import invite, make_friend, redeem, setup  # noqa: F401



def set_password(guest, manage, password):
    return guest.post(f"/api/friend/{manage}/ui", json={"action": "set-password", "password": password})


def login(main, secret):
    return TestClient(main.app).post("/api/login", json={"password": secret})


def test_friend_sets_own_password_and_logs_in_with_it(ready):
    owner, guest, main, manage, fid, code, http = ready
    page = set_password(guest, manage, "mein-eigenes-pw")
    assert page.status_code == 200, page.text
    assert page.json()["has_password"] is True and page.json()["code"] is None
    assert login(main, "mein-eigenes-pw").status_code == 200
    assert login(main, "mein-eigenes-pw").json() == {"ok": True}


def test_code_stops_working_once_password_is_set(ready):
    owner, guest, main, manage, fid, code, http = ready
    set_password(guest, manage, "mein-eigenes-pw")
    assert login(main, code).status_code == 401


def test_wrong_password_is_rejected(ready):
    owner, guest, main, manage, fid, code, http = ready
    set_password(guest, manage, "mein-eigenes-pw")
    assert login(main, "anderes-pw-xyz").status_code == 401


def test_password_can_be_changed_later(ready):
    owner, guest, main, manage, fid, code, http = ready
    set_password(guest, manage, "erstes-pw-123")
    assert set_password(guest, manage, "zweites-pw-456").status_code == 200
    assert login(main, "erstes-pw-123").status_code == 401
    assert login(main, "zweites-pw-456").status_code == 200


def test_too_short_or_too_long_is_rejected(ready):
    owner, guest, main, manage, fid, code, http = ready
    short = set_password(guest, manage, "kurz")
    assert short.status_code == 400 and "mindestens" in short.json()["detail"]
    long = set_password(guest, manage, "x" * 129)
    assert long.status_code == 400 and "höchstens" in long.json()["detail"]
    # Abgelehnt heißt: der alte Code gilt weiter
    assert login(main, code).status_code == 200


def test_other_friends_password_is_not_allowed(setup):
    owner, guest, main = setup
    manage_a = make_friend(owner, guest, label="Max", email="max@schule.de")
    manage_b = make_friend(owner, guest, label="Lea", email="lea@schule.de")
    fids = [e["id"] for e in owner.get("/api/friends").json()["friends"]]
    offer(owner, fids[0])
    offer(owner, fids[1])
    activate(guest, manage_a)
    activate(guest, manage_b)
    assert set_password(guest, manage_a, "gemeinsam-pw-1").status_code == 200
    clash = set_password(guest, manage_b, "gemeinsam-pw-1")
    assert clash.status_code == 400 and "nicht verfügbar" in clash.json()["detail"]


def test_other_friends_active_code_is_not_allowed(setup):
    owner, guest, main = setup
    manage_a = make_friend(owner, guest, label="Max", email="max@schule.de")
    manage_b = make_friend(owner, guest, label="Lea", email="lea@schule.de")
    fids = [e["id"] for e in owner.get("/api/friends").json()["friends"]]
    offer(owner, fids[0])
    offer(owner, fids[1])
    code_a = activate(guest, manage_a)["code"]
    activate(guest, manage_b)
    clash = set_password(guest, manage_b, code_a)
    assert clash.status_code == 400 and "nicht verfügbar" in clash.json()["detail"]


def test_disabling_the_interface_clears_the_password(ready):
    owner, guest, main, manage, fid, code, http = ready
    set_password(guest, manage, "mein-eigenes-pw")
    guest.post(f"/api/friend/{manage}/ui", json={"action": "deactivate"})
    offer(owner, fid)
    page = activate(guest, manage)
    assert page["has_password"] is False and page["code"]
    assert login(main, "mein-eigenes-pw").status_code == 401


def test_new_code_is_refused_once_a_password_exists(ready):
    owner, guest, main, manage, fid, code, http = ready
    set_password(guest, manage, "mein-eigenes-pw")
    response = guest.post(f"/api/friend/{manage}/ui", json={"action": "new-code"})
    assert response.status_code == 400


def test_password_is_stored_only_as_hash(ready):
    owner, guest, main, manage, fid, code, http = ready
    set_password(guest, manage, "mein-eigenes-pw")
    entry = main.owner.friends.entry(fid)
    assert entry["ui_pw_hash"].startswith("scrypt$") and "mein-eigenes-pw" not in entry["ui_pw_hash"]


def test_owner_resets_forgotten_password_and_new_code_is_on_friend_page(ready):
    owner, guest, main, manage, fid, code, http = ready
    set_password(guest, manage, "vergessenes-pw-1")
    reset = owner.post(f"/api/friends/{fid}/reset-access")
    assert reset.status_code == 200, reset.text
    assert "code" not in reset.json()  # der Besitzer sieht den Code nie
    assert reset.json()["has_password"] is False
    assert login(main, "vergessenes-pw-1").status_code == 401
    page = guest.get(f"/api/friend/{manage}").json()
    assert page["code"] and page["has_password"] is False
    assert login(main, page["code"]).status_code == 200


def test_reset_ends_open_friend_sessions(ready):
    owner, guest, main, manage, fid, code, http = ready
    assert http.get("/api/me").json()["authenticated"] is True
    owner.post(f"/api/friends/{fid}/reset-access")
    assert http.get("/api/me").json()["authenticated"] is False


def test_password_change_ends_old_friend_sessions(ready):
    owner, guest, main, manage, fid, code, http = ready
    set_password(guest, manage, "erstes-pw-123")
    session_http = TestClient(main.app)
    assert session_http.post("/api/login", json={"password": "erstes-pw-123"}).status_code == 200
    set_password(guest, manage, "zweites-pw-456")
    assert session_http.get("/api/me").json()["authenticated"] is False


def test_reset_is_owner_only_and_needs_an_active_interface(setup):
    owner, guest, main = setup
    manage = make_friend(owner, guest)
    fid = owner.get("/api/friends").json()["friends"][0]["id"]
    assert guest.post(f"/api/friends/{fid}/reset-access").status_code == 401
    assert owner.post(f"/api/friends/{fid}/reset-access").status_code == 400  # Oberfläche nicht aktiv


def test_owner_can_fetch_the_friend_page_link_on_demand(setup):
    owner, guest, main = setup
    manage = make_friend(owner, guest)
    fid = owner.get("/api/friends").json()["friends"][0]["id"]
    link = owner.get(f"/api/friends/{fid}/page-link")
    assert link.status_code == 200 and link.json()["url"].endswith(f"/freund/{manage}")
    # Die Freundesliste bleibt ohne Link
    assert "manage" not in str(owner.get("/api/friends").json())
    assert guest.get(f"/api/friends/{fid}/page-link").status_code == 401
