package de.gayjetlag.schule.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle

/** Theme setting as stored in DataStore key "theme" (like localStorage.theme on the web). */
enum class ThemeMode(val key: String, val label: String) {
    System("system", "System"),
    Light("light", "Hell"),
    Dark("dark", "Dunkel");

    companion object {
        fun of(key: String?): ThemeMode = entries.firstOrNull { it.key == key } ?: System
    }
}

val LocalSchulType = staticCompositionLocalOf { SchulType() }

/** Default text colour for Text and Icon (like CSS color inheritance). */
val LocalContentColor = staticCompositionLocalOf { Color.Unspecified }

/** Default text style for Text (like CSS font inheritance). */
val LocalTextStyle = staticCompositionLocalOf { TextStyle.Default }

/** Entry point to the design tokens: SchulTheme.colors, .type, .radii, .spacing. */
object SchulTheme {
    val colors: SchulColors
        @Composable @ReadOnlyComposable get() = LocalSchulColors.current
    val type: SchulType
        @Composable @ReadOnlyComposable get() = LocalSchulType.current
    val reducedMotion: Boolean
        @Composable @ReadOnlyComposable get() = LocalReducedMotion.current
    val radii get() = Radii
    val spacing get() = Spacing
}

@Composable
fun isDarkTheme(mode: ThemeMode): Boolean = when (mode) {
    ThemeMode.System -> isSystemInDarkTheme()
    ThemeMode.Light -> false
    ThemeMode.Dark -> true
}

@Composable
fun SchulTheme(dark: Boolean, content: @Composable () -> Unit) {
    val colors = if (dark) DarkSchulColors else LightSchulColors
    val type = remember { SchulType() }
    val context = LocalContext.current
    val reduced = remember { Motion.reducedMotion(context) }
    CompositionLocalProvider(
        LocalSchulColors provides colors,
        LocalSchulType provides type,
        LocalReducedMotion provides reduced,
        LocalContentColor provides colors.text,
        LocalTextStyle provides type.body,
        LocalTextSelectionColors provides TextSelectionColors(colors.blue, colors.blue.copy(alpha = 0.3f)),
        content = content,
    )
}
