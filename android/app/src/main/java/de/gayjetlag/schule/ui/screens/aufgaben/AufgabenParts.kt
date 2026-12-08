package de.gayjetlag.schule.ui.screens.aufgaben

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.gayjetlag.schule.nav.AppNavigator
import de.gayjetlag.schule.ui.components.ButtonBox
import de.gayjetlag.schule.ui.components.ButtonKind
import de.gayjetlag.schule.ui.components.Card
import de.gayjetlag.schule.ui.components.SectionTitle
import de.gayjetlag.schule.ui.components.Tag
import de.gayjetlag.schule.ui.components.TabItem
import de.gayjetlag.schule.ui.components.Text
import de.gayjetlag.schule.ui.components.Tone
import de.gayjetlag.schule.ui.components.UnderlineTabs
import de.gayjetlag.schule.ui.components.reveal
import de.gayjetlag.schule.ui.components.tap
import de.gayjetlag.schule.ui.theme.SchulTheme

/** Head actions of each tab. AufgabenScreen draws the head and the tabs once and puts these actions in it. */
internal class AufgabenChrome {
    val actions = mutableStateMapOf<String, (@Composable RowScope.() -> Unit)?>()
}

internal val LocalAufgabenChrome = staticCompositionLocalOf<AufgabenChrome?> { null }

/**
 * Body of a tab. In AufgabenScreen the head and the tabs stay on the page when the tab changes,
 * so the frame only gives its head actions to the page and draws the content.
 * Without AufgabenScreen it draws head, tabs and content itself.
 */
@Composable
internal fun AufgabenFrame(
    tab: String,
    nav: AppNavigator,
    actions: (@Composable RowScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val chrome = LocalAufgabenChrome.current
    if (chrome != null) {
        SideEffect { chrome.actions[tab] = actions }
        Column(Modifier.fillMaxWidth(), content = content)
        return
    }
    Column(Modifier.fillMaxWidth()) {
        AufgabenHead(Modifier.reveal(0), actions)
        AufgabenTabs(tab, { if (it != tab) nav.navigate(tabHash(it), replace = true) }, Modifier.reveal(0))
        content()
    }
}

/** The tab row of Aufgaben. */
@Composable
internal fun AufgabenTabs(tab: String, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
    UnderlineTabs(
        TABS.map { TabItem(it, TAB_LABELS.getValue(it)) },
        selected = tab,
        onSelect = onSelect,
        modifier = modifier,
    )
}

/**
 * .page-head with the title "Aufgaben". Unlike the shared PageHead the title keeps its width
 * and the actions get the rest, so that long button labels wrap as on the web.
 */
@Composable
internal fun AufgabenHead(modifier: Modifier, actions: (@Composable RowScope.() -> Unit)?) {
    val c = SchulTheme.colors
    Row(
        modifier.fillMaxWidth().heightIn(min = 52.dp).padding(top = 6.dp, bottom = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Aufgaben", Modifier.semantics { heading() }, style = SchulTheme.type.pageTitle, color = c.ink, maxLines = 1, softWrap = false)
        if (actions != null) {
            Row(
                Modifier.padding(start = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                content = actions,
            )
        }
    }
}

/** Small button whose label may wrap to two lines (the web .btn has no nowrap). */
@Composable
internal fun HeadButton(text: String, onClick: () -> Unit, kind: ButtonKind = ButtonKind.Default) {
    ButtonBox(onClick, kind = kind, small = true) {
        Text(text, style = SchulTheme.type.buttonSmall, textAlign = TextAlign.Center, maxLines = 2)
    }
}

/** The "Bearbeiten" ghost button of the rows. */
@Composable
internal fun EditButton(onClick: () -> Unit) {
    ButtonBox(onClick, kind = ButtonKind.Ghost, small = true) {
        Text("Bearbeiten", style = SchulTheme.type.buttonSmall, maxLines = 1)
    }
}

/**
 * Moves a block up by [amount] and takes that space off its height.
 * Imitates CSS margin collapsing: the tabs have an 18dp bottom margin, and a following
 * .section (28dp top margin) is only 28dp below them on the web, not 46dp.
 */
internal fun Modifier.pullUp(amount: Dp): Modifier = layout { measurable, constraints ->
    val px = amount.roundToPx()
    val placeable = measurable.measure(constraints)
    val height = (placeable.height - px).coerceAtLeast(0)
    layout(placeable.width, height) { placeable.place(0, -px) }
}

/** A section with a title and a free top margin (inside .fz and .eva every gap is 22dp). */
@Composable
internal fun Block(
    title: String,
    modifier: Modifier = Modifier,
    top: Dp = 0.dp,
    aside: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier.fillMaxWidth().padding(top = top)) {
        SectionTitle(title, aside = aside)
        content()
    }
}

/**
 * A p.muted paragraph. The browser gives a p a 1em (15px) margin on top and bottom.
 * After a section title (10dp) the top margin adds only 5dp, because the margins collapse.
 */
@Composable
internal fun MutedText(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.fillMaxWidth(), style = SchulTheme.type.body, color = SchulTheme.colors.muted)
}

/** One part of a TaggedText: plain text (with an optional style) or an inline tag. */
internal sealed interface Seg {
    data class Plain(val text: String, val style: SpanStyle? = null) : Seg
    data class TagSeg(val text: String, val tone: Tone = Tone.Neutral) : Seg
}

/**
 * Text with inline .tag boxes, like "<span class=tag>Klausur</span> Montag, 7. Dezember".
 * The tags are inline content; their width comes from the measured label.
 */
@Composable
internal fun TaggedText(segments: List<Seg>, style: TextStyle, color: Color, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val tagStyle = SchulTheme.type.tag
    val tags = segments.filterIsInstance<Seg.TagSeg>()
    val inline = tags.mapIndexed { i, tag ->
        val labelWidth = measurer.measure(AnnotatedString(tag.text), tagStyle, maxLines = 1, softWrap = false).size.width
        val width = with(density) { (labelWidth + 14.dp.roundToPx() + 1).toSp() }
        val height = with(density) { 21.dp.toSp() }
        "tag$i" to InlineTextContent(Placeholder(width, height, PlaceholderVerticalAlign.TextCenter)) {
            Tag(tag.text, tone = tag.tone)
        }
    }.toMap()
    val text = buildAnnotatedString {
        var n = 0
        segments.forEach { s ->
            when (s) {
                is Seg.Plain -> if (s.style != null) withStyle(s.style) { append(s.text) } else append(s.text)
                is Seg.TagSeg -> appendInlineContent("tag${n++}", s.text)
            }
        }
    }
    BasicText(text, modifier, style = style.copy(color = color), inlineContent = inline)
}

/** The .own-tag span: "selbst eingetragen", faint 12sp. */
@Composable
internal fun ownTagStyle(): SpanStyle = SpanStyle(color = SchulTheme.colors.faint, fontSize = 12.sp)

/**
 * details.card with a plain summary (padding 14/16, weight 550) and the browser's disclosure
 * triangle on the left. Used for "Fehlstunden nach Fach"; the open state is local.
 */
@Composable
internal fun DisclosureCard(title: String, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val c = SchulTheme.colors
    var open by remember { mutableStateOf(false) }
    Card(modifier) {
        Row(
            Modifier
                .fillMaxWidth()
                .tap(role = Role.Button) { open = !open }
                .semantics { stateDescription = if (open) "ausgeklappt" else "eingeklappt" }
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val ink = c.ink
            Box(Modifier.size(12.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.size(7.dp).rotate(if (open) 90f else 0f)) {
                    val p = Path().apply {
                        moveTo(0f, 0f)
                        lineTo(size.width, size.height / 2f)
                        lineTo(0f, size.height)
                        close()
                    }
                    drawPath(p, ink)
                }
            }
            Box(Modifier.width(4.dp))
            Text(title, style = SchulTheme.type.rowTitle, color = c.ink)
        }
        if (open) Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 14.dp), content = content)
    }
}
