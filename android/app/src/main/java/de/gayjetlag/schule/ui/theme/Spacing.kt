package de.gayjetlag.schule.ui.theme

import androidx.compose.ui.unit.dp

/** Spacing and size tokens of app.css. */
object Spacing {
    /** .main horizontal padding on phones. */
    val pagePad = 16.dp
    /** .main top padding. */
    val pageTop = 8.dp
    /** Extra space below the content, above the tab bar (.main padding-bottom minus nav height). */
    val pageBottomExtra = 40.dp
    /** .section margin-top. */
    val sectionGap = 28.dp
    /** .section-title margin-bottom. */
    val sectionTitleGap = 10.dp
    /** Gap between cards, skeletons, bento tiles, messages. */
    val gap = 10.dp
    val rowPadV = 14.dp
    val rowPadH = 16.dp
    val rowGap = 14.dp
    /** --nav-h: bottom tab bar height without the system inset. */
    val navHeight = 64.dp
    /** Top bar: 10 + 40 + 10, without the status bar. */
    val topBarHeight = 60.dp
    val maxContentWidth = 880.dp
    /** Width from which the sidebar layout applies (not built yet). */
    val wideBreakpoint = 960.dp
    val cardPad = 20.dp
    val tileMinHeight = 104.dp
}
