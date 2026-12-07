package de.gayjetlag.schule.ui.screens.verlauf

import de.gayjetlag.schule.net.dto.VerlaufEvent
import de.gayjetlag.schule.ui.components.Tone
import de.gayjetlag.schule.util.parseTimestamp
import de.gayjetlag.schule.util.relativeDay
import java.time.ZoneId

/** Icon, tone and the label for screen readers of one event category (verlauf.js CATEGORY). */
data class Category(val icon: String, val tone: Tone, val label: String)

val CATEGORIES: Map<String, Category> = mapOf(
    "lessons" to Category("calendar-x", Tone.Yellow, "Stundenplan"),
    "homework" to Category("notebook", Tone.Neutral, "Hausaufgaben"),
    "exams" to Category("exam", Tone.Red, "Klassenarbeit"),
    "letters" to Category("envelope-simple", Tone.Blue, "Elternbrief"),
    "messages" to Category("chat-circle-text", Tone.Blue, "Nachricht"),
    "calendar" to Category("calendar-dots", Tone.Green, "Termin"),
    "briefing" to Category("sun-horizon", Tone.Neutral, "Briefing"),
    "bus" to Category("bell-simple", Tone.Yellow, "Bus"),
    "moodle" to Category("student", Tone.Violet, "Moodle"),
    "reminder" to Category("bell-ringing", Tone.Red, "Erinnerung"),
    "system" to Category("warning-circle", Tone.Red, "System"),
)

/** Unknown categories get the bell and the raw category as label. */
fun categoryOf(category: String): Category = CATEGORIES[category] ?: Category("bell-simple", Tone.Neutral, category)

/** A run of events on the same local day, with its heading (Heute, Gestern, weekday, short date). */
data class DayGroup(val day: String, val heading: String, val items: List<VerlaufEvent>)

/** Local ISO day of a timestamp, or "" if it cannot be read. */
fun localDay(timestamp: String?, zone: ZoneId): String =
    parseTimestamp(timestamp, zone)?.atZone(zone)?.toLocalDate()?.toString() ?: ""

/**
 * Groups like verlauf.js rows(): a new heading each time the day changes from one item to the next.
 * The list comes newest first, so each day is one run.
 */
fun groupByDay(items: List<VerlaufEvent>, todayIso: String, zone: ZoneId = ZoneId.systemDefault()): List<DayGroup> {
    val out = mutableListOf<DayGroup>()
    var day: String? = null
    var run = mutableListOf<VerlaufEvent>()
    fun flush() {
        val d = day ?: return
        out += DayGroup(d, if (d.isEmpty()) "" else relativeDay(d, todayIso), run)
    }
    for (item in items) {
        val d = localDay(item.created_at, zone)
        if (d != day) {
            flush()
            day = d
            run = mutableListOf()
        }
        run += item
    }
    flush()
    return out
}

/** In-app target of an event: only urls that start with "/#/" link, as the hash "#/...". */
fun eventLink(url: String?): String? = if (url != null && url.startsWith("/#/")) url.substring(1) else null
