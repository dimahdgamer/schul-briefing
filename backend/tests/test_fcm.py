"""FCM push channel for the Android app: sender, both channels together, register routes."""

from __future__ import annotations

import asyncio
import base64
import json
from urllib.parse import parse_qs

import httpx
import pytest
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import padding, rsa

import app.push as push
from app.db import Database
from app.push import FCM_SCOPE, FCM_TOKEN_URL, FcmSender, MultiPusher

from test_api import client  # noqa: F401
from test_friend_ui import activate, friend_id, offer, ready  # noqa: F401
from test_friends import invite, make_friend, redeem, setup  # noqa: F401

PROJECT = "schule-test"
SEND_URL = f"https://fcm.googleapis.com/v1/projects/{PROJECT}/messages:send"
TOKEN = "fcm-token-1:APA91b_abc-DEF"


@pytest.fixture(autouse=True)
def no_service_account(monkeypatch):
    # The app under test must not see a real service account from the shell.
    monkeypatch.delenv("FCM_SERVICE_ACCOUNT", raising=False)


@pytest.fixture()
def account(tmp_path):
    key = rsa.generate_private_key(public_exponent=65537, key_size=2048)
    pem = key.private_bytes(serialization.Encoding.PEM, serialization.PrivateFormat.PKCS8,
                            serialization.NoEncryption()).decode("ascii")
    path = tmp_path / "fcm-service-account.json"
    path.write_text(json.dumps({
        "type": "service_account", "project_id": PROJECT, "private_key_id": "kid-1", "private_key": pem,
        "client_email": "push@schule-test.iam.gserviceaccount.com", "token_uri": FCM_TOKEN_URL,
    }))
    return path, key.public_key()


def _unb64(part: str) -> bytes:
    return base64.urlsafe_b64decode(part + "=" * (-len(part) % 4))


class FakeGoogle:
    """Google OAuth and FCM. `answers` maps an FCM token to (status, body)."""

    def __init__(self, public_key) -> None:
        self.public_key = public_key
        self.answers: dict[str, tuple[int, dict]] = {}
        self.logins = 0
        self.sent: list[dict] = []
        self.auth: list[str] = []

    def handler(self, request: httpx.Request) -> httpx.Response:
        if str(request.url) == FCM_TOKEN_URL:
            form = parse_qs(request.content.decode("ascii"))
            assert form["grant_type"] == ["urn:ietf:params:oauth:grant-type:jwt-bearer"]
            header, claims, signature = form["assertion"][0].split(".")
            self.public_key.verify(_unb64(signature), f"{header}.{claims}".encode("ascii"),
                                   padding.PKCS1v15(), hashes.SHA256())
            assert json.loads(_unb64(header)) == {"alg": "RS256", "typ": "JWT", "kid": "kid-1"}
            data = json.loads(_unb64(claims))
            assert data["scope"] == FCM_SCOPE and data["aud"] == FCM_TOKEN_URL
            assert data["exp"] - data["iat"] == 3600 and data["iat"] > 1_600_000_000  # wall clock, not uptime
            self.logins += 1
            return httpx.Response(200, json={"access_token": f"at-{self.logins}", "expires_in": 3599})
        assert str(request.url) == SEND_URL
        self.auth.append(request.headers["authorization"])
        message = json.loads(request.content)["message"]
        self.sent.append(message)
        status, body = self.answers.get(message["token"], (200, {"name": "projects/x/messages/1"}))
        return httpx.Response(status, json=body)


def fcm_error(status: int, name: str, code: str | None = None) -> tuple[int, dict]:
    details = [{"@type": "type.googleapis.com/google.firebase.fcm.v1.FcmError", "errorCode": code}] if code else []
    return status, {"error": {"code": status, "message": name, "status": name, "details": details}}


@pytest.fixture()
def fcm(tmp_path, account):
    path, public_key = account
    google = FakeGoogle(public_key)
    db = Database(tmp_path / "schule.db")
    sender = FcmSender(db, path, transport=httpx.MockTransport(google.handler))
    return sender, google, db


def tokens(db) -> dict[str, dict]:
    return {r["token"]: dict(r) for r in db.query("SELECT * FROM fcm_tokens")}


# ── Both channels together ───────────────────────────────────────────

class FakeChannel:
    def __init__(self, delivered=0, error=None) -> None:
        self.delivered, self.error, self.calls = delivered, error, []

    async def send(self, title, body, url="/", tag=None):
        self.calls.append((title, body, url, tag))
        if self.error:
            raise self.error
        return self.delivered

    def devices(self):
        return []


def test_multi_pusher_adds_up_both_channels():
    web, android = FakeChannel(2), FakeChannel(1)
    pusher = MultiPusher(web, android)
    assert asyncio.run(pusher.send("T", "B", "/#/heute", tag="x")) == 3
    assert web.calls == android.calls == [("T", "B", "/#/heute", "x")]


def test_multi_pusher_keeps_the_other_channel_when_one_fails():
    pusher = MultiPusher(FakeChannel(2), FakeChannel(error=RuntimeError("kaputt")))
    assert asyncio.run(pusher.send("T", "B")) == 2


def test_devices_of_both_channels_say_their_kind(tmp_path, fcm):
    sender, _, db = fcm
    web = push.Pusher(db, tmp_path, "mailto:test@example.org")
    web.subscribe({"endpoint": "https://push.example/a", "keys": {"p256dh": "k", "auth": "a"}}, "Safari")
    sender.register(TOKEN)
    devices = MultiPusher(web, sender).devices()
    assert sorted(d["kind"] for d in devices) == ["android", "web"]
    assert len(devices) == 2


# ── FCM sender ───────────────────────────────────────────────────────

def test_fcm_sends_data_only_strings_with_high_priority(fcm):
    sender, google, db = fcm
    sender.register(TOKEN)
    sender.register("second-token")
    assert asyncio.run(sender.send("Titel", "Text", "/#/aufgaben", tag=None)) == 2
    assert google.logins == 1  # one access token for all devices
    message = google.sent[0]
    assert set(message) == {"token", "data", "android"}
    assert set(message["data"]) == {"title", "body", "url", "tag", "ts"}
    assert all(isinstance(v, str) for v in message["data"].values())
    assert message["data"]["tag"] == "" and message["data"]["url"] == "/#/aufgaben"
    assert message["android"] == {"priority": "HIGH", "ttl": "21600s"}
    assert google.auth == ["Bearer at-1", "Bearer at-1"]
    stored = tokens(db)[TOKEN]
    assert stored["last_success"] and stored["failures"] == 0


def test_fcm_shortens_a_long_body_below_the_size_limit(fcm):
    sender, google, _ = fcm
    sender.register(TOKEN)
    assert asyncio.run(sender.send("Titel", "ä" * 10_000, "/#/heute", tag="briefing-morning")) == 1
    data = google.sent[0]["data"]
    assert sum(len(k.encode()) + len(v.encode()) for k, v in data.items()) <= 4096
    assert data["body"].startswith("ää") and data["body"].endswith("…") and data["tag"] == "briefing-morning"


@pytest.mark.parametrize("answer", [
    fcm_error(404, "NOT_FOUND", "UNREGISTERED"),
    (404, {}),
])
def test_fcm_deletes_a_dead_token(fcm, answer):
    sender, google, db = fcm
    sender.register(TOKEN)
    sender.register("still-ok")
    google.answers[TOKEN] = answer
    assert asyncio.run(sender.send("T", "B", tag="t")) == 1
    assert list(tokens(db)) == ["still-ok"]


def test_fcm_invalid_argument_keeps_the_token(fcm):
    sender, google, db = fcm
    sender.register(TOKEN)
    google.answers[TOKEN] = fcm_error(400, "INVALID_ARGUMENT", "INVALID_ARGUMENT")
    assert asyncio.run(sender.send("T", "B")) == 0
    assert tokens(db)[TOKEN]["failures"] == 1


def test_fcm_server_error_counts_a_failure_and_keeps_the_token(fcm):
    sender, google, db = fcm
    sender.register(TOKEN)
    google.answers[TOKEN] = fcm_error(500, "INTERNAL")
    assert asyncio.run(sender.send("T", "B")) == 0
    assert asyncio.run(sender.send("T", "B")) == 0
    assert tokens(db)[TOKEN]["failures"] == 2
    del google.answers[TOKEN]
    assert asyncio.run(sender.send("T", "B")) == 1
    assert tokens(db)[TOKEN]["failures"] == 0


def test_fcm_network_error_does_not_raise(fcm):
    sender, google, db = fcm
    sender.register(TOKEN)
    asyncio.run(sender.send("T", "B"))  # get an access token first

    def broken(request):
        raise httpx.ConnectError("offline", request=request)

    sender._transport = httpx.MockTransport(broken)
    assert asyncio.run(sender.send("T", "B")) == 0
    assert tokens(db)[TOKEN]["failures"] == 1


def test_fcm_is_off_without_a_service_account(tmp_path):
    calls = []
    transport = httpx.MockTransport(lambda request: calls.append(request) or httpx.Response(500))
    db = Database(tmp_path / "schule.db")
    for path in (None, "", tmp_path / "fehlt.json"):
        sender = FcmSender(db, path, transport=transport)
        sender.register(TOKEN)  # the token is kept, so it works as soon as the file is there
        assert sender.enabled is False
        assert asyncio.run(sender.send("T", "B")) == 0
    assert calls == [] and list(tokens(db)) == [TOKEN]


def test_fcm_with_a_broken_service_account_file_is_off(tmp_path):
    path = tmp_path / "kaputt.json"
    path.write_text("{nicht json")
    sender = FcmSender(Database(tmp_path / "schule.db"), path)
    sender.register(TOKEN)
    assert sender.enabled is False and asyncio.run(sender.send("T", "B")) == 0


def test_access_token_is_reused_until_shortly_before_expiry(fcm, monkeypatch):
    sender, google, _ = fcm
    sender.register(TOKEN)
    clock = [5.0]  # small uptime: the cache must not depend on a large monotonic value
    monkeypatch.setattr(push.time, "monotonic", lambda: clock[0])
    asyncio.run(sender.send("T", "B"))
    clock[0] += 3000
    asyncio.run(sender.send("T", "B"))
    assert google.logins == 1
    clock[0] += 400  # less than 5 minutes before expiry: get a new token
    asyncio.run(sender.send("T", "B"))
    assert google.logins == 2 and google.auth[-1] == "Bearer at-2"


def test_rejected_access_token_is_renewed_on_the_next_send(fcm):
    sender, google, _ = fcm
    sender.register(TOKEN)
    google.answers[TOKEN] = fcm_error(401, "UNAUTHENTICATED")
    assert asyncio.run(sender.send("T", "B")) == 0
    del google.answers[TOKEN]
    assert asyncio.run(sender.send("T", "B")) == 1
    assert google.logins == 2


@pytest.mark.parametrize("bad", [None, "", "   ", 123, "mit leerzeichen", "x" * 4097, ["token"]])
def test_bad_tokens_are_rejected(fcm, bad):
    sender, _, db = fcm
    with pytest.raises(ValueError):
        sender.register(bad)
    assert tokens(db) == {}


# ── Routes ───────────────────────────────────────────────────────────

def test_owner_registers_and_unregisters_a_token(client):
    http, main = client
    assert http.post("/api/push/fcm/register", json={"token": TOKEN}).status_code == 401
    http.post("/api/login", json={"password": "geheim"})
    answer = http.post("/api/push/fcm/register", json={"token": TOKEN})
    assert answer.status_code == 200 and answer.json() == {"ok": True, "enabled": False}
    assert http.post("/api/push/fcm/register", json={"token": TOKEN}).status_code == 200  # twice is fine
    devices = http.get("/api/push/devices").json()["devices"]
    assert [(d["kind"], d["token"]) for d in devices] == [("android", TOKEN)]
    assert http.get("/api/status").json()["devices"] == 1
    assert http.post("/api/push/fcm/register", json={"token": ""}).status_code == 400
    assert http.post("/api/push/fcm/register", json={}).status_code == 400
    assert http.post("/api/push/fcm/register", json={"token": "x" * 5000}).status_code == 400
    assert http.post("/api/push/fcm/unregister", json={"token": TOKEN}).json() == {"ok": True}
    assert http.get("/api/push/devices").json()["devices"] == []


def test_push_test_route_still_works_with_both_channels(client):
    http, main = client
    http.post("/api/login", json={"password": "geheim"})
    http.post("/api/push/fcm/register", json={"token": TOKEN})
    assert http.post("/api/push/test").json() == {"delivered": 0}  # no service account: channel off


def test_friend_token_goes_to_the_friend_account_and_is_wiped_on_switch_off(ready):
    owner, guest, main, manage, fid, code, http = ready
    assert http.post("/api/push/fcm/register", json={"token": TOKEN}).status_code == 200
    assert [d["kind"] for d in http.get("/api/push/devices").json()["devices"]] == ["android"]
    assert owner.get("/api/push/devices").json()["devices"] == []
    account = main.owner.friends.app_for(main.owner.friends.entry(fid))
    assert list(tokens(account.db)) == [TOKEN] and tokens(main.owner.db) == {}

    assert guest.post(f"/api/friend/{manage}/ui", json={"action": "deactivate"}).json()["ui"] == "off"
    fresh = main.owner.friends.app_for(main.owner.friends.entry(fid))
    assert tokens(fresh.db) == {} and fresh.pusher.devices() == []
