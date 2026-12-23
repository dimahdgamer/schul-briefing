package de.gayjetlag.schule.widget

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.action.clickable
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.ColumnScope
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.TextAlign
import androidx.glance.unit.ColorProvider
import de.gayjetlag.schule.util.shortDate

// Widgets for the lock screen and the Always On Display of Samsung phones (One UI).
// Other phones do not show them. The provider files are res/xml/lock_*.xml and res/xml/lock_info_*.xml.
// All of them are white on a transparent background: One UI gives them the colour that agrees with the wallpaper.

/** The size does not change: 2 x 1 cells (approximately 125 x 52 dp) or 1 cell (52 x 52 dp). */
abstract class LockWidget : SchoolWidget() {
    override val sizeMode: SizeMode = SizeMode.Single
}

private val White = ColorProvider(Color.White)

// One UI draws a box with round corners behind the widget. The text must stay away from the corners.
// The same values are in res/layout/lock_preview_*.xml.
private const val LINES_PADDING = 10
private const val CIRCLE_PADDING = 4

/** The space is fixed, so the text does not follow the font size of the system. */
@Composable
private fun LockText(text: String, size: Int, weight: FontWeight = FontWeight.Medium, align: TextAlign = TextAlign.Start) {
    if (text.isEmpty()) return
    val scale = LocalContext.current.resources.configuration.fontScale
    Label(text, White, (size / scale).sp, weight, align = align, modifier = GlanceModifier.fillMaxWidth())
}

@Composable
private fun LockFrame(url: String, padding: Int, content: @Composable ColumnScope.() -> Unit) {
    Column(
        GlanceModifier.fillMaxSize().appWidgetBackground().clickable(open(url)).padding(horizontal = padding.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/** 2 x 1 cells: a small line, a large line and a small line. An empty line does not use space. */
@Composable
private fun Lines(url: String, lines: LockLines) = LockFrame(url, LINES_PADDING) {
    LockText(lines.top, 10)
    LockText(lines.title, 14, FontWeight.Bold)
    LockText(lines.bottom, 10)
}

/** 1 cell: a large number and a small word below it. */
@Composable
private fun Circle(url: String, lines: LockCircle) = LockFrame(url, CIRCLE_PADDING) {
    LockText(lines.value, if (lines.value.length > 3) 13 else 20, FontWeight.Bold, TextAlign.Center)
    LockText(lines.caption, 9, align = TextAlign.Center)
}

private val NO_DATA = LockLines("Schule", "Keine Daten", "App öffnen")

/** W1 on the lock screen: the current or next lesson. */
class StundeLockWidget : LockWidget() {
    override suspend fun load(source: WidgetSource, state: Preferences) = source.overview()

    @Composable
    override fun Body(view: WidgetView, state: Preferences) = Lines(TODAY_URL, lockLesson(view.lesson))
}

/** W10 on the lock screen: start and end of the next school day. */
class BeginnLockWidget : LockWidget() {
    override suspend fun load(source: WidgetSource, state: Preferences) = source.overview()

    @Composable
    override fun Body(view: WidgetView, state: Preferences) =
        Lines(TODAY_URL, view.day(false)?.let { lockHours(it, view.today) } ?: NO_DATA)
}

/** W5 on the lock screen, 2 x 1 cells: subject, kind and date of the next exam. */
class KlausurLockWidget : LockWidget() {
    override suspend fun load(source: WidgetSource, state: Preferences) {
        source.overview()
        source.exams()
    }

    @Composable
    override fun Body(view: WidgetView, state: Preferences) {
        if (view.overview == null && view.exams == null) return Lines(EXAMS_URL, NO_DATA)
        val exam = nextExam(view.overview, view.exams, view.today)
        Lines(
            EXAMS_URL,
            if (exam == null) LockLines("Klausur", "Keine", "eingetragen")
            else LockLines(exam.type.ifEmpty { "Klausur" }, shortSubject(exam.subject), "${examTiming(exam, view.today)} · ${shortDate(exam.date)}"),
        )
    }
}

/** W5 on the lock screen, 1 cell: the days until the next exam. */
class KlausurTageLockWidget : LockWidget() {
    override suspend fun load(source: WidgetSource, state: Preferences) {
        source.overview()
        source.exams()
    }

    @Composable
    override fun Body(view: WidgetView, state: Preferences) =
        Circle(EXAMS_URL, lockExam(nextExam(view.overview, view.exams, view.today), view.today))
}

/** W11 on the lock screen, 1 cell: the school days until the holidays, or the free days that are left. */
class FerienLockWidget : LockWidget() {
    override suspend fun load(source: WidgetSource, state: Preferences) = source.overview()

    @Composable
    override fun Body(view: WidgetView, state: Preferences) =
        Circle(WEEK_URL, lockHolidays(view.overview?.let { holidayCount(it, view.today) }))
}

/** W6 on the lock screen: the bus to school, with the time of the data. */
class BusLockWidget : LockWidget() {
    override suspend fun load(source: WidgetSource, state: Preferences) = source.bus()

    @Composable
    override fun Body(view: WidgetView, state: Preferences) {
        val bus = view.bus ?: return Lines(TODAY_URL, NO_DATA)
        if (!bus.enabled) return Lines(TODAY_URL, LockLines("Bus", "Bus-Check aus", ""))
        LockFrame(TODAY_URL, LINES_PADDING) {
            val text = if (bus.state == "error") "Auskunft nicht erreichbar" else bus.text
            val scale = LocalContext.current.resources.configuration.fontScale
            Label(text, White, (11 / scale).sp, FontWeight.Bold, lines = 2)
            LockText(view.stamp(WidgetView.BUS), 10)
        }
    }
}

class StundeLockWidgetReceiver : SchoolWidgetReceiver(StundeLockWidget())
class BeginnLockWidgetReceiver : SchoolWidgetReceiver(BeginnLockWidget())
class KlausurLockWidgetReceiver : SchoolWidgetReceiver(KlausurLockWidget())
class KlausurTageLockWidgetReceiver : SchoolWidgetReceiver(KlausurTageLockWidget())
class FerienLockWidgetReceiver : SchoolWidgetReceiver(FerienLockWidget())
class BusLockWidgetReceiver : SchoolWidgetReceiver(BusLockWidget())
