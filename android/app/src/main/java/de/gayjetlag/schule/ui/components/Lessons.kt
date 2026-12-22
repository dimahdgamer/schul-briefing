package de.gayjetlag.schule.ui.components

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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.gayjetlag.schule.ui.theme.LocalContentColor
import de.gayjetlag.schule.ui.theme.Radii
import de.gayjetlag.schule.ui.theme.SchulColors
import de.gayjetlag.schule.ui.theme.SchulTheme

/** .lessons: the card around LessonRow and GapRow children, with dividers. */
@Composable
fun LessonList(modifier: Modifier = Modifier, content: @Composable () -> Unit) = ListGroup(modifier, Radii.lg, content)

/**
 * One part of the lesson meta line. Parts are separated by "·".
 * mono = room or course code; faint = the "statt …" part; was = a faint "statt …" right after the text.
 */
data class MetaItem(val text: String, val mono: Boolean = false, val faint: Boolean = false, val was: String? = null)

/** Left state bar colour and opacity of app.css:797-861. Null = no bar. */
fun lessonBar(state: String?, now: Boolean, c: SchulColors): Color? {
    if (now) return c.amber
    return when (state) {
        "cancelled" -> c.red.copy(alpha = c.red.alpha * 0.55f)
        "substitution" -> c.yellow.copy(alpha = 0.7f)
        "eva" -> c.violet.copy(alpha = 0.6f)
        "exam" -> c.red.copy(alpha = 0.7f)
        "leave" -> c.blue.copy(alpha = 0.6f)
        "external" -> c.muted.copy(alpha = 0.5f)
        "room-change", "extra" -> c.blue.copy(alpha = 0.6f)
        else -> null
    }
}

/**
 * .lesson row: hour and clock on the left, subject and meta, the tag on the right, an optional note.
 * state = server lesson state (cancelled, substitution, eva, exam, leave, external, room-change, extra).
 * now = current lesson (amber bar, tinted row); progress 0..1 draws the 2dp amber bar at the bottom.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LessonRow(
    hour: String,
    subject: String,
    modifier: Modifier = Modifier,
    clock: String? = null,
    state: String? = null,
    meta: List<MetaItem> = emptyList(),
    note: String? = null,
    now: Boolean = false,
    progress: Float? = null,
    tag: (@Composable () -> Unit)? = { StateTag(state) },
    onClick: (() -> Unit)? = null,
    onClickLabel: String? = null,
) {
    val c = SchulTheme.colors
    val t = SchulTheme.type
    val narrow = LocalConfiguration.current.screenWidthDp < 380
    val timeCol = if (narrow) 46.dp else 54.dp
    val gap = if (narrow) 10.dp else 14.dp
    val hourColor = when {
        now -> c.ink
        state == "cancelled" || state == "eva" || state == "leave" -> c.faint
        state == "exam" -> c.red
        else -> c.ink
    }
    val subjectColor = when (state) {
        "cancelled", "leave" -> c.faint
        "eva" -> c.muted
        else -> c.ink
    }
    val bar = lessonBar(state, now, c)
    Column(
        modifier
            .fillMaxWidth()
            .background(if (now) c.nowFill else Color.Transparent)
            .drawBehind {
                if (bar != null) {
                    val top = 12.dp.toPx()
                    val w = 3.dp.toPx()
                    drawRoundRect(bar, Offset(-w, top), Size(2 * w, size.height - 2 * top), CornerRadius(w))
                }
                if (progress != null) {
                    val h = 2.dp.toPx()
                    drawRect(c.amber, Offset(0f, size.height - h), Size(size.width * progress.coerceIn(0f, 1f), h))
                }
            }
            .then(if (onClick != null) Modifier.tap(onClickLabel = onClickLabel, onClick = onClick) else Modifier)
            .padding(start = 14.dp, end = 16.dp, top = 14.dp, bottom = 14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(gap)) {
            Column(Modifier.width(timeCol)) {
                Text(hour, style = t.lessonHour, color = hourColor, maxLines = 1)
                if (!clock.isNullOrEmpty()) Text(clock, style = t.lessonClock, color = c.faint, maxLines = 1)
            }
            Column(Modifier.weight(1f)) {
                Text(
                    subject,
                    style = t.lessonSubject,
                    color = subjectColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textDecoration = if (state == "cancelled") TextDecoration.LineThrough else null,
                )
                if (meta.isNotEmpty()) {
                    FlowRow(
                        Modifier.padding(top = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        meta.forEachIndexed { i, m ->
                            if (i > 0) Text("·", style = t.lessonMeta, color = c.muted)
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    m.text,
                                    style = if (m.mono) t.lessonMeta.merge(t.mono.copy(fontSize = t.lessonMeta.fontSize)) else t.lessonMeta,
                                    color = if (m.faint) c.faint else c.muted,
                                )
                                if (m.was != null) Text(m.was, style = t.lessonMeta, color = c.faint)
                            }
                        }
                    }
                }
            }
            if (tag != null) tag()
        }
        if (!note.isNullOrEmpty()) {
            // grid-column 2 / -1, margin-top -6 under a 14dp row gap
            Text(
                note,
                Modifier.padding(start = timeCol + gap, top = 8.dp),
                style = t.lessonMeta,
                color = c.muted,
            )
        }
    }
}

/** .gap-row between lessons: "Pause · 15 Min." on sunken, mono 11.5 faint. */
@Composable
fun GapRow(text: String, modifier: Modifier = Modifier) {
    val c = SchulTheme.colors
    Row(
        modifier.fillMaxWidth().background(c.sunken).padding(start = 82.dp, end = 16.dp, top = 6.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = SchulTheme.type.gapRow, color = c.faint)
    }
}

/** .mini list of the week view (radius 8). Put MiniWeekRow children inside. */
@Composable
fun MiniWeekList(modifier: Modifier = Modifier, content: @Composable () -> Unit) = ListGroup(modifier, Radii.sm, content)

/** Row tint of the mini week by state (app.css:1795-1826). */
fun miniRowFill(state: String?, examRow: Boolean, c: SchulColors): Color = when {
    examRow -> c.surface2
    state == "cancelled" -> c.redBg
    state == "substitution" -> c.yellowBg
    state == "eva" -> c.violetBg
    state == "external" -> c.surface2
    state == "leave" || state == "room-change" || state == "extra" -> c.blueBg
    else -> Color.Transparent
}

/**
 * .mini li: hour (or icon) | subject | room. Grid 40dp / 1fr / auto, gap 8, padding 8/12.
 * hourIcon replaces the hour text with a small icon (exam, door-open, calendar-dots).
 * subjectIcon is shown before the subject (exam rows). wide = desktop layout (room below the subject).
 */
@Composable
fun MiniWeekRow(
    hour: String,
    subject: String,
    modifier: Modifier = Modifier,
    room: String? = null,
    state: String? = null,
    examRow: Boolean = false,
    hourIcon: String? = null,
    subjectIcon: String? = null,
    onClick: (() -> Unit)? = null,
) {
    val c = SchulTheme.colors
    val t = SchulTheme.type
    val subjectColor = when (state) {
        "cancelled" -> c.faint
        "eva", "leave" -> c.muted
        else -> c.ink
    }
    CompositionLocalProvider(LocalContentColor provides c.faint) {
        Row(
            modifier
                .fillMaxWidth()
                .background(miniRowFill(state, examRow, c))
                .then(if (onClick != null) Modifier.tap(onClick = onClick) else Modifier)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.width(40.dp)) {
                if (hourIcon != null) Icon(hourIcon, size = IconSize.Sm)
                else Text(hour, style = t.miniHour, color = c.faint, maxLines = 1, softWrap = false)
            }
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                if (subjectIcon != null) {
                    Icon(subjectIcon, size = IconSize.Sm, tint = subjectColor)
                    Box(Modifier.width(4.dp).height(1.dp))
                }
                Text(
                    subject,
                    style = t.miniSubject,
                    color = subjectColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textDecoration = if (state == "cancelled") TextDecoration.LineThrough else null,
                )
            }
            if (!room.isNullOrEmpty()) Text(room, style = t.miniRoom, color = c.muted, maxLines = 1)
        }
    }
}

