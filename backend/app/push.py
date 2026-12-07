"""Web Push (VAPID) and Firebase Cloud Messaging (FCM) to all registered devices."""

from __future__ import annotations

import asyncio
import base64
import json
import logging
import re
import time
from pathlib import Path
from typing import Any

import httpx
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import ec, padding, rsa
from pywebpush import WebPushException, webpush

from .db import Database, now_iso

log = logging.getLogger(__name__)


def _b64url(data: bytes) -> str:
    return base64.urlsafe_b64encode(data).rstrip(b"=").decode("ascii")


class Pusher:
    def __init__(self, db: Database, data_dir: Path, subject: str) -> None:
        self.db = db
        self.subject = subject
        self.key_path = data_dir / "vapid_private.pem"
        if not self.key_path.exists():
            key = ec.generate_private_key(ec.SECP256R1())
            self.key_path.write_bytes(
                key.private_bytes(
                    serialization.Encoding.PEM,
                    serialization.PrivateFormat.PKCS8,
                    serialization.NoEncryption(),
                )
            )
            log.info("Neue VAPID-Schlüssel erzeugt")
        private_key = serialization.load_pem_private_key(self.key_path.read_bytes(), password=None)
        self.public_key = _b64url(
            private_key.public_key().public_bytes(
                serialization.Encoding.X962, serialization.PublicFormat.UncompressedPoint
            )
        )

    # ── Abos ─────────────────────────────────────────────────────────

    def subscribe(self, subscription: dict[str, Any], user_agent: str | None) -> None:
        keys = subscription.get("keys") or {}
        endpoint = subscription.get("endpoint")
        if not endpoint or not keys.get("p256dh") or not keys.get("auth"):
            raise ValueError("Ungültiges Push-Abo")
        self.db.execute(
            "INSERT INTO push_subscriptions(endpoint, p256dh, auth, user_agent, created_at) "
            "VALUES(?, ?, ?, ?, ?) ON CONFLICT(endpoint) DO UPDATE SET "
            "p256dh = excluded.p256dh, auth = excluded.auth, user_agent = excluded.user_agent, failures = 0",
            (endpoint, keys["p256dh"], keys["auth"], (user_agent or "")[:200], now_iso()),
        )

    def unsubscribe(self, endpoint: str) -> None:
        self.db.execute("DELETE FROM push_subscriptions WHERE endpoint = ?", (endpoint,))

    def devices(self) -> list[dict[str, Any]]:
        rows = self.db.query(
            "SELECT endpoint, user_agent, created_at, last_success, failures FROM push_subscriptions ORDER BY created_at"
        )
        return [{**dict(r), "kind": "web"} for r in rows]

    # ── Senden ───────────────────────────────────────────────────────

    async def send(self, title: str, body: str, url: str = "/", tag: str | None = None) -> int:
        """Schickt an alle Geräte, gibt die Anzahl erfolgreicher Zustellungen zurück."""
        rows = self.db.query("SELECT endpoint, p256dh, auth FROM push_subscriptions")
        if not rows:
            return 0
        payload = json.dumps(
            {"title": title, "body": body, "url": url, "tag": tag, "ts": now_iso()}, ensure_ascii=False
        )
        results = await asyncio.gather(
            *(asyncio.to_thread(self._send_one, dict(row), payload) for row in rows)
        )
        return sum(1 for ok in results if ok)

    def _send_one(self, row: dict[str, Any], payload: str) -> bool:
        subscription = {"endpoint": row["endpoint"], "keys": {"p256dh": row["p256dh"], "auth": row["auth"]}}
        try:
            webpush(
                subscription_info=subscription,
                data=payload,
                vapid_private_key=str(self.key_path),
                vapid_claims={"sub": self.subject},
                ttl=6 * 3600,
                headers={"Urgency": "high"},
                timeout=15,
            )
        except WebPushException as exc:
            status = exc.response.status_code if exc.response is not None else 0
            if status in (404, 410):
                log.info("Push-Abo abgelaufen, entferne %s…", row["endpoint"][:60])
                self.unsubscribe(row["endpoint"])
            else:
                log.warning("Push fehlgeschlagen (%s): %s", status, exc)
                self.db.execute(
                    "UPDATE push_subscriptions SET failures = failures + 1 WHERE endpoint = ?", (row["endpoint"],)
                )
            return False
        except Exception as exc:
            log.warning("Push fehlgeschlagen: %s", exc)
            return False
        self.db.execute(
            "UPDATE push_subscriptions SET last_success = ?, failures = 0 WHERE endpoint = ?",
            (now_iso(), row["endpoint"]),
        )
        return True


# ── FCM (Android app) ────────────────────────────────────────────────

FCM_SCOPE = "https://www.googleapis.com/auth/firebase.messaging"
FCM_TOKEN_URL = "https://oauth2.googleapis.com/token"
FCM_SEND_URL = "https://fcm.googleapis.com/v1/projects/{project}/messages:send"
FCM_TOKEN_MAX = 4096
FCM_DATA_MAX = 3800  # bytes; FCM allows 4096 for keys and values together
_FCM_TOKEN_RE = re.compile(r"^[\x21-\x7e]+$")  # printable ASCII, no spaces
# INVALID_ARGUMENT is not here: FCM also sends it for a bad request, and then all tokens would go.
_FCM_DROP = {"UNREGISTERED", "NOT_FOUND"}
_warned: set[str] = set()  # one warning per process for a bad service-account file


def _warn_once(key: str, message: str, *args: Any) -> None:
    if key not in _warned:
        _warned.add(key)
        log.warning(message, *args)


def check_fcm_token(token: Any) -> str:
    """Return the token, or raise ValueError if it is not a usable FCM token."""
    if not isinstance(token, str):
        raise ValueError("Ungültiges FCM-Token")
    token = token.strip()
    if not token or len(token) > FCM_TOKEN_MAX or not _FCM_TOKEN_RE.match(token):
        raise ValueError("Ungültiges FCM-Token")
    return token


class FcmSender:
    """Sends data-only messages through FCM HTTP v1 to the Android app.

    The channel is off when no service-account file is set or the file is not there."""

    def __init__(self, db: Database, service_account: str | Path | None,
                 transport: httpx.AsyncBaseTransport | None = None) -> None:
        self.db = db
        self.path = Path(service_account) if service_account else None
        self._transport = transport
        self._account: dict[str, Any] | None = None
        self._key: rsa.RSAPrivateKey | None = None
        self._token: str | None = None
        self._token_until: float | None = None  # time.monotonic() value; None means no token

    # ── Tokens ───────────────────────────────────────────────────────

    def register(self, token: Any) -> None:
        token = check_fcm_token(token)
        self.db.execute(
            "INSERT INTO fcm_tokens(token, created_at) VALUES(?, ?) "
            "ON CONFLICT(token) DO UPDATE SET failures = 0",
            (token, now_iso()),
        )

    def unregister(self, token: Any) -> None:
        self.db.execute("DELETE FROM fcm_tokens WHERE token = ?", (check_fcm_token(token),))

    def devices(self) -> list[dict[str, Any]]:
        rows = self.db.query("SELECT token, created_at, last_success, failures FROM fcm_tokens ORDER BY created_at")
        return [{**dict(r), "kind": "android"} for r in rows]

    # ── Service account and access token ─────────────────────────────

    @property
    def enabled(self) -> bool:
        return self._load_account() is not None

    def _load_account(self) -> dict[str, Any] | None:
        if self._account is not None:
            return self._account
        if self.path is None or not self.path.is_file():
            return None  # channel is off; check again on the next send
        try:
            account = json.loads(self.path.read_text(encoding="utf-8"))
            key = serialization.load_pem_private_key(account["private_key"].encode("utf-8"), password=None)
            if not isinstance(key, rsa.RSAPrivateKey) or not account["client_email"] or not account["project_id"]:
                raise ValueError("no RSA key, client_email or project_id")
        except (OSError, ValueError, KeyError, TypeError, AttributeError) as exc:
            _warn_once(str(self.path), "FCM-Service-Account %s ist nicht lesbar: %s", self.path, exc)
            return None
        self._account, self._key = account, key
        return account

    def _assertion(self, account: dict[str, Any]) -> str:
        """Make the RS256 JWT that Google exchanges for an access token."""
        assert self._key is not None
        now = int(time.time())  # wall clock: Google checks iat and exp
        header = {"alg": "RS256", "typ": "JWT"}
        if account.get("private_key_id"):
            header["kid"] = account["private_key_id"]
        claims = {"iss": account["client_email"], "scope": FCM_SCOPE, "aud": FCM_TOKEN_URL,
                  "iat": now, "exp": now + 3600}
        signing_input = ".".join(
            _b64url(json.dumps(part, separators=(",", ":")).encode("utf-8")) for part in (header, claims)
        )
        signature = self._key.sign(signing_input.encode("ascii"), padding.PKCS1v15(), hashes.SHA256())
        return f"{signing_input}.{_b64url(signature)}"

    async def _access_token(self, client: httpx.AsyncClient, account: dict[str, Any]) -> str:
        if self._token is not None and self._token_until is not None and time.monotonic() < self._token_until:
            return self._token
        response = await client.post(FCM_TOKEN_URL, data={
            "grant_type": "urn:ietf:params:oauth:grant-type:jwt-bearer",
            "assertion": self._assertion(account),
        })
        response.raise_for_status()
        data = response.json()
        lifetime = int(data.get("expires_in") or 3600)
        self._token = str(data["access_token"])
        self._token_until = time.monotonic() + max(lifetime - 300, 60)  # renew 5 minutes before expiry
        return self._token

    # ── Send ─────────────────────────────────────────────────────────

    async def send(self, title: str, body: str, url: str = "/", tag: str | None = None) -> int:
        """Send to all Android devices. Return the number of devices that got the message."""
        rows = self.db.query("SELECT token FROM fcm_tokens")
        if not rows:
            return 0
        account = self._load_account()
        if account is None:
            return 0
        # FCM accepts only string values in "data". A non-string value gives INVALID_ARGUMENT.
        data = {"title": title, "body": body, "url": url, "tag": tag, "ts": now_iso()}
        data = {key: "" if value is None else str(value) for key, value in data.items()}
        data["body"] = _fit_body(data)
        async with httpx.AsyncClient(transport=self._transport, timeout=15) as client:
            try:
                access = await self._access_token(client, account)
            except (httpx.HTTPError, ValueError, KeyError) as exc:
                log.warning("FCM-Anmeldung fehlgeschlagen: %s", exc)
                return 0
            send_url = FCM_SEND_URL.format(project=account["project_id"])
            results = await asyncio.gather(
                *(self._send_one(client, send_url, access, row["token"], data) for row in rows)
            )
        return sum(1 for ok in results if ok)

    async def _send_one(self, client: httpx.AsyncClient, send_url: str, access: str,
                        token: str, data: dict[str, str]) -> bool:
        message = {"message": {"token": token, "data": data,
                               "android": {"priority": "HIGH", "ttl": "21600s"}}}
        try:
            response = await client.post(send_url, json=message, headers={"Authorization": f"Bearer {access}"})
        except httpx.HTTPError as exc:
            log.warning("FCM fehlgeschlagen: %s", exc)
            self._count_failure(token)
            return False
        if response.status_code == 200:
            self.db.execute(
                "UPDATE fcm_tokens SET last_success = ?, failures = 0 WHERE token = ?", (now_iso(), token)
            )
            return True
        codes = _fcm_error_codes(response)
        if response.status_code == 404 or codes & _FCM_DROP:
            log.info("FCM-Token ungültig (%s), entferne %s…", ",".join(sorted(codes)) or 404, token[:20])
            self.db.execute("DELETE FROM fcm_tokens WHERE token = ?", (token,))
            return False
        if response.status_code == 401:
            self._token = self._token_until = None  # get a new access token on the next send
        log.warning("FCM fehlgeschlagen (%s): %s", response.status_code, response.text[:200])
        self._count_failure(token)
        return False

    def _count_failure(self, token: str) -> None:
        self.db.execute("UPDATE fcm_tokens SET failures = failures + 1 WHERE token = ?", (token,))


def _fit_body(data: dict[str, str]) -> str:
    """Shorten the body so that all data stays below the FCM limit of 4096 bytes.

    A message above the limit gives INVALID_ARGUMENT, and then no device gets it."""
    size = sum(len(k.encode("utf-8")) + len(v.encode("utf-8")) for k, v in data.items())
    body = data["body"]
    if size <= FCM_DATA_MAX:
        return body
    room = max(len(body.encode("utf-8")) - (size - FCM_DATA_MAX) - 3, 0)
    return body.encode("utf-8")[:room].decode("utf-8", "ignore") + "…"


def _fcm_error_codes(response: httpx.Response) -> set[str]:
    """Collect error.status and every details[].errorCode from an FCM error body."""
    try:
        error = response.json().get("error") or {}
    except (ValueError, AttributeError):
        return set()
    if not isinstance(error, dict):
        return set()
    codes = {str(error["status"])} if error.get("status") else set()
    for detail in error.get("details") or []:
        if isinstance(detail, dict) and detail.get("errorCode"):
            codes.add(str(detail["errorCode"]))
    return codes


# ── Both channels together ───────────────────────────────────────────

class MultiPusher:
    """Sends through Web Push and FCM together. Callers use it like a single pusher."""

    def __init__(self, web: Pusher, fcm: FcmSender) -> None:
        self.web = web
        self.fcm = fcm

    @property
    def public_key(self) -> str:
        return self.web.public_key

    def subscribe(self, subscription: dict[str, Any], user_agent: str | None) -> None:
        self.web.subscribe(subscription, user_agent)

    def unsubscribe(self, endpoint: str) -> None:
        self.web.unsubscribe(endpoint)

    def devices(self) -> list[dict[str, Any]]:
        return sorted(self.web.devices() + self.fcm.devices(), key=lambda d: d.get("created_at") or "")

    async def send(self, title: str, body: str, url: str = "/", tag: str | None = None) -> int:
        """Send through all channels. Return the sum of the delivered counts."""
        results = await asyncio.gather(
            self.web.send(title, body, url, tag=tag), self.fcm.send(title, body, url, tag=tag),
            return_exceptions=True,
        )
        delivered = 0
        for result in results:
            if isinstance(result, asyncio.CancelledError):
                raise result
            if isinstance(result, BaseException):
                log.warning("Push-Kanal fehlgeschlagen: %s", result)
            else:
                delivered += result
        return delivered
