package de.gayjetlag.schule.ui.screens.aufgaben

import de.gayjetlag.schule.net.dto.Exam
import de.gayjetlag.schule.net.dto.Homework
import de.gayjetlag.schule.net.dto.Leave
import de.gayjetlag.schule.util.addDays
import de.gayjetlag.schule.util.daysBetween
import de.gayjetlag.schule.util.inDays
import de.gayjetlag.schule.util.isNoLessonPlaceholder
import de.gayjetlag.schule.util.longDate
import de.gayjetlag.schule.util.relativeDay
import de.gayjetlag.schule.util.shortDate
import kotlin.math.floor

// Pure logic of aufgaben.js (no Compose), so that JVM tests can check it.
// Dates are ISO strings and are compared as strings, as on the web.

/** Tab keys in display order, and their labels. */
val TABS = listOf("hausaufgaben", "klausuren", "beurlaubung", "fehlzeiten", "eva")
val TAB_LABELS = mapOf(
    "hausaufgaben" to "Hausaufgaben",
    "klausuren" to "Klausuren",
    "beurlaubung" to "Beurlaubung",
    "fehlzeiten" to "Fehlzeiten",
    "eva" to "EVA",
)
val EXAM_TYPES = listOf("Klausur", "Test", "Klassenarbeit")

/** The tab of the route; an unknown or missing tab is "hausaufgaben". */
fun tabOf(param: String?): String = if (param in TABS) param!! else "hausaufgaben"

/** Hash of a tab link. The default tab has no query. */
fun tabHash(tab: String): String = if (tab == "hausaufgaben") "#/aufgaben" else "#/aufgaben?tab=$tab"

// ── Hausaufgaben ─────────────────────────────────────────────────────

const val OLDER = "older"

data class HomeworkGroup(val key: String, val label: String, val items: List<Homework>)

/** Items due on or after today - 14 days. */
fun homeworkWindow(items: List<Homework>, today: String): List<Homework> {
    val from = addDays(today, -14)
    return items.filter { it.due >= from }
}

/** Group label: relativeDay, plus " · shortDate" when more than 1 day ahead. "Frühere" for the past. */
fun homeworkLabel(key: String, today: String): String {
    if (key == OLDER) return "Frühere"
    return runCatching {
        relativeDay(key, today) + if (daysBetween(today, key) > 1) " · ${shortDate(key)}" else ""
    }.getOrDefault(key)
}

/**
 * Groups the visible items by due date, ascending. Items due before today go to "Frühere", which is last.
 * Inside a group the server order stays.
 */
fun homeworkGroups(visible: List<Homework>, today: String): List<HomeworkGroup> {
    val groups = LinkedHashMap<String, MutableList<Homework>>()
    for (h in visible) groups.getOrPut(if (h.due < today) OLDER else h.due) { mutableListOf() }.add(h)
    val order = groups.keys.sortedWith { a, b ->
        when {
            a == OLDER && b == OLDER -> 0
            a == OLDER -> 1
            b == OLDER -> -1
            else -> a.compareTo(b)
        }
    }
    return order.map { HomeworkGroup(it, homeworkLabel(it, today), groups.getValue(it)) }
}

/** Text of the empty state. */
fun homeworkEmptyText(hideDone: Boolean, windowSize: Int): String =
    if (hideDone && windowSize > 0) "Alles erledigt." else "Keine Hausaufgaben eingetragen."

/** The sub line without the tags: "aufgegeben Mo 07.12. · teacher · Fälligkeit geschätzt". */
fun homeworkSub(h: Homework): String = buildString {
    val day = h.assigned.ifEmpty { h.due }
    append("aufgegeben ")
    append(runCatching { shortDate(day) }.getOrDefault(day))
    if (h.teacher.isNotEmpty()) append(" · ${h.teacher}")
    if (h.due_estimated) append(" · Fälligkeit geschätzt")
}

// ── Klausuren ────────────────────────────────────────────────────────

/** "3. Stunde", "08:00–09:30 Uhr", "08:00 Uhr" or "". */
fun examTime(e: Exam): String = when {
    e.hour.isNotEmpty() -> "${e.hour}. Stunde"
    e.start.isNotEmpty() && e.end.isNotEmpty() -> "${e.start}–${e.end} Uhr"
    e.start.isNotEmpty() -> "${e.start} Uhr"
    else -> ""
}

/** A "kein Unterricht" entry with a time: the time is the title. */
fun isExamPlaceholder(e: Exam): Boolean = isNoLessonPlaceholder(e.subject) && examTime(e).isNotEmpty()

fun examTitle(e: Exam): String = if (isExamPlaceholder(e)) examTime(e) else e.subject

/** Long date plus the time; for a placeholder only the date (the time is the title). */
fun examWhen(e: Exam): String {
    val date = runCatching { longDate(e.date) }.getOrDefault(e.date)
    val parts = if (isExamPlaceholder(e)) listOf(date) else listOf(date, examTime(e))
    return parts.filter { it.isNotEmpty() }.joinToString(", ")
}

fun upcomingExams(items: List<Exam>, today: String): List<Exam> = items.filter { it.date >= today }

/** The latest 8 past exams, the most recent first. */
fun pastExams(items: List<Exam>, today: String): List<Exam> = items.filter { it.date < today }.reversed().take(8)

fun dayUnit(days: Int): String = if (days == 1) "Tag" else "Tage"

/** End time 90 minutes after start. "" when it passes midnight (as on the web). */
fun addMinutes(hhmm: String, minutes: Int): String {
    val parts = hhmm.split(":")
    val h = parts.getOrNull(0)?.trim()?.toIntOrNull() ?: return ""
    val m = parts.getOrNull(1)?.trim()?.toIntOrNull() ?: 0
    val total = h * 60 + m + minutes
    if (total >= 24 * 60) return ""
    return "${(total / 60).toString().padStart(2, '0')}:${(total % 60).toString().padStart(2, '0')}"
}

// ── Beurlaubung ──────────────────────────────────────────────────────

/** "3. Stunde", "3.–6. Stunde" or "" for a full day. */
fun hoursText(l: Leave): String {
    if (l.hour_from.isEmpty()) return ""
    return if (l.hour_to.isNotEmpty() && l.hour_to != l.hour_from) "${l.hour_from}.–${l.hour_to}. Stunde" else "${l.hour_from}. Stunde"
}

/** longDate for one day, else "<short> bis <short>". */
fun leaveDates(l: Leave): String = runCatching {
    if (l.from == l.to) longDate(l.from) else "${shortDate(l.from)} bis ${shortDate(l.to)}"
}.getOrDefault("${l.from} bis ${l.to}")

/** Hours (or "ganztägig") and the reason, joined with " · ". */
fun leaveSub(l: Leave): String = listOf(hoursText(l).ifEmpty { "ganztägig" }, l.reason).filter { it.isNotEmpty() }.joinToString(" · ")

/** "" for a past leave, "in N Tagen" before it starts, else "läuft". */
fun leaveAside(l: Leave, today: String): String = when {
    l.to < today -> ""
    l.from > today -> runCatching { inDays(l.from, today) }.getOrDefault("")
    else -> "läuft"
}

/** Sorted by start. Upcoming: to >= today. Past: the last 8, the most recent first. */
fun upcomingLeaves(leaves: List<Leave>, today: String): List<Leave> = leaves.sortedBy { it.from }.filter { it.to >= today }

fun pastLeaves(leaves: List<Leave>, today: String): List<Leave> =
    leaves.sortedBy { it.from }.filter { it.to < today }.reversed().take(8)

/** Sheet values of an existing leave: "to" is empty for a single day. */
fun leaveSheetValues(l: Leave): Map<String, String> = mapOf(
    "from" to l.from,
    "to" to if (l.to == l.from) "" else l.to,
    "hour_from" to l.hour_from,
    "hour_to" to l.hour_to,
    "reason" to l.reason,
)

/** A leave on a single day: "to" empty or the same as "from". */
fun singleDay(v: Map<String, String>): Boolean = v["to"].isNullOrEmpty() || v["to"] == v["from"]

/** New hour_to after a change of hour_from, or null for no change. */
fun adjustedHourTo(hourFrom: String, hourTo: String): String? {
    if (hourFrom.isEmpty()) return null
    val from = hourFrom.toDoubleOrNull() ?: Double.NaN
    val to = hourTo.toDoubleOrNull() ?: Double.NaN
    return if (hourTo.isEmpty() || to < from) hourFrom else null
}

// ── Fehlzeiten ───────────────────────────────────────────────────────

/** Text of the "Keine Fehlzeiten" card by reason. */
fun absenceReasonText(reason: String?, error: String?): String = when (reason) {
    "disabled" -> "Deine Schule gibt die Fehlzeiten nicht frei."
    "error" -> "Abruf fehlgeschlagen ($error). Die App versucht es später erneut."
    else -> "Werden beim nächsten Abruf geladen, das dauert wenige Minuten."
}

// ── EVA ──────────────────────────────────────────────────────────────

/** JS String(number) with a comma: 12.0 → "12", 2.5 → "2,5". */
fun jsNum(value: Double): String {
    val text = if (value == floor(value) && kotlin.math.abs(value) < 1e21) value.toLong().toString() else value.toString()
    return text.replaceFirst('.', ',')
}

/** JS Math.round. */
fun jsRound(x: Double): Int = floor(x + 0.5).toInt()

/** Bar width in percent: round(100 * value / max), at least 3 when there is a value, 0 without a max. */
fun barPercent(value: Double, max: Double, hasValue: Boolean = value != 0.0): Int {
    if (max == 0.0 || max.isNaN()) return 0
    return maxOf(if (hasValue) 3 else 0, jsRound(100 * value / max))
}

/** Short German month names as Chrome prints them for { month: "short" } (stand-alone forms). */
val MONTHS_SHORT = listOf("Jan", "Feb", "Mär", "Apr", "Mai", "Jun", "Jul", "Aug", "Sep", "Okt", "Nov", "Dez")

/** "2026-03" → "Mär". */
fun monthName(key: String): String {
    val m = key.split("-").getOrNull(1)?.toIntOrNull() ?: return key
    return MONTHS_SHORT.getOrNull(m - 1) ?: key
}
