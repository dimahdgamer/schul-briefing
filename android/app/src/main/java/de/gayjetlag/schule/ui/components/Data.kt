package de.gayjetlag.schule.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.gayjetlag.schule.ui.theme.Radii
import de.gayjetlag.schule.ui.theme.SchulTheme

/** Cell kinds of .data-table: plain text, td.v (mono ink value), td.d (mono muted date). */
enum class CellKind { Text, Value, Date }

data class Cell(val text: String, val kind: CellKind = CellKind.Text)

/**
 * .data-table: uppercase 11sp faint head, 1dp dividers, rows 13.5sp.
 * weights = relative column widths; numeric = columns aligned to the right (.num).
 */
@Composable
fun DataTable(
    headers: List<String>,
    rows: List<List<Cell>>,
    modifier: Modifier = Modifier,
    weights: List<Float> = headers.map { 1f },
    numeric: Set<Int> = emptySet(),
) {
    val c = SchulTheme.colors
    val t = SchulTheme.type
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            headers.forEachIndexed { i, h ->
                Text(
                    h.uppercase(),
                    Modifier.weight(weights.getOrElse(i) { 1f }),
                    style = t.tableHead,
                    color = c.faint,
                    textAlign = if (i in numeric) TextAlign.End else TextAlign.Start,
                    maxLines = 1,
                )
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(c.border))
        rows.forEach { row ->
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEachIndexed { i, cell ->
                    val (style, color) = when (cell.kind) {
                        CellKind.Text -> t.tableCell to c.text
                        CellKind.Value -> t.tableValue to c.ink
                        CellKind.Date -> t.tableDate to c.muted
                    }
                    Text(
                        cell.text,
                        Modifier.weight(weights.getOrElse(i) { 1f }),
                        style = style,
                        color = color,
                        textAlign = if (i in numeric) TextAlign.End else TextAlign.Start,
                    )
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(c.border))
        }
    }
}

/**
 * .eva-row: label | 8dp violet bar on sunken | mono number. Below 480dp the bar takes its own row.
 * fraction is 0..1.
 */
@Composable
fun EvaBar(label: String, fraction: Float, value: String, modifier: Modifier = Modifier) {
    val c = SchulTheme.colors
    val t = SchulTheme.type
    val narrow = LocalConfiguration.current.screenWidthDp < 480
    val bar: @Composable (Modifier) -> Unit = { m ->
        Box(m.height(8.dp).background(c.sunken, Radii.r4)) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(fraction.coerceIn(0f, 1f)).background(c.violet, Radii.r4))
        }
    }
    if (narrow) {
        Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(label, Modifier.weight(1f), style = t.evaLabel, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(value, style = t.evaNum, color = c.muted, maxLines = 1)
            }
            bar(Modifier.fillMaxWidth())
        }
    } else {
        Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(0.28f).widthIn(min = 70.dp), style = t.evaLabel, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            bar(Modifier.weight(0.72f))
            Text(value, style = t.evaNum, color = c.muted, maxLines = 1)
        }
    }
}
