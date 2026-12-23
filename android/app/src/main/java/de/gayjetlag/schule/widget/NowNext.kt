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
 * - after: the lesson after the shown one, for the wide widget.
 * - end: end of the last lesson of the day ("13:05"), or null.
 * - left: lessons of the day that are not over yet (all of them for a later day).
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
    val after: Slot? = null,
    val end: String? = null,
    val left: Int = 0,
)

/** One lesson as a block of the wide widget: "Danach · 09:45", "Deutsch", "A112". */
data class Slot(val eyebrow: String, val title: String, val detail: String, val alert: Boolean)

private fun slot(lesson: LessonDto?): Slot? = lesson?.let {
    Slot("Danach · ${it.start}", shortSubject(it.subject), lessonDetail(it), hasChange(it))
}

/** Short names for subjects with a long name. A widget cell has space for about 10 letters. */
private val SHORT_SUBJECTS = mapOf(
    "Sozialwissenschaften" to "Sowi",
    "Sozialwissenschaften/Wirtschaft" to "Sowi/Wirtschaft",
    "Erziehungswissenschaft" to "Pädagogik",
)

/**
 * The subject name for the widget and the notification: "Katholische Religionslehre" -> "Religion",
 * "Praktische Philosophie" -> "Philosophie". Short names do not change.
 */
fun shortSubject(subject: String): String {
    SHORT_SUBJECTS[subject]?.let { return it }
    var name = subject.trim()
    if (name.length <= 12) return name
    val words = name.split(' ')
    // "Katholische", "Evangelische", "Praktische": an adjective before the subject.
    if (words.size == 2 && words[0].endsWith("e")) name = words[1]
    // "Religionslehre" -> "Religion": drop "lehre" and the linking "s" before it.
    if (name.endsWith("lehre") && name.length > "slehre".length) name = name.removeSuffix("lehre").removeSuffix("s")
    return name
}

/** The small line of a wide widget block: "Pause bis 11:35", "Morgen ab 07:55", "Danach 11:35". */
fun compactEyebrow(eyebrow: String): String =
    eyebrow.replace(" · bis ", " bis ").replace(" · Beginn ", " ab ").replace("Freistunde", "Frei").replace(" · ", " ")

/**
 * The text of the "Laufende Stunde" notification below the subject: "bis 09:25 · A112",
 * "Pause bis 09:45 · A115", "ab 07:55 · A112". The time comes first, because the Now Bar of Samsung
 * has space for about 25 letters and does not show the countdown.
 */
fun liveText(view: NowNext): String {
    val time = view.eyebrow.removePrefix("Jetzt · ").replace("Gleich · ", "ab ").replace("Freistunde", "Frei").replace(" · ", " ")
    return listOf(time, view.detail).filter { it.isNotEmpty() }.joinToString(" · ")
}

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
        parts += "statt ${shortSubject(lesson.original_subject)}"
    } else if (lesson.state != "regular" && lesson.state != "room-change") {
        STATE_LABEL[lesson.state]?.let { parts += it.first }
    }
    return parts.joinToString(" · ")
}

/** True when the lesson is not as planned (substitution, room change, exam, extra lesson). */
fun hasChange(lesson: LessonDto): Boolean = lesson.state in setOf("substitution", "room-change", "extra", "exam")

private fun nextLine(lesson: LessonDto?): String? = lesson?.let {
    listOf("Danach: ${shortSubject(it.subject)}", it.room, it.start).filter { s -> s.isNotEmpty() }.joinToString(" · ")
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
            title = shortSubject(first.subject),
            detail = lessonDetail(first),
            next = nextLine(lessons.getOrNull(1)),
            alert = hasChange(first),
            changes = changes,
            after = slot(lessons.getOrNull(1)),
            end = lastEndOf(lessons),
            left = lessons.size,
        )
    }

    // Today.
    val firstStart = minutesOf(lessons.first().start)!!
    val lastEnd = lessons.maxOf { minutesOf(it.end)!! }
    val live = minutes >= firstStart - LIVE_LEAD && minutes < lastEnd
    val end = lastEndOf(lessons)
    val left = lessons.count { minutesOf(it.end)!! > minutes }
    val current = lessons.lastOrNull { minutesOf(it.start)!! <= minutes && minutes < minutesOf(it.end)!! }
    if (current != null) {
        val currentEnd = minutesOf(current.end)!!
        val following = lessons.firstOrNull { minutesOf(it.start)!! >= currentEnd }
        return NowNext(
            eyebrow = "Jetzt · bis ${current.end}",
            title = shortSubject(current.subject),
            detail = lessonDetail(current),
            next = nextLine(following),
            now = true,
            alert = hasChange(current),
            changes = changes,
            countdownTo = currentEnd,
            live = live,
            after = slot(following),
            end = end,
            left = left,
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
            title = shortSubject(upcoming.subject),
            detail = lessonDetail(upcoming),
            next = nextLine(after),
            alert = hasChange(upcoming),
            changes = changes,
            countdownTo = start,
            live = live,
            after = slot(after),
            end = end,
            left = left,
        )
    }
    return NowNext("Heute · Schluss $end", "Unterricht vorbei", changes = changes, end = end)
}

private fun lastEndOf(lessons: List<LessonDto>): String = lessons.maxBy { minutesOf(it.end)!! }.end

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
