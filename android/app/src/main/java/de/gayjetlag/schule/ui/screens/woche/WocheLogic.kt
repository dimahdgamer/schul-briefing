package de.gayjetlag.schule.ui.screens.woche

import de.gayjetlag.schule.net.dto.ExamDto
import de.gayjetlag.schule.net.dto.LessonDto
import de.gayjetlag.schule.net.dto.WeekDayDto
import de.gayjetlag.schule.ui.screens.heute.slice11to16
import de.gayjetlag.schule.util.addDays
import de.gayjetlag.schule.util.isNoLessonPlaceholder
import de.gayjetlag.schule.util.isoWeek

// Pure text and list logic of woche.js. No Compose here, so JVM tests can check it.

/** Lessons that differ from the plan (not regular, not leave, not cancelled by the user), summed over the week. */
fun weekChanges(days: List<WeekDayDto>): Int =
    days.sumOf { d -> d.lessons.count { it.state != "regular" && it.state != "leave" && !it.own_cancelled } }

/** "07.12." from "2026-12-07". */
fun ddmm(iso: String): String = if (iso.length >= 10) "${iso.substring(8, 10)}.${iso.substring(5, 7)}." else iso

/** "KW 50 · 07.12.–11.12.". */
fun weekRange(monday: String): String = "KW ${isoWeek(monday)} · ${ddmm(monday)}–${ddmm(addDays(monday, 4))}"

/** "· 3 Änderungen", or null for none. */
fun changesPart(n: Int): String? = if (n == 0) null else "· $n ${if (n == 1) "Änderung" else "Änderungen"}"

fun weekHeading(monday: String, thisMonday: String): String = when {
    monday == thisMonday -> "Diese Woche"
    monday > thisMonday -> "Kommende Woche"
    else -> "Vergangene Woche"
}

/** The date part of "Mo 07.12.". */
fun dayNumber(short: String): String = short.split(" ").getOrElse(1) { "" }

/** One row of the mini timeline. */
sealed interface MiniRow {
    data class Leave(val hours: String) : MiniRow
    data class Lesson(val lesson: LessonDto, val right: String) : MiniRow
    data class Exam(val hours: String, val subject: String, val right: String) : MiniRow
    data class Event(val title: String, val time: String) : MiniRow
}

/** What a day column shows. */
sealed interface DayBody {
    data class Note(val text: String) : DayBody
    data class Timeline(val rows: List<MiniRow>, val events: List<MiniRow.Event>) : DayBody
}

/** Right label of a lesson: Entfall, EVA, Beurlaubt, "Vertr. teacher", the room (or "Extern"). */
fun lessonRight(l: LessonDto): String = when (l.state) {
    "cancelled" -> "Entfall"
    "eva" -> "EVA"
    "leave" -> "Beurlaubt"
    "substitution" -> "Vertr. ${l.teacher}"
    "external" -> l.room.ifEmpty { "Extern" }
    else -> l.room
}

/** Exam row: hours ("3–5"), subject (or the type for "kein Unterricht"), type and times on the right. */
fun examRow(e: ExamDto): MiniRow.Exam {
    val hours = e.span.ifEmpty { e.hour.replace("/", "–") }
    val time = if (e.start.isNotEmpty() && e.end.isNotEmpty()) "${e.start}–${e.end}" else e.start
    val right = listOf(e.type, if (hours.isNotEmpty()) "" else time).filter { it.isNotEmpty() }.joinToString(" · ")
    val subject = if (isNoLessonPlaceholder(e.subject) && hours.isNotEmpty()) e.type else e.subject
    return MiniRow.Exam(hours, subject, right)
}

/**
 * Leaves first (only when no lesson has state "leave"), then lessons and exams by start time.
 * Exams without a start count as "00:00", lessons as "99:99"; on equal times exams come first.
 */
fun timelineRows(day: WeekDayDto): List<MiniRow> {
    val leaves = if (day.lessons.any { it.state == "leave" }) emptyList()
    else day.leaves.map { MiniRow.Leave(it.hours.ifEmpty { "ganztägig" }) }
    data class Entry(val at: String, val rank: Int, val row: MiniRow)
    val timeline = day.lessons.map { Entry(it.start.ifEmpty { "99:99" }, 2, MiniRow.Lesson(it, lessonRight(it))) } +
        day.exams.map { Entry(it.start.ifEmpty { "00:00" }, 0, examRow(it)) }
    return leaves + timeline.sortedWith(compareBy<Entry>({ it.at }, { it.rank })).map { it.row }
}

fun dayBody(day: WeekDayDto): DayBody {
    if (!day.holiday.isNullOrEmpty() && day.lessons.isEmpty()) return DayBody.Note(day.holiday)
    if (day.lessons.isEmpty() && day.exams.isEmpty() && day.events.isEmpty() && day.leaves.isEmpty()) {
        return DayBody.Note("Kein Unterricht eingetragen")
    }
    val events = day.events.map { MiniRow.Event(it.title, if (it.all_day) "" else it.start.slice11to16()) }
    return DayBody.Timeline(timelineRows(day), events)
}
