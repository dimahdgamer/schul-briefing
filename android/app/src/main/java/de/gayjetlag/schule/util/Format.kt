package de.gayjetlag.schule.util

import java.math.BigDecimal
import java.math.RoundingMode
import java.net.URLEncoder

// Port of the small formatters in frontend/js/ui.js.

/** Number with a comma and fixed digits, "–" for null (like toFixed). */
fun decimal(value: Number?, digits: Int = 2): String {
    if (value == null) return "–"
    val d = value.toDouble()
    if (d.isNaN()) return "NaN"
    return BigDecimal(d).setScale(digits, RoundingMode.HALF_UP).toPlainString().replace('.', ',')
}

/** "1 Stunde", "3 Stunden". */
fun plural(n: Int, one: String, many: String): String = "$n ${if (n == 1) one else many}"

private val NO_LESSON = Regex("""^\s*kein\s+unterricht\b""", RegexOption.IGNORE_CASE)

/** The school enters exam days as "kein Unterricht". Show the hour range instead of this subject. */
fun isNoLessonPlaceholder(subject: String?): Boolean = NO_LESSON.containsMatchIn(subject ?: "")

/** Query string like ui.js query(): drops null and empty values, "" when nothing is left. */
fun query(vararg params: Pair<String, Any?>): String = query(params.toMap())

fun query(params: Map<String, Any?>): String {
    val parts = params.filter { (_, v) -> v != null && v.toString().isNotEmpty() }
        .map { (k, v) -> enc(k) + "=" + enc(v.toString()) }
    return if (parts.isEmpty()) "" else "?" + parts.joinToString("&")
}

private fun enc(s: String) = URLEncoder.encode(s, Charsets.UTF_8)

/** Lesson state to tag label and tone (ui.js STATE_LABEL). Tone "" is the neutral tag. */
val STATE_LABEL: Map<String, Pair<String, String>> = mapOf(
    "cancelled" to ("Entfall" to "red"),
    "eva" to ("EVA" to "violet"),
    "exam" to ("Klausur" to "red"),
    "leave" to ("Beurlaubt" to "blue"),
    "external" to ("Extern" to ""),
    "substitution" to ("Vertretung" to "yellow"),
    "room-change" to ("Raum" to "blue"),
    "extra" to ("Zusätzlich" to "blue"),
    "event" to ("Termin" to "green"),
)

/** Greeting by local hour, as on the login page. */
fun greeting(hour: Int): String = when {
    hour < 11 -> "Guten Morgen."
    hour < 18 -> "Hallo."
    else -> "Guten Abend."
}
