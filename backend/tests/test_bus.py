from datetime import datetime
from zoneinfo import ZoneInfo

from app import bus

TZ = ZoneInfo("Europe/Berlin")


def dep(planned, when=None, delay=0, line="7", cancelled=False):
    return {"plannedWhen": planned, "when": when if when is not None else planned, "delay": delay,
            "line": {"name": line}, "direction": "Schule", "cancelled": cancelled}


def at(hhmm):
    h, m = map(int, hhmm.split(":"))
    return datetime(2026, 10, 6, h, m, tzinfo=TZ)


def test_picks_closest_departure_of_line():
    deps = [dep("2026-10-06T07:00:00+02:00"), dep("2026-10-06T07:12:00+02:00"), dep("2026-10-06T07:10:00+02:00", line="9")]
    picked = bus.pick_departure(deps, at("07:10"), "7", TZ)
    assert picked["plannedWhen"].startswith("2026-10-06T07:12")


def test_describe_states():
    ok = bus.describe(dep("2026-10-06T07:10:00+02:00"), TZ)
    late = bus.describe(dep("2026-10-06T07:10:00+02:00", "2026-10-06T07:16:00+02:00", 360), TZ)
    gone = bus.describe(dep("2026-10-06T07:10:00+02:00", cancelled=True), TZ)
    assert (ok["state"], late["state"], gone["state"]) == ("ontime", "late", "cancelled")
    assert late["delay"] == 6 and late["actual"] == "07:16"
    assert bus.describe(None, TZ)["state"] == "unknown"


def test_small_delay_counts_as_on_time():
    assert bus.describe(dep("2026-10-06T07:10:00+02:00", "2026-10-06T07:12:00+02:00", 120), TZ)["state"] == "ontime"


def test_unreachable_service_gives_error_state():
    import asyncio

    client = bus.Bus("http://127.0.0.1:9", TZ)
    result = asyncio.run(client.status("123", "7", at("07:10")))
    assert result["state"] == "error"
