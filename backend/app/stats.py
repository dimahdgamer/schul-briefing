"""Statistik über EVA-Stunden (Eigenverantwortliches Arbeiten)."""

from __future__ import annotations

from collections import defaultdict
from datetime import date, timedelta
from typing import Any

# Zustände, die als geplante Unterrichtsstunde zählen
PLANNED_STATES = {"regular", "substitution", "room-change", "eva", "cancelled", "leave"}
WEEKDAYS = ("Mo", "Di", "Mi", "Do", "Fr")


def _percent(part: int, whole: int) -> float:
    return round(100 * part / whole, 1) if whole else 0.0


def eva_stats(lessons: list[dict[str, Any]], today: date) -> dict[str, Any]:
    """Zählt EVA-Stunden bis einschließlich heute. Eingabe: einzelne Stunden (keine Doppelstunden-Zeilen).

    Spätere EVA-Stunden stehen nur in `upcoming_eva`."""
    subjects: dict[str, dict[str, Any]] = {}
    weekdays = [{"label": label, "eva": 0, "total": 0} for label in WEEKDAYS]
    months: dict[str, dict[str, int]] = defaultdict(lambda: {"eva": 0, "total": 0})
    eva_days: set[str] = set()
    school_days: set[str] = set()
    weeks: set[date] = set()
    eva_hours = planned = upcoming = 0

    for lesson in lessons:
        state = lesson.get("state")
        if state not in PLANNED_STATES:
            continue
        day = date.fromisoformat(lesson["date"])
        if day > today:
            upcoming += state == "eva"
            continue
        is_eva = state == "eva"
        planned += 1
        eva_hours += is_eva
        school_days.add(lesson["date"])
        weeks.add(day - timedelta(days=day.weekday()))
        entry = subjects.setdefault(lesson["subject"].casefold(), {"subject": lesson["subject"], "eva": 0, "total": 0})
        entry["total"] += 1
        month = months[lesson["date"][:7]]
        month["total"] += 1
        if day.weekday() < 5:
            weekdays[day.weekday()]["total"] += 1
        if is_eva:
            entry["eva"] += 1
            month["eva"] += 1
            eva_days.add(lesson["date"])
            if day.weekday() < 5:
                weekdays[day.weekday()]["eva"] += 1

    by_subject = [
        dict(e, percent_of_subject=_percent(e["eva"], e["total"]), share_of_eva=_percent(e["eva"], eva_hours))
        for e in subjects.values() if e["eva"]
    ]
    by_subject.sort(key=lambda e: (-e["eva"], e["subject"]))
    for row in weekdays:
        row["percent"] = _percent(row["eva"], row["total"])
    by_month = [dict(month=key, percent=_percent(v["eva"], v["total"]), **v) for key, v in sorted(months.items())]

    return {
        "today": today.isoformat(),
        "totals": {
            "eva_hours": eva_hours,
            "planned_hours": planned,
            "eva_percent": _percent(eva_hours, planned),
            "eva_days": len(eva_days),
            "school_days": len(school_days),
            "weeks": len(weeks),
            "avg_per_week": round(eva_hours / len(weeks), 1) if weeks else 0.0,
            "avg_per_school_day": round(eva_hours / len(school_days), 2) if school_days else 0.0,
            "avg_per_eva_day": round(eva_hours / len(eva_days), 1) if eva_days else 0.0,
        },
        "upcoming_eva": upcoming,
        "by_subject": by_subject,
        "by_weekday": weekdays,
        "by_month": by_month,
    }
