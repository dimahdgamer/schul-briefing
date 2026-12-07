package de.gayjetlag.schule.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.gayjetlag.schule.ui.theme.Motion
import de.gayjetlag.schule.ui.theme.Radii
import de.gayjetlag.schule.ui.theme.SchulTheme
import de.gayjetlag.schule.ui.theme.motion

/** .row-icon: 34x34, radius 6, tone background. */
@Composable
fun RowIcon(name: String, tone: Tone = Tone.Neutral, modifier: Modifier = Modifier) {
    val c = SchulTheme.colors
    Box(modifier.size(34.dp).background(tone.bg(c), Radii.r6), contentAlignment = Alignment.Center) {
        Icon(name, tint = tone.fg(c))
    }
}

/** 8dp blue dot before an unread title (.unread-dot). */
@Composable
fun UnreadDot(modifier: Modifier = Modifier) {
    Box(modifier.padding(end = 8.dp).size(8.dp).background(SchulTheme.colors.blue, CircleShape))
}

/** 7dp red dot after an unseen title (Verlauf). */
@Composable
fun UnseenDot(modifier: Modifier = Modifier) {
    Box(modifier.padding(start = 8.dp).size(7.dp).background(SchulTheme.colors.red, CircleShape))
}

/**
 * .row inside a ListGroup: optional leading icon (or slot), title, sub, text, aside on the right.
 * done = struck-through faint title and text (homework). unread = blue dot before the title,
 * unseen = red dot after it. extra = more content below the text.
 */
@Composable
fun ListRow(
    title: String,
    modifier: Modifier = Modifier,
    sub: String? = null,
    text: String? = null,
    aside: String? = null,
    icon: String? = null,
    iconTone: Tone = Tone.Neutral,
    unread: Boolean = false,
    unseen: Boolean = false,
    done: Boolean = false,
    onClick: (() -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    extra: (@Composable ColumnScope.() -> Unit)? = null,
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
        when {
            leading != null -> leading()
            icon != null -> RowIcon(icon, iconTone)
        }
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (unread) UnreadDot()
                Text(
                    title,
                    Modifier.weight(1f, fill = false),
                    style = t.rowTitle,
                    color = if (done) c.faint else c.ink,
                    textDecoration = if (done) TextDecoration.LineThrough else null,
                )
                if (unseen) UnseenDot()
            }
            if (sub != null) Text(sub, Modifier.padding(top = 2.dp), style = t.rowSub, color = c.muted)
            if (text != null) {
                Text(
                    text,
                    Modifier.padding(top = 4.dp),
                    style = t.rowText,
                    color = if (done) c.faint else c.text,
                    textDecoration = if (done) TextDecoration.LineThrough else null,
                )
            }
            extra?.invoke(this)
        }
        if (aside != null) Text(aside, style = t.rowAside, color = c.faint, maxLines = 2, overflow = TextOverflow.Ellipsis)
        trailing?.invoke()
    }
}

/** .check: 22x22 checkbox, radius 6; checked = ink fill with a bg tick. */
@Composable
fun Check(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    enabled: Boolean = true,
) {
    val c = SchulTheme.colors
    val fill by animateColorAsState(if (checked) c.ink else c.surface, motion(Motion.COLOR), label = "check")
    val edge by animateColorAsState(if (checked) c.ink else c.borderStrong, motion(Motion.COLOR), label = "checkEdge")
    Box(
        modifier
            .padding(top = 1.dp)
            .size(22.dp)
            .background(fill, Radii.r6)
            .border(1.5.dp, edge, Radii.r6)
            .tap(enabled = enabled, role = Role.Checkbox) { onCheckedChange(!checked) }
            .semantics {
                if (contentDescription != null) this.contentDescription = contentDescription
                stateDescription = if (checked) "erledigt" else "offen"
            },
    ) {
        if (checked) {
            val tick = c.bg
            Canvas(Modifier.size(22.dp)) {
                // The CSS tick: a 5x10 L shape with 2px stroke, rotated 45°.
                val s = size.width / 22f
                val p = Path().apply {
                    moveTo(6.2f * s, 11.2f * s)
                    lineTo(9.6f * s, 14.6f * s)
                    lineTo(16f * s, 7.4f * s)
                }
                drawPath(p, tick, style = Stroke(2f * s, cap = StrokeCap.Square, join = StrokeJoin.Miter))
            }
        }
    }
}

