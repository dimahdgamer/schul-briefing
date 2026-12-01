"""Bus-Check: Ist mein Bus pünktlich?

Fragt die öffentliche EFA-Auskunft des VRR (Standard `https://efa.vrr.de/standard`, Format rapidJSON)
nach den Abfahrten einer Haltestelle und sucht die Fahrt, die zur gewählten Abfahrtszeit gehört.
Die Adresse lässt sich mit `BUS_API_URL` ändern. Die EFA-Abfahrten werden in ein einfaches Format
umgewandelt (`line.name`, `plannedWhen`, `when`, `direction`, `platform`, `cancelled`).
Fehler der Schnittstelle führen nie zu einem Absturz: Der Status ist dann "error" oder "unknown".
"""

from __future__ import annotations

import logging
import time
from datetime import date, datetime, timedelta
from typing import Any
from zoneinfo import ZoneInfo

import httpx

log = logging.getLogger(__name__)

DEFAULT_URL = "https://efa.vrr.de/standard"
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


_LINE_PREFIXES = ("niederflurbus", "schnellbus", "bus", "linie", "tram", "strab", "niederflurstrab", "stadtbahn",
                  "u-bahn", "s-bahn")


def _line_key(line: str) -> str:
    """Vergleichsform einer Linie: "Bus 759", "Linie 759" und "759" sind gleich."""
    key = " ".join(line.casefold().split())
    for prefix in _LINE_PREFIXES:
        if key.startswith(prefix + " "):
            key = key[len(prefix) + 1:]
            break
    return key.replace(" ", "")


def _efa_departure(event: dict[str, Any]) -> dict[str, Any]:
    """Eine EFA-Abfahrt (stopEvent) im einfachen Format."""
    transport = event.get("transportation") or {}
    location = event.get("location") or {}
    props = location.get("properties") or {}
    status = event.get("realtimeStatus") or []
    planned = event.get("departureTimePlanned")
    return {
        "line": {"name": str(transport.get("disassembledName") or transport.get("number") or transport.get("name") or "")},
        "plannedWhen": planned,
        "when": event.get("departureTimeEstimated") or planned,
        "delay": None,
        "direction": str((transport.get("destination") or {}).get("name") or ""),
        "platform": str(props.get("platformName") or props.get("platform") or ""),
        "cancelled": bool(event.get("isCancelled")) or "TRIP_CANCELLED" in status,
    }


def pick_departure(
    departures: list[dict[str, Any]], target: datetime, line: str, tz: ZoneInfo, direction: str = ""
) -> dict[str, Any] | None:
    """Die Abfahrt der gewünschten Linie (und Richtung, falls angegeben), deren geplante Zeit der gewünschten
    am nächsten liegt."""
    wanted = _line_key(line)
    toward = " ".join(direction.casefold().split())
    best: tuple[float, dict[str, Any]] | None = None
    for dep in departures:
        if not isinstance(dep, dict):
            continue
        if wanted and wanted != _line_key(str((dep.get("line") or {}).get("name") or "")):
            continue
        if toward and toward != " ".join(str(dep.get("direction") or "").casefold().split()):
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
        data = await self._get("/XML_STOPFINDER_REQUEST", {
            "outputFormat": "rapidJSON", "type_sf": "any", "name_sf": query, "anyObjFilter_sf": 2,
            "anyMaxSizeHitList": 8, "language": "de",
        })
        items = data.get("locations") if isinstance(data, dict) else None
        stops = [i for i in items or [] if isinstance(i, dict) and i.get("type") == "stop" and i.get("id")]
        stops.sort(key=lambda i: -(i.get("matchQuality") or 0))
        return [{"id": str(i["id"]), "name": str(i.get("name") or i["id"])} for i in stops[:8]]

    async def departures(self, stop_id: str, target: datetime) -> list[dict[str, Any]]:
        return await self._departures_from(stop_id, target - timedelta(minutes=MATCH_WINDOW_MINUTES))

    async def choices(self, stop_id: str, start: datetime, end: datetime) -> list[dict[str, str]]:
        """Planmäßige Abfahrten zwischen `start` und `end`, zum Auswählen einer Verbindung."""
        if self.demo:
            first = start + timedelta(minutes=20)
            return [{"time": (first + timedelta(minutes=m)).strftime("%H:%M"), "line": line, "direction": "Schule",
                     "platform": ""} for m, line in ((0, "7"), (15, "SB 15"), (30, "7"))]
        out = []
        for dep in await self._departures_from(stop_id, start):
            planned = _parse(dep.get("plannedWhen"), self.tz)
            if planned is None or not start <= planned <= end or not dep["line"]["name"]:
                continue
            out.append({"time": planned.strftime("%H:%M"), "line": dep["line"]["name"],
                        "direction": dep["direction"], "platform": dep["platform"]})
        return out

    async def _departures_from(self, stop_id: str, start: datetime) -> list[dict[str, Any]]:
        start = start.astimezone(self.tz)
        key = (stop_id, start.strftime("%Y-%m-%dT%H:%M"))
        cached = self._cache.get(key)
        if cached and time.monotonic() - cached[0] < CACHE_SECONDS:
            return cached[1]
        data = await self._get("/XML_DM_REQUEST", {
            "outputFormat": "rapidJSON", "type_dm": "stop", "name_dm": stop_id, "mode": "direct",
            "useRealtime": 1, "limit": 80, "itdDate": start.strftime("%Y%m%d"), "itdTime": start.strftime("%H%M"),
            "itdTripDateTimeDepArr": "dep", "language": "de",
        })
        events = data.get("stopEvents") if isinstance(data, dict) else None
        items = [_efa_departure(e) for e in events or [] if isinstance(e, dict)]
        self._cache = {k: v for k, v in self._cache.items() if time.monotonic() - v[0] < CACHE_SECONDS}
        self._cache[key] = (time.monotonic(), items)
        return items

    async def status(self, stop_id: str, line: str, target: datetime, direction: str = "") -> dict[str, Any]:
        """Status der Abfahrt um `target`. Fehler der Auskunft kommen als state "error"."""
        if self.demo:
            planned = target.strftime("%H:%M")
            actual = (target + timedelta(minutes=4)).strftime("%H:%M")
            return {"state": "late", "line": line or "Bus 7", "direction": "Schule", "planned": planned,
                    "actual": actual, "delay": 4, "platform": "",
                    "text": f"{line or 'Bus 7'} um {planned} hat 4 Min Verspätung (kommt {actual})."}
        if not stop_id.startswith("de:"):
            # Haltestellen-Nummern der früheren DB-Auskunft kennt die VRR-Auskunft nicht.
            return {"state": "error", "text": "Bitte die Haltestelle in den Einstellungen neu wählen."}
        try:
            departures = await self.departures(stop_id, target)
        except BusError as exc:
            return {"state": "error", "text": str(exc)}
        return describe(pick_departure(departures, target, line, self.tz, direction), self.tz)

    # ── Verbindungen mit Umstieg ─────────────────────────────────────

    async def journeys(self, origin: str, destination: str, arrive_by: datetime) -> list[dict[str, Any]]:
        """Verbindungen von `origin` nach `destination`, die bis `arrive_by` ankommen (EFA-Fahrtenplanung)."""
        if self.demo:
            first = arrive_by - timedelta(minutes=40)
            return [_demo_journey(first + timedelta(minutes=m)) for m in (0, 15)]
        arrive_by = arrive_by.astimezone(self.tz)
        found: list[Any] = []
        # Eine Anfrage liefert nur wenige Verbindungen: eine zweite mit 30 Minuten früherer Ankunft gibt mehr Auswahl
        for latest in (arrive_by, arrive_by - timedelta(minutes=30)):
            data = await self._get("/XML_TRIP_REQUEST2", {
                "outputFormat": "rapidJSON", "type_origin": "any", "name_origin": origin,
                "type_destination": "any", "name_destination": destination,
                "itdDate": latest.strftime("%Y%m%d"), "itdTime": latest.strftime("%H%M"),
                "itdTripDateTimeDepArr": "arr", "calcNumberOfTrips": 6, "useRealtime": 1, "language": "de",
            })
            found += (data.get("journeys") if isinstance(data, dict) else None) or []
        out = []
        for journey in found:
            if not isinstance(journey, dict):
                continue
            legs = [leg for leg in (_efa_leg(l, self.tz) for l in journey.get("legs") or [] if isinstance(l, dict)) if leg]
            if not legs or legs[-1]["arr_at"] > arrive_by:
                continue
            for leg in legs:
                leg.pop("arr_at")
            out.append({"time": legs[0]["dep"], "arrival": legs[-1]["arr"], "changes": len(legs) - 1, "legs": legs})
        unique = {tuple((l["line"], l["dep"]) for l in j["legs"]): j for j in out}
        return sorted(unique.values(), key=lambda j: (j["time"], j["arrival"]))

    async def journey_status(self, legs: list[dict[str, Any]], day: date) -> dict[str, Any]:
        """Status einer gespeicherten Verbindung: jede Fahrt einzeln prüfen, dazu jeden Umstieg."""
        if self.demo:
            return {"state": "ontime", "line": legs[0]["line"], "planned": legs[0]["dep"], "actual": legs[0]["dep"],
                    "delay": 0, "direction": legs[0]["direction"], "platform": "",
                    "text": f"{legs[0]['line']} um {legs[0]['dep']} ist pünktlich, alle Anschlüsse klappen."}
        infos = []
        for leg in legs:
            planned = _at(day, leg["dep"], self.tz)
            try:
                departures = await self.departures(leg["from_id"], planned)
            except BusError as exc:
                return {"state": "error", "text": str(exc)}
            dep = pick_departure(departures, planned, leg["line"], self.tz, leg.get("direction", "")) \
                or pick_departure(departures, planned, leg["line"], self.tz)
            infos.append(describe(dep, self.tz))
        first = infos[0]
        base = {key: first.get(key, "") for key in ("line", "direction", "planned", "actual", "platform")}
        base["delay"] = first.get("delay", 0)
        for leg, info in zip(legs, infos):
            if info["state"] == "cancelled":
                return {**base, "state": "cancelled", "text": f"{leg['line']} um {leg['dep']} ab {leg['from_name']} fällt aus."}
        for leg, info in zip(legs, infos):
            if info["state"] == "unknown":
                return {**base, "state": "unknown",
                        "text": f"Keine Daten zu {leg['line']} um {leg['dep']} ab {leg['from_name']}."}
        # Umstiege: kommt die Fahrt vorher (mit ihrer Verspätung) an, bevor die nächste (mit ihrer) abfährt?
        for i in range(len(legs) - 1):
            arrival = _at(day, legs[i]["arr"], self.tz) + timedelta(minutes=infos[i]["delay"])
            departure = _at(day, legs[i + 1]["dep"], self.tz) + timedelta(minutes=infos[i + 1]["delay"])
            if arrival > departure:
                nxt = legs[i + 1]
                return {**base, "state": "missed",
                        "text": f"Anschluss in {nxt['from_name']} wird verpasst: {legs[i]['line']} kommt um "
                                f"{arrival.strftime('%H:%M')} an, {nxt['line']} fährt um {departure.strftime('%H:%M')}."}
        changes = ", ".join(f"in {legs[i + 1]['from_name']} {legs[i + 1]['line']} um {legs[i + 1]['dep']}"
                            for i in range(len(legs) - 1))
        tail = f" Umstieg klappt ({changes})." if changes else ""
        late = [(leg, info) for leg, info in zip(legs, infos) if info["delay"] >= LATE_FROM_MINUTES]
        if late:
            leg, info = max(late, key=lambda pair: pair[1]["delay"])
            return {**base, "state": "late", "line": leg["line"], "planned": leg["dep"], "actual": info["actual"],
                    "delay": info["delay"],
                    "text": f"{leg['line']} um {leg['dep']} hat {info['delay']} Min Verspätung (kommt {info['actual']})."
                            + tail}
        return {**base, "state": "ontime", "text": f"{legs[0]['line']} um {legs[0]['dep']} ist pünktlich." + tail}


def _at(day: date, hhmm: str, tz: ZoneInfo) -> datetime:
    hour, minute = map(int, hhmm.split(":"))
    return datetime(day.year, day.month, day.day, hour, minute, tzinfo=tz)


def _stop_id(point: dict[str, Any]) -> str:
    """Haltestellen-ID eines Halts in einer Verbindung (der Steig gehört zu seiner Haltestelle)."""
    parent = point.get("parent") or {}
    if parent.get("type") == "stop" and parent.get("id"):
        return str(parent["id"])
    return ":".join(str(point.get("id") or "").split(":")[:3])


def _efa_leg(leg: dict[str, Any], tz: ZoneInfo) -> dict[str, Any] | None:
    """Eine Fahrt einer EFA-Verbindung. Fußwege (ohne Linie) fallen weg."""
    transport = leg.get("transportation") or {}
    line = str(transport.get("disassembledName") or transport.get("number") or "").strip()
    origin, destination = leg.get("origin") or {}, leg.get("destination") or {}
    dep = _parse(origin.get("departureTimePlanned"), tz)
    arr = _parse(destination.get("arrivalTimePlanned"), tz)
    if not line or dep is None or arr is None or (transport.get("product") or {}).get("class") in (97, 98, 99, 100):
        return None
    return {
        "line": line,
        "direction": str((transport.get("destination") or {}).get("name") or ""),
        "from_id": _stop_id(origin),
        "from_name": str(origin.get("name") or ""),
        "dep": dep.strftime("%H:%M"),
        "to_name": str(destination.get("name") or ""),
        "arr": arr.strftime("%H:%M"),
        "arr_at": arr,
    }


def _demo_journey(start: datetime) -> dict[str, Any]:
    change = start + timedelta(minutes=12)
    legs = [
        {"line": "7", "direction": "Umsteigepunkt", "from_id": "demo-1", "from_name": "Demo Schulzentrum",
         "dep": start.strftime("%H:%M"), "to_name": "Demo Umstieg", "arr": (change - timedelta(minutes=4)).strftime("%H:%M")},
        {"line": "SB 15", "direction": "Schule", "from_id": "demo-2", "from_name": "Demo Umstieg",
         "dep": change.strftime("%H:%M"), "to_name": "Demo Ziel", "arr": (change + timedelta(minutes=15)).strftime("%H:%M")},
    ]
    return {"time": legs[0]["dep"], "arrival": legs[-1]["arr"], "changes": 1, "legs": legs}
