package de.gayjetlag.schule.ui.components

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import de.gayjetlag.schule.ui.theme.Radii
import de.gayjetlag.schule.ui.theme.SchulTheme

/** One underline tab. count shows the violet .tab-count pill when > 0. */
data class TabItem(val key: String, val label: String, val count: Int = 0)

/**
 * .tabs: text tabs with a 2dp ink underline under the active one, horizontally scrollable,
 * bottom border 1dp. bleed = reach 16dp into the page padding on both sides (phones).
 * The active tab scrolls into view.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun UnderlineTabs(
    items: List<TabItem>,
    selected: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    bleed: Dp = 16.dp,
) {
    val c = SchulTheme.colors
    val t = SchulTheme.type
    val requesters = remember(items) { items.associate { it.key to BringIntoViewRequester() } }
    LaunchedEffect(selected) { requesters[selected]?.bringIntoView() }
    Box(
        modifier
            .padding(bottom = 18.dp)
            .bleed(bleed)
    ) {
        Box(Modifier.matchParentSize()) {
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(1.dp).background(c.border))
        }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = bleed),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            items.forEach { item ->
                val on = item.key == selected
                // The tab is 1dp taller than the CSS link: that row is the bottom border, the bar covers it.
                Box(
                    Modifier
                        .bringIntoViewRequester(requesters.getValue(item.key))
                        .tap(role = Role.Tab) { onSelect(item.key) }
                        .semantics { this.selected = on; role = Role.Tab }
                        .drawWithContent {
                            drawContent()
                            // Active tab: 2dp ink bar over the 1dp bottom border.
                            if (on) {
                                val h = 2.dp.toPx()
                                drawRoundRect(c.ink, topLeft = Offset(0f, size.height - h), size = Size(size.width, h), cornerRadius = CornerRadius(h / 2))
                            }
                        },
                ) {
                    Row(Modifier.padding(top = 10.dp, bottom = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(item.label, style = t.underlineTab, color = if (on) c.ink else c.muted, maxLines = 1)
                        if (item.count > 0) {
                            Box(
                                Modifier
                                    .padding(start = 6.dp)
                                    .defaultMinSize(minWidth = 18.dp)
                                    .height(18.dp)
                                    .background(c.violetBg, Radii.r9)
                                    .padding(horizontal = 5.dp),
                                contentAlignment = Alignment.Center,
                            ) { Text(item.count.toString(), style = t.tabCount, color = c.violet) }
                        }
                    }
                }
            }
        }
    }
}

/** Grows the layout by [amount] on both sides (negative CSS margin). */
fun Modifier.bleed(amount: Dp): Modifier = layout { measurable, constraints ->
    val extra = amount.roundToPx() * 2
    val placeable = measurable.measure(constraints.copy(minWidth = constraints.minWidth + extra, maxWidth = constraints.maxWidth + extra))
    layout(placeable.width - extra, placeable.height) { placeable.place(-extra / 2, 0) }
}
