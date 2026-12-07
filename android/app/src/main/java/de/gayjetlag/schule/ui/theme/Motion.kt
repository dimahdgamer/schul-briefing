package de.gayjetlag.schule.ui.theme

import android.content.Context
import android.provider.Settings
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf

object Motion {
    /** --ease: cubic-bezier(0.16, 1, 0.3, 1). */
    val ease: Easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
    /** CSS keyword "ease". */
    val cssEase: Easing = CubicBezierEasing(0.25f, 0.1f, 0.25f, 1f)
    /** CSS keyword "ease-in-out". */
    val cssEaseInOut: Easing = CubicBezierEasing(0.42f, 0f, 0.58f, 1f)

    const val REVEAL = 600
    const val REVEAL_STEP = 70
    const val TOAST_IN = 380
    const val TOAST_OUT = 240
    const val SHEET_IN = 280
    const val SHIMMER = 1400
    const val SPIN = 900
    const val TAB_INDICATOR = 260
    const val CHEVRON = 200
    const val SWITCH_TRACK = 200
    const val SWITCH_THUMB = 220
    const val TOPBAR_BORDER = 200
    const val PRESS = 120
    const val COLOR = 150

    /** True when the system animator duration scale is 0 (animations off). */
    fun reducedMotion(context: Context): Boolean =
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
}

val LocalReducedMotion = staticCompositionLocalOf { false }

/** tween with the app easing, or snap() when animations are off. */
@Composable
fun <T> motion(durationMs: Int, easing: Easing = Motion.ease, delayMs: Int = 0): FiniteAnimationSpec<T> =
    if (LocalReducedMotion.current) snap() else tween(durationMs, delayMs, easing)
