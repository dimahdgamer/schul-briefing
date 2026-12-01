"""Rohantworten der Schulmanager-API -> stabile, flache Strukturen.

Alles hier ist bewusst defensiv: Felder können fehlen, Typen schwanken
(Zahl vs. String), und die API ändert sich ohne Ankündigung.
"""

from __future__ import annotations

import hashlib
import json
import re
from datetime import date
from typing import Any, Callable

from . import bell

LETTER_URL = "https://login.schulmanager-online.de/#/modules/letters/view/{id}"
MESSAGE_URL = "https://login.schulmanager-online.de/#/modules/messenger/messages/{id}"


def _s(value: Any) -> str:
    return "" if value is None else str(value).strip()


def _hhmm(value: Any) -> str:
    text = _s(value)
    return text[:5] if re.match(r"^\d{1,2}:\d{2}", text) else ""


def _short_hash(*parts: str) -> str:
    return hashlib.sha1("|".join(parts).encode("utf-8")).hexdigest()[:12]


def _teacher(teachers: Any) -> str:
    if not isinstance(teachers, list) or not teachers:
        return ""
    names = []
    for t in teachers:
        if isinstance(t, dict):
            names.append(_s(t.get("lastname")) or _s(t.get("abbreviation")))
    return ", ".join(n for n in names if n)


def _subject(lesson: dict[str, Any] | None) -> tuple[str, str, str]:
    """(Fachname, Kürzel, Kurs). Der Kurs ("M  L2") steht in subjectLabel."""
    if not lesson:
        return "", "", ""
    subject = lesson.get("subject") or {}
    label = re.sub(r"\s+", " ", _s(lesson.get("subjectLabel")))
    name = _s(subject.get("name")) or label or _s(subject.get("abbreviation"))
    return name, _s(subject.get("abbreviation")), label


def _hour_sort(hour: str) -> float:
    match = re.match(r"(\d+)", hour)
    return float(match.group(1)) if match else 99.0


def _is_eva(room: str, *comments: Any) -> bool:
    """EVA (Eigenverantwortliches Arbeiten) führt Schulmanager als Vertretung: gleiches Fach,
    gleiche Lehrkraft, aber Raum "EVA" und Kommentar "Eigenverantwortliches Arbeiten".
    Ein bloßes "eva" im Kommentar reicht nicht, das kann auch ein Vorname sein."""
    if room.strip().casefold() == "eva":
        return True
    texts = [_s(c).casefold() for c in comments]
    return any("eigenverantwortlich" in t or t.strip(" .:!") == "eva" for t in texts)


def _is_plain_eva_text(comment: str) -> bool:
    return re.sub(r"[\s.:!]+$", "", comment.casefold()) in {
        "eva", "eigenverantwortliches arbeiten", "eigenverantwortlich arbeiten",
    }


# ── Stundenplan ──────────────────────────────────────────────────────


def lessons(raw: Any) -> list[dict[str, Any]]:
    if not isinstance(raw, list):
        return []
    out: list[dict[str, Any]] = []
    seen: dict[str, int] = {}
    for item in raw:
        if not isinstance(item, dict) or not item.get("date"):
            continue
        day = _s(item["date"])[:10]
        class_hour = item.get("classHour") or {}
        hour = _s(class_hour.get("number"))
        actual = item.get("actualLesson") or None
        originals = item.get("originalLessons") or []
        original = originals[0] if originals and isinstance(originals[0], dict) else None
        lesson_type = _s(item.get("type"))

        subject, abbr, course = _subject(actual)
        orig_subject, orig_abbr, orig_course = _subject(original)
        teacher = _teacher((actual or {}).get("teachers"))
        orig_teacher = _teacher((original or {}).get("teachers"))
        room = _s(((actual or {}).get("room") or {}).get("name"))
        event = item.get("event") if isinstance(item.get("event"), dict) else None
        if event is not None and actual is None:
            # Termin statt Unterricht (z. B. Gottesdienst): Text, Lehrkräfte und Raum stehen im Event
            subject = _s(event.get("text"))
            teacher = _teacher(event.get("teachers"))
            rooms = event.get("rooms") if isinstance(event.get("rooms"), list) else []
            room = _s((rooms[0] or {}).get("name")) if rooms and isinstance(rooms[0], dict) else ""
        orig_room = _s(((original or {}).get("room") or {}).get("name"))

        subject_changed = bool(original is not None and orig_subject and orig_subject != subject)
        teacher_changed = bool(original is not None and orig_teacher and orig_teacher != teacher)
        room_changed = bool(original is not None and orig_room and orig_room != room)

        cancelled = bool(item.get("isCancelled")) or lesson_type == "cancelledLesson" or (
            actual is None and original is not None
        )
        if cancelled:
            state = "cancelled"
        elif _is_eva(room, item.get("comment"), (actual or {}).get("comment")):
            # Vor Raum- und Vertretungsprüfung: sonst wirkt der Raum "EVA" wie ein Raumwechsel
            state = "eva"
        elif event is not None and actual is None:
            state = "extra" if item.get("isNew") else "event"
        elif subject_changed or teacher_changed:
            state = "substitution"
        elif room_changed:
            # Schulmanager markiert auch reine Raumwechsel mit isSubstitution
            state = "room-change"
        elif original is None and (item.get("isSubstitution") or lesson_type == "substitution"):
            state = "substitution"
        elif original is None and (item.get("isNew") or lesson_type in {"additionalLesson", "newLesson"}):
            state = "extra"
        elif lesson_type == "event":
            state = "event"
        else:
            # Auch "changedLesson" ohne erkennbaren Unterschied zählt als regulär
            state = "regular"

        display_subject = (orig_subject or subject) if cancelled else (subject or orig_subject or "Unterricht")
        key_subject = orig_subject or subject or "?"
        base_id = f"{day}#{hour}#{key_subject}"
        seen[base_id] = seen.get(base_id, 0) + 1
        lesson_id = base_id if seen[base_id] == 1 else f"{base_id}#{seen[base_id]}"

        start, end = _hhmm(class_hour.get("from")), _hhmm(class_hour.get("until"))
        if not start or not end:
            start, end = bell.times_for(hour)

        comment = _s(item.get("comment")) or _s((actual or {}).get("comment"))
        if state == "eva":
            room = ""  # "EVA" ist kein Raum, der Zustand sagt es schon
            if _is_plain_eva_text(comment):
                comment = ""

        out.append(
            {
                "id": lesson_id,
                "date": day,
                "hour": hour,
                "start": start,
                "end": end,
                "subject": display_subject,
                "abbr": abbr or orig_abbr,
                "course": (orig_course if cancelled else course) or orig_course,
                "teacher": teacher if not cancelled else (orig_teacher or teacher),
                "room": room if not cancelled else (orig_room or room),
                "state": state,
                "original_subject": orig_subject,
                "original_teacher": orig_teacher,
                "original_room": orig_room,
                "comment": comment,
            }
        )
    out.sort(key=lambda l: (l["date"], _hour_sort(l["hour"]), l["start"]))
    return out


MERGE_KEYS = ("subject", "course", "teacher", "room", "state", "original_subject", "original_teacher", "original_room")
NEVER_MERGED = {"exam", "external"}  # Klausuren und eigener Unterricht haben schon ihre eigene Zeitspanne


def merge_double_lessons(lesson_list: list[dict[str, Any]]) -> list[dict[str, Any]]:
    """Doppelstunden zu einer Zeile zusammenfassen (Reihenfolge nach Beginn vorausgesetzt).

    Zusammengefasst wird, wenn die zweite Stunde genau dann beginnt, wenn die erste endet, und Fach, Kurs,
    Lehrkraft, Raum und Zustand gleich sind. Eine Pause dazwischen (z. B. zwischen der 2. und 3. Stunde)
    verhindert es: Dann sind es zwei Stunden. Aus "3" und "4" wird "3–4", der Beginn ist der der ersten,
    das Ende das der letzten. `lesson_count` sagt, wie viele Stunden darin stecken."""
    out: list[dict[str, Any]] = []
    for lesson in lesson_list:
        prev = out[-1] if out else None
        if (
            prev is not None
            and prev["date"] == lesson["date"]
            and prev.get("end")
            and prev["end"] == lesson.get("start")
            and prev["state"] not in NEVER_MERGED
            and lesson["state"] not in NEVER_MERGED
            and not _s(prev.get("id")).startswith("course:")  # eigener Unterricht bleibt es auch als "beurlaubt"
            and not _s(lesson.get("id")).startswith("course:")
            and re.fullmatch(r"\d+(–\d+)?", _s(prev["hour"]))
            and re.fullmatch(r"\d+", _s(lesson["hour"]))
            and all(prev.get(key) == lesson.get(key) for key in MERGE_KEYS)
        ):
            comments = [c for c in dict.fromkeys([_s(prev.get("comment")), _s(lesson.get("comment"))]) if c]
            out[-1] = dict(
                prev,
                end=lesson["end"],
                hour=f"{bell.first_number(prev['hour'])}–{bell.last_number(lesson['hour'])}",
                lesson_count=prev.get("lesson_count", 1) + 1,
                comment=" · ".join(comments),
            )
        else:
            out.append(lesson)
    return out


# ── Hausaufgaben ─────────────────────────────────────────────────────


def subject_keys(*names: str) -> set[str]:
    return {re.sub(r"\s+", " ", n).strip().lower() for n in names if n}


def lesson_days(lesson_list: list[dict[str, Any]]) -> dict[str, list[str]]:
    """Fach -> sortierte Tage, an denen es tatsächlich stattfindet.
    Eine EVA-Stunde zählt mit: Die Aufgaben der letzten Stunde sind bis dahin fällig."""
    index: dict[str, set[str]] = {}
    for lesson in lesson_list:
        if lesson["state"] == "cancelled":
            continue
        for key in subject_keys(lesson["subject"], lesson.get("abbr", "")):
            index.setdefault(key, set()).add(lesson["date"])
    return {key: sorted(days) for key, days in index.items()}


def eva_days(lesson_list: list[dict[str, Any]]) -> dict[str, set[str]]:
    """Fach -> Tage, an denen es ausschließlich als EVA stattfindet (keine reguläre Stunde daneben)."""
    states: dict[tuple[str, str], set[str]] = {}
    for lesson in lesson_list:
        if lesson["state"] == "cancelled":
            continue
        for key in subject_keys(lesson["subject"], lesson.get("abbr", "")):
            states.setdefault((key, lesson["date"]), set()).add(lesson["state"])
    index: dict[str, set[str]] = {}
    for (key, day), found in states.items():
        if found == {"eva"}:
            index.setdefault(key, set()).add(day)
    return index


def homework(
    raw: Any,
    lesson_list: list[dict[str, Any]],
    next_school_day: Callable[[date], date],
) -> list[dict[str, Any]]:
    """Schulmanager liefert das Datum, an dem die Aufgabe aufgegeben wurde.
    Fällig ist sie in der nächsten Stunde desselben Fachs. Steht das Fach nicht im
    bekannten Stundenplan, wird der nächste Schultag angenommen.

    Aufgaben, die an einem EVA-Tag im EVA-Fach eingestellt werden, sind EVA-Aufgaben und
    am selben Tag fällig. `eva` markiert alle Aufgaben, die an einem EVA-Tag fällig sind."""
    if not isinstance(raw, list):
        return []
    days_by_subject = lesson_days(lesson_list)
    eva_by_subject = eva_days(lesson_list)
    known_from = min((l["date"] for l in lesson_list), default="")
    out = []
    for item in raw:
        if not isinstance(item, dict):
            continue
        text = _s(item.get("homework") or item.get("text"))
        if not text:
            continue
        subject = _s(item.get("subject")) if not isinstance(item.get("subject"), dict) else _s(
            item["subject"].get("name")
        )
        subject = subject or "Fach"
        assigned = _s(item.get("date"))[:10]
        due = _s(item.get("homeworkDueDate") or item.get("dueDate"))[:10]
        estimated = not due
        keys = subject_keys(subject)
        if not due and assigned and any(assigned in eva_by_subject.get(key, ()) for key in keys):
            due, estimated = assigned, False
        if not due and assigned and known_from and assigned >= known_from:
            for key in keys:
                later = [d for d in days_by_subject.get(key, []) if d > assigned]
                if later:
                    due, estimated = later[0], False
                    break
        if not due and assigned:
            try:
                due = next_school_day(date.fromisoformat(assigned)).isoformat()
            except ValueError:
                due = assigned
        eva = bool(due) and not estimated and any(due in eva_by_subject.get(key, ()) for key in keys)
        teacher = item.get("teacher") or {}
        out.append(
            {
                "id": "hw-" + _short_hash(assigned, subject, text),
                "subject": subject,
                "text": text,
                "assigned": assigned,
                "due": due,
                "due_estimated": estimated,
                "eva": eva,
                "teacher": _s(teacher.get("lastname")) if isinstance(teacher, dict) else _s(teacher),
            }
        )
    out.sort(key=lambda h: (h["due"], h["subject"]))
    return out


# ── Klassenarbeiten ──────────────────────────────────────────────────


def exams(raw: Any) -> list[dict[str, Any]]:
    if not isinstance(raw, list):
        return []
    out = []
    for item in raw:
        if not isinstance(item, dict):
            continue
        subject = item.get("subject") or {}
        course = item.get("course") or {}
        exam_type = item.get("type") or {}
        class_hour = item.get("classHour") or item.get("startClassHour") or {}
        end_hour = item.get("endClassHour") or class_hour
        exam_date = _s(item.get("date"))[:10]
        hour = _s(class_hour.get("number"))
        end_number = _s(end_hour.get("number")) or hour
        if hour and end_number and end_number != hour:
            hour = f"{hour}/{end_number}"
        start = _hhmm(item.get("startTime") or class_hour.get("from")) or bell.times_for(hour)[0]
        end = _hhmm(item.get("endTime") or end_hour.get("until")) or bell.times_for(hour)[1]
        name = _s(subject.get("name")) or _s(item.get("subjectText")) or _s(course.get("name")) or "Klassenarbeit"
        out.append(
            {
                "id": _s(item.get("id")) or "ex-" + _short_hash(exam_date, name),
                "subject": name,
                "date": exam_date,
                "start": start,
                "end": end,
                "hour": hour,
                "type": _s(exam_type.get("name") if isinstance(exam_type, dict) else exam_type)
                or _s(item.get("typeName"))
                or "Klassenarbeit",
                "comment": _s(item.get("comment")),
            }
        )
    out.sort(key=lambda e: (e["date"], e["start"]))
    return out


def _same_subject(a: str, b: str) -> bool:
    """Gleiches Fach trotz leicht anderer Schreibweise ("Katholische Religion" / "Katholische Religionslehre")."""
    a, b = " ".join(a.casefold().split()), " ".join(b.casefold().split())
    return bool(a and b) and (a == b or (min(len(a), len(b)) >= 4 and (a.startswith(b) or b.startswith(a))))


def written_only(exam_list: list[dict[str, Any]], subjects: list[str] | None) -> list[dict[str, Any]]:
    """Nur Klassenarbeiten der Fächer, in denen man schreibt. Ohne Angabe bleibt alles, wie es ist."""
    if not subjects:
        return exam_list
    return [e for e in exam_list if any(_same_subject(e.get("subject") or "", name) for name in subjects)]


# ── Fehlzeiten ───────────────────────────────────────────────────────

# So zeigt der Schulmanager die Bescheinigung einer Krankmeldung an (certificateType)
CERTIFICATE_LABEL = {"Medical": "Attest", "Form": "Entschuldigt", "NotRequired": "Nicht erforderlich"}


def _int(value: Any) -> int:
    try:
        return int(float(value))
    except (TypeError, ValueError):
        return 0


def _span(start: str, end: str) -> str:
    if start and end:
        return f"{start}–{end} Uhr"
    if end:
        return f"bis {end} Uhr"
    if start:
        return f"ab {start} Uhr"
    return "ganztägig"


LATE_LIMIT_MINUTES = 45  # kürzer als eine Stunde: Verspätung, die sich nicht entschuldigen lässt


def _minutes(hhmm: str) -> int:
    hours, minutes = hhmm.split(":")
    return int(hours) * 60 + int(minutes)


def is_late(start: str, end: str) -> bool:
    """Eine Fehlzeit mit Beginn und Ende, die kürzer als 45 Minuten ist, ist eine Verspätung."""
    return bool(start and end and 0 <= _minutes(end) - _minutes(start) < LATE_LIMIT_MINUTES)


def _subject_name(item: dict[str, Any]) -> str:
    subject = item.get("subject")
    name = _s(subject.get("name")) if isinstance(subject, dict) else _s(subject)
    return name or "Ohne Fach"


def absences(raw: Any) -> dict[str, Any]:
    """Fehlzeiten laut Klassenbuch: Liste mit Entschuldigungsstatus plus Fehlstunden je Fach.

    Die Regeln für den Status folgen der Anzeige im Schulmanager: Eine Krankmeldung gilt je nach
    Bescheinigung als Attest, entschuldigt oder nicht erforderlich, sonst fehlt noch etwas. Eine
    genehmigte Beurlaubung und ein "entschuldigt"-Vermerk zählen als entschuldigt. Gibt es nichts
    davon, ist die Fehlzeit unentschuldigt."""
    raw = raw if isinstance(raw, dict) else {}
    items = []
    for entry in raw.get("list") or []:
        if not isinstance(entry, dict):
            continue
        day = _s(entry.get("date"))[:10]
        start, end = _hhmm(entry.get("from")), _hhmm(entry.get("until"))
        sick = entry.get("sickNote") if isinstance(entry.get("sickNote"), dict) else None
        exemption = entry.get("exemptionRequest") if isinstance(entry.get("exemptionRequest"), dict) else None
        comment = _s(entry.get("comment"))

        info = []
        if sick:
            info.append("Krankgemeldet")
        if exemption:
            kind = "Intern beurlaubt" if exemption.get("isInternal") else "Beurlaubt"
            info.append(f"{kind}: {_s(exemption.get('comment'))}" if _s(exemption.get("comment")) else kind)
        if comment:
            info.append(comment)
        if not info:
            info.append("Grund unbekannt")

        late = is_late(start, end) and not sick and not exemption
        marks = []
        if late:
            marks.append("Verspätung")  # lässt sich nicht entschuldigen, bleibt also nie "offen"
        if sick:
            marks.append(CERTIFICATE_LABEL.get(_s(sick.get("certificateType")), "Unentschuldigt"))
        if exemption:
            marks.append("Genehmigt")
        if entry.get("excused"):
            marks.append("Entschuldigt")
        if not marks:
            marks.append("Unentschuldigt")
        unexcused = not late and all(m == "Unentschuldigt" for m in marks)

        items.append({
            "id": "ab-" + _short_hash(day, start, end),
            "date": day,
            "start": start,
            "end": end,
            "span": _span(start, end),
            "info": info,
            "marks": marks,
            "unexcused": unexcused,
            "late": late,
        })
    items.sort(key=lambda a: (a["date"], a["start"]), reverse=True)

    unexcused_by_subject = {
        _subject_name(i): _int(i.get("absentLessons"))
        for i in raw.get("statistics_unexcused") or [] if isinstance(i, dict)
    }
    by_subject = []
    for entry in raw.get("statistics") or []:
        if not isinstance(entry, dict):
            continue
        name = _subject_name(entry)
        by_subject.append({
            "subject": name,
            "absent": _int(entry.get("absentLessons")),
            "unexcused": unexcused_by_subject.get(name, 0),
            "total": _int(entry.get("totalLessons")),
        })
    by_subject.sort(key=lambda s: (-s["absent"], s["subject"]))

    return {
        "items": items,
        "by_subject": by_subject,
        "totals": {
            "absent": sum(s["absent"] for s in by_subject),
            "unexcused": sum(s["unexcused"] for s in by_subject),
            "total": sum(s["total"] for s in by_subject),
        },
        "unexcused_entries": sum(1 for a in items if a["unexcused"]),
        "late_entries": sum(1 for a in items if a["late"]),
        "has_list": raw.get("list") is not None,
        "has_statistics": raw.get("statistics") is not None,
    }


# ── Elternbriefe & Nachrichten ───────────────────────────────────────


def letters(raw: Any, student_id: Any = None) -> list[dict[str, Any]]:
    if not isinstance(raw, list):
        return []
    out = []
    for item in raw:
        if not isinstance(item, dict) or item.get("id") is None:
            continue
        statuses = [s for s in item.get("studentStatuses") or [] if isinstance(s, dict)]
        if student_id is not None:
            own = [s for s in statuses if str(s.get("studentId")) == str(student_id)]
            statuses = own or statuses
        unread = any(s.get("readTimestamp") is None for s in statuses)
        out.append(
            {
                "id": _s(item["id"]),
                "title": _s(item.get("title")) or _s(item.get("subject")) or "Elternbrief",
                "sender": _s(item.get("senderName")) or _s(item.get("createdBy")),
                "sent_at": _s(item.get("sentDate")) or _s(item.get("createdAt")),
                "unread": unread,
                "needs_answer": bool(item.get("questions")) or item.get("answerDeadline") is not None,
                "deadline": _s(item.get("answerDeadline"))[:10],
                "url": LETTER_URL.format(id=item["id"]),
            }
        )
    out.sort(key=lambda l: l["sent_at"], reverse=True)
    return out


def threads(raw: Any) -> list[dict[str, Any]]:
    if not isinstance(raw, list):
        return []
    out = []
    for sub in raw:
        if not isinstance(sub, dict) or sub.get("isArchived"):
            continue
        thread = sub.get("thread") or {}
        last = thread.get("lastMessage") or {}
        thread_id = _s(sub.get("threadId") or thread.get("id"))
        out.append(
            {
                "id": thread_id,
                "subscription_id": _s(sub.get("id")),  # damit lädt Schulmanager die Nachrichten einer Unterhaltung
                "subject": _s(thread.get("subject")) or "Nachricht",
                "sender": _s(thread.get("senderString")),
                "recipients": _s(thread.get("recipientString")),
                # Wie die Website: Antworten darf, wer Administrator der Unterhaltung ist oder wo Antworten erlaubt sind
                "can_answer": bool(sub.get("isAdministrator") or thread.get("allowAnswers")),
                "last_at": _s(thread.get("lastMessageTimestamp")),
                "unread": int(sub.get("unreadCount") or 0),
                "preview": _strip_html(_s(last.get("text")))[:160],
                "url": MESSAGE_URL.format(id=thread_id),
            }
        )
    out.sort(key=lambda t: t["last_at"], reverse=True)
    return out


def attachment_info(item: dict[str, Any]) -> dict[str, Any]:
    """Name, Typ und Größe eines Anhangs. `file` ist bei Schulmanager kein Name, sondern ein JSON-Text
    `[Institution, Bereich, Datei-ID, Schlüssel, Typ, Größe, Name]`. Der Schlüssel gehört zum Download und
    bleibt auf dem Server: Er steht nie in der Ausgabe."""
    raw = _s(item.get("file"))
    name, mime, size = "", "", 0
    try:
        parts = json.loads(raw)
    except ValueError:
        parts = None
    if isinstance(parts, list) and len(parts) >= 7:
        mime, name = _s(parts[4]), _s(parts[6])
        size = int(parts[5]) if _s(parts[5]).isdigit() else 0
    return {"id": _s(item.get("id")), "name": name or raw.rsplit("/", 1)[-1] or "Anhang", "type": mime, "size": size}


def attachment_files(raw: Any) -> dict[tuple[str, str], str]:
    """(Nachrichten-ID, Anhang-ID) -> der `file`-Text, aus dem sich der Anhang herunterladen lässt."""
    out: dict[tuple[str, str], str] = {}
    for item in (raw.get("messages") if isinstance(raw, dict) else None) or []:
        if not isinstance(item, dict) or item.get("id") is None:
            continue
        for attachment in item.get("attachments") or []:
            if isinstance(attachment, dict) and attachment.get("id") is not None and attachment.get("file"):
                out[(_s(item["id"]), _s(attachment["id"]))] = _s(attachment["file"])
    return out


def _message_order(message: dict[str, Any]) -> tuple[int, str]:
    text = message["id"]
    return (int(text), text) if text.isdigit() else (0, text)


def messages(raw: Any, own_id: Any = None) -> dict[str, Any]:
    """Nachrichten einer Unterhaltung (Antwort von `get-messages-by-subscription`), die älteste zuerst.

    Der Text ist bei Schulmanager reiner Text mit Zeilenumbrüchen, kein HTML. Er wird hier nicht verändert
    und im Frontend nur als Text angezeigt. `mine` sagt, ob die Nachricht von dir ist (`senderId` = Nutzer-ID)."""
    if not isinstance(raw, dict):
        return {"items": [], "more": False}
    items = []
    for item in raw.get("messages") or []:
        if not isinstance(item, dict) or item.get("id") is None:
            continue
        sender = item.get("sender") if isinstance(item.get("sender"), dict) else {}
        name = " ".join(part for part in (_s(sender.get("firstname")), _s(sender.get("lastname"))) if part)
        attachments = [attachment_info(a) for a in item.get("attachments") or [] if isinstance(a, dict)]
        items.append(
            {
                "id": _s(item["id"]),
                "text": _s(item.get("text")),
                "at": _s(item.get("createdAt")),
                "sender": name,
                "mine": own_id is not None and _s(item.get("senderId")) == _s(own_id),
                "attachments": attachments,
            }
        )
    items.sort(key=_message_order)
    return {"items": items, "more": bool(raw.get("hasMoreMessages"))}


def _strip_html(text: str) -> str:
    return re.sub(r"\s+", " ", re.sub(r"<[^>]+>", " ", text)).strip()


# ── Kalender ─────────────────────────────────────────────────────────


def calendar(raw: Any) -> list[dict[str, Any]]:
    if not isinstance(raw, dict):
        return []
    items = (raw.get("nonRecurringEvents") or []) + (raw.get("recurringEvents") or [])
    out = []
    for ev in items:
        if not isinstance(ev, dict) or not ev.get("start"):
            continue
        start = _s(ev.get("start"))
        out.append(
            {
                "id": f"{_s(ev.get('id'))}@{start[:10]}",
                "title": _s(ev.get("summary")) or "Termin",
                "start": start,
                "end": _s(ev.get("end")) or start,
                "all_day": bool(ev.get("allDay")),
                "location": _s(ev.get("location")),
                "description": _strip_html(_s(ev.get("description")))[:400],
                "is_holiday": str(ev.get("categoryId")) == "-1",
            }
        )
    out.sort(key=lambda e: e["start"])
    return out
