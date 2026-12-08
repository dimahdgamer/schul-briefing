package de.gayjetlag.schule.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import de.gayjetlag.schule.ui.theme.LocalReducedMotion
import de.gayjetlag.schule.ui.theme.Motion
import kotlinx.coroutines.delay

/**
 * Click without ripple (the web has no tap highlight), with an optional press scale
 * like :active { transform: scale(...) }.
 */
fun Modifier.tap(
    enabled: Boolean = true,
    pressedScale: Float = 1f,
    durationMs: Int = Motion.PRESS,
    role: Role? = Role.Button,
    onClickLabel: String? = null,
    onClick: () -> Unit,
): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val reduced = LocalReducedMotion.current
    val scale by animateFloatAsState(
        if (pressed && pressedScale != 1f) pressedScale else 1f,
        if (reduced) tween(0) else tween(durationMs),
        label = "press",
    )
    this
        .graphicsLayer { scaleX = scale; scaleY = scale }
        .clickable(source, null, enabled, onClickLabel, role, onClick)
}

/**
 * List entrance of app.css .reveal: fade in and move up 12dp, 600ms, delay index * 70ms.
 * Plays once per item (saved), and not at all when animations are off.
 */
/**
 * False: [reveal] shows the content at once. A page sets it for content that it changes in place,
 * for example the body of a tab, so that only the page's own simple transition plays.
 */
val LocalRevealEnabled = staticCompositionLocalOf { true }

fun Modifier.reveal(index: Int = 0): Modifier = composed {
    val reduced = LocalReducedMotion.current || !LocalRevealEnabled.current
    var played by rememberSaveable { mutableStateOf(reduced) }
    val progress = remember { Animatable(if (played) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!played) {
            delay(index.coerceAtLeast(0) * Motion.REVEAL_STEP.toLong())
            progress.animateTo(1f, tween(Motion.REVEAL, easing = Motion.ease))
            played = true
        }
    }
    graphicsLayer {
        val p = progress.value
        alpha = p
        translationY = (1f - p) * 12.dp.toPx()
    }
}

/** Dashed 1dp border like CSS "border: 1px dashed". */
fun Modifier.dashedBorder(color: Color, radius: Dp, width: Dp = 1.dp): Modifier = drawBehind {
    val w = width.toPx()
    drawRoundRect(
        color = color,
        topLeft = Offset(w / 2, w / 2),
        size = Size(size.width - w, size.height - w),
        cornerRadius = CornerRadius(radius.toPx()),
        style = Stroke(w, pathEffect = PathEffect.dashPathEffect(floatArrayOf(3 * w, 3 * w))),
    )
}

/**
 * Outline outside the bounds, like CSS outline with outline-offset
 * (focus ring 2dp blue, invalid field 2dp red).
 */
fun Modifier.outline(show: Boolean, color: Color, radius: Dp, width: Dp = 2.dp, offset: Dp = 1.dp): Modifier =
    if (!show) this else drawBehind {
        val o = offset.toPx()
        val w = width.toPx()
        val grow = o + w / 2
        drawRoundRect(
            color = color,
            topLeft = Offset(-grow, -grow),
            size = Size(size.width + 2 * grow, size.height + 2 * grow),
            cornerRadius = CornerRadius(radius.toPx() + grow),
            style = Stroke(w),
        )
    }
