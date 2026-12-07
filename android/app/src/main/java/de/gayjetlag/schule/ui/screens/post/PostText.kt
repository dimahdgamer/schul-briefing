package de.gayjetlag.schule.ui.screens.post

import de.gayjetlag.schule.net.dto.InboxLetter
import de.gayjetlag.schule.net.dto.InboxThread
import de.gayjetlag.schule.net.dto.ThreadInfo
import de.gayjetlag.schule.util.WEEKDAYS_SHORT
import de.gayjetlag.schule.util.parseTimestamp
import de.gayjetlag.schule.util.shortDate
import java.math.BigDecimal
import java.math.RoundingMode
import java.net.URLEncoder
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

// Pure text helpers of post.js, kept apart from the UI so they can be unit tested.

/** Same limit as Schulmanager. */
const val MESSAGE_LIMIT = 3000

/** The counter shows from this length on. */
const val COUNT_FROM = 2500

/** Image types the server shows inline. Everything else is a file chip. */
val PREVIEW_IMAGES = setOf("image/jpeg", "image/png", "image/gif", "image/webp")

/** Like encodeURIComponent for the ids we put into paths. */
fun enc(value: String): String = URLEncoder.encode(value, "UTF-8").replace("+", "%20")

/** API path of an attachment, without "/api". */
fun filePath(subscriptionId: String, messageId: String, fileId: String): String =
    "/thread/${enc(subscriptionId)}/file/${enc(messageId)}/${enc(fileId)}"

/** One piece of a message text: plain text, or a link when url is set. */
data class TextPart(val text: String, val url: String? = null)

// JS \s in a character class: ASCII whitespace plus the Unicode spaces. The web text is HTML-escaped before the
// match, so quotes and angle brackets end a link there.
private const val NOT_URL = "\\s\\u00a0\\u1680\\u2000-\\u200a\\u2028\\u2029\\u202f\\u205f\\u3000\\ufeff\"'<>"
private val URL_PATTERN = Regex("https?://[^$NOT_URL]+")
private val TRAILING = Regex("[.,;:!?)\\]]+$")

/** post.js linkify(): http(s) links become links, trailing punctuation .,;:!?)] stays outside. */
fun linkParts(text: String): List<TextPart> {
    val out = mutableListOf<TextPart>()
    var pos = 0
    for (m in URL_PATTERN.findAll(text)) {
        if (m.range.first > pos) out += TextPart(text.substring(pos, m.range.first))
        val url = m.value.replace(TRAILING, "")
        out += TextPart(url, url)
        val rest = m.value.substring(url.length)
        if (rest.isNotEmpty()) out += TextPart(rest)
        pos = m.range.last + 1
    }
    if (pos < text.length) out += TextPart(text.substring(pos))
    return out
}

/**
 * post.js when(): "Mi., 03.12. · 14:05" (de-DE short weekday), with a two-digit year when it is not
 * the current year: "Mi., 03.12.25 · 14:05". "" for a missing or broken timestamp.
 */
fun messageTime(timestamp: String?, now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault()): String {
    val at = parseTimestamp(timestamp, zone)?.atZone(zone) ?: return ""
    val sameYear = at.year == now.atZone(zone).year
    val day = at.dayOfMonth.toString().padStart(2, '0')
    val month = at.monthValue.toString().padStart(2, '0')
    val year = if (sameYear) "" else (at.year % 100).toString().padStart(2, '0')
    val weekday = WEEKDAYS_SHORT[at.dayOfWeek.value % 7]
    val time = "${at.hour.toString().padStart(2, '0')}:${at.minute.toString().padStart(2, '0')}"
    return "$weekday., $day.$month.$year · $time"
}

private fun germanFormat(pattern: String) = DecimalFormat(pattern, DecimalFormatSymbols(Locale.GERMANY))

/** Number with German grouping: 2500 → "2.500". */
fun germanInt(n: Int): String = germanFormat("#,##0").format(n.toLong())

/** post.js fileSize(): "" for 0, "N B", "N KB" (rounded), "N,N MB" (at most one decimal). */
fun fileSize(bytes: Long): String {
    if (bytes <= 0) return ""
    if (bytes < 1024) return "$bytes B"
    if (bytes < 1024 * 1024) return "${Math.round(bytes / 1024.0)} KB"
    // Intl rounds the shortest decimal form half up ("halfExpand")
    val mb = BigDecimal((bytes / 1024.0 / 1024.0).toString()).setScale(1, RoundingMode.HALF_UP)
    return germanFormat("#,##0.#").format(mb) + " MB"
}

/** "n / 3.000" below the reply field, or null below COUNT_FROM characters. */
fun countLabel(length: Int): String? =
    if (length < COUNT_FROM) null else "${germanInt(length)} / ${germanInt(MESSAGE_LIMIT)}"

/** "Von X an Y" (either part may be missing), or "". */
fun threadMeta(thread: ThreadInfo): String =
    listOfNotNull(
        thread.sender.takeIf { it.isNotEmpty() }?.let { "Von $it" },
        thread.recipients.takeIf { it.isNotEmpty() }?.let { "an $it" },
    ).joinToString(" ")

/** Recipient line of the send dialog: recipients, else sender, else "". */
fun sendTo(thread: ThreadInfo): String = thread.recipients.ifEmpty { thread.sender }

/** Second line of a thread row: "sender · preview". */
fun threadSub(thread: InboxThread): String =
    thread.sender + if (thread.preview.isNotEmpty()) " · ${thread.preview}" else ""

private fun safeShortDate(iso: String?): String =
    if (iso.isNullOrEmpty()) "" else runCatching { shortDate(iso) }.getOrDefault("")

/** Second line of a letter row: "sender · Mo 07.12.". */
fun letterMeta(letter: InboxLetter): String =
    listOf(letter.sender, safeShortDate(letter.sent_at)).filter { it.isNotEmpty() }.joinToString(" · ")

/** The yellow tag of a letter: "Antwort bis Mo 07.12.", or null without a deadline. */
fun letterDeadline(letter: InboxLetter): String? =
    safeShortDate(letter.deadline).takeIf { it.isNotEmpty() }?.let { "Antwort bis $it" }

/** Total for the head: unread letters plus unread messages. */
fun unreadTotal(threads: List<InboxThread>, letters: List<InboxLetter>): Int =
    letters.count { it.unread } + threads.sumOf { it.unread }
