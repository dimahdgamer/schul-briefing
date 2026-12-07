package de.gayjetlag.schule.util

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.time.temporal.IsoFields
import kotlin.math.floor

// Port of the date helpers in frontend/js/ui.js. Dates are ISO strings "YYYY-MM-DD" like on the web.

val WEEKDAYS = listOf("Sonntag", "Montag", "Dienstag", "Mittwoch", "Donnerstag", "Freitag", "Samstag")
val WEEKDAYS_SHORT = listOf("So", "Mo", "Di", "Mi", "Do", "Fr", "Sa")
val MONTHS = listOf(
    "Januar", "Februar", "März", "April", "Mai", "Juni",
    "Juli", "August", "September", "Oktober", "November", "Dezember",
)

/** JS getDay(): 0 = Sunday ... 6 = Saturday. */
private fun LocalDate.jsDay(): Int = dayOfWeek.value % 7

/** Today as ISO date in the device time zone. */
fun todayIso(zone: ZoneId = ZoneId.systemDefault()): String = isoDate(LocalDate.now(zone))

/** "2026-12-07" (also "2026-12-07T08:00") to LocalDate. */
fun parseDate(iso: String): LocalDate = LocalDate.parse(iso.take(10))

fun isoDate(date: LocalDate): String = date.toString()

fun addDays(iso: String, days: Int): String = isoDate(parseDate(iso).plusDays(days.toLong()))

fun daysBetween(fromIso: String, toIso: String): Int =
    ChronoUnit.DAYS.between(parseDate(fromIso), parseDate(toIso)).toInt()

/** "Montag, 7. Dezember". */
fun longDate(iso: String): String {
    val d = parseDate(iso)
    return "${WEEKDAYS[d.jsDay()]}, ${d.dayOfMonth}. ${MONTHS[d.monthValue - 1]}"
}

/** "Mo 07.12.". */
fun shortDate(iso: String): String {
    val d = parseDate(iso)
    return "${WEEKDAYS_SHORT[d.jsDay()]} ${d.dayOfMonth.toString().padStart(2, '0')}.${d.monthValue.toString().padStart(2, '0')}."
}

/** Heute, Morgen, Gestern, Übermorgen, the weekday for 3 to 6 days ahead, else shortDate. */
fun relativeDay(iso: String, todayIso: String): String {
    val diff = daysBetween(todayIso, iso)
    return when {
        diff == 0 -> "Heute"
        diff == 1 -> "Morgen"
        diff == -1 -> "Gestern"
        diff == 2 -> "Übermorgen"
        diff in 3..6 -> WEEKDAYS[parseDate(iso).jsDay()]
        else -> shortDate(iso)
    }
}

/** "heute", "morgen", "vor N Tagen", "in N Tagen". */
fun inDays(iso: String, todayIso: String): String {
    val diff = daysBetween(todayIso, iso)
    return when {
        diff == 0 -> "heute"
        diff == 1 -> "morgen"
        diff < 0 -> "vor ${-diff} Tagen"
        else -> "in $diff Tagen"
    }
}

/** ISO calendar week (KW). */
fun isoWeek(iso: String): Int = parseDate(iso).get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)

fun mondayOf(iso: String): String {
    val d = parseDate(iso)
    return isoDate(d.minusDays((d.dayOfWeek.value - DayOfWeek.MONDAY.value).toLong()))
}

/**
 * Parses a server timestamp like JS new Date(value):
 * with offset or Z = that instant, without offset = local time, date only = UTC midnight.
 */
fun parseTimestamp(value: String?, zone: ZoneId = ZoneId.systemDefault()): Instant? {
    val s = value?.trim()?.replace(' ', 'T')
    if (s.isNullOrEmpty()) return null
    s.toLongOrNull()?.let { return Instant.ofEpochMilli(it) }
    return runCatching { OffsetDateTime.parse(s).toInstant() }
        .recoverCatching { ZonedDateTime.parse(s).toInstant() }
        .recoverCatching { Instant.parse(s) }
        .recoverCatching { LocalDateTime.parse(s).atZone(zone).toInstant() }
        .recoverCatching { LocalDate.parse(s).atStartOfDay(ZoneOffset.UTC).toInstant() }
        .getOrNull()
}

private val HHMM = DateTimeFormatter.ofPattern("HH:mm")
private val DDMM = DateTimeFormatter.ofPattern("dd.MM.")

/** "08:15" in local time, or "" for an empty value. */
fun timeOf(timestamp: String?, zone: ZoneId = ZoneId.systemDefault()): String {
    val instant = parseTimestamp(timestamp, zone) ?: return ""
    return HHMM.format(instant.atZone(zone))
}

private fun jsRound(x: Double): Long = floor(x + 0.5).toLong()

/** "noch nie", "gerade eben", "vor N Min.", "vor N Std.", else "dd.MM. HH:mm". */
fun timeAgo(
    timestamp: String?,
    now: Instant = Instant.now(),
    zone: ZoneId = ZoneId.systemDefault(),
): String {
    if (timestamp.isNullOrEmpty()) return "noch nie"
    val instant = parseTimestamp(timestamp, zone) ?: return "noch nie"
    val seconds = jsRound((now.toEpochMilli() - instant.toEpochMilli()) / 1000.0)
    if (seconds < 60) return "gerade eben"
    val minutes = jsRound(seconds / 60.0)
    if (minutes < 60) return "vor $minutes Min."
    val hours = jsRound(minutes / 60.0)
    if (hours < 24) return "vor $hours Std."
    val local = instant.atZone(zone)
    return DDMM.format(local) + " " + HHMM.format(local)
}

/** "08:15" to minutes since midnight, or null. */
fun minutesOf(hhmm: String?): Int? {
    if (hhmm.isNullOrEmpty()) return null
    val parts = hhmm.split(":")
    val h = parts.getOrNull(0)?.trim()?.toIntOrNull() ?: return null
    val m = parts.getOrNull(1)?.trim()?.take(2)?.toIntOrNull() ?: 0
    return h * 60 + m
}
