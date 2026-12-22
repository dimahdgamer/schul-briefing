package de.gayjetlag.schule.widget

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.GlanceModifier
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.TextAlign
import de.gayjetlag.schule.net.dto.DayDto
import de.gayjetlag.schule.net.dto.LessonDto
import de.gayjetlag.schule.net.dto.WeekDto
import de.gayjetlag.schule.ui.screens.heute.isFree
import de.gayjetlag.schule.ui.screens.heute.lede
import de.gayjetlag.schule.util.STATE_LABEL
import de.gayjetlag.schule.util.isoWeek
import de.gayjetlag.schule.util.plural
import de.gayjetlag.schule.util.shortDate

// The timetable widgets: W3 Tagesplan, W7 Änderungen, W9 Woche, W10 Beginn & Schluss.
// Lists are lazy, because a Glance column shows at most 10 children. Each row needs its own tap target.

/** W3: all lessons of the day. */
class TagesplanWidget : SchoolWidget() {
    override suspend fun load(source: WidgetSource, state: Preferences) = source.day(state[WidgetState.TOMORROW] == true)

    @Composable
    override fun Body(view: WidgetView, state: Preferences) {
        val tomorrow = state[WidgetState.TOMORROW] == true
        val day = view.day(tomorrow) ?: return NoData(TODAY_URL)
        val rows = planRows(day)
        val url = dayUrl(day.date)
        Frame(url) {
            val aside = listOfNotNull(timeSpan(day).ifEmpty { null }, view.oldStamp(view.dayPath(tomorrow)))
            Head(dayName(day.date, view.today), aside.joinToString(" · "))
            if (rows.isEmpty()) {
                val brk = day.brk
                if (brk != null && brk.name.isNotEmpty()) {
                    Message(brk.name, if (brk.back.isEmpty()) "" else "Wieder ab ${shortDate(brk.back)}")
                } else {
                    Message("Kein Unterricht", lede(day))
                }
            } else {
                LazyColumn(GlanceModifier.fillMaxWidth().defaultWeight()) {
                    items(rows) { row ->
                        when (row) {
                            PlanRow.Gap -> Label(
                                "Freistunde", size = 11.sp, align = TextAlign.Center,
                                modifier = GlanceModifier.fillMaxWidth().padding(vertical = 3.dp).clickable(open(url)),
                            )
                            is PlanRow.Lesson -> LessonLine(row.lesson, day, view, url)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LessonLine(lesson: LessonDto, day: DayDto, view: WidgetView, url: String) {
    val past = isPast(lesson, day.date, view.today, view.minutes)
    val running = isRunning(lesson, day.date, view.today, view.minutes)
    val free = isFree(lesson)
    val ink = if (past || free) Muted else Ink
    val exam = lesson.state == "exam"
    // Without a lesson the room is not important.
    val detail = when {
        exam -> lesson.exam_type.ifEmpty { "Klausur" }
        free -> STATE_LABEL[lesson.state]?.first.orEmpty()
        else -> lessonDetail(lesson)
    }
    Row(
        GlanceModifier.fillMaxWidth().height(30.dp).cornerRadius(6.dp)
            .background(if (running) NowFill else Surface)
            .clickable(open(url)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The gap is always there, so that all rows start at the same place.
        Box(GlanceModifier.width(3.dp).height(20.dp).cornerRadius(2.dp).background(if (running) Amber else Surface)) {}
        Label(lesson.hour.ifEmpty { "–" }, ink, 12.sp, FontWeight.Bold, modifier = GlanceModifier.width(32.dp).padding(start = 5.dp))
        Label(lesson.start, Muted, 12.sp, modifier = GlanceModifier.width(42.dp))
        Label(
            shortSubject(lesson.subject), ink, 14.sp, FontWeight.Medium, strike = free,
            modifier = GlanceModifier.defaultWeight().padding(end = 6.dp),
        )
        Label(
            detail.cut(22), if (past || lesson.state == "regular") Muted else stateColor(lesson.state), 12.sp,
            modifier = GlanceModifier.padding(end = 5.dp),
        )
    }
}

/** W7: the changes of today and of the next school day. */
class AenderungenWidget : SchoolWidget() {
    override suspend fun load(source: WidgetSource, state: Preferences) = source.changes()

    @Composable
    override fun Body(view: WidgetView, state: Preferences) {
        val days = view.changeDays
        if (days.isEmpty()) return NoData(TODAY_URL)
        val rows = days.flatMap { day -> changeLines(day).let { if (it.isEmpty()) it else listOf(null) + it }.map { day to it } }
        Frame(TODAY_URL) {
            Head("Änderungen", view.oldStamp(WidgetView.OVERVIEW))
            if (rows.isEmpty()) {
                Message("Alles wie geplant")
            } else {
                LazyColumn(GlanceModifier.fillMaxWidth().defaultWeight()) {
                    items(rows) { (day, line) ->
                        val target = GlanceModifier.fillMaxWidth().clickable(open(dayUrl(day.date)))
                        if (line == null) {
                            Label(dayName(day.date, view.today), size = 12.sp, weight = FontWeight.Medium, modifier = target.padding(top = 2.dp))
                        } else {
                            Row(target.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                                Label(line.subject, Ink, 14.sp, FontWeight.Medium, modifier = GlanceModifier.padding(end = 8.dp))
                                Label(line.change, stateColor(line.state), 13.sp, modifier = GlanceModifier.defaultWeight())
                            }
                        }
                    }
                }
            }
        }
    }
}

/** W9: Monday to Friday as columns, the hours as rows. */
class WocheWidget : SchoolWidget() {
    override suspend fun load(source: WidgetSource, state: Preferences) = source.week()

    @Composable
    override fun Body(view: WidgetView, state: Preferences) {
        val week = view.week ?: return NoData(WEEK_URL)
        Frame(WEEK_URL, padding = 10.dp) {
            val aside = listOfNotNull("KW ${isoWeek(week.monday)}", view.oldStamp(view.weekPath))
            Head("Woche", aside.joinToString(" · "))
            WeekTable(week, view.today)
        }
    }
}

@Composable
private fun WeekTable(week: WeekDto, today: String) {
    val grid = weekGrid(week)
    if (grid.hours.isEmpty()) {
        Message(grid.days.firstNotNullOfOrNull { d -> d.holiday?.takeIf { it.isNotEmpty() } } ?: "Kein Unterricht")
        return
    }
    // The rows fill the widget. Below the minimum height the table scrolls.
    val rowHeight = ((LocalSize.current.height - 74.dp) / grid.hours.size).coerceIn(28.dp, 64.dp)
    Row(GlanceModifier.fillMaxWidth().padding(bottom = 2.dp)) {
        Box(GlanceModifier.width(HOUR_WIDTH)) {}
        grid.days.forEach { day ->
            val now = day.date == today
            Label(
                shortDate(day.date).take(2), if (now) Amber else Muted, 12.sp, if (now) FontWeight.Bold else FontWeight.Medium,
                align = TextAlign.Center, modifier = GlanceModifier.defaultWeight(),
            )
        }
    }
    LazyColumn(GlanceModifier.fillMaxSize()) {
        items(grid.hours) { hour ->
            Row(
                GlanceModifier.fillMaxWidth().height(rowHeight).clickable(open(WEEK_URL)),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Label(hour, size = if (hour.length > 2) 9.sp else 11.sp, weight = FontWeight.Medium, modifier = GlanceModifier.width(HOUR_WIDTH))
                grid.days.forEachIndexed { i, day ->
                    val holiday = day.holiday.orEmpty()
                    Box(GlanceModifier.defaultWeight().fillMaxHeight().padding(1.dp)) {
                        if (holiday.isNotEmpty()) {
                            // The name stands in the middle row of the column.
                            HolidayCell(if (hour == grid.hours[grid.hours.size / 2]) holiday else "")
                        } else {
                            grid.cells[i][hour]?.let { WeekCell(it) }
                        }
                    }
                }
            }
        }
    }
}

private val HOUR_WIDTH = 24.dp

@Composable
private fun HolidayCell(name: String) {
    Box(GlanceModifier.fillMaxSize().background(Sunken), contentAlignment = Alignment.Center) {
        // Long names do not fit in one line, and Android does not hyphenate them.
        val text = if (name.length > 9 && name.endsWith("ferien")) name.removeSuffix("ferien") + "-\nferien" else name
        if (text.isNotEmpty()) Label(text, size = 8.sp, weight = FontWeight.Medium, lines = 3, align = TextAlign.Center)
    }
}

@Composable
private fun WeekCell(lesson: LessonDto) {
    val free = isFree(lesson)
    val fill = when (lesson.state) {
        "exam" -> VioletBg
        "regular", "external" -> Sunken
        else -> YellowBg
    }
    Column(
        GlanceModifier.fillMaxSize().cornerRadius(5.dp).background(fill).padding(horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val name = shortSubject(lesson.subject)
        Label(name, if (free) Muted else Ink, if (name.length > 8) 8.sp else 10.sp, FontWeight.Medium, strike = free, align = TextAlign.Center)
        if (lesson.room.isNotEmpty()) Label(lesson.room, Muted, 9.sp, align = TextAlign.Center)
    }
}

/** W10: start and end of the next school day. */
class BeginnSchlussWidget : SchoolWidget() {
    override suspend fun load(source: WidgetSource, state: Preferences) = source.overview()

    @Composable
    override fun Body(view: WidgetView, state: Preferences) {
        val day = view.day(false) ?: return NoData(TODAY_URL)
        val span = timeSpan(day)
        val notes = hourNotes(day)
        val changes = day.changes.size
        val count = plural(changes, "Änderung", "Änderungen")
        // The space decides: 2 lines in a very flat cell, 3 lines in a normal cell, else all.
        // The note is more important than the number of changes.
        val height = LocalSize.current.height
        val high = height >= 100.dp
        val flat = height < 72.dp
        val info = notes.ifEmpty { if (changes > 0) count else "" }
        Frame(TODAY_URL, vertical = if (high) 12.dp else 6.dp, centered = true) {
            val top = listOfNotNull(
                dayName(day.date, view.today),
                info.takeIf { flat && it.isNotEmpty() },
                view.oldStamp(WidgetView.OVERVIEW),
            )
            Label(top.joinToString(" · "), if (flat && info.isNotEmpty()) Yellow else Muted, weight = FontWeight.Medium)
            if (span.isNotEmpty()) Label(span, Ink, if (high) 17.sp else 16.sp, FontWeight.Bold)
            if (high) {
                if (notes.isNotEmpty()) Label(notes, if (span.isEmpty()) Ink else Yellow, 13.sp, FontWeight.Medium, lines = 2)
                Label(count, if (changes > 0) Yellow else Muted, 13.sp)
            } else if (!flat && info.isNotEmpty()) {
                Label(info, if (span.isEmpty()) Ink else Yellow, 13.sp, FontWeight.Medium)
            }
        }
    }
}

class TagesplanWidgetReceiver : SchoolWidgetReceiver(TagesplanWidget())
class AenderungenWidgetReceiver : SchoolWidgetReceiver(AenderungenWidget())
class WocheWidgetReceiver : SchoolWidgetReceiver(WocheWidget())
class BeginnSchlussWidgetReceiver : SchoolWidgetReceiver(BeginnSchlussWidget())
