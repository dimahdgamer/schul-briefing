package de.gayjetlag.schule.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.gayjetlag.schule.ui.theme.Radii
import de.gayjetlag.schule.ui.theme.SchulTheme

/**
 * .msg: message card, max width min(600, 90%), padding 10/14/12. mine = right aligned on sunken.
 * files = attachments below the text (FileChip, images).
 */
@Composable
fun MessageBubble(
    name: String,
    time: String,
    text: AnnotatedString,
    modifier: Modifier = Modifier,
    mine: Boolean = false,
    files: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val c = SchulTheme.colors
    val t = SchulTheme.type
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val max = minOf(600.dp, maxWidth * 0.9f)
        Column(
            Modifier
                .align(if (mine) Alignment.CenterEnd else Alignment.CenterStart)
                .widthIn(max = max)
                .surfaceBox(Radii.lg, if (mine) c.sunken else c.surface)
                .padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 12.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.Bottom) {
                Text(name, Modifier.weight(1f, fill = false), style = t.msgName, color = c.ink)
                Text(time, style = t.msgTime, color = c.faint, maxLines = 1)
            }
            if (text.isNotEmpty()) Text(text, Modifier.padding(top = 4.dp), style = t.msgText, color = c.text)
            if (files != null) {
                Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = files)
            }
        }
    }
}

@Composable
fun MessageBubble(
    name: String,
    time: String,
    text: String,
    modifier: Modifier = Modifier,
    mine: Boolean = false,
    files: (@Composable ColumnScope.() -> Unit)? = null,
) = MessageBubble(name, time, AnnotatedString(text), modifier, mine, files)

/** .msg-file: attachment chip with icon, name (ellipsis) and mono size. */
@Composable
fun FileChip(
    name: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: String? = null,
    icon: String = "download-simple",
) {
    val c = SchulTheme.colors
    val t = SchulTheme.type
    Row(
        modifier
            .defaultMinSize(minHeight = 36.dp)
            .background(c.surface, Radii.r6)
            .border(1.dp, c.borderStrong, Radii.r6)
            .tap(onClick = onClick)
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, size = IconSize.Sm, tint = c.ink)
        Text(name, Modifier.weight(1f, fill = false), style = t.fileName, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (size != null) Text(size, style = t.fileSize, color = c.faint, maxLines = 1)
    }
}

