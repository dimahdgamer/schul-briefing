package de.gayjetlag.schule.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import de.gayjetlag.schule.ui.theme.LocalContentColor
import de.gayjetlag.schule.ui.theme.Radii
import de.gayjetlag.schule.ui.theme.SchulTheme
import de.gayjetlag.schule.ui.theme.Spacing

/** Surface + 1dp border + radius: the base of .card, .list, .tile and more. */
@Composable
fun Modifier.surfaceBox(shape: Shape = Radii.lg, fill: Color = SchulTheme.colors.surface): Modifier {
    val c = SchulTheme.colors
    return this.clip(shape).background(fill, shape).border(1.dp, c.border, shape)
}

/**
 * .card: surface, 1dp border, radius 12. pad = .card.pad (20dp, 24/28dp from 640dp width).
 * onClick makes it a pressable card (a.card / button.card).
 */
@Composable
fun Card(
    modifier: Modifier = Modifier,
    pad: Boolean = false,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val wide = LocalConfiguration.current.screenWidthDp >= 640
    val padding = when {
        !pad -> PaddingValues(0.dp)
        wide -> PaddingValues(horizontal = 28.dp, vertical = 24.dp)
        else -> PaddingValues(Spacing.cardPad)
    }
    CompositionLocalProvider(LocalInContainer provides true) {
        Column(
            modifier
                .fillMaxWidth()
                .surfaceBox()
                .then(if (onClick != null) Modifier.tap(onClick = onClick) else Modifier)
                .padding(padding),
            content = content,
        )
    }
}

/** .tile: label on top, big value, optional note. Use inside Bento. */
@Composable
fun Tile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    note: String? = null,
    valueColor: Color = Color.Unspecified,
    onClick: (() -> Unit)? = null,
) {
    TileBox(modifier, onClick) {
        Text(label, style = SchulTheme.type.tileLabel, color = SchulTheme.colors.muted)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(value, style = SchulTheme.type.tileValue, color = if (valueColor == Color.Unspecified) SchulTheme.colors.ink else valueColor)
            if (note != null) Text(note, style = SchulTheme.type.tileNote, color = SchulTheme.colors.muted)
        }
    }
}

/** Free tile: column with space-between, min height 104, padding 16/18, gap 10. */
@Composable
fun TileBox(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    CompositionLocalProvider(LocalInContainer provides true) {
        Column(
            modifier
                .heightIn(min = Spacing.tileMinHeight)
                .surfaceBox()
                .then(if (onClick != null) Modifier.tap(onClick = onClick) else Modifier)
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.SpaceBetween,
            content = content,
        )
    }
}

/**
 * .bento: equal columns (2 by default), gap 10. All cells in one row get the height of the tallest,
 * like CSS grid stretch. Children should fill the given height (TileBox does).
 */
@Composable
fun Bento(
    modifier: Modifier = Modifier,
    columns: Int = 2,
    gap: Dp = Spacing.gap,
    content: @Composable () -> Unit,
) {
    Layout(content, modifier.fillMaxWidth()) { measurables, constraints ->
        val gapPx = gap.roundToPx()
        val width = constraints.maxWidth
        val colW = ((width - gapPx * (columns - 1)) / columns).coerceAtLeast(0)
        val rows = measurables.chunked(columns)
        val placeables = rows.map { row ->
            val h = row.maxOf { it.minIntrinsicHeight(colW) }
            row.map { it.measure(Constraints.fixed(colW, h)) }
        }
        val height = placeables.sumOf { r -> r.maxOf { it.height } } + gapPx * (rows.size - 1).coerceAtLeast(0)
        layout(width, height) {
            var y = 0
            placeables.forEach { row ->
                row.forEachIndexed { i, p -> p.placeRelative(i * (colW + gapPx), y) }
                y += row.maxOf { it.height } + gapPx
            }
        }
    }
}

/** One cell of the Glance row. key2 is the faint second line (the "em" of .glance-key). */
data class GlanceItem(val value: String, val key: String, val key2: String? = null, val alert: Boolean = false)

/** .glance: equal cells in one card with 1dp dividers (Beginn, Schluss, Änderungen on Heute). */
@Composable
fun GlanceRow(items: List<GlanceItem>, modifier: Modifier = Modifier) {
    val c = SchulTheme.colors
    val t = SchulTheme.type
    Row(modifier.fillMaxWidth().height(IntrinsicSize.Min).surfaceBox()) {
        items.forEachIndexed { i, item ->
            if (i > 0) Box(Modifier.width(1.dp).fillMaxHeight().background(c.border))
            Column(
                Modifier.weight(1f).padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 13.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(item.value, style = t.glanceValue, color = if (item.alert) c.yellow else c.ink, maxLines = 1)
                Column {
                    Text(item.key, style = t.glanceKey, color = c.muted)
                    if (item.key2 != null) Text(item.key2, style = t.glanceKey, color = c.faint)
                }
            }
        }
    }
}

/**
 * Vertical stack with 1dp divider lines between the children (the "li + li" border-top of .list, .lessons, .mini).
 */
@Composable
fun DividedColumn(
    modifier: Modifier = Modifier,
    divider: Color = SchulTheme.colors.border,
    content: @Composable () -> Unit,
) {
    val lines = remember { ArrayList<Int>() }
    Layout(
        content,
        modifier.drawBehind {
            val w = 1.dp.toPx()
            lines.forEach { y -> drawRect(divider, Offset(0f, y.toFloat()), Size(size.width, w)) }
        },
    ) { measurables, constraints ->
        val line = 1.dp.roundToPx()
        val loose = constraints.copy(minHeight = 0)
        val placeables = measurables.map { it.measure(loose) }
        val width = placeables.maxOfOrNull { it.width }?.coerceAtLeast(constraints.minWidth) ?: constraints.minWidth
        val height = placeables.sumOf { it.height } + line * (placeables.size - 1).coerceAtLeast(0)
        layout(width, height.coerceAtLeast(constraints.minHeight)) {
            lines.clear()
            var y = 0
            placeables.forEachIndexed { i, p ->
                if (i > 0) {
                    lines.add(y)
                    y += line
                }
                p.placeRelative(0, y)
                y += p.height
            }
        }
    }
}

/** .list: surface card with radius 12 and dividers between rows. Put ListRow children inside. */
@Composable
fun ListGroup(
    modifier: Modifier = Modifier,
    shape: Shape = Radii.lg,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalInContainer provides true, LocalContentColor provides SchulTheme.colors.text) {
        DividedColumn(modifier.fillMaxWidth().surfaceBox(shape), content = content)
    }
}
