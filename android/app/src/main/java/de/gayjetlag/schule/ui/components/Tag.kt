package de.gayjetlag.schule.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import de.gayjetlag.schule.ui.theme.Radii
import de.gayjetlag.schule.ui.theme.SchulColors
import de.gayjetlag.schule.ui.theme.SchulTheme
import de.gayjetlag.schule.util.STATE_LABEL

/** Colour tones of tags, notices and row icons. Neutral = sunken/muted. */
enum class Tone {
    Neutral, Red, Blue, Green, Yellow, Violet;

    fun bg(c: SchulColors): Color = when (this) {
        Neutral -> c.sunken
        Red -> c.redBg
        Blue -> c.blueBg
        Green -> c.greenBg
        Yellow -> c.yellowBg
        Violet -> c.violetBg
    }

    fun fg(c: SchulColors): Color = when (this) {
        Neutral -> c.muted
        Red -> c.red
        Blue -> c.blue
        Green -> c.green
        Yellow -> c.yellow
        Violet -> c.violet
    }

    companion object {
        /** From the web class name: "red", "blue", ...; anything else is Neutral. */
        fun of(name: String?): Tone = when (name) {
            "red" -> Red
            "blue" -> Blue
            "green" -> Green
            "yellow" -> Yellow
            "violet" -> Violet
            else -> Neutral
        }
    }
}

/** .tag: height 21, padding 0 7, radius 6, 11.5sp/600. */
@Composable
fun Tag(text: String, modifier: Modifier = Modifier, tone: Tone = Tone.Neutral, icon: String? = null) {
    val c = SchulTheme.colors
    Row(
        modifier.height(21.dp).background(tone.bg(c), Radii.r6).padding(horizontal = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        if (icon != null) Icon(icon, size = 12.dp, tint = tone.fg(c))
        Text(text, style = SchulTheme.type.tag, color = tone.fg(c), maxLines = 1, softWrap = false)
    }
}

/** Tag for a lesson state (ui.js stateTag). Shows nothing for a regular lesson. */
@Composable
fun StateTag(state: String?, modifier: Modifier = Modifier) {
    val entry = STATE_LABEL[state] ?: return
    Tag(entry.first, modifier, Tone.of(entry.second))
}
