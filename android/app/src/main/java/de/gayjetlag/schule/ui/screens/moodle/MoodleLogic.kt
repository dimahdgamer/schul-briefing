package de.gayjetlag.schule.ui.screens.moodle

import de.gayjetlag.schule.net.ApiError
import de.gayjetlag.schule.net.dto.MoodleAssignInfo
import de.gayjetlag.schule.net.dto.MoodleAssignment
import de.gayjetlag.schule.net.dto.MoodleCourse
import de.gayjetlag.schule.net.dto.MoodleDeadline
import de.gayjetlag.schule.net.dto.MoodleFile
import de.gayjetlag.schule.net.dto.MoodleModule
import de.gayjetlag.schule.net.dto.MoodleStatus
import de.gayjetlag.schule.ui.components.Tone
import de.gayjetlag.schule.util.daysBetween
import de.gayjetlag.schule.util.decimal
import de.gayjetlag.schule.util.relativeDay
import de.gayjetlag.schule.util.timeAgo
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.net.URI
import java.time.Instant
import kotlin.math.floor
import kotlin.math.max

// Pure logic of frontend/js/views/moodle.js (no Compose, tested on the JVM).

val MODULE_LABEL: Map<String, String> = mapOf(
    "assign" to "Aufgabe", "quiz" to "Test", "forum" to "Forum", "choice" to "Abstimmung", "feedback" to "Feedback",
    "lesson" to "Lektion", "workshop" to "Workshop", "h5pactivity" to "H5P", "page" to "Seite", "url" to "Link",
    "data" to "Datenbank", "chat" to "Chat", "glossary" to "Glossar",
)

val STATUS_LABEL: Map<String, String> = mapOf(
    "new" to "Noch nicht abgegeben",
    "draft" to "Entwurf, noch nicht abgegeben",
    "submitted" to "Abgegeben",
    "reopened" to "Wieder geöffnet",
)

/** Group key of overdue deadlines. */
const val OVERDUE = "overdue"

/** Summaries and module texts longer than this are collapsed behind "Text anzeigen". */
const val COLLAPSE_CHARS = 280

private fun jsRound(x: Double): Long = floor(x + 0.5).toLong()

/** "12 KB", "1,5 MB", "12 MB"; "" for 0 or an unknown size. */
fun mdlSize(bytes: Long): String {
    if (bytes <= 0) return ""
    if (bytes < 1024 * 1024) return "${max(1L, jsRound(bytes / 1024.0))} KB"
    return "${decimal(bytes / 1024.0 / 1024.0, if (bytes < 10 * 1024 * 1024) 1 else 0)} MB"
}

/** "2026-12-09" → "09.12." */
fun ddmm(iso: String): String = if (iso.length < 10) iso else "${iso.substring(8, 10)}.${iso.substring(5, 7)}."

private val LETTERS = Regex("""^\p{L}+$""")

/** "Heute, 08.12.", "Mittwoch, 09.12." for one-word labels; "Mi 16.12." stays as it is. */
fun dayLabel(iso: String, today: String): String {
    val rel = runCatching { relativeDay(iso, today) }.getOrDefault(iso)
    return if (LETTERS.matches(rel)) "$rel, ${ddmm(iso)}" else rel
}

private fun hhmm(iso: String): String = if (iso.length >= 16) iso.substring(11, 16) else ""

/** "Mittwoch, 09.12. um 23:59 Uhr"; "" without a value. */
fun dueText(iso: String?, today: String): String {
    if (iso.isNullOrEmpty()) return ""
    return "${dayLabel(iso.take(10), today)} um ${hhmm(iso)} Uhr"
}

/** Host name without "www."; "" when the URL cannot be parsed. */
fun host(url: String?): String {
    if (url.isNullOrEmpty()) return ""
    val name = url.toHttpUrlOrNull()?.host ?: runCatching { URI(url).host }.getOrNull() ?: return ""
    return name.removePrefix("www.")
}

// ── Fristen ──────────────────────────────────────────────────────────

/** Deadlines grouped like the web: "overdue" first, then by date (ascending); order kept inside a group. */
fun groupDeadlines(deadlines: List<MoodleDeadline>, today: String): List<Pair<String, List<MoodleDeadline>>> {
    val groups = LinkedHashMap<String, MutableList<MoodleDeadline>>()
    for (d in deadlines) {
        val key = if (d.overdue || d.date < today) OVERDUE else d.date
        groups.getOrPut(key) { mutableListOf() }.add(d)
    }
    return groups.entries
        .sortedWith { a, b ->
            when {
                a.key == OVERDUE && b.key == OVERDUE -> 0
                a.key == OVERDUE -> -1
                b.key == OVERDUE -> 1
                else -> a.key.compareTo(b.key)
            }
        }
        .map { it.key to it.value.toList() }
}

fun groupLabel(key: String, today: String): String = if (key == OVERDUE) "Überfällig" else dayLabel(key, today)

/** Red when overdue, yellow when due today or tomorrow, else neutral. */
fun deadlineTone(key: String, d: MoodleDeadline, today: String): Tone = when {
    key == OVERDUE -> Tone.Red
    (runCatching { daysBetween(today, d.date) }.getOrNull() ?: Int.MAX_VALUE) <= 1 -> Tone.Yellow
    else -> Tone.Neutral
}

fun deadlineIcon(module: String): String = if (module == "quiz") "exam" else "notebook"

/** "Mathe · bis 23:59 Uhr · Aufgabe" */
fun deadlineSub(d: MoodleDeadline): String =
    "${d.course} · bis ${d.time} Uhr" + (MODULE_LABEL[d.module]?.let { " · $it" } ?: "")

/** An assignment with a module id opens in the app. */
fun opensInApp(d: MoodleDeadline): Boolean = d.module == "assign" && d.cmid != 0L

fun assignHash(courseId: Long, cmid: Long): String = "#/moodle?course=$courseId&assign=$cmid"

// ── Kurse ────────────────────────────────────────────────────────────

fun pinLabel(selected: Boolean): String =
    if (selected) "Nicht mehr automatisch aktualisieren" else "Automatisch aktualisieren"

/** "3 Dateien offline · geprüft vor 5 Min." for pinned courses, else the short name. */
fun courseSub(c: MoodleCourse, now: Instant = Instant.now()): String =
    if (c.selected) {
        (if (c.files != 0) "${c.files} Dateien offline · " else "") + "geprüft ${timeAgo(c.checked_at, now)}"
    } else {
        c.short.orEmpty()
    }

/** The three lines of the Kurse footer. */
fun footerLines(s: MoodleStatus, now: Instant = Instant.now()): List<String> = listOf(
    s.user.orEmpty() + (if (!s.site.isNullOrEmpty()) " · ${s.site}" else ""),
    "Stand ${timeAgo(s.last_success, now)}" + (if (!s.last_error.isNullOrEmpty()) " · Letzter Fehler: ${s.last_error}" else ""),
    "Offline gespeichert: ${mdlSize(s.mirror_bytes).ifEmpty { "nichts" }}",
)

fun courseStateLine(selected: Boolean, checkedAt: String?, now: Instant = Instant.now()): String =
    (if (selected) "Wird automatisch aktualisiert, Dateien sind offline gespeichert."
    else "Nicht ausgewählt: Dateien kommen beim Antippen direkt aus Moodle.") + " Stand ${timeAgo(checkedAt, now).removeSuffix(".")}."

// ── Kursinhalt ───────────────────────────────────────────────────────

/** "Ordner · 1,2 MB · 09.12." */
fun fileMeta(f: MoodleFile): String =
    listOf(f.folder.orEmpty(), mdlSize(f.size), f.mtime?.takeIf { it.isNotEmpty() }?.let { ddmm(it.take(10)) }.orEmpty())
        .filter { it.isNotEmpty() }
        .joinToString(" · ")

fun filePath(courseId: Long, fileId: String): String = "/moodle/files/$courseId/$fileId"

/** How a module shows up in the course list. */
enum class ModuleKind { Subsection, Plain, Assign, SingleFile, Generic }

fun moduleKind(m: MoodleModule): ModuleKind = when {
    m.type == "subsection" -> ModuleKind.Subsection
    m.type == "label" || m.type == "files" -> ModuleKind.Plain
    m.type == "assign" -> ModuleKind.Assign
    m.type == "resource" && m.files.size == 1 && m.text.isNullOrEmpty() -> ModuleKind.SingleFile
    else -> ModuleKind.Generic
}

/** Generic modules: is the head row shown? (A resource without text and with no or one file has none.) */
fun showHead(m: MoodleModule): Boolean = m.type != "resource" || m.files.size > 1 || !m.text.isNullOrEmpty()

/** Target of the head row button: the external link, or the Moodle page when the module has nothing else. */
fun openUrl(m: MoodleModule): String = when {
    !m.link.isNullOrEmpty() -> m.link
    m.text.isNullOrEmpty() && m.files.isEmpty() && m.links.isEmpty() -> m.url.orEmpty()
    else -> ""
}

/** Sub line of the head row: "Link · example.org", "Test · in Moodle"; null when there is none. */
fun headSub(m: MoodleModule): String? {
    val label = MODULE_LABEL[m.type].orEmpty()
    val link = m.link.orEmpty()
    if (label.isEmpty() && link.isEmpty()) return null
    val base = listOf(label, host(link)).filter { it.isNotEmpty() }.joinToString(" · ")
    return base + if (link.isEmpty() && openUrl(m).isNotEmpty()) " · in Moodle" else ""
}

fun headIcon(type: String): String = when (type) {
    "url" -> "link"
    "quiz" -> "exam"
    "forum" -> "chat-circle-text"
    else -> "notebook"
}

/** "Aufgabe · bis 09.12. 23:59 Uhr" */
fun assignRowSub(m: MoodleModule): String {
    val due = m.assign?.due
    return "Aufgabe" + if (!due.isNullOrEmpty()) " · bis ${ddmm(due.take(10))} ${hhmm(due)} Uhr" else ""
}

// ── Aufgabe ──────────────────────────────────────────────────────────

fun dueValue(a: MoodleAssignment, today: String): String {
    val due = a.extension?.takeIf { it.isNotEmpty() } ?: a.assign.due?.takeIf { it.isNotEmpty() }
    return if (due != null) dueText(due, today) else "ohne Frist"
}

fun dueNote(a: MoodleAssignment, today: String): String? = when {
    !a.extension.isNullOrEmpty() -> "verlängert"
    !a.assign.cutoff.isNullOrEmpty() -> "Letzte Abgabe ${dueText(a.assign.cutoff, today)}"
    else -> null
}

fun statusLabel(status: String): String = STATUS_LABEL[status] ?: status

/** Always present on the web, maybe empty; a grade without a date starts with " · ". */
fun statusNote(a: MoodleAssignment, today: String): String =
    (if (!a.modified.isNullOrEmpty()) "zuletzt ${dueText(a.modified, today)}" else "") +
        (if (!a.grade.isNullOrEmpty()) " · Bewertung: ${a.grade}" else "")

private fun filesWord(n: Int) = if (n == 1) "Datei" else "Dateien"

/** "höchstens 3 Dateien · je 20 MB · Erlaubt: .pdf, .docx" */
fun limitsLine(info: MoodleAssignInfo): String = listOf(
    if (info.max_files != 0) "höchstens ${info.max_files} ${filesWord(info.max_files)}" else "",
    if (info.max_bytes != 0L) "je ${mdlSize(info.max_bytes)}" else "",
    if (info.types.isNotEmpty()) "Erlaubt: ${info.types.replace(",", ", ")}" else "",
).filter { it.isNotEmpty() }.joinToString(" · ")

private val TYPE_SPLIT = Regex("""[\s,;]+""")

/**
 * Extensions for the picker filter ("pdf", "docx"), or null for no filter:
 * Moodle groups like "document" are unknown, then the web sets no accept attribute.
 */
fun acceptExtensions(types: String): List<String>? {
    val all = types.split(TYPE_SPLIT).filter { it.isNotEmpty() }
    val ext = all.filter { it.startsWith(".") }
    return if (ext.isNotEmpty() && ext.size == all.size) ext.map { it.drop(1).lowercase() } else null
}

/** First failing check of send(final), in the web's order; null when the submission may go on. */
fun validateSubmission(
    info: MoodleAssignInfo,
    pickedSizes: List<Long>,
    keepCount: Int,
    text: String?,
    hasStatement: Boolean,
    accepted: Boolean,
    final: Boolean,
): String? {
    val files = pickedSizes.size
    if (info.max_files != 0 && files + keepCount > info.max_files) {
        return "Höchstens ${info.max_files} ${filesWord(info.max_files)} erlaubt."
    }
    if (info.max_bytes != 0L && pickedSizes.any { it > info.max_bytes }) {
        return "Eine Datei ist größer als ${mdlSize(info.max_bytes)}."
    }
    if (files == 0 && keepCount == 0 && text.isNullOrBlank()) {
        return if (info.file_enabled) "Bitte mindestens eine Datei auswählen." else "Bitte einen Text eingeben."
    }
    if (hasStatement && !accepted && final) return "Bitte die Erklärung bestätigen."
    return null
}

/** Text of the confirm dialog before uploading. */
fun confirmText(name: String, final: Boolean, names: List<String>, removed: List<String>): String = buildString {
    append(if (final) "Jetzt abgeben" else "Als Entwurf speichern")
    append(": „").append(name).append("“?")
    if (names.isNotEmpty()) append("\nDateien:\n").append(names.joinToString("\n") { "• $it" })
    if (removed.isNotEmpty()) append("\nWird entfernt:\n").append(removed.joinToString("\n") { "• $it" })
}

/** Error text of a failed upload: server detail, else 413 text, else "Hochladen fehlgeschlagen (N)". */
fun uploadErrorText(e: ApiError, fileName: String): String = when {
    e.status == 0 || e.status == 401 -> e.message
    !e.detail.isNullOrEmpty() -> e.detail
    e.status == 413 -> "$fileName ist zu groß zum Hochladen."
    else -> "Hochladen fehlgeschlagen (${e.status})"
}

/** Only all-digit ids count, like the web's /^\d+$/. */
fun digitsOrNull(value: String?): Long? = value?.takeIf { it.isNotEmpty() && it.all { ch -> ch in '0'..'9' } }?.toLongOrNull()
