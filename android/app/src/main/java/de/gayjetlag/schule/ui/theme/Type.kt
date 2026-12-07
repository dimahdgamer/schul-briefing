package de.gayjetlag.schule.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import de.gayjetlag.schule.R

// Geist and Geist Mono are variable fonts. Each weight gets its own instance,
// so the odd CSS weights (520, 550, 560, 650) render exactly.
private val WEIGHTS = listOf(300, 400, 500, 520, 550, 560, 600, 650, 700)

@OptIn(ExperimentalTextApi::class)
private fun variable(res: Int) = FontFamily(
    WEIGHTS.map { w ->
        Font(res, FontWeight(w), FontStyle.Normal, variationSettings = FontVariation.Settings(FontVariation.weight(w)))
    }
)

val Geist: FontFamily = variable(R.font.geist)
val GeistMono: FontFamily = variable(R.font.geist_mono)
val InstrumentSerif: FontFamily = FontFamily(
    Font(R.font.instrument_serif, FontWeight.Normal, FontStyle.Normal),
    Font(R.font.instrument_serif_italic, FontWeight.Normal, FontStyle.Italic),
)

/** CSS-like line boxes: half-leading above and below, no trimming. */
private val CssLineHeight = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
private val NoFontPadding = PlatformTextStyle(includeFontPadding = false)

private fun style(
    size: Float,
    weight: Int = 400,
    family: FontFamily = Geist,
    lineHeight: TextUnit = 1.6.em,
    tracking: Float = 0f,
    italic: Boolean = false,
    tabular: Boolean = false,
) = TextStyle(
    fontFamily = family,
    fontSize = size.sp,
    fontWeight = FontWeight(weight),
    fontStyle = if (italic) FontStyle.Italic else FontStyle.Normal,
    lineHeight = lineHeight,
    letterSpacing = if (tracking == 0f) TextUnit.Unspecified else tracking.em,
    fontFeatureSettings = if (tabular) "tnum" else null,
    lineHeightStyle = CssLineHeight,
    platformStyle = NoFontPadding,
)

private fun mono(size: Float, weight: Int = 400, lineHeight: TextUnit = 1.6.em) =
    style(size, weight, GeistMono, lineHeight, tracking = -0.01f, tabular = true)

private fun serif(size: Float, lineHeight: TextUnit = 1.05.em, tracking: Float = -0.02f) =
    style(size, 400, InstrumentSerif, lineHeight, tracking)

/**
 * Named text styles from design.md §3. Styles carry no colour: components set it.
 * Read them with SchulTheme.type.
 */
@Immutable
data class SchulType(
    val body: TextStyle = style(15f),
    val bodySmall: TextStyle = style(14f),
    val display: TextStyle = serif(52f, 1.04.em, -0.03f),
    /** .display on narrow phones: clamp(36px, 9.5vw, 52px) is 37sp at 390dp. Use displaySize() for exact sizing. */
    val displayLogin: TextStyle = serif(52f, 1.04.em, -0.03f),
    val pageTitle: TextStyle = serif(36f, 1.05.em, -0.03f),
    val lede: TextStyle = style(15.5f),
    val eyebrow: TextStyle = style(13.5f, 500),
    val sectionTitle: TextStyle = style(15f, 600, tracking = -0.005f),
    val sectionAside: TextStyle = mono(12f),
    val sectionLink: TextStyle = style(13.5f, 500),
    val brandName: TextStyle = serif(22f, 1.2.em, -0.02f),
    val tileLabel: TextStyle = style(12.5f, 500),
    val tileValue: TextStyle = style(34f, 560, lineHeight = 1.em, tracking = -0.03f),
    val tileNote: TextStyle = style(13f, lineHeight = 1.4.em),
    val glanceValue: TextStyle = style(28f, 560, lineHeight = 1.em, tracking = -0.03f, tabular = true),
    val glanceKey: TextStyle = style(12.5f, lineHeight = 1.3.em),
    val lessonHour: TextStyle = mono(15f, 500, 1.25.em),
    val lessonClock: TextStyle = mono(11.5f, 400, 1.25.em),
    val lessonSubject: TextStyle = style(16f, 550, lineHeight = 1.3.em),
    val lessonMeta: TextStyle = style(13f),
    val gapRow: TextStyle = mono(11.5f),
    val rowTitle: TextStyle = style(15f, 550, lineHeight = 1.35.em),
    val rowSub: TextStyle = style(13.5f, lineHeight = 1.45.em),
    val rowText: TextStyle = style(14.5f),
    val rowAside: TextStyle = mono(12f),
    val tag: TextStyle = style(11.5f, 600, lineHeight = 1.em, tracking = 0.01f),
    val button: TextStyle = style(14f, 550, lineHeight = 1.2.em),
    val buttonSmall: TextStyle = style(13f, 550, lineHeight = 1.2.em),
    val linkButton: TextStyle = style(14f, 500),
    val tab: TextStyle = style(11.5f, 500, lineHeight = 1.2.em),
    val badge: TextStyle = style(10.5f, 600, lineHeight = 17.sp),
    val underlineTab: TextStyle = style(13.5f, 550, lineHeight = 1.2.em),
    val segmented: TextStyle = style(13.5f, 550, lineHeight = 1.2.em),
    val chip: TextStyle = mono(13f, 400, 1.2.em),
    val fieldLabel: TextStyle = style(15f, 500, lineHeight = 1.35.em),
    val fieldHelp: TextStyle = style(13f),
    val input: TextStyle = style(15f, lineHeight = 1.3.em),
    /** Inputs in sheet, login, guest and compose: 16px. */
    val inputLarge: TextStyle = style(16f, lineHeight = 1.3.em),
    val inputMono: TextStyle = mono(15f, 400, 1.3.em),
    val inputMonoLarge: TextStyle = mono(16f, 400, 1.3.em),
    val formError: TextStyle = style(13.5f),
    val examCountN: TextStyle = style(30f, 560, lineHeight = 1.em, tracking = -0.03f),
    val examCountU: TextStyle = style(11f, 500, lineHeight = 1.2.em, tracking = 0.06f),
    val examSubject: TextStyle = serif(26f, 1.1.em),
    val tableHead: TextStyle = style(11f, 600, tracking = 0.06f),
    val tableCell: TextStyle = style(13.5f),
    val tableValue: TextStyle = mono(13.5f, 500),
    val tableDate: TextStyle = mono(12.5f),
    val msgName: TextStyle = style(13.5f, 550),
    val msgText: TextStyle = style(14.5f, lineHeight = 1.5.em),
    val msgTime: TextStyle = mono(12f),
    val fileName: TextStyle = style(13.5f, 500),
    val fileSize: TextStyle = mono(12f),
    val mini: TextStyle = style(13.5f),
    val miniSubject: TextStyle = style(13.5f, 520),
    val miniHour: TextStyle = mono(12f),
    val miniRoom: TextStyle = mono(11.5f),
    val weekDayTitle: TextStyle = serif(26f, 1.2.em),
    val weekDayMeta: TextStyle = mono(12f),
    val toast: TextStyle = style(14f, lineHeight = 1.45.em),
    val notice: TextStyle = style(14f),
    val empty: TextStyle = style(14.5f),
    val emptyTitle: TextStyle = serif(24f, 1.3.em),
    val breakTitle: TextStyle = serif(40f, 1.05.em, -0.03f),
    val threadTitle: TextStyle = serif(30f, 1.05.em, -0.03f),
    val sheetTitle: TextStyle = serif(28f, 1.2.em),
    val courseTitle: TextStyle = serif(28f, 1.05.em, -0.03f),
    val groupSummary: TextStyle = style(15f, 600, lineHeight = 1.35.em),
    val groupMeta: TextStyle = mono(12f),
    val groupLabel: TextStyle = style(13f, 500),
    val evaLabel: TextStyle = style(14f),
    val evaNum: TextStyle = mono(12.5f),
    val tabCount: TextStyle = style(11.5f, 650, lineHeight = 18.sp),
    val footStatus: TextStyle = mono(12f),
    /** Generic .mono text (12px, as in .row-aside). */
    val mono: TextStyle = mono(12f),
)
