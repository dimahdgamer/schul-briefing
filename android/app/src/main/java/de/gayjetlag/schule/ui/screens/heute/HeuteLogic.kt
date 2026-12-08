package de.gayjetlag.schule.ui.screens.heute

import de.gayjetlag.schule.net.dto.BusDto
import de.gayjetlag.schule.net.dto.DayDto
import de.gayjetlag.schule.net.dto.EventDto
import de.gayjetlag.schule.net.dto.ExamDto
import de.gayjetlag.schule.net.dto.HolidayDto
import de.gayjetlag.schule.net.dto.HomeworkDto
import de.gayjetlag.schule.net.dto.LeaveDto
import de.gayjetlag.schule.net.dto.LessonDto
import de.gayjetlag.schule.net.dto.OverviewDto
import de.gayjetlag.schule.net.dto.SyncResultDto
import de.gayjetlag.schule.ui.components.GlanceItem
import de.gayjetlag.schule.ui.components.MetaItem
import de.gayjetlag.schule.ui.components.Tone
import de.gayjetlag.schule.util.inDays
import de.gayjetlag.schule.util.isNoLessonPlaceholder
import de.gayjetlag.schule.util.minutesOf
import de.gayjetlag.schule.util.plural
import de.gayjetlag.schule.util.shortDate

// Pure text and list logic of heute.js. No Compose here, so JVM tests can check it.

/** Extra text under the title, only for days the numbers do not explain. "" = no lede. */
fun lede(day: DayDto): String {
    if (day.full_leave && day.school_day) return "Du bist beurlaubt und musst nicht in die Schule."
    if (day.lessons.isEmpty()) {
        if (day.brk != null) return ""
        if (!day.in_window) return "Für diesen Tag liegen noch keine Stundenplandaten vor."
        return "Für diesen Tag ist kein Unterricht eingetragen."
    }
    if (day.all_cancelled) {
        if (day.lessons.any { it.state == "leave" }) return "Du bist beurlaubt und musst nicht in die Schule."
        return if (day.has_eva) "Nur EVA oder Entfall, du musst nicht in die Schule." else "Der gesamte Unterricht fällt aus."
    }
    return ""
}

/** The weekday and the italic rest of "Montag, 7. Dezember". rest is null when there is no ", ". */
fun splitLabel(label: String): Pair<String, String?> {
    val parts = label.split(", ")
    return parts[0] to parts.getOrNull(1)
}

/** Cancelled, EVA and leave: you do not have to be at school for these. */
fun isFree(lesson: LessonDto): Boolean = lesson.state in setOf("cancelled", "eva", "leave")

/** The meta line of a lesson row, in the order of heute.js lessonRow(). */
fun lessonMeta(lesson: LessonDto): List<MetaItem> {
    val meta = mutableListOf<MetaItem>()
    if (lesson.state == "exam" || lesson.state == "external" || lesson.lesson_count > 1) {
        meta += MetaItem("${lesson.start}–${lesson.end} Uhr", mono = true)
    }
    if (lesson.state == "substitution" && lesson.original_subject.isNotEmpty() && lesson.original_subject != lesson.subject) {
        meta += MetaItem("statt ${lesson.original_subject}", faint = true)
    }
    if (lesson.teacher.isNotEmpty()) meta += MetaItem(lesson.teacher)
    if (lesson.course.isNotEmpty() && lesson.course != lesson.subject) meta += MetaItem(lesson.course, mono = true)
    if (lesson.room.isNotEmpty()) {
        val was = if (lesson.state == "room-change" && lesson.original_room.isNotEmpty()) "statt ${lesson.original_room}" else null
        meta += MetaItem(lesson.room, mono = true, was = was)
    }
    return meta
}

/** An exam has no hour number: the first letter of its type (K, T) is shown instead. */
fun lessonHour(lesson: LessonDto): String =
    if (lesson.state == "exam") lesson.exam_type.ifEmpty { "K" }.take(1).uppercase()
    else lesson.hour.ifEmpty { "–" }

/** One entry of the lesson list: a lesson (with its index for the reveal delay) or a gap row. */
sealed interface LessonItem {
    data class Lesson(val lesson: LessonDto, val index: Int) : LessonItem
    data class Gap(val text: String) : LessonItem
}

/**
 * Lessons with "Pause · N Min." or "Freistunde · N Min." (gap over 30 min) between them.
 * A gap row needs at least 15 min after the last lesson that is not free, and the next lesson must not be free.
 */
fun lessonItems(lessons: List<LessonDto>): List<LessonItem> {
    val rows = mutableListOf<LessonItem>()
    var previousEnd: Int? = null
    lessons.forEachIndexed { i, lesson ->
        val start = minutesOf(lesson.start)
        val prev = previousEnd
        if (prev != null && start != null && start - prev >= 15 && !isFree(lesson)) {
            val gap = start - prev
            rows += LessonItem.Gap("${if (gap > 30) "Freistunde" else "Pause"} · $gap Min.")
        }
        rows += LessonItem.Lesson(lesson, i)
        if (!isFree(lesson) && lesson.end.isNotEmpty()) previousEnd = minutesOf(lesson.end)
    }
    return rows
}

/** Beginn, Schluss and the number of changes. */
fun glanceItems(day: DayDto): List<GlanceItem> {
    val n = day.changes.size
    return listOf(
        GlanceItem(day.start.orEmpty().ifEmpty { "–" }, "Beginn", if (day.late_start) "statt ${day.planned_start.orEmpty()}" else null),
        GlanceItem(day.end.orEmpty().ifEmpty { "–" }, "Schluss", if (day.early_end) "statt ${day.planned_end.orEmpty()}" else null),
        GlanceItem(n.toString(), if (n == 1) "Änderung" else "Änderungen", alert = n > 0),
    )
}

/** State of the current lesson: progress 0..1 and the minutes left. */
data class NowState(val progress: Float, val left: Int)

/**
 * heute.js updateNow() for one lesson. Only on the device's today, and never for cancelled, EVA or leave.
 * minutes = minutes since midnight on the device.
 */
fun nowState(lesson: LessonDto, dayIso: String, deviceToday: String, minutes: Int): NowState? {
    if (dayIso != deviceToday || isFree(lesson)) return null
    val start = minutesOf(lesson.start) ?: return null
    val end = minutesOf(lesson.end) ?: return null
    if (minutes < start || minutes >= end) return null
    return NowState((minutes - start).toFloat() / (end - start), end - minutes)
}

/** Tag text of an EVA hour: "6. Std" or "EVA". */
fun evaTag(hour: String): String = if (hour.isNotEmpty()) "$hour. Std" else "EVA"

/** Homework due on this day that is not already listed under EVA. */
fun homeworkDue(day: DayDto): List<HomeworkDto> {
    val evaIds = day.eva.flatMap { e -> e.tasks.map { it.id } }.toSet()
    return day.homework_due.filter { it.id !in evaIds }
}

/** Today's exams and up to 3 upcoming ones. Falls back to next_exam if it lies after the window. */
fun examsToShow(day: DayDto, nextExam: ExamDto?): Pair<List<ExamDto>, List<ExamDto>> {
    val today = day.exams_today
    var upcoming = day.exams_upcoming.filter { it.date != day.date }.take(3)
    if (today.isEmpty() && upcoming.isEmpty() && nextExam != null && nextExam.date > day.date) upcoming = listOf(nextExam)
    return today to upcoming
}

/** Row title of an exam: the hour for "kein Unterricht" placeholders, else the subject. */
fun examTitle(e: ExamDto): String =
    if (isNoLessonPlaceholder(e.subject) && e.hour.isNotEmpty()) "${e.hour}. Stunde" else e.subject

/** "Do 10.12., 3. Stunde · comment" (or "start–end Uhr" for own entries without hour). */
fun examSub(e: ExamDto): String {
    val time = when {
        e.hour.isNotEmpty() -> ", ${e.hour}. Stunde"
        e.manual && e.start.isNotEmpty() -> ", ${e.start}–${e.end} Uhr"
        else -> ""
    }
    val comment = if (e.comment.isNotEmpty()) " · ${e.comment}" else ""
    return shortDate(e.date) + time + comment
}

/** Days until the exam, counted from the shown day. */
fun examAside(e: ExamDto, dayIso: String): String = inDays(e.date, dayIso)

/** "ganztägig" or "10:00 Uhr", plus " · location". */
fun eventSub(ev: EventDto): String {
    val time = if (ev.all_day) "ganztägig" else ev.start.slice11to16() + " Uhr"
    return time + if (ev.location.isNotEmpty()) " · ${ev.location}" else ""
}

/** JS start.slice(11, 16): the "HH:MM" of an ISO timestamp. */
fun String.slice11to16(): String = if (length <= 11) "" else substring(11, minOf(16, length))

/** "1 ungelesener Elternbrief und 2 neue Nachrichten", or null when nothing is unread. */
fun inboxText(letters: Int, messages: Int): String? {
    val parts = mutableListOf<String>()
    if (letters != 0) parts += plural(letters, "ungelesener Elternbrief", "ungelesene Elternbriefe")
    if (messages != 0) parts += plural(messages, "neue Nachricht", "neue Nachrichten")
    return if (parts.isEmpty()) null else parts.joinToString(" und ")
}

/** Leave notices are shown only on school days or days with lessons. */
fun showLeaves(day: DayDto): Boolean = day.leaves.isNotEmpty() && (day.school_day || day.lessons.isNotEmpty())

/** "3.–4. Std", "ganztägig" or "bis Fr 11.12.". */
fun leaveSpan(l: LeaveDto): String = l.hours.ifEmpty { if (l.from == l.to) "ganztägig" else "bis ${shortDate(l.to)}" }

/** Notice tone of a bus state (BUS_TONE). */
fun busTone(state: String?): Tone = when (state) {
    "ontime" -> Tone.Green
    "late" -> Tone.Yellow
    "cancelled", "missed" -> Tone.Red
    else -> Tone.Blue
}

fun busHead(state: String?): String = when (state) {
    "ontime" -> "Bus pünktlich"
    "late" -> "Bus verspätet"
    "cancelled" -> "Bus fällt aus"
    "missed" -> "Anschluss verpasst"
    else -> "Bus"
}

/** The bus notice is empty when the bus is off or has no state "none". */
fun busVisible(bus: BusDto?): Boolean = bus != null && bus.enabled && bus.state != "none"

/** Toast after POST /sync: text and whether it is an error. */
fun syncToast(result: SyncResultDto): Pair<String, Boolean> = when {
    !result.ok -> (result.error?.takeIf { it.isNotEmpty() } ?: "Abruf fehlgeschlagen") to true
    result.changes != 0 -> plural(result.changes, "Änderung gefunden", "Änderungen gefunden") to false
    else -> "Keine Änderungen" to false
}

/** The first school holiday after today: "Weihnachtsferien in 15 Tagen". */
fun holidayLine(holidays: List<HolidayDto>, today: String): String? {
    val h = holidays.firstOrNull { it.kind == "school" && it.start > today } ?: return null
    return "${h.name} ${inDays(h.start, today)}"
}

/** Label of a stepper arrow: "Vorheriger Schultag, Mo 07.12.". */
fun stepLabel(what: String, iso: String): String =
    if (iso.length >= 10) "$what, ${shortDate(iso)}" else what

/** The eyebrow's class part, or null. */
fun classPart(data: OverviewDto): String? = data.status.className?.let { "· Klasse $it" }
