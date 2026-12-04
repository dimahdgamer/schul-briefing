from datetime import date

from app import normalize, stats

from test_core import raw_eva, raw_lesson

TODAY = date(2026, 12, 4)


def lessons(*raw):
    return normalize.lessons(list(raw))


def test_counts_percent_and_averages():
    data = lessons(
        raw_eva("2026-12-01", "1", "Erdkunde"), raw_lesson("2026-12-01", "2", "Erdkunde"),
        raw_lesson("2026-12-01", "3", "Mathe"), raw_eva("2026-12-02", "1", "Erdkunde"),
    )
    result = stats.eva_stats(data, TODAY)
    assert result["totals"]["eva_hours"] == 2 and result["totals"]["planned_hours"] == 4
    assert result["totals"]["eva_percent"] == 50.0 and result["totals"]["eva_days"] == 2
    assert result["totals"]["avg_per_week"] == 2.0
    row = result["by_subject"][0]
    assert row["subject"] == "Erdkunde" and (row["eva"], row["total"]) == (2, 3)
    assert row["percent_of_subject"] == 66.7 and row["share_of_eva"] == 100.0
    assert result["by_weekday"][1]["eva"] == 1 and result["by_month"][0]["month"] == "2026-12"


def test_future_is_not_counted_but_reported():
    result = stats.eva_stats(lessons(raw_eva("2026-12-10", "1", "Mathe"), raw_lesson("2026-12-03", "1", "Mathe")), TODAY)
    assert result["totals"]["eva_hours"] == 0 and result["upcoming_eva"] == 1
    assert result["totals"]["planned_hours"] == 1


def test_empty_has_no_division_by_zero():
    result = stats.eva_stats([], TODAY)
    assert result["totals"]["eva_percent"] == 0 and result["totals"]["avg_per_week"] == 0
    assert result["by_subject"] == []


def test_history_events_give_eva_hours_but_no_percent():
    events = [
        {"ref_date": "2026-10-08", "body": "3–4. Stunde: Englisch als EVA\n5. Stunde: Erdkunde fällt aus"},
        {"ref_date": "2026-10-07", "body": "7. Stunde: Erdkunde in Raum EVA statt S 07"},
    ]
    old = stats.eva_from_events(events)
    assert sorted(old) == ["2026-10-07#7#Erdkunde", "2026-10-08#3#Englisch", "2026-10-08#4#Englisch"]
    rows = [{"date": d, "subject": s, "state": "eva"} for d, s, _ in old.values()]
    rows.append({"date": "2026-12-01", "subject": "Englisch", "state": "regular"})
    rows.append({"date": "2026-12-01", "subject": "Englisch", "state": "eva"})
    result = stats.eva_stats(rows, TODAY, tracked_from="2026-12-01")
    assert result["totals"]["eva_hours"] == 4 and result["totals"]["planned_hours"] == 2
    assert result["totals"]["eva_percent"] == 50.0  # nur die Zeit seit tracked_from
    english = next(r for r in result["by_subject"] if r["subject"] == "Englisch")
    assert english["eva"] == 3 and english["percent_of_subject"] == 50.0
