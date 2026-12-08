package de.gayjetlag.schule.ui.screens.aufgaben

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import de.gayjetlag.schule.AppContainer
import de.gayjetlag.schule.data.Prefs
import de.gayjetlag.schule.nav.AppNavigator
import de.gayjetlag.schule.net.dto.Absence
import de.gayjetlag.schule.net.dto.AbsenceSubject
import de.gayjetlag.schule.net.dto.Absences
import de.gayjetlag.schule.ui.components.Bento
import de.gayjetlag.schule.ui.components.EmptyState
import de.gayjetlag.schule.ui.components.ListGroup
import de.gayjetlag.schule.ui.components.Notice
import de.gayjetlag.schule.ui.components.RowIcon
import de.gayjetlag.schule.ui.components.Segmented
import de.gayjetlag.schule.ui.components.Tag
import de.gayjetlag.schule.ui.components.Text
import de.gayjetlag.schule.ui.components.Tile
import de.gayjetlag.schule.ui.components.Tone
import de.gayjetlag.schule.ui.components.reveal
import de.gayjetlag.schule.ui.theme.SchulTheme
import de.gayjetlag.schule.util.plural
import de.gayjetlag.schule.util.shortDate
import de.gayjetlag.schule.util.timeAgo
import kotlinx.coroutines.launch

/** Gap between all blocks of .fz. */
private val FZ_GAP = 22.dp

@Composable
internal fun AbsencesTab(data: Absences, onlyAtLoad: Boolean, nav: AppNavigator) {
    var onlyUnexcused by remember(data) { mutableStateOf(onlyAtLoad) }
    val filter = data.available && data.has_list

    AufgabenFrame("fehlzeiten", nav, actions = if (!filter) null else {
        {
            Segmented(
                listOf("all" to "Alle", "open" to "Offene"),
                if (onlyUnexcused) "open" else "all",
                { value ->
                    onlyUnexcused = value == "open"
                    val on = onlyUnexcused
                    AppContainer.scope.launch { AppContainer.prefs.setBool(Prefs.ONLY_UNEXCUSED, on) }
                },
            )
        }
    }) {
        if (!data.available) {
            EmptyState("Keine Fehlzeiten", Modifier.reveal(0), text = absenceReasonText(data.reason, data.error))
        } else {
            AbsencesBody(data, onlyUnexcused)
        }
    }
}

@Composable
private fun AbsencesBody(data: Absences, onlyUnexcused: Boolean) {
    val c = SchulTheme.colors
    val open = data.items.filter { it.unexcused }
    val late = data.items.filter { it.late && !it.unexcused }
    val done = data.items.filter { !it.unexcused && !it.late }
    val totals = data.totals
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(FZ_GAP)) {
        Bento(Modifier.reveal(0)) {
            Tile("Fehlstunden", totals.absent.toString(), note = if (totals.total != 0) "von ${totals.total} Stunden" else "dieses Schuljahr")
            Tile(
                "Unentschuldigt", totals.unexcused.toString(),
                note = if (data.has_list) "${plural(data.unexcused_entries, "Eintrag", "Einträge")} offen" else "Stunden",
            )
        }
        when {
            !data.has_list -> MutedText("Deine Schule gibt nur die Statistik frei, keine Einzelliste.", Modifier.reveal(0))
            open.isNotEmpty() -> Block("Noch nicht entschuldigt", aside = open.size.toString()) { AbsenceList(open) }
            else -> Notice("Alle Fehlzeiten sind entschuldigt.", Modifier.reveal(0), tone = Tone.Green, icon = "check")
        }
        if (!onlyUnexcused && late.isNotEmpty()) {
            Block("Verspätungen", aside = late.size.toString()) {
                MutedText(
                    "Unter 45 Minuten. Eine Verspätung lässt sich nicht entschuldigen.",
                    Modifier.padding(top = 5.dp, bottom = 15.dp),
                )
                AbsenceList(late)
            }
        }
        if (!onlyUnexcused && done.isNotEmpty()) {
            Block("Entschuldigt", aside = done.size.toString()) { AbsenceList(done) }
        }
        if (data.by_subject.isNotEmpty()) {
            DisclosureCard("Fehlstunden nach Fach") { SubjectTable(data.by_subject) }
        }
        Text("Stand ${timeAgo(data.fetched_at)}, laut Klassenbuch.", style = SchulTheme.type.body, color = c.muted)
    }
}

@Composable
private fun AbsenceList(items: List<Absence>) {
    ListGroup {
        items.forEachIndexed { i, a -> key(a.id, i) { AbsenceRow(a, Modifier.reveal(i)) } }
    }
}

/** Row: icon by state, short date with the time span, info, and the mark tags. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AbsenceRow(a: Absence, modifier: Modifier) {
    val c = SchulTheme.colors
    val t = SchulTheme.type
    val (icon, tone) = when {
        a.unexcused -> "warning-circle" to Tone.Red
        a.late -> "clock-counter-clockwise" to Tone.Neutral
        else -> "check" to Tone.Green
    }
    Row(
        modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.Top,
    ) {
        RowIcon(icon, tone)
        Column(Modifier.weight(1f)) {
            Row {
                Text(runCatching { shortDate(a.date) }.getOrDefault(a.date), Modifier.alignByBaseline(), style = t.rowTitle, color = c.ink)
                Text(a.span, Modifier.alignByBaseline().padding(start = 8.dp), style = t.tableDate, color = c.muted)
            }
            Text(a.info.joinToString(" · "), Modifier.padding(top = 2.dp), style = t.rowSub, color = c.muted)
            FlowRow(
                Modifier.padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                a.marks.forEach { mark ->
                    val markTone = when (mark) {
                        "Unentschuldigt" -> Tone.Red
                        "Verspätung" -> Tone.Neutral
                        else -> Tone.Green
                    }
                    Tag(mark, tone = markTone)
                }
            }
        }
    }
}

/**
 * The table "Fach | Fehlstunden | unentschuldigt". The number columns take the width of their
 * widest text (like an auto table layout); Fach gets the rest and wraps.
 */
@Composable
private fun SubjectTable(rows: List<AbsenceSubject>) {
    val c = SchulTheme.colors
    val t = SchulTheme.type
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val headers = listOf("Fach", "Fehlstunden", "unentschuldigt").map { it.uppercase() }
    val cells = rows.map { listOf(it.subject, "${it.absent} von ${it.total}", it.unexcused.toString()) }
    fun width(text: String, style: TextStyle): Dp =
        with(density) { measurer.measure(AnnotatedString(text), style, maxLines = 1, softWrap = false).size.width.toDp() } + 1.dp
    val numWidths = (1..2).map { col ->
        maxOf(width(headers[col], t.tableHead), cells.maxOfOrNull { width(it[col], t.tableCell) } ?: 0.dp)
    }
    val line: @Composable () -> Unit = { Box(Modifier.fillMaxWidth().height(1.dp).background(c.border)) }

    @Composable
    fun tableRow(values: List<String>, style: TextStyle, color: androidx.compose.ui.graphics.Color, vertical: Dp) {
        Row(Modifier.fillMaxWidth().padding(vertical = vertical), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(values[0], Modifier.weight(1f), style = style, color = color)
            Text(values[1], Modifier.width(numWidths[0]), style = style, color = color, textAlign = TextAlign.End, maxLines = 1)
            Text(values[2], Modifier.width(numWidths[1]), style = style, color = color, textAlign = TextAlign.End, maxLines = 1)
        }
    }

    Column(Modifier.fillMaxWidth()) {
        tableRow(headers, t.tableHead, c.faint, 6.dp)
        line()
        cells.forEach { row ->
            tableRow(row, t.tableCell, c.text, 8.dp)
            line()
        }
    }
}
