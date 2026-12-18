"""Tageszusammenfassung für Morgen-Briefing, Abend-Vorschau und Heute-Ansicht."""

from __future__ import annotations

from datetime import date, timedelta
from typing import Any

from . import fmt, normalize, own
from .holidays import SchoolCalendar


def _free(lesson: dict[str, Any]) -> bool:
    """Entfall, EVA und Beurlaubung: Man muss für diese Stunde nicht in der Schule sein."""
    return lesson["state"] in ("cancelled", "eva", "leave")


def _eva_entries(
    day_lessons: list[dict[str, Any]], hw_due: list[dict[str, Any]], done_ids: set[str]
) -> list[dict[str, Any]]:
    """Pro EVA-Fach: Stunde(n) und die dafür fälligen Aufgaben (nur die der letzten Stunde, nichts Älteres)."""
    entries: dict[str, dict[str, Any]] = {}
    for lesson in day_lessons:
        if lesson["state"] != "eva":
            continue
        entry = entries.setdefault(
            lesson["subject"], {"subject": lesson["subject"], "hours": [], "keys": set(), "tasks": []}
        )
        entry["hours"].append(lesson["hour"])
        entry["keys"] |= normalize.subject_keys(lesson["subject"], lesson.get("abbr", ""))
    out = []
    for entry in entries.values():
        tasks = [
            dict(h, done=h["id"] in done_ids)
            for h in hw_due
            if h.get("eva") and normalize.subject_keys(h["subject"]) & entry["keys"]
        ]
        hours = [h for h in entry["hours"] if h]
        out.append({"subject": entry["subject"], "hour": "/".join(hours), "tasks": tasks})
    return out


def day_summary(
    day: date,
    lessons: list[dict[str, Any]],
    homework: list[dict[str, Any]],
    exams: list[dict[str, Any]],
    events: list[dict[str, Any]],
    done_ids: set[str],
    calendar: SchoolCalendar,
    leaves: list[dict[str, Any]] | None = None,
) -> dict[str, Any]:
    iso = day.isoformat()
    day_lessons = [l for l in lessons if l["date"] == iso]
    day_leaves = own.leaves_on(leaves, iso)
    active = [l for l in day_lessons if not _free(l)]
    planned_start = min((l["start"] for l in day_lessons if l["start"]), default="")
    planned_end = max((l["end"] for l in day_lessons if l["end"]), default="")
    start = min((l["start"] for l in active if l["start"]), default="")
    end = max((l["end"] for l in active if l["end"]), default="")

    first_active = next((l for l in active if l["start"] == start), None) if start else None
    upcoming_exams = [e for e in exams if iso <= e["date"] <= (day + timedelta(days=14)).isoformat()]
    day_events = [
        e for e in events
        if not e["is_holiday"] and e["start"][:10] <= iso <= (e["end"] or e["start"])[:10]
    ]
    hw_due = [h for h in homework if h["due"] == iso]

    return {
        "date": iso,
        "label": fmt.long_date(day),
        "school_day": calendar.is_school_day(day),
        "break": calendar.current_break(day),
        "lessons": day_lessons,
        "start": start,
        "end": end,
        "planned_start": planned_start,
        "planned_end": planned_end,
        "late_start": bool(start and planned_start and start > planned_start),
        "early_end": bool(end and planned_end and end < planned_end),
        "first_lesson": first_active,
        "all_cancelled": bool(day_lessons) and not active,  # nichts, wofür man hin muss (Entfall, EVA, Beurlaubung)
        "has_eva": any(l["state"] == "eva" for l in day_lessons),
        "eva": _eva_entries(day_lessons, hw_due, done_ids),
        "leaves": day_leaves,
        "full_leave": any(not l.get("hour_from") for l in day_leaves),  # ganzer Tag beurlaubt
        # Klausur, Beurlaubung und eigener Unterricht sind keine Änderungen des Plans
        # Selbst ausfallen gelassener eigener Unterricht ebenso wenig
        "changes": [
            l for l in day_lessons
            if l["state"] not in ("regular", "exam", "leave", "external") and not l.get("own_cancelled")
        ],
        "homework_due": [dict(h, done=h["id"] in done_ids) for h in hw_due],
        "exams_today": [e for e in exams if e["date"] == iso],
        "exams_upcoming": upcoming_exams,
        "events": day_events,
    }


def _change_line(lesson: dict[str, Any]) -> str:
    prefix = f"{lesson['hour']}. Std: " if lesson["hour"] else ""
    if lesson["state"] == "cancelled":
        return f"{prefix}{lesson['subject']} entfällt"
    if lesson["state"] == "substitution":
        orig = lesson.get("original_subject")
        what = f"{orig} → {lesson['subject']}" if orig and orig != lesson["subject"] else lesson["subject"]
        extra = f" ({lesson['room']})" if lesson.get("room") else ""
        return f"{prefix}Vertretung {what}{extra}"
    if lesson["state"] == "eva":
        return f"{prefix}{lesson['subject']} als EVA"
    if lesson["state"] == "room-change":
        return f"{prefix}{lesson['subject']} in {lesson['room']}"
    if lesson["state"] == "extra":
        return f"{prefix}zusätzlich {lesson['subject']}"
    return f"{prefix}{lesson['subject']}"


def _lesson_label(lesson: dict[str, Any]) -> str:
    if lesson["state"] == "exam":
        return f"{lesson.get('exam_type') or 'Klausur'} {lesson['subject']}"
    if lesson["state"] == "external":
        return lesson["subject"] + (f", {lesson['room']}" if lesson.get("room") else "")
    return f"{lesson['hour']}. Std {lesson['subject']}" if lesson["hour"] else lesson["subject"]


def _shorten(text: str, limit: int = 70) -> str:
    text = " ".join(text.split())
    return text if len(text) <= limit else text[: limit - 1].rstrip() + "…"


def _eva_line(entry: dict[str, Any]) -> str:
    head = f"{entry['hour']}. Std " if entry["hour"] else ""
    head += f"{entry['subject']}: EVA"
    tasks = entry["tasks"]
    if not tasks:
        return head + ", noch keine Aufgaben eingestellt"
    open_tasks = [t for t in tasks if not t.get("done")]
    if not open_tasks:
        return head + ", Aufgaben erledigt"
    line = head + ", Aufgaben: " + "; ".join(_shorten(t["text"]) for t in open_tasks[:2])
    return line + (f" (+{len(open_tasks) - 2})" if len(open_tasks) > 2 else "")


def build_push(
    kind: str,
    summary: dict[str, Any],
    today: date,
    unread_letters: int,
    unread_messages: int,
    moodle: list[dict[str, Any]] | None = None,
) -> dict[str, str]:
    """Kurztext für die Push-Benachrichtigung (Titel + max. ~6 Zeilen)."""
    day = fmt.parse(summary["date"])
    prefix = fmt.relative_day(day, today)
    lines: list[str] = []
    on_leave = summary["full_leave"] or any(l["state"] == "leave" for l in summary["lessons"])

    if summary["full_leave"]:
        title = f"{prefix}: Beurlaubt"
    elif not summary["lessons"]:
        title = f"{prefix}: kein Unterricht eingetragen"
    elif summary["all_cancelled"]:
        if on_leave:
            title = f"{prefix}: Beurlaubt"
        elif summary["has_eva"]:
            title = f"{prefix}: Kein Unterricht vor Ort (EVA)"
        else:
            title = f"{prefix}: Der gesamte Unterricht fällt aus"
    else:
        title = f"{prefix} {summary['start']}–{summary['end']} Uhr"
        n = len(summary["changes"])
        if n:
            title += f" · {fmt.plural(n, 'Änderung', 'Änderungen')}"

    if summary["late_start"] and summary["first_lesson"]:
        lines.append(f"Später los: Beginn {summary['start']} ({_lesson_label(summary['first_lesson'])})")
    if summary["early_end"]:
        lines.append(f"Früher Schluss um {summary['end']}")

    for leave in summary["leaves"]:
        parts = []
        if leave["hours"]:
            parts.append(leave["hours"])
        elif leave["to"] != summary["date"]:
            parts.append(f"bis {fmt.short_date(leave['to'])}")
        if leave.get("reason"):
            parts.append(f"({leave['reason']})")
        if parts:
            lines.append("Beurlaubt " + " ".join(parts))

    change_lines = [_change_line(l) for l in summary["changes"] if l["state"] != "eva"]
    if len(change_lines) > 3:
        lines.extend(change_lines[:3])
        lines.append(f"+ {len(change_lines) - 3} weitere Änderungen")
    else:
        lines.extend(change_lines)

    lines.extend(_eva_line(entry) for entry in summary["eva"])

    for lesson in summary["lessons"]:
        if lesson["state"] == "external":
            place = f", {lesson['room']}" if lesson.get("room") else ""
            lines.append(f"{lesson['subject']} {lesson['start']}–{lesson['end']} Uhr{place}")

    for exam in summary["exams_today"]:
        when = f" ({exam['start']}–{exam['end']} Uhr)" if exam.get("start") and exam.get("end") else ""
        lines.append(f"{exam['type']} {prefix.lower()}: {exam['subject']}{when}")

    eva_ids = {t["id"] for entry in summary["eva"] for t in entry["tasks"]}
    open_hw = [h for h in summary["homework_due"] if not h.get("done") and h["id"] not in eva_ids]
    if open_hw:
        lines.append("Hausaufgaben fällig: " + fmt.join_de(sorted({h["subject"] for h in open_hw})))

    later_exams = [e for e in summary["exams_upcoming"] if e["date"] != summary["date"]]
    if later_exams:
        e = later_exams[0]
        lines.append(f"Nächste {e['type']}: {e['subject']} {fmt.in_days(e['date'], day)}")

    if moodle:
        first = moodle[0]
        when = fmt.relative_day(first["date"], today)
        when = when.lower() if when in ("Heute", "Morgen", "Übermorgen") else when
        line = f"Moodle: {first['name']} ({first['course']}) bis {when} {first['time']}"
        if len(moodle) > 1:
            line += f" + {fmt.plural(len(moodle) - 1, 'weitere Abgabe', 'weitere Abgaben')}"
        lines.append(_shorten(line, 110))

    for ev in summary["events"][:2]:
        lines.append(f"Termin: {ev['title']}")

    unread = []
    if unread_letters:
        unread.append(fmt.plural(unread_letters, "ungelesener Brief", "ungelesene Briefe"))
    if unread_messages:
        unread.append(fmt.plural(unread_messages, "neue Nachricht", "neue Nachrichten"))
    if unread:
        lines.append(fmt.join_de(unread))

    if not lines:
        lines.append("Keine Änderungen, alles nach Plan.")

    return {"title": title, "body": "\n".join(lines), "url": f"/#/heute?date={summary['date']}"}
