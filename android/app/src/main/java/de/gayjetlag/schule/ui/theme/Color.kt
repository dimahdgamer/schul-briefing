package de.gayjetlag.schule.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp

/** All colour tokens of frontend/css/app.css:30-128. Read them with SchulTheme.colors. */
@Immutable
data class SchulColors(
    val bg: Color,
    val surface: Color,
    val surface2: Color,
    val sunken: Color,
    val border: Color,
    val borderStrong: Color,
    val ink: Color,
    val text: Color,
    val muted: Color,
    val faint: Color,
    val primary: Color,
    val primaryHover: Color,
    val onPrimary: Color,
    val redBg: Color,
    val red: Color,
    val blueBg: Color,
    val blue: Color,
    val greenBg: Color,
    val green: Color,
    val yellowBg: Color,
    val yellow: Color,
    val violetBg: Color,
    val violet: Color,
    val amber: Color,
    val isDark: Boolean,
) {
    /** Row fill of the current lesson: color-mix(amber 9%, surface). */
    val nowFill: Color get() = lerp(surface, amber, 0.09f)

    /** A translucent token (dark *-bg) composed over the surface, for places that need an opaque colour. */
    fun opaque(color: Color, over: Color = surface): Color = color.compositeOver(over)

    companion object {
        /** Error toast text, hard-coded in app.css:2054. */
        val White = Color(0xFFFFFFFF)
        /** Sheet and dialog backdrop rgba(0,0,0,.45). */
        val Backdrop = Color(0x73000000)
        val LogoBg = Color(0xFF141413)
        val LogoStroke = Color(0x1AFFFFFF)
        val LogoCell = Color(0xFFF1EEE6)
        val LogoHit = Color(0xFFE8B349)
    }
}

private fun rgba(r: Int, g: Int, b: Int, a: Float) = Color(r, g, b, (a * 255 + 0.5f).toInt())

val LightSchulColors = SchulColors(
    bg = Color(0xFFF7F6F3),
    surface = Color(0xFFFFFFFF),
    surface2 = Color(0xFFFBFBFA),
    sunken = Color(0xFFF1F0EC),
    border = Color(0xFFEAEAEA),
    borderStrong = Color(0xFFDCDAD5),
    ink = Color(0xFF111111),
    text = Color(0xFF2F3437),
    muted = Color(0xFF787774),
    faint = Color(0xFFA5A39F),
    primary = Color(0xFF111111),
    primaryHover = Color(0xFF333333),
    onPrimary = Color(0xFFFFFFFF),
    redBg = Color(0xFFFDEBEC),
    red = Color(0xFF9F2F2D),
    blueBg = Color(0xFFE1F3FE),
    blue = Color(0xFF1F6C9F),
    greenBg = Color(0xFFEDF3EC),
    green = Color(0xFF346538),
    yellowBg = Color(0xFFFBF3DB),
    yellow = Color(0xFF956400),
    violetBg = Color(0xFFF0EBF9),
    violet = Color(0xFF5B3F94),
    amber = Color(0xFFE0A526),
    isDark = false,
)

val DarkSchulColors = SchulColors(
    bg = Color(0xFF151514),
    surface = Color(0xFF1C1C1B),
    surface2 = Color(0xFF212120),
    sunken = Color(0xFF191918),
    border = rgba(255, 255, 255, 0.08f),
    borderStrong = rgba(255, 255, 255, 0.14f),
    ink = Color(0xFFF2F0EB),
    text = Color(0xFFE3E1DC),
    muted = Color(0xFF9C9A95),
    faint = Color(0xFF6E6C68),
    primary = Color(0xFFECEBE6),
    primaryHover = Color(0xFFD6D4CF),
    onPrimary = Color(0xFF111111),
    redBg = rgba(214, 92, 89, 0.16f),
    red = Color(0xFFF0A3A1),
    blueBg = rgba(77, 160, 214, 0.16f),
    blue = Color(0xFF93CBEF),
    greenBg = rgba(110, 170, 115, 0.16f),
    green = Color(0xFFA3D0A7),
    yellowBg = rgba(214, 167, 60, 0.16f),
    yellow = Color(0xFFE8C66F),
    violetBg = rgba(150, 120, 214, 0.18f),
    violet = Color(0xFFC5B2EE),
    amber = Color(0xFFE8B349),
    isDark = true,
)

val LocalSchulColors = staticCompositionLocalOf { LightSchulColors }
