package de.gayjetlag.schule.ui.screens.heute

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import de.gayjetlag.schule.ui.components.Icon
import de.gayjetlag.schule.ui.components.IconSize
import de.gayjetlag.schule.ui.components.Tag
import de.gayjetlag.schule.ui.components.Text
import de.gayjetlag.schule.ui.components.Tone
import de.gayjetlag.schule.ui.components.tap
import de.gayjetlag.schule.ui.theme.Radii
import de.gayjetlag.schule.ui.theme.SchulTheme

// Small local variants of shared components that Heute needs (see the report for the gaps).

/**
 * .row with a tag inline after the title (ListRow has no slot for it): EVA, homework and exam rows.
 * leading = check box or RowIcon. done = faint, struck title and text.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TagRow(
    title: String,
    modifier: Modifier = Modifier,
    tag: String? = null,
    tagTone: Tone = Tone.Neutral,
    sub: String? = null,
    text: String? = null,
    aside: String? = null,
    done: Boolean = false,
    onClick: (() -> Unit)? = null,
    leading: @Composable () -> Unit,
) {
    val c = SchulTheme.colors
    val t = SchulTheme.type
    Row(
        modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.tap(onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.Top,
    ) {
        leading()
        Column(Modifier.weight(1f)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    title,
                    Modifier.align(Alignment.CenterVertically),
                    style = t.rowTitle,
                    color = if (done) c.faint else c.ink,
                    textDecoration = if (done) TextDecoration.LineThrough else null,
                )
                if (!tag.isNullOrEmpty()) Tag(tag, Modifier.align(Alignment.CenterVertically), tone = tagTone)
            }
            if (!sub.isNullOrEmpty()) Text(sub, Modifier.padding(top = 2.dp), style = t.rowSub, color = c.muted)
            if (text != null) {
                Text(
                    text,
                    Modifier.padding(top = 4.dp),
                    style = t.rowText,
                    color = if (done) c.faint else c.text,
                    textDecoration = if (done) TextDecoration.LineThrough else null,
                )
            }
        }
        if (!aside.isNullOrEmpty()) Text(aside, style = t.rowAside, color = c.faint, textAlign = TextAlign.End)
    }
}

/** The yellow absence notice: a link with the text centred and a caret on the right. */
@Composable
internal fun LinkNotice(text: String, tone: Tone, icon: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = SchulTheme.colors
    val fg = tone.fg(c)
    Row(
        modifier
            .fillMaxWidth()
            .tap(onClick = onClick)
            .background(tone.bg(c), Radii.sm)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, tint = fg)
        Text(text, Modifier.weight(1f), style = SchulTheme.type.notice.copy(fontWeight = FontWeight.Bold), color = fg)
        Icon("caret-right", size = IconSize.Sm, tint = fg)
    }
}
