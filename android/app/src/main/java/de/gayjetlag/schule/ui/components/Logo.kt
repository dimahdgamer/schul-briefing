package de.gayjetlag.schule.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import de.gayjetlag.schule.ui.theme.SchulColors

// The logo of ui.js logo(): an S of timetable cells; the middle cell is the current lesson.
private val LOGO_CELLS = listOf(0 to 0, 1 to 0, 2 to 0, 0 to 1, 0 to 2, 1 to 2, 2 to 2, 2 to 3, 0 to 4, 1 to 4, 2 to 4)

/** Logo, always the dark app symbol. 30dp in the top bar, 48dp on Login. */
@Composable
fun Logo(size: Dp = 30.dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val s = this.size.width / 512f
        drawRoundRect(SchulColors.LogoBg, cornerRadius = CornerRadius(116 * s))
        // SVG stroke of 3 is centred on the edge; only the inner half is visible.
        drawRoundRect(
            SchulColors.LogoStroke,
            topLeft = Offset(0.75f * s, 0.75f * s),
            size = Size(510.5f * s, 510.5f * s),
            cornerRadius = CornerRadius(115.25f * s),
            style = Stroke(1.5f * s),
        )
        for ((c, r) in LOGO_CELLS) {
            val hit = c == 1 && r == 2
            drawRoundRect(
                if (hit) SchulColors.LogoHit else SchulColors.LogoCell,
                topLeft = Offset((137 + c * 84) * s, (98 + r * 66) * s),
                size = Size(70 * s, 52 * s),
                cornerRadius = CornerRadius(16 * s),
            )
        }
    }
}
