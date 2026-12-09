package de.gayjetlag.schule.widget

import de.gayjetlag.schule.net.dto.DayDto
import de.gayjetlag.schule.net.dto.LessonDto
import de.gayjetlag.schule.ui.screens.heute.isFree
import de.gayjetlag.schule.ui.screens.heute.lede
import de.gayjetlag.schule.util.STATE_LABEL
import de.gayjetlag.schule.util.daysBetween
import de.gayjetlag.schule.util.minutesOf
import de.gayjetlag.schule.util.relativeDay
import de.gayjetlag.schule.util.shortDate

// Pure logic of the home screen widget and the "Laufende Stunde" notification.
// No Android here, so that JVM tests can check it.

/** Minutes before the first lesson when the "Laufende Stunde" notification starts. */
const val LIVE_LEAD = 15

/** Before this many minutes the text says "Gleich" instead of "Heute". */
private const val SOON = 60

/**
 * What the widget and the notification show.
 * - eyebrow: small line on top ("Jetzt · bis 09:25", "Morgen · Beginn 07:55").
 * - title: the subject, or a short status ("Weihnachtsferien").
 * - detail: room and change ("N12 · Vertretung"), can be "".
 * - next: the lesson after it ("Danach: Deutsch · A112"), or null.
 * - now: a lesson runs at the moment (amber mark).
 * - alert: the shown lesson has a change.
 * - changes: number of changes of the day.
 * - countdownTo: minutes since midnight of the end of the current lesson or the start of the next one, today only.
 * - live: the "Laufende Stunde" notification is shown now.
 */
data class NowNext(
    val eyebrow: String,
    val title: String,
    val detail: String = "",
    val next: String? = null,
    val now: Boolean = false,
    val alert: Boolean = false,
    val changes: Int = 0,
    val countdownTo: Int? = null,
    val live: Boolean = false,
)

/** The lessons that need you at school, in time order: no free hours, no school events, with valid times. */
fun realLessons(day: DayDto): List<LessonDto> =
    day.lessons
        .filter { it.state != "event" && !isFree(it) && minutesOf(it.start) != null && minutesOf(it.end) != null }
        .sortedBy { minutesOf(it.start) }

/** Room and change of a lesson: "A112 statt A115", "N12 · Vertretung", "Klausur". */
fun lessonDetail(lesson: LessonDto): String {
    val parts = mutableListOf<String>()
    if (lesson.room.isNotEmpty()) {
        parts += if (lesson.state == "room-change" && lesson.original_room.isNotEmpty()) {
            "${lesson.room} statt ${lesson.original_room}"
        } else lesson.room
    }
    if (lesson.state == "substitution" && lesson.original_subject.isNotEmpty() && lesson.original_subject != lesson.subject) {
        parts += "statt ${lesson.original_subject}"
    } else if (lesson.state != "regular" && lesson.state != "room-change") {
        STATE_LABEL[lesson.state]?.let { parts += it.first }
    }
    return parts.joinToString(" · ")
}

/** True when the lesson is not as planned (substitution, room change, exam, extra lesson). */
fun hasChange(lesson: LessonDto): Boolean = lesson.state in setOf("substitution", "room-change", "extra", "exam")

private fun nextLine(lesson: LessonDto?): String? = lesson?.let {
    listOf("Danach: ${it.subject}", it.room, it.start).filter { s -> s.isNotEmpty() }.joinToString(" · ")
}

/**
 * The widget content for the day of GET /overview.
 * day = null: there are no data (not logged in, or not loaded yet).
 * today = device date (ISO), minutes = minutes since midnight on the device.
 */
fun nowNext(day: DayDto?, today: String, minutes: Int): NowNext {
    if (day == null || day.date.isEmpty()) return NowNext("Stundenplan", "Keine Daten", "App öffnen zum Laden")
    val diff = daysBetween(today, day.date)
    if (diff < 0) return NowNext("Stundenplan", "Nicht aktuell", "App öffnen zum Laden")

    val changes = day.changes.size
    val lessons = realLessons(day)
    val brk = day.brk
    if (lessons.isEmpty()) {
        if (brk != null && brk.name.isNotEmpty() && brk.kind != "weekend") {
            val back = if (brk.back.isNotEmpty()) "Wieder ab ${shortDate(brk.back)}" else ""
            return NowNext(relativeDay(day.date, today), brk.name, back)
        }
        val text = lede(day).ifEmpty { "Kein Unterricht eingetragen." }
        return NowNext(relativeDay(day.date, today), "Kein Unterricht", text, changes = changes)
    }

    if (diff > 0) {
        val first = lessons.first()
        return NowNext(
            eyebrow = "${relativeDay(day.date, today)} · Beginn ${first.start}",
            title = first.subject,
            detail = lessonDetail(first),
            next = nextLine(lessons.getOrNull(1)),
            alert = hasChange(first),
            changes = changes,
        )
    }

    // Today.
    val firstStart = minutesOf(lessons.first().start)!!
    val lastEnd = lessons.maxOf { minutesOf(it.end)!! }
    val live = minutes >= firstStart - LIVE_LEAD && minutes < lastEnd
    val current = lessons.lastOrNull { minutesOf(it.start)!! <= minutes && minutes < minutesOf(it.end)!! }
    if (current != null) {
        val end = minutesOf(current.end)!!
        return NowNext(
            eyebrow = "Jetzt · bis ${current.end}",
            title = current.subject,
            detail = lessonDetail(current),
            next = nextLine(lessons.firstOrNull { minutesOf(it.start)!! >= end }),
            now = true,
            alert = hasChange(current),
            changes = changes,
            countdownTo = end,
            live = live,
        )
    }
    val upcoming = lessons.firstOrNull { minutesOf(it.start)!! > minutes }
    if (upcoming != null) {
        val start = minutesOf(upcoming.start)!!
        val previousEnd = lessons.filter { minutesOf(it.end)!! <= minutes }.maxOfOrNull { minutesOf(it.end)!! }
        val eyebrow = when {
            previousEnd == null && start - minutes > SOON -> "Heute · Beginn ${upcoming.start}"
            previousEnd == null -> "Gleich · ${upcoming.start}"
            start - previousEnd > 30 -> "Freistunde · bis ${upcoming.start}"
            else -> "Pause · bis ${upcoming.start}"
        }
        val after = lessons.firstOrNull { minutesOf(it.start)!! >= minutesOf(upcoming.end)!! }
        return NowNext(
            eyebrow = eyebrow,
            title = upcoming.subject,
            detail = lessonDetail(upcoming),
            next = nextLine(after),
            alert = hasChange(upcoming),
            changes = changes,
            countdownTo = start,
            live = live,
        )
    }
    val end = lessons.maxBy { minutesOf(it.end)!! }.end
    return NowNext("Heute · Schluss $end", "Unterricht vorbei", changes = changes)
}

/** True when the day is today and its last lesson is over: then the server already has the next school day. */
fun dayIsOver(day: DayDto?, today: String, minutes: Int): Boolean {
    if (day == null || day.date != today) return false
    val lessons = realLessons(day)
    if (lessons.isEmpty()) return false
    return minutes >= lessons.maxOf { minutesOf(it.end)!! }
}

/**
 * The next minute (since midnight, today) at which the content changes: one hour and LIVE_LEAD minutes
 * before a lesson, its start and its end. 1440 (midnight) when nothing comes today.
 */
fun nextBoundary(day: DayDto?, today: String, minutes: Int): Int {
    if (day == null || day.date != today) return MIDNIGHT
    val points = realLessons(day).flatMap {
        val start = minutesOf(it.start)!!
        listOf(start - SOON, start - LIVE_LEAD, start, minutesOf(it.end)!!)
    }
    return points.filter { it > minutes }.minOrNull()?.coerceAtMost(MIDNIGHT) ?: MIDNIGHT
}

const val MIDNIGHT = 24 * 60
