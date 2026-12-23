package de.gayjetlag.schule.widget

import de.gayjetlag.schule.net.dto.DayDto
import de.gayjetlag.schule.net.dto.ExamDto
import de.gayjetlag.schule.net.dto.ExamsPage
import de.gayjetlag.schule.net.dto.Homework
import de.gayjetlag.schule.net.dto.Inbox
import de.gayjetlag.schule.net.dto.InboxThread
import de.gayjetlag.schule.net.dto.LessonDto
import de.gayjetlag.schule.net.dto.MoodleDeadline
import de.gayjetlag.schule.net.dto.OverviewDto
import de.gayjetlag.schule.net.dto.WeekDayDto
import de.gayjetlag.schule.net.dto.WeekDto
import de.gayjetlag.schule.ui.screens.heute.isFree
import de.gayjetlag.schule.util.STATE_LABEL
import de.gayjetlag.schule.util.addDays
import de.gayjetlag.schule.util.daysBetween
import de.gayjetlag.schule.util.inDays
import de.gayjetlag.schule.util.minutesOf
import de.gayjetlag.schule.util.mondayOf
import de.gayjetlag.schule.util.parseDate
import de.gayjetlag.schule.util.parseTimestamp
import de.gayjetlag.schule.util.plural
import de.gayjetlag.schule.util.relativeDay
import de.gayjetlag.schule.util.shortDate

// Pure logic of the widgets W3 to W13 (docs/widgets.md). The iOS app has the same rules in
// ios/Shared/Logic/WidgetLogic.swift and WidgetPlans.swift. No Android here, so that JVM tests can check it.

/** "Heute", "Morgen", else "Mo 22.12.". */
fun dayName(date: String, today: String): String =
    if (daysBetween(today, date) in 0..1) relativeDay(date, today) else shortDate(date)

/** "07:55–13:10", or "" for a day without lessons. */
fun timeSpan(day: DayDto): String {
    val lessons = realLessons(day)
    val start = day.start.orEmpty().ifEmpty { lessons.firstOrNull()?.start.orEmpty() }
    val end = day.end.orEmpty().ifEmpty { lessons.maxByOrNull { minutesOf(it.end)!! }?.end.orEmpty() }
    return listOf(start, end).filter { it.isNotEmpty() }.joinToString("–")
}

// ── W3 Tagesplan ─────────────────────────────────────────────────────

sealed interface PlanRow {
    data object Gap : PlanRow
    data class Lesson(val lesson: LessonDto) : PlanRow
}

/** All lessons and exams of the day in time order. A gap of more than 30 minutes becomes a "Freistunde" row. */
fun planRows(day: DayDto): List<PlanRow> {
    val exams = day.exams_today.filter { exam ->
        day.lessons.none {
            it.state == "exam" && (it.id == "exam:${exam.id}" || (it.subject == exam.subject && it.start == exam.start))
        }
    }.map {
        LessonDto(
            id = "exam:${it.id}", date = it.date, hour = it.hour, start = it.start, end = it.end,
            subject = it.subject, state = "exam", exam_type = it.type,
        )
    }
    val rows = mutableListOf<PlanRow>()
    var previousEnd: Int? = null
    (day.lessons + exams).sortedBy { minutesOf(it.start) ?: MIDNIGHT }.forEach { lesson ->
        if (!isFree(lesson)) {
            val start = minutesOf(lesson.start)
            val previous = previousEnd
            if (start != null && previous != null && start > previous + 30) rows += PlanRow.Gap
            minutesOf(lesson.end)?.let { previousEnd = maxOf(previous ?: 0, it) }
        }
        rows += PlanRow.Lesson(lesson)
    }
    return rows
}

/** True when the lesson is over at this time. */
fun isPast(lesson: LessonDto, date: String, today: String, minutes: Int): Boolean =
    date < today || (date == today && (minutesOf(lesson.end) ?: MIDNIGHT) <= minutes)

/** True when the lesson runs at this time and you have to be there. */
fun isRunning(lesson: LessonDto, date: String, today: String, minutes: Int): Boolean =
    date == today && !isFree(lesson) &&
        (minutesOf(lesson.start) ?: MIDNIGHT) <= minutes && minutes < (minutesOf(lesson.end) ?: 0)

// ── W4 Hausaufgaben ──────────────────────────────────────────────────

/** Homework that is not done and not overdue, the next due date first. subject = null: all subjects. */
fun openHomework(items: List<Homework>, today: String, subject: String?): List<Homework> =
    items.filter { !it.done && it.due >= today && (subject == null || it.subject == subject) }.sortedBy { it.due }

/** "heute", "morgen", "Do", "22.12.", with "ca. " before an estimated date. */
fun dueLabel(item: Homework, today: String): String {
    val label = when (daysBetween(today, item.due)) {
        0 -> "heute"
        1 -> "morgen"
        in 2..6 -> shortDate(item.due).take(2)
        else -> shortDate(item.due).drop(3)
    }
    return if (item.due_estimated) "ca. $label" else label
}

// ── W5 Nächste Klausur ───────────────────────────────────────────────

/** The next exam from today on: from GET /overview, else from GET /exams. */
fun nextExam(overview: OverviewDto?, exams: ExamsPage?, today: String): ExamDto? =
    overview?.next_exam?.takeIf { it.date >= today }
        ?: exams?.items?.filter { it.date >= today }?.minWithOrNull(compareBy({ it.date }, { it.start }))?.let {
            ExamDto(
                id = it.id, subject = it.subject, date = it.date, start = it.start, end = it.end,
                hour = it.hour, type = it.type, comment = it.comment, manual = it.manual,
            )
        }

/** "3" -> "3. Std.", "3/4" and "3–4" -> "3.–4. Std.", "" -> "". */
fun hourLabel(hour: String): String {
    val numbers = Regex("\\d+").findAll(hour).map { it.value }.toList()
    return when {
        numbers.isEmpty() -> ""
        numbers.size == 1 -> "${numbers[0]}. Std."
        else -> "${numbers.first()}.–${numbers.last()}. Std."
    }
}

/** "in 5 Tagen", "morgen", "heute 3.–4. Std.". */
fun examTiming(exam: ExamDto, today: String): String =
    if (exam.date == today) listOf("heute", hourLabel(exam.hour)).filter { it.isNotEmpty() }.joinToString(" ")
    else inDays(exam.date, today)

// ── W7 Änderungen ────────────────────────────────────────────────────

/** One change: "3. Mathe" and "Entfall". state gives the colour. */
data class ChangeLine(val subject: String, val change: String, val state: String)

fun changeLines(day: DayDto): List<ChangeLine> {
    val lines = mutableListOf<ChangeLine>()
    val start = day.start.orEmpty()
    if (day.late_start && start.isNotEmpty()) lines += ChangeLine("Später los", "Beginn $start", "substitution")
    if (day.early_end) {
        val end = day.end.orEmpty()
        lines += ChangeLine("Früher Schluss", if (end.isEmpty()) "" else "um $end", "substitution")
    }
    day.changes.forEach {
        val change = when {
            it.state == "room-change" && it.original_room.isNotEmpty() -> "Raum ${it.room} statt ${it.original_room}"
            else -> STATE_LABEL[it.state]?.first ?: it.comment
        }
        val hour = if (it.hour.isEmpty()) "" else "${it.hour}. "
        lines += ChangeLine(hour + shortSubject(it.subject), change, it.state)
    }
    return lines
}

// ── W8 Moodle-Fristen ────────────────────────────────────────────────

/** Overdue deadlines first, then by date and time. */
fun sortedDeadlines(items: List<MoodleDeadline>): List<MoodleDeadline> =
    items.sortedWith(compareBy({ !it.overdue }, { it.date }, { it.time }))

/** "heute 23:59", "morgen", "Fr 26.12.". */
fun deadlineLabel(item: MoodleDeadline, today: String): String = when {
    item.date.isEmpty() -> ""
    item.date == today -> listOf("heute", item.time).filter { it.isNotEmpty() }.joinToString(" ")
    daysBetween(today, item.date) == 1 -> "morgen"
    else -> shortDate(item.date)
}

// ── W9 Woche ─────────────────────────────────────────────────────────

/** Monday of the week to show: the next week from Friday after the last lesson on, and on the weekend. */
fun widgetMonday(day: DayDto?, today: String, minutes: Int): String {
    val monday = mondayOf(today)
    val weekday = daysBetween(monday, today)
    val fridayOver = weekday == 4 && (
        dayIsOver(day, today, minutes) || day?.date.orEmpty() > today ||
            (day?.end.isNullOrEmpty() && minutes >= 16 * 60)
        )
    return if (weekday > 4 || fridayOver) addDays(monday, 7) else monday
}

/** The week as a table: hours are the row labels in time order, cells has one map (label to lesson) per day. */
data class WeekGrid(val days: List<WeekDayDto>, val hours: List<String>, val cells: List<Map<String, LessonDto>>)

private fun rowLabels(hour: String, start: String, count: Int): List<String> {
    val numbers = Regex("\\d+").findAll(hour).mapNotNull { it.value.toIntOrNull() }.toList()
    val first = numbers.firstOrNull()?.takeIf { it in 1..99 } ?: return listOf(start.ifEmpty { "–" })
    val last = maxOf(first, minOf(99, numbers.last()), first + count.coerceIn(1, 12) - 1)
    return (first..last).map { it.toString() }
}

fun weekGrid(week: WeekDto): WeekGrid {
    val times = mutableMapOf<String, String>()
    fun time(label: String, start: String) {
        if (start.isNotEmpty()) times[label] = minOf(times[label] ?: LATE, start)
    }
    val days = (0..4).map { i ->
        val date = addDays(week.monday, i)
        week.days.firstOrNull { it.date == date } ?: WeekDayDto(date = date)
    }
    val cells = days.map { day ->
        val column = mutableMapOf<String, LessonDto>()
        day.lessons.forEach { lesson ->
            rowLabels(lesson.hour, lesson.start, lesson.lesson_count).forEach { label ->
                column[label] = lesson
                time(label, lesson.start)
            }
        }
        // An exam replaces the lesson of its hours, but the room of the lesson stays.
        day.exams.forEach { exam ->
            rowLabels(exam.span.ifEmpty { exam.hour }, exam.start, 1).forEach { label ->
                column[label] = LessonDto(
                    hour = label, start = exam.start, end = exam.end, subject = exam.subject,
                    room = column[label]?.room.orEmpty(), state = "exam", exam_type = exam.type,
                )
                time(label, exam.start)
            }
        }
        column
    }
    val hours = cells.flatMap { it.keys }.distinct()
        .sortedWith(compareBy({ times[it] ?: LATE }, { it.toIntOrNull() ?: 99 }, { it }))
    return WeekGrid(days, hours, cells)
}

private const val LATE = "99:99"

// ── W10 Beginn & Schluss ─────────────────────────────────────────────

/** "später los", "früher Schluss", "alles fällt aus", "beurlaubt", "Kein Unterricht" or "". */
fun hourNotes(day: DayDto): String {
    if (day.full_leave) return "beurlaubt"
    if (day.all_cancelled) return "alles fällt aus"
    val notes = mutableListOf<String>()
    if (day.late_start) notes += "später los"
    if (day.early_end) notes += "früher Schluss"
    if (notes.isEmpty() && timeSpan(day).isEmpty()) notes += day.brk?.name.orEmpty().ifEmpty { "Kein Unterricht" }
    return notes.joinToString(" · ")
}

// ── W11 Ferien-Countdown ─────────────────────────────────────────────

/** ongoing: count = days off that are left. Else count = school days before the holidays. */
data class HolidayCount(val name: String, val count: Int, val ongoing: Boolean)

fun holidayCount(overview: OverviewDto, today: String): HolidayCount? {
    val brk = overview.day.brk
    if (brk != null && brk.kind != "weekend" && overview.day.date == today && brk.back > today) {
        return HolidayCount(brk.name, daysBetween(today, brk.back), true)
    }
    val holidays = overview.holidays
    // In the holidays, the server already gives the first school day after them as the day.
    holidays.firstOrNull { it.kind == "school" && it.start <= today && it.end >= today }?.let {
        val back = overview.next_school_day.takeIf { d -> d > it.end } ?: addDays(it.end, 1)
        return HolidayCount(it.name, daysBetween(today, back), true)
    }
    val next = holidays.filter { it.kind != "public" && it.start > today }.minByOrNull { it.start } ?: return null
    val days = (1 until daysBetween(today, next.start)).count { i ->
        val date = addDays(today, i)
        parseDate(date).dayOfWeek.value <= 5 && holidays.none { it.start <= date && it.end >= date }
    }
    return HolidayCount(next.name, days, false)
}

// ── W12 Post ─────────────────────────────────────────────────────────

/** The unread conversation with the newest message. */
fun latestUnread(inbox: Inbox?): InboxThread? =
    inbox?.threads?.filter { it.unread > 0 }?.maxByOrNull { parseTimestamp(it.last_at)?.toEpochMilli() ?: 0L }

// ── W6 Bus ───────────────────────────────────────────────────────────

/**
 * Minutes of today in which the server watches the bus: from watch minutes before the departure to
 * 30 minutes after it (for a late bus). Null on a day without a bus.
 */
fun busWindow(day: DayDto?, today: String, wanted: String?, watch: Int): IntRange? {
    if (day == null || day.date != today || !day.school_day) return null
    val at = minutesOf(wanted) ?: return null
    return maxOf(0, at - watch.coerceIn(0, MIDNIGHT))..minOf(MIDNIGHT, at + 30)
}

/** The next minute at which the bus widget needs new data: every 15 minutes in the window. */
fun nextBusUpdate(window: IntRange?, minutes: Int): Int? = when {
    window == null || minutes >= window.last -> null
    minutes < window.first -> window.first
    else -> minutes + 15
}

// ── Lock screen (Samsung) ────────────────────────────────────────────

/** Three lines of a widget with 2 x 1 cells. */
data class LockLines(val top: String, val title: String, val bottom: String)

/** A number and a word of a widget with 1 cell. */
data class LockCircle(val value: String, val caption: String)

fun lockLesson(view: NowNext): LockLines = LockLines(compactEyebrow(view.eyebrow), view.title, view.detail)

/** "Heute", "07:55–13:10", then the note or the number of changes. Without lessons the note is the title. */
fun lockHours(day: DayDto, today: String): LockLines {
    val span = timeSpan(day)
    val notes = hourNotes(day)
    val changes = if (day.changes.isEmpty()) "" else plural(day.changes.size, "Änderung", "Änderungen")
    return if (span.isEmpty()) LockLines(dayName(day.date, today), notes, "")
    else LockLines(dayName(day.date, today), span, notes.ifEmpty { changes })
}

/** "5" and "Tage" until the exam. Today: "heute" and "Klausur". */
fun lockExam(exam: ExamDto?, today: String): LockCircle {
    if (exam == null) return LockCircle("–", "Klausur")
    val days = daysBetween(today, exam.date)
    return when {
        days <= 0 -> LockCircle("heute", "Klausur")
        days == 1 -> LockCircle("1", "Tag")
        else -> LockCircle(days.toString(), "Tage")
    }
}

/** "4" and "Schultage" before the holidays, "9" and "Tage frei" in them. */
fun lockHolidays(holiday: HolidayCount?): LockCircle = when {
    holiday == null -> LockCircle("–", "Ferien")
    holiday.ongoing -> LockCircle(holiday.count.toString(), if (holiday.count == 1) "Tag frei" else "Tage frei")
    else -> LockCircle(holiday.count.toString(), if (holiday.count == 1) "Schultag" else "Schultage")
}

// ── Homework done ────────────────────────────────────────────────────

/** The overview after a homework item changed its done state. wasOpen = the item counted as open before. */
fun withHomeworkDone(overview: OverviewDto, id: String, done: Boolean, wasOpen: Boolean?): OverviewDto {
    val delta = when {
        wasOpen == null || wasOpen == !done -> 0
        done -> -1
        else -> 1
    }
    val day = overview.day
    return overview.copy(
        open_homework = maxOf(0, overview.open_homework + delta),
        day = day.copy(
            homework_due = day.homework_due.map { if (it.id == id) it.copy(done = done) else it },
            eva = day.eva.map { e -> e.copy(tasks = e.tasks.map { if (it.id == id) it.copy(done = done) else it }) },
        ),
    )
}
