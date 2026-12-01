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
    result = asyncio.run(client.status("de:05158:18213", "7", at("07:10")))
    assert result["state"] == "error"


def test_old_stop_id_asks_to_choose_again():
    import asyncio

    result = asyncio.run(bus.Bus("http://127.0.0.1:9", TZ).status("8000085", "7", at("07:10")))
    assert result["state"] == "error" and "neu wählen" in result["text"]


def efa_event(planned, estimated=None, number="759", status=("MONITORED",), cancelled=None):
    event = {
        "departureTimePlanned": planned,
        "realtimeStatus": list(status),
        "location": {"properties": {"platformName": "4"}},
        "transportation": {"name": f"Niederflurbus {number}", "number": number, "disassembledName": number,
                           "destination": {"name": "Ratingen Ost S"}},
    }
    if estimated:
        event["departureTimeEstimated"] = estimated
    if cancelled is not None:
        event["isCancelled"] = cancelled
    return event


def test_efa_event_is_converted():
    dep = bus._efa_departure(efa_event("2026-10-06T05:10:00Z", "2026-10-06T05:16:00Z"))
    assert dep["line"]["name"] == "759" and dep["direction"] == "Ratingen Ost S" and dep["platform"] == "4"
    info = bus.describe(dep, TZ)
    assert (info["state"], info["planned"], info["actual"], info["delay"]) == ("late", "07:10", "07:16", 6)


def test_efa_event_without_realtime_counts_as_planned():
    info = bus.describe(bus._efa_departure(efa_event("2026-10-06T05:10:00Z", status=())), TZ)
    assert info["state"] == "ontime" and info["actual"] == "07:10"


def test_efa_cancelled_trip():
    by_status = bus._efa_departure(efa_event("2026-10-06T05:10:00Z", status=("MONITORED", "TRIP_CANCELLED")))
    by_flag = bus._efa_departure(efa_event("2026-10-06T05:10:00Z", cancelled=True))
    assert bus.describe(by_status, TZ)["state"] == bus.describe(by_flag, TZ)["state"] == "cancelled"


def test_line_names_match_with_or_without_prefix():
    deps = [bus._efa_departure(efa_event("2026-10-06T05:10:00Z", number="759")),
            bus._efa_departure(efa_event("2026-10-06T05:10:00Z", number="O15"))]
    assert bus.pick_departure(deps, at("07:10"), "Bus 759", TZ)["line"]["name"] == "759"
    assert bus.pick_departure(deps, at("07:10"), "o15", TZ)["line"]["name"] == "O15"
    assert bus.pick_departure(deps, at("07:10"), "75", TZ) is None


def test_choices_lists_planned_departures_in_window():
    import asyncio

    client = bus.Bus("http://127.0.0.1:9", TZ)

    async def fake(_stop, _start):
        return [bus._efa_departure(efa_event("2026-10-06T06:50:00Z", "2026-10-06T06:58:00Z", number="759")),
                bus._efa_departure(efa_event("2026-10-06T07:30:00Z", number="O15")),
                bus._efa_departure(efa_event("2026-10-06T08:00:00Z", number="771"))]

    client._departures_from = fake
    items = asyncio.run(client.choices("de:05158:19259", at("08:15"), at("09:40")))
    assert [(i["time"], i["line"]) for i in items] == [("08:50", "759"), ("09:30", "O15")]


def test_direction_picks_the_right_way():
    deps = [bus._efa_departure(efa_event("2026-10-06T05:08:00Z", number="751")),
            bus._efa_departure(efa_event("2026-10-06T05:12:00Z", number="751"))]
    deps[1]["direction"] = "D-Angermund S"
    assert bus.pick_departure(deps, at("07:11"), "751", TZ)["direction"] == "D-Angermund S"
    assert bus.pick_departure(deps, at("07:11"), "751", TZ, "Ratingen Ost S")["plannedWhen"].startswith("2026-10-06T05:08")
