package de.gayjetlag.schule.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp

/**
 * Corner radii of app.css. Nested rule (app.css:62): inner = outer - border - padding,
 * but never below half of the outer radius.
 */
object Radii {
    /** --radius: cards, lists, tiles, glance, skeleton, group, msg, empty. */
    val lg = RoundedCornerShape(12.dp)
    /** --radius-sm: notice, mini week, hour cell, sheet error, side link. */
    val sm = RoundedCornerShape(8.dp)
    /** --radius-xs. */
    val xs = RoundedCornerShape(5.dp)
    /** Tag, button, input, chip, check, row icon, file chip, icon button inside list or card. */
    val r6 = RoundedCornerShape(6.dp)
    /** Top bar icon button, toast. */
    val r10 = RoundedCornerShape(10.dp)
    /** Segmented control, tab count pill. */
    val r9 = RoundedCornerShape(9.dp)
    /** EVA bar, kbd, focus ring, hour-cell input. */
    val r4 = RoundedCornerShape(4.dp)
    /** Password toggle. */
    val r3 = RoundedCornerShape(3.dp)
    /** Bottom sheet on phones. */
    val sheet = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp)
    /** Lesson state bar on the left edge. */
    val stateBar = RoundedCornerShape(topEnd = 3.dp, bottomEnd = 3.dp)
    /** Amber tab indicator. */
    val tabIndicator = RoundedCornerShape(bottomStart = 3.dp, bottomEnd = 3.dp)
    val pill = RoundedCornerShape(999.dp)
}
