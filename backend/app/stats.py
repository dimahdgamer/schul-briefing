"""Statistik über EVA-Stunden (Eigenverantwortliches Arbeiten)."""

from __future__ import annotations

import re
from collections import defaultdict
from datetime import date, timedelta
from typing import Any, Callable

# Zustände, die als geplante Unterrichtsstunde zählen
PLANNED_STATES = {"regular", "substitution", "room-change", "eva", "cancelled", "leave"}
WEEKDAYS = ("Mo", "Di", "Mi", "Do", "Fr")


def _percent(part: int, whole: int) -> float:
    return round(100 * part / whole, 1) if whole else 0.0


EVA_LINE = re.compile(r"^(\d+)(?:[–-](\d+))?\. Stunde: (.+?) (?:als EVA|in Raum EVA statt .*)$")


def eva_from_events(events: list[dict[str, Any]]) -> dict[str, list[str]]:
    """Alte EVA-Stunden aus den gespeicherten Meldungen (Verlauf) rekonstruieren.

    Gibt Stunde-ID -> [Datum, Fach, "eva"] zurück. Gesamtstunden kennt der Verlauf nicht, nur die EVA-Stunden."""
    out: dict[str, list[str]] = {}
    for event in events:
        day = event.get("ref_date")
        if not day:
            continue
        for line in (event.get("body") or "").split("\n"):
            match = EVA_LINE.match(line.strip())
            if not match:
                continue
            first = int(match.group(1))
            last = int(match.group(2) or first)
            subject = match.group(3)
            for hour in range(first, last + 1):
                out[f"{day}#{hour}#{subject}"] = [day, subject, "eva"]
    return out


def eva_stats(
    lessons: list[dict[str, Any]],
    today: date,
    tracked_from: str | None = None,
    is_school_day: Callable[[date], bool] | None = None,
) -> dict[str, Any]:
    """Zählt EVA-Stunden bis einschließlich heute. Eingabe: einzelne Stunden (keine Doppelstunden-Zeilen).

    Spätere EVA-Stunden stehen nur in `upcoming_eva`. Vor `tracked_from` kennt die App nur EVA-Stunden
    (aus dem Verlauf), nicht alle Stunden: Dort zählen sie zu den EVA-Summen, aber nicht zu Prozent und Gesamtstunden."""
    subjects: dict[str, dict[str, Any]] = {}
    weekdays = [{"label": label, "eva": 0, "eva_tracked": 0, "total": 0} for label in WEEKDAYS]
    months: dict[str, dict[str, int]] = defaultdict(lambda: {"eva": 0, "eva_tracked": 0, "total": 0})
    eva_days: set[str] = set()
    school_days: set[str] = set()
    eva_hours = planned = upcoming = 0

    eva_tracked = 0
    first_day: date | None = None
    boundary = tracked_from or "0000-00-00"
    for lesson in lessons:
        state = lesson.get("state")
        if state not in PLANNED_STATES:
            continue
        day = date.fromisoformat(lesson["date"])
        if day > today:
            upcoming += state == "eva"
            continue
        is_eva = state == "eva"
        tracked = lesson["date"] >= boundary
        if not tracked and not is_eva:
            continue
        first_day = day if first_day is None or day < first_day else first_day
        entry = subjects.setdefault(
            lesson["subject"].casefold(), {"subject": lesson["subject"], "eva": 0, "eva_tracked": 0, "total": 0})
        month = months[lesson["date"][:7]]
        weekday = weekdays[day.weekday()] if day.weekday() < 5 else None
        if tracked:
            planned += 1
            school_days.add(lesson["date"])
            entry["total"] += 1
            month["total"] += 1
            if weekday:
                weekday["total"] += 1
        if is_eva:
            eva_hours += 1
            eva_tracked += tracked
            entry["eva"] += 1
            entry["eva_tracked"] += tracked
            month["eva"] += 1
            month["eva_tracked"] += tracked
            eva_days.add(lesson["date"])
            if weekday:
                weekday["eva"] += 1
                weekday["eva_tracked"] += tracked

    # Wochen mit Unterricht seit der ersten bekannten Stunde (ohne Ferien, wenn bekannt)
    week_count = 0
    if first_day is not None:
        monday = first_day - timedelta(days=first_day.weekday())
        while monday <= today:
            days = [monday + timedelta(days=i) for i in range(5)]
            week_count += any(is_school_day(d) for d in days) if is_school_day else 1
            monday += timedelta(days=7)

    by_subject = [
        dict(e, percent_of_subject=_percent(e["eva_tracked"], e["total"]), share_of_eva=_percent(e["eva"], eva_hours))
        for e in subjects.values() if e["eva"]
    ]
    by_subject.sort(key=lambda e: (-e["eva"], e["subject"]))
    for row in weekdays:
        row["percent"] = _percent(row["eva_tracked"], row["total"])
    by_month = [dict(month=key, percent=_percent(v["eva_tracked"], v["total"]), **v) for key, v in sorted(months.items())]

    return {
        "today": today.isoformat(),
        "totals": {
            "eva_hours": eva_hours,
            "planned_hours": planned,
            "eva_percent": _percent(eva_tracked, planned),
            "tracked_from": tracked_from,
            "eva_days": len(eva_days),
            "school_days": len(school_days),
            "weeks": week_count,
            "avg_per_week": round(eva_hours / week_count, 1) if week_count else 0.0,
            "avg_per_school_day": round(eva_tracked / len(school_days), 2) if school_days else 0.0,
            "avg_per_eva_day": round(eva_hours / len(eva_days), 1) if eva_days else 0.0,
        },
        "upcoming_eva": upcoming,
        "by_subject": by_subject,
        "by_weekday": weekdays,
        "by_month": by_month,
    }
