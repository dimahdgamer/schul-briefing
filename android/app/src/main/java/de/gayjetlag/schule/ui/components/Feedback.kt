package de.gayjetlag.schule.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import de.gayjetlag.schule.ui.theme.LocalContentColor
import de.gayjetlag.schule.ui.theme.LocalReducedMotion
import de.gayjetlag.schule.ui.theme.LocalTextStyle
import de.gayjetlag.schule.ui.theme.Motion
import de.gayjetlag.schule.ui.theme.Radii
import de.gayjetlag.schule.ui.theme.SchulTheme

/** .notice: icon + text on sunken (or a tone), radius 8, padding 14/16, 14sp. */
@Composable
fun Notice(
    text: String,
    modifier: Modifier = Modifier,
    tone: Tone = Tone.Neutral,
    icon: String? = null,
) = Notice(modifier, tone, icon) { Text(text) }

/** Notice with free content (for bold parts or buttons). */
@Composable
fun Notice(
    modifier: Modifier = Modifier,
    tone: Tone = Tone.Neutral,
    icon: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = SchulTheme.colors
    val fg = if (tone == Tone.Neutral) c.text else tone.fg(c)
    CompositionLocalProvider(LocalContentColor provides fg, LocalTextStyle provides SchulTheme.type.notice) {
        Row(
            modifier.fillMaxWidth().background(tone.bg(c), Radii.sm).padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (icon != null) Icon(icon, Modifier.padding(top = 1.dp))
            Column(Modifier.weight(1f), content = content)
        }
    }
}

/** .empty: dashed box, serif title (24sp) and muted text. */
@Composable
fun EmptyState(
    title: String?,
    modifier: Modifier = Modifier,
    text: String? = null,
    content: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val c = SchulTheme.colors
    Column(
        modifier
            .fillMaxWidth()
            .dashedBorder(c.borderStrong, 12.dp)
            .padding(horizontal = 20.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (title != null) Text(title, Modifier.padding(bottom = 2.dp), style = SchulTheme.type.emptyTitle, color = c.ink, textAlign = TextAlign.Center)
        if (text != null) Text(text, style = SchulTheme.type.empty, color = c.muted, textAlign = TextAlign.Center)
        if (content != null) {
            CompositionLocalProvider(LocalContentColor provides c.muted, LocalTextStyle provides SchulTheme.type.empty) {
                content()
            }
        }
    }
}

/** .break-card: card with a serif 40sp title and a yellow circle at the top right. */
@Composable
fun BreakCard(
    title: String,
    modifier: Modifier = Modifier,
    content: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val c = SchulTheme.colors
    Box(modifier.fillMaxWidth().surfaceBox()) {
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .offset(x = 40.dp, y = (-40).dp)
                .size(160.dp)
                .background(c.yellowBg, CircleShape)
        )
        Column(Modifier.padding(28.dp)) {
            Text(title, style = SchulTheme.type.breakTitle, color = c.ink)
            if (content != null) {
                CompositionLocalProvider(LocalContentColor provides c.muted) { content() }
            }
        }
    }
}

/**
 * ui.js errorState: red notice with the message and an "Erneut versuchen" button.
 * Pass the caught exception (ApiError has the German text) or a message.
 */
@Composable
fun ErrorState(
    error: Any,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    retryLabel: String = "Erneut versuchen",
) {
    val message = when (error) {
        is Throwable -> error.message ?: error.toString()
        else -> error.toString()
    }
    Column(modifier.fillMaxWidth().padding(vertical = 40.dp).semantics { liveRegion = LiveRegionMode.Polite }) {
        Notice(message, tone = Tone.Red, icon = "warning-circle")
        Row(Modifier.padding(top = 14.dp)) {
            Button(retryLabel, onRetry, icon = "arrows-clockwise")
        }
    }
}

/** .skeleton: shimmering placeholder block (radius 12 by default). */
@Composable
fun Skeleton(modifier: Modifier = Modifier, shape: Shape = Radii.lg) {
    val c = SchulTheme.colors
    val reduced = LocalReducedMotion.current
    val shift = if (reduced) 0f else {
        val tr = rememberInfiniteTransition(label = "shimmer")
        val v by tr.animateFloat(
            0f, 1f,
            infiniteRepeatable(tween(Motion.SHIMMER, easing = Motion.cssEaseInOut), RepeatMode.Restart),
            label = "shimmerX",
        )
        v
    }
    Box(
        modifier
            .clip(shape)
            .drawBehind {
                // Gradient sunken → surface-2 → sunken over 200% width, moving from 0 to -200%.
                val w = size.width * 2f
                val start = -shift * w
                val brush = Brush.horizontalGradient(
                    0f to c.sunken, 0.5f to c.surface2, 1f to c.sunken,
                    startX = start, endX = start + w,
                    tileMode = androidx.compose.ui.graphics.TileMode.Repeated,
                )
                drawRect(brush, Offset.Zero, size)
            }
    )
}

/** ui.js skeleton(rows): a 44dp title bar at 60% width, then rows of 64dp with 10dp gaps. */
@Composable
fun SkeletonPage(rows: Int = 4, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth()) {
        Box(Modifier.padding(top = 4.dp, bottom = 18.dp)) {
            Skeleton(Modifier.padding(top = 44.dp).fillMaxWidth(0.6f).height(44.dp), Radii.sm)
        }
        repeat(rows) {
            Skeleton(Modifier.fillMaxWidth().height(64.dp))
            Box(Modifier.height(10.dp))
        }
    }
}

/** The arrows-clockwise icon spinning while busy (.spin, 900ms linear). */
@Composable
fun SpinningIcon(name: String = "arrows-clockwise", spinning: Boolean, size: Dp = IconSize.Sm, modifier: Modifier = Modifier) {
    val reduced = LocalReducedMotion.current
    if (!spinning || reduced) {
        Icon(name, modifier, size = size)
        return
    }
    val tr = rememberInfiniteTransition(label = "spin")
    val deg by tr.animateFloat(0f, 360f, infiniteRepeatable(tween(Motion.SPIN, easing = LinearEasing)), label = "spinDeg")
    Icon(name, modifier.rotate(deg), size = size)
}
