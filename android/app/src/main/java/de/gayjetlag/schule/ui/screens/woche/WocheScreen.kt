package de.gayjetlag.schule.ui.screens.woche

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import de.gayjetlag.schule.AppContainer
import de.gayjetlag.schule.nav.AppNavigator
import de.gayjetlag.schule.nav.HashRoute
import de.gayjetlag.schule.net.dto.WeekDayDto
import de.gayjetlag.schule.net.dto.WeekDto
import de.gayjetlag.schule.ui.components.DayBar
import de.gayjetlag.schule.ui.components.ErrorState
import de.gayjetlag.schule.ui.components.LinkButton
import de.gayjetlag.schule.ui.components.MiniWeekList
import de.gayjetlag.schule.ui.components.MiniWeekRow
import de.gayjetlag.schule.ui.components.Page
import de.gayjetlag.schule.ui.components.LocalRevealEnabled
import de.gayjetlag.schule.ui.components.SkeletonPage
import de.gayjetlag.schule.ui.components.Stepper
import de.gayjetlag.schule.ui.components.Text
import de.gayjetlag.schule.ui.components.ViewHead
import de.gayjetlag.schule.ui.components.dashedBorder
import de.gayjetlag.schule.ui.components.reveal
import de.gayjetlag.schule.ui.components.tap
import de.gayjetlag.schule.ui.screens.heute.editCourse
import de.gayjetlag.schule.ui.theme.LocalReducedMotion
import de.gayjetlag.schule.ui.theme.SchulTheme
import de.gayjetlag.schule.util.addDays
import de.gayjetlag.schule.util.mondayOf
import de.gayjetlag.schule.util.query
import de.gayjetlag.schule.util.todayIso
import de.gayjetlag.schule.ui.screens.heute.splitLabel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import de.gayjetlag.schule.ui.screens.heute.PREFETCH_DELAY_MS
import java.time.LocalDate

// Port of frontend/js/views/woche.js: five day columns, stacked on the phone.

/** Number of list items before the first day column (day bar, heading). */
private const val HEAD_ITEMS = 2

/** #/woche?start=YYYY-MM-DD (a Monday; none = this week). */
@Composable
fun WocheScreen(route: HashRoute, nav: AppNavigator) {
    val path = "/week" + query("start" to route["start"])
    // Only an answer from today: an older one would mark the wrong day as today.
    val stored = remember(route) { AppContainer.api.cached<WeekDto>(path)?.takeIf { it.today == todayIso() } }
    // The jump to today's column happens once, not again when the fresh answer replaces the stored one.
    var jumped by remember(route) { mutableStateOf(false) }
    var data by remember(route) { mutableStateOf(stored) }
    var error by remember(route) { mutableStateOf<Exception?>(null) }
    var gen by remember(route) { mutableIntStateOf(0) }
    val list = rememberLazyListState()
    val reduced = LocalReducedMotion.current
    val gapPx = with(LocalDensity.current) { 18.dp.roundToPx() }

    LaunchedEffect(route, nav.renderTick) {
        if (error != null) {
            error = null
            data = null
        }
        try {
            data = AppContainer.api.get<WeekDto>(path)
            gen++
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (data == null) error = e
        }
    }

    // The weeks next to this one load in the background, so that a step opens at once.
    LaunchedEffect(gen) {
        val monday = runCatching { LocalDate.parse(data?.monday) }.getOrNull() ?: return@LaunchedEffect
        delay(PREFETCH_DELAY_MS) // after the screen transition, so that it stays smooth
        for (days in listOf(-7L, 7L)) {
            AppContainer.api.prefetch<WeekDto>("/week" + query("start" to monday.plusDays(days).toString()))
        }
    }

    // In the current week, scroll to today's column, unless today is the first day.
    LaunchedEffect(gen) {
        val d = data ?: return@LaunchedEffect
        if (jumped) return@LaunchedEffect
        jumped = true
        if (d.today.isEmpty() || d.monday != mondayOf(d.today) || d.days.firstOrNull()?.date == d.today) return@LaunchedEffect
        val index = d.days.indexOfFirst { it.date == d.today }
        if (index < 0) return@LaunchedEffect
        // Skip the 18dp gap above the column, so that its head sits just below the top bar.
        val target = HEAD_ITEMS + index
        val offset = if (index > 0) gapPx else 0
        if (reduced) list.scrollToItem(target, offset) else list.animateScrollToItem(target, offset)
    }

    CompositionLocalProvider(LocalRevealEnabled provides (stored == null)) {
        Page(state = list) {
            val failed = error
            val loaded = data
            when {
                failed != null -> item { ErrorState(failed, { nav.rerender() }) }
                loaded == null -> item { SkeletonPage(5) }
                else -> weekContent(loaded, nav)
            }
        }
    }
}

private fun LazyListScope.weekContent(data: WeekDto, nav: AppNavigator) {
    val monday = data.monday
    val thisMonday = if (data.today.isNotEmpty()) mondayOf(data.today) else monday

    item(key = "bar") { WeekBar(data, monday, thisMonday, nav) }
    item(key = "head") {
        ViewHead(weekHeading(monday, thisMonday), Modifier.reveal(0))
    }
    data.days.forEachIndexed { i, day ->
        item(key = day.date) {
            DayColumn(day, day.date == data.today, i, nav, Modifier.padding(top = if (i > 0) 18.dp else 0.dp))
        }
    }
    if (!data.has_courses) {
        item(key = "course") {
            LinkButton("+ Eigenen Unterricht eintragen", { editCourse(null, nav) }, Modifier.padding(top = 14.dp))
        }
    }
}

/** Eyebrow "KW 50 · 07.12.–11.12. · 2 Änderungen  Zu dieser Woche" and the week stepper. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WeekBar(data: WeekDto, monday: String, thisMonday: String, nav: AppNavigator) {
    val c = SchulTheme.colors
    DayBar(
        Modifier.reveal(0),
        eyebrow = {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val center = Modifier.align(Alignment.CenterVertically)
                Text(weekRange(monday), center)
                changesPart(weekChanges(data.days))?.let { Text(it, center) }
                if (monday != thisMonday) {
                    Text(
                        "Zu dieser Woche",
                        center.tap { nav.navigate("#/woche") },
                        color = c.ink,
                        textDecoration = TextDecoration.Underline,
                    )
                }
            }
        },
        actions = {
            Stepper(
                onPrev = { nav.navigate("#/woche" + query("start" to addDays(monday, -7))) },
                onNext = { nav.navigate("#/woche" + query("start" to addDays(monday, 7))) },
                prevLabel = "Vorherige Woche",
                nextLabel = "Nächste Woche",
            )
        },
    )
}

/** One day: the head (a link to Heute of that date) and its mini timeline. */
@Composable
private fun DayColumn(day: WeekDayDto, isToday: Boolean, index: Int, nav: AppNavigator, modifier: Modifier = Modifier) {
    val c = SchulTheme.colors
    val t = SchulTheme.type
    Column(modifier.fillMaxWidth().reveal(index)) {
        Row(
            Modifier
                .fillMaxWidth()
                .tap { nav.navigate("#/heute" + query("date" to day.date)) }
                .padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(splitLabel(day.label).first, Modifier.alignByBaseline().semantics { heading() }, style = t.weekDayTitle, color = c.ink)
            Text(
                buildAnnotatedString {
                    if (isToday) {
                        withStyle(SpanStyle(color = c.blue, letterSpacing = 0.06.em)) { append("HEUTE") }
                        append(" ")
                    }
                    append(dayNumber(day.short))
                },
                Modifier.alignByBaseline(),
                style = t.weekDayMeta,
                color = c.faint,
            )
        }
        when (val body = dayBody(day)) {
            is DayBody.Note -> HolidayBox(body.text)
            is DayBody.Timeline -> {
                if (body.rows.isNotEmpty()) {
                    MiniWeekList {
                        body.rows.forEach { row -> MiniRowView(row) }
                    }
                }
                if (body.events.isNotEmpty()) {
                    MiniWeekList(Modifier.padding(top = 12.dp)) {
                        body.events.forEach { row -> MiniRowView(row) }
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniRowView(row: MiniRow) {
    when (row) {
        is MiniRow.Leave -> MiniWeekRow("", "Beurlaubt", room = row.hours, state = "leave", hourIcon = "door-open")
        is MiniRow.Lesson -> MiniWeekRow(row.lesson.hour, row.lesson.subject, room = row.right, state = row.lesson.state)
        is MiniRow.Exam -> MiniWeekRow(row.hours, row.subject, room = row.right, examRow = true, subjectIcon = "exam")
        is MiniRow.Event -> MiniWeekRow("", row.title, room = row.time, hourIcon = "calendar-dots")
    }
}

/** .week-holiday: dashed box with a muted note. */
@Composable
private fun HolidayBox(text: String) {
    val c = SchulTheme.colors
    Box(Modifier.fillMaxWidth().dashedBorder(c.borderStrong, 8.dp).padding(14.dp)) {
        Text(text, style = SchulTheme.type.mini, color = c.muted)
    }
}
