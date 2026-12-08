package de.gayjetlag.schule.ui.screens.einstellungen

import de.gayjetlag.schule.net.dto.CourseDto
import de.gayjetlag.schule.net.dto.BusChoice
import de.gayjetlag.schule.net.dto.BusEntry
import de.gayjetlag.schule.net.dto.BusLeg
import de.gayjetlag.schule.net.dto.FriendDto
import de.gayjetlag.schule.net.dto.NextBriefing
import de.gayjetlag.schule.util.longDate
import de.gayjetlag.schule.util.shortDate
import java.text.Collator
import java.util.Locale

// Pure text logic of einstellungen.js. Parts in mono are marked as Seg(text, mono = true).

/** A piece of text; mono parts use Geist Mono, faint parts the faint colour. */
data class Seg(val text: String, val mono: Boolean = false, val faint: Boolean = false, val bold: Boolean = false)

fun List<Seg>.plain(): String = joinToString("") { it.text }

/** Notification toggles: key, title, help. */
val NOTIFY = listOf(
    Triple("notify_lessons", "Stundenplan", "Entfall, EVA, Vertretung, Raumänderung"),
    Triple("notify_exams", "Klassenarbeiten", "Neu eingetragen, verschoben, entfernt"),
    Triple("notify_homework", "Hausaufgaben", "Neu eingetragene Aufgaben"),
    Triple("notify_letters", "Elternbriefe", "Neue Briefe der Schule"),
    Triple("notify_messages", "Nachrichten", "Neue Nachrichten im Messenger"),
    Triple("notify_calendar", "Termine", "Neue Einträge im Schulkalender"),
    Triple("notify_absences", "Fehlzeiten", "Neue Fehlzeiten im Klassenbuch, auch unentschuldigte"),
    Triple("notify_moodle", "Moodle", "Neue Abgaben und neue Dateien in automatisch aktualisierten Kursen"),
)

/** Friends do not see letters and messages. */
fun notifyRows(owner: Boolean) =
    NOTIFY.filter { (key) -> owner || key !in setOf("notify_letters", "notify_messages") }

val REMINDER_DAYS = listOf(1, 2, 3, 5, 7, 14)

val MODULE_NAMES = mapOf(
    "lessons" to "Stundenplan", "homework" to "Hausaufgaben", "exams" to "Klassenarbeiten",
    "letters" to "Elternbriefe", "threads" to "Nachrichten", "calendar" to "Kalender", "absences" to "Fehlzeiten",
)

fun moduleName(key: String): String = MODULE_NAMES[key] ?: key

/** "N Gerät registriert" / "N Geräte registriert". */
fun devicesText(n: Int): String = "$n ${if (n == 1) "Gerät" else "Geräte"} registriert"

/** Toast after POST /push/test. Null = "Kein Gerät registriert" as an error. */
fun deliveredText(n: Int): String? = if (n > 0) "An $n ${if (n == 1) "Gerät" else "Geräte"} gesendet" else null

/** "Nächstes Briefing: …" line (nextBriefingText). Empty list when nothing is known. */
fun nextBriefingText(next: NextBriefing?, enabled: Boolean): List<Seg> {
    if (!enabled) return listOf(Seg("Das Morgen-Briefing ist ausgeschaltet."))
    if (next == null || next.date.isNullOrEmpty()) return emptyList()
    val why = when (next.mode) {
        "auto" -> " (erste Stunde: ${next.first_hour ?: ""}.)"
        "auto-fallback" -> " (kein Unterricht eingetragen, deshalb die feste Uhrzeit)"
        else -> ""
    }
    return listOf(Seg("Nächstes Briefing: ${longDate(next.date)} um "), Seg(next.time ?: "", mono = true), Seg(why))
}

/** Saved connection of one hour (busConnectionText). */
fun busConnectionText(entry: BusEntry?): List<Seg> {
    if (entry == null) return listOf(Seg("keine Verbindung", faint = true))
    if (entry.legs.isNotEmpty()) return busJourneyText(entry.legs, entry.dest_name)
    val line = if (entry.line.isNotEmpty()) "${entry.line} " else ""
    val direction = if (entry.direction.isNotEmpty()) " → ${entry.direction}" else ""
    return listOf(Seg(entry.time, mono = true), Seg(" ${line}ab ${entry.stop_name.ifEmpty { "Haltestelle" }}$direction"))
}

/** "08:33 751 ab A · 08:43 728 ab B · an 08:55 C" (busJourneyText). */
fun busJourneyText(legs: List<BusLeg>, destName: String?): List<Seg> {
    val out = mutableListOf<Seg>()
    legs.forEachIndexed { i, l ->
        if (i > 0) out += Seg(" · ")
        out += Seg(l.dep, mono = true)
        out += Seg(" ${l.line} ab ${l.from_name}")
    }
    val last = legs.last()
    out += Seg(" · an ")
    out += Seg(last.arr, mono = true)
    out += Seg(" ${destName?.takeIf { it.isNotEmpty() } ?: last.to_name}")
    return out
}

/** Text of one choice button. Journey: "08:33 → 08:55 751 › 728 · 1× umsteigen in X" or "· direkt". */
fun busChoiceText(item: BusChoice, journeys: Boolean): List<Seg> {
    if (!journeys) return listOf(Seg(item.time, mono = true), Seg(" ${item.line} → ${item.direction}"))
    val lines = item.legs.joinToString(" › ") { it.line }
    val change = if (item.changes > 0) {
        " · ${item.changes}× umsteigen in ${item.legs.drop(1).joinToString(", ") { it.from_name }}"
    } else " · direkt"
    return listOf(Seg("${item.time} → ${item.arrival}", mono = true), Seg(" $lines$change"))
}

/** Intro above the choices: "Verbindungen A → B am dd.MM.:" or "Abfahrten ab A am …:". */
fun busChoicesIntro(journeys: Boolean, stop: String, dest: String, date: String): String =
    if (journeys) "Verbindungen $stop → $dest am ${shortDate(date)}:" else "Abfahrten ab $stop am ${shortDate(date)}:"

/** Message when /bus/choices found nothing. */
fun busChoicesEmpty(journeys: Boolean, stop: String, dest: String, start: String): String =
    if (journeys) "Keine Verbindung ab $stop nach $dest vor $start gefunden."
    else "Keine Abfahrten ab $stop vor $start gefunden."

/** Toast after POST /bus/test and whether it is an error. */
fun busTestToast(sent: Boolean, delivered: Int, text: String?): Pair<String, Boolean> {
    val message = if (sent) (if (delivered > 0) "Bus-Meldung gesendet" else "Kein Gerät registriert")
    else text?.takeIf { it.isNotEmpty() } ?: "Nichts zu melden"
    return message to (delivered == 0)
}

/** "dd.MM. bis dd.MM.", "ab …", "bis …" or "" (courseValidity). */
fun courseValidity(from: String?, to: String?): String = when {
    !from.isNullOrEmpty() && !to.isNullOrEmpty() -> "${shortDate(from)} bis ${shortDate(to)}"
    !from.isNullOrEmpty() -> "ab ${shortDate(from)}"
    !to.isNullOrEmpty() -> "bis ${shortDate(to)}"
    else -> ""
}

/** Sub line of a course: label · place · validity, empty parts dropped. */
fun courseSub(c: CourseDto): String =
    listOf(c.label, c.place, courseValidity(c.from, c.to)).filter { it.isNotEmpty() }.joinToString(" · ")

/** Subjects to choose: own subjects plus the chosen ones, distinct, German collation. */
fun subjectChoices(subjects: List<String>, written: List<String>): List<String> {
    val collator = Collator.getInstance(Locale.GERMAN)
    return (subjects + written).distinct().sortedWith(collator)
}

/** Poll interval labels. */
fun pollLabel(m: Int): String = "alle $m Min."

fun weekendPollLabel(m: Int): String = "alle ${if (m >= 60) "${m / 60} Std." else "$m Min."}"

/** Friend help line 1: last update or the login hint. */
fun friendStatusLine(f: FriendDto, timeAgo: (String?) -> String): String =
    if (f.state == "needs_login") "Das Login stimmt nicht mehr, dein Freund muss es auf seiner Seite erneuern."
    else "zuletzt aktualisiert ${timeAgo(f.last_success)}" + (f.last_error?.takeIf { it.isNotEmpty() }?.let { " · $it" } ?: "")

/** Friend help line 2: what the friend has. */
fun friendUiLine(f: FriendDto): String {
    val base = when (f.ui) {
        "offered" -> "Angeboten. Wird aktiv, sobald dein Freund zustimmt."
        "on" -> "Nutzt die eigene App mit eigenem Zugangscode."
        else -> "Nur der Kalender-Link."
    }
    val extra = if (f.ui == "on") {
        if (f.has_password) " Eigenes Passwort gesetzt." else " Noch kein eigenes Passwort, der Zugangscode gilt."
    } else ""
    return base + extra
}

fun friendWithdrawText(label: String) =
    "Die Oberfläche von $label abschalten? Der Zugangscode wird sofort ungültig, die zusätzlich abgerufenen Daten " +
        "(Hausaufgaben, Fehlzeiten) und die Geräte für Benachrichtigungen werden gelöscht. Der Kalender-Link bleibt."

fun friendResetText(label: String) =
    "Zugang von $label zurücksetzen? Das Passwort wird gelöscht, alle offenen Sitzungen enden. " +
        "$label sieht auf seiner Seite einen neuen Zugangscode und kann ein neues Passwort wählen."

fun friendRemoveText(label: String) =
    "$label entfernen? Gespeichertes Login und alle Daten werden gelöscht, der Kalender-Link hört auf zu funktionieren."

/** "Klasse X · zuletzt erfolgreich …" */
fun accountLine(className: String?, lastSuccess: String): String =
    (if (!className.isNullOrEmpty()) "Klasse $className · " else "") + "zuletzt erfolgreich $lastSuccess"
