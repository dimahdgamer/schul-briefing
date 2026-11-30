"""Bus-Check: Ist mein Bus pünktlich?

Fragt eine öffentliche HAFAS-REST-Schnittstelle ("transport.rest", Standard `v6.db.transport.rest`)
nach den Abfahrten einer Haltestelle und sucht die Fahrt, die zur gewählten Abfahrtszeit gehört.
Die Adresse lässt sich mit `BUS_API_URL` ändern. Fehler der Schnittstelle führen nie zu einem
Absturz: Der Status ist dann "unknown".
"""

from __future__ import annotations

import logging
import time
from datetime import datetime, timedelta
from typing import Any
from zoneinfo import ZoneInfo

import httpx

log = logging.getLogger(__name__)

DEFAULT_URL = "https://v6.db.transport.rest"
CACHE_SECONDS = 45
LATE_FROM_MINUTES = 3  # ab so vielen Minuten gilt der Bus als verspätet
MATCH_WINDOW_MINUTES = 25  # so weit darf die geplante Abfahrt von der gewünschten abweichen


class BusError(Exception):
    """Die Auskunft ist nicht erreichbar oder antwortet unbrauchbar. Der Text ist für Nutzer gedacht."""


def _parse(value: Any, tz: ZoneInfo) -> datetime | None:
    if not isinstance(value, str) or not value:
        return None
    try:
        return datetime.fromisoformat(value).astimezone(tz)
    except ValueError:
        return None


def pick_departure(
    departures: list[dict[str, Any]], target: datetime, line: str, tz: ZoneInfo
) -> dict[str, Any] | None:
    """Die Abfahrt der gewünschten Linie, deren geplante Zeit der gewünschten am nächsten liegt."""
    wanted = " ".join(line.casefold().split())
    best: tuple[float, dict[str, Any]] | None = None
    for dep in departures:
        if not isinstance(dep, dict):
            continue
        name = " ".join(str((dep.get("line") or {}).get("name") or "").casefold().split())
        if wanted and wanted != name and wanted.replace(" ", "") != name.replace(" ", ""):
            continue
        planned = _parse(dep.get("plannedWhen") or dep.get("when"), tz)
        if planned is None:
            continue
        gap = abs((planned - target).total_seconds()) / 60
        if gap <= MATCH_WINDOW_MINUTES and (best is None or gap < best[0]):
            best = (gap, dep)
    return best[1] if best else None


def describe(dep: dict[str, Any] | None, tz: ZoneInfo) -> dict[str, Any]:
    """Status einer Abfahrt: ontime, late, cancelled oder unknown (keine passende Fahrt gefunden)."""
    if dep is None:
        return {"state": "unknown", "text": "Keine passende Abfahrt gefunden."}
    planned = _parse(dep.get("plannedWhen") or dep.get("when"), tz)
    actual = _parse(dep.get("when"), tz) or planned
    delay = int(round((dep.get("delay") or 0) / 60)) if isinstance(dep.get("delay"), (int, float)) else 0
    if dep.get("delay") is None and planned and actual:
        delay = int(round((actual - planned).total_seconds() / 60))
    line = str((dep.get("line") or {}).get("name") or "").strip()
    direction = str(dep.get("direction") or "").strip()
    info = {
        "line": line,
        "direction": direction,
        "planned": planned.strftime("%H:%M") if planned else "",
        "actual": actual.strftime("%H:%M") if actual else "",
        "delay": delay,
        "platform": str(dep.get("platform") or dep.get("plannedPlatform") or ""),
    }
    if dep.get("cancelled"):
        return {**info, "state": "cancelled", "text": f"{line} um {info['planned']} fällt aus.".replace("  ", " ")}
    if delay >= LATE_FROM_MINUTES:
        return {**info, "state": "late",
                "text": f"{line} um {info['planned']} hat {delay} Min Verspätung (kommt {info['actual']})."}
    return {**info, "state": "ontime", "text": f"{line} um {info['planned']} ist pünktlich."}


class Bus:
    def __init__(self, base_url: str | None, tz: ZoneInfo, demo: bool = False) -> None:
        self.base = (base_url or DEFAULT_URL).rstrip("/")
        self.tz = tz
        self.demo = demo
        self._cache: dict[tuple[str, str], tuple[float, list[dict[str, Any]]]] = {}

    async def _get(self, path: str, params: dict[str, Any]) -> Any:
        try:
            async with httpx.AsyncClient(timeout=10, headers={"User-Agent": "schul-briefing"}) as client:
                response = await client.get(self.base + path, params=params)
            response.raise_for_status()
            return response.json()
        except (httpx.HTTPError, ValueError) as exc:
            log.warning("Bus-Auskunft nicht erreichbar: %s", exc)
            raise BusError("Die Fahrplanauskunft ist gerade nicht erreichbar.") from exc

    async def search(self, query: str) -> list[dict[str, str]]:
        query = " ".join(query.split())[:60]
        if len(query) < 2:
            return []
        if self.demo:
            return [{"id": "demo-1", "name": "Demo Schulzentrum"}]
        data = await self._get("/locations", {"query": query, "results": 8, "stops": "true",
                                              "addresses": "false", "poi": "false"})
        out = []
        for item in data if isinstance(data, list) else []:
            if isinstance(item, dict) and item.get("type") in ("stop", "station") and item.get("id"):
                out.append({"id": str(item["id"]), "name": str(item.get("name") or item["id"])})
        return out

    async def departures(self, stop_id: str, target: datetime) -> list[dict[str, Any]]:
        key = (stop_id, target.strftime("%Y-%m-%dT%H:%M"))
        cached = self._cache.get(key)
        if cached and time.monotonic() - cached[0] < CACHE_SECONDS:
            return cached[1]
        start = target - timedelta(minutes=MATCH_WINDOW_MINUTES)
        data = await self._get(f"/stops/{stop_id}/departures", {
            "when": start.isoformat(), "duration": 2 * MATCH_WINDOW_MINUTES + 10, "results": 60,
            "remarks": "false", "language": "de",
        })
        items = data.get("departures") if isinstance(data, dict) else data
        items = [d for d in items or [] if isinstance(d, dict)]
        self._cache = {k: v for k, v in self._cache.items() if time.monotonic() - v[0] < CACHE_SECONDS}
        self._cache[key] = (time.monotonic(), items)
        return items

    async def status(self, stop_id: str, line: str, target: datetime) -> dict[str, Any]:
        """Status der Abfahrt um `target`. Fehler der Auskunft kommen als state "error"."""
        if self.demo:
            planned = target.strftime("%H:%M")
            actual = (target + timedelta(minutes=4)).strftime("%H:%M")
            return {"state": "late", "line": line or "Bus 7", "direction": "Schule", "planned": planned,
                    "actual": actual, "delay": 4, "platform": "",
                    "text": f"{line or 'Bus 7'} um {planned} hat 4 Min Verspätung (kommt {actual})."}
        try:
            departures = await self.departures(stop_id, target)
        except BusError as exc:
            return {"state": "error", "text": str(exc)}
        return describe(pick_departure(departures, target, line, self.tz), self.tz)
