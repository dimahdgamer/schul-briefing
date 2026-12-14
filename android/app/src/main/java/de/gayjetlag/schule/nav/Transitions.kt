package de.gayjetlag.schule.nav

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.navigation.NavBackStackEntry
import de.gayjetlag.schule.ui.shell.TABS
import de.gayjetlag.schule.ui.theme.Motion
import de.gayjetlag.schule.util.mondayOf
import java.time.LocalDate

/** Length of the slide between two screens (ms). */
private const val SLIDE_MS = 280

/** Part of the width that a screen moves. The fade does the rest, so that the slide stays calm. */
private const val SLIDE_PART = 5

/**
 * Which way the new screen comes from: 1 = from the right (forward), -1 = from the left (back), 0 = no side.
 * - Same screen with a date (Heute, Woche): a later date comes from the right.
 * - Two tabs, or a tab and Verlauf or Einstellungen: the order tabs, Verlauf, Einstellungen decides.
 * - Everything else: 0 (only a fade).
 */
internal fun slideDirection(from: NavBackStackEntry, to: NavBackStackEntry): Int {
    val a = from.destination.route?.substringBefore('?')
    val b = to.destination.route?.substringBefore('?')
    if (a == null || b == null) return 0
    if (a == b) {
        val dateA = dateOf(a, from) ?: return 0
        val dateB = dateOf(b, to) ?: return 0
        return dateB.compareTo(dateA).coerceIn(-1, 1)
    }
    // The tabs first, then the two pages of the top bar (Verlauf, Einstellungen), left to right.
    val order = TABS.map { it.first.key } + Route.Verlauf.key + Route.Einstellungen.key
    val i = order.indexOf(a)
    val j = order.indexOf(b)
    return if (i < 0 || j < 0) 0 else (j - i).coerceIn(-1, 1)
}

/** The date that a Heute or Woche entry shows, as ISO text. A missing date means today or this week. */
private fun dateOf(name: String, entry: NavBackStackEntry): String? {
    val q = HashRoute.parseQuery(entry.arguments?.getString("q").orEmpty())
    val today = LocalDate.now().toString()
    return when (name) {
        Route.Heute.key -> q["date"]?.takeIf { it.isNotEmpty() } ?: today
        Route.Woche.key -> q["start"]?.takeIf { it.isNotEmpty() } ?: mondayOf(today)
        else -> null
    }
}

internal fun AnimatedContentTransitionScope<NavBackStackEntry>.screenEnter(reduced: Boolean): EnterTransition {
    if (reduced) return EnterTransition.None
    val dir = slideDirection(initialState, targetState)
    val fade = fadeIn(tween(SLIDE_MS, easing = Motion.ease))
    return if (dir == 0) fade else slideInHorizontally(tween(SLIDE_MS, easing = Motion.ease)) { dir * it / SLIDE_PART } + fade
}

internal fun AnimatedContentTransitionScope<NavBackStackEntry>.screenExit(reduced: Boolean): ExitTransition {
    if (reduced) return ExitTransition.None
    val dir = slideDirection(initialState, targetState)
    val fade = fadeOut(tween(SLIDE_MS / 2, easing = Motion.ease))
    return if (dir == 0) fade else slideOutHorizontally(tween(SLIDE_MS, easing = Motion.ease)) { -dir * it / SLIDE_PART } + fade
}

