package de.gayjetlag.schule.ui.screens.heute

import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.rememberUpdatedState
import de.gayjetlag.schule.ui.components.LocalScrollReporter
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.ui.platform.LocalContext
import de.gayjetlag.schule.AppContainer
import de.gayjetlag.schule.widget.WidgetRefresh
import de.gayjetlag.schule.widget.WidgetSource
import de.gayjetlag.schule.nav.AppNavigator
import de.gayjetlag.schule.nav.HashRoute
import de.gayjetlag.schule.net.body
import de.gayjetlag.schule.net.dto.BusDto
import de.gayjetlag.schule.net.dto.DayDto
import de.gayjetlag.schule.net.dto.ExamDto
import de.gayjetlag.schule.net.dto.HomeworkDto
import de.gayjetlag.schule.net.dto.OverviewDto
import de.gayjetlag.schule.net.dto.SyncResultDto
import de.gayjetlag.schule.ui.components.BreakCard
import de.gayjetlag.schule.ui.components.ButtonBox
import de.gayjetlag.schule.ui.components.Card
import de.gayjetlag.schule.ui.components.Check
import de.gayjetlag.schule.ui.components.DayBar
import de.gayjetlag.schule.ui.components.ErrorState
import de.gayjetlag.schule.ui.components.GapRow
import de.gayjetlag.schule.ui.components.GlanceRow
import de.gayjetlag.schule.ui.components.Icon
import de.gayjetlag.schule.ui.components.IconSize
import de.gayjetlag.schule.ui.components.LessonList
import de.gayjetlag.schule.ui.components.LessonRow
import de.gayjetlag.schule.ui.components.LinkButton
import de.gayjetlag.schule.ui.components.ListGroup
import de.gayjetlag.schule.ui.components.Notice
import de.gayjetlag.schule.ui.components.RowIcon
import de.gayjetlag.schule.ui.components.Page
import de.gayjetlag.schule.ui.components.Section
import de.gayjetlag.schule.ui.components.SkeletonPage
import de.gayjetlag.schule.ui.components.StateTag
import de.gayjetlag.schule.ui.components.Stepper
import de.gayjetlag.schule.ui.components.Tag
import de.gayjetlag.schule.ui.components.Text
import de.gayjetlag.schule.ui.components.ToastKind
import de.gayjetlag.schule.ui.components.Tone
import de.gayjetlag.schule.ui.components.displaySize
import de.gayjetlag.schule.ui.components.displayTitle
import de.gayjetlag.schule.ui.components.tap
import de.gayjetlag.schule.ui.components.toast
import de.gayjetlag.schule.ui.theme.SchulTheme
import de.gayjetlag.schule.util.plural
import de.gayjetlag.schule.util.query
import de.gayjetlag.schule.util.relativeDay
import de.gayjetlag.schule.util.shortDate
import de.gayjetlag.schule.util.timeAgo
import de.gayjetlag.schule.util.todayIso
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDateTime

/** Wait before the next days load in the background (ms): longer than the screen transition. */
internal const val PREFETCH_DELAY_MS = 600L

/** Number of pager pages; the route's day is in the middle, so there is room on both sides. */
private const val PAGES = 2001
private const val MID = PAGES / 2

/** Wait after the pager comes to rest before it builds the days next to the current one (ms). */
private const val NEIGHBOUR_DELAY_MS = 250L

// Port of frontend/js/views/heute.js: one school day with lessons, notices, tasks and the footer.

/**
 * #/heute?date=YYYY-MM-DD (no date: the server picks the day).
 * The days are pages of a horizontal pager: a swipe or an arrow shows the next school day,
 * and the days next to the current one are built before, so that nothing is empty during a swipe.
 */
@Composable
fun HeuteScreen(route: HashRoute, nav: AppNavigator) {
    val pager = rememberPagerState(initialPage = MID) { PAGES }
    // Date of each page that is known: the route's day, then prev/next from each loaded day. "" = the server's day.
    val dates = remember(route) { mutableStateMapOf(MID to route["date"].orEmpty()) }
    val scope = rememberCoroutineScope()
    val step: (Int) -> Unit = { d ->
        val target = pager.currentPage + d
        if (dates[target] != null) scope.launch { pager.animateScrollToPage(target) }
    }

    // A tap on the Heute tab while Heute shows: back to the route's day.
    LaunchedEffect(nav.reselectTick) {
        if (pager.currentPage != MID) pager.animateScrollToPage(MID)
    }

    // The neighbours are built after the screen first comes to rest (not in the first frame), then they stay.
    var beyond by remember { mutableIntStateOf(0) }
    LaunchedEffect(pager.isScrollInProgress) {
        if (!pager.isScrollInProgress) {
            delay(NEIGHBOUR_DELAY_MS)
            beyond = 1
        }
    }

    val shellReport = LocalScrollReporter.current
    HorizontalPager(
        pager,
        Modifier.fillMaxSize(),
        beyondViewportPageCount = beyond,
        key = { it },
    ) { page ->
        val date = dates[page]
        val current = page == pager.settledPage
        // Only the current day sets the border of the top bar.
        CompositionLocalProvider(LocalScrollReporter provides if (current) shellReport else { _: Boolean -> }) {
            if (date == null) {
                Page { item(key = "skeleton") { SkeletonPage(5) } }
            } else {
                HeuteDay(
                    date = date,
                    widget = page == MID && date.isEmpty(),
                    nav = nav,
                    onLoaded = { d ->
                        if (d.prev_school_day.isNotEmpty()) dates.putIfAbsent(page - 1, d.prev_school_day)
                        if (d.following_school_day.isNotEmpty()) dates.putIfAbsent(page + 1, d.following_school_day)
                    },
                    onStep = step,
                    onToday = {
                        if (route["date"].isNullOrEmpty()) scope.launch { pager.animateScrollToPage(MID) }
                        else nav.navigate("#/heute")
                    },
                )
            }
        }
    }
}

/** One school day of the pager: loads it (stored answer first) and shows it as a lazy list. */
@Composable
private fun HeuteDay(
    date: String,
    widget: Boolean,
    nav: AppNavigator,
    onLoaded: (OverviewDto) -> Unit,
    onStep: (Int) -> Unit,
    onToday: () -> Unit,
) {
    val path = "/overview" + query("date" to date)
    // The stored answer shows at once while the new one loads.
    // Only an answer from today: an older one would call the wrong day "Heute".
    val stored = remember(date) { AppContainer.api.cached<OverviewDto>(path)?.takeIf { it.today == todayIso() } }
    var data by remember(date) { mutableStateOf(stored) }
    var error by remember(date) { mutableStateOf<Exception?>(null) }
    // Counts loads, so that per-load state (sync button, check boxes, bus) starts fresh after a reload.
    var gen by remember(date) { mutableIntStateOf(0) }
    val context = LocalContext.current
    val loadedNow by rememberUpdatedState(onLoaded)

    LaunchedEffect(stored) { stored?.let { loadedNow(it) } }
    LaunchedEffect(date, nav.renderTick) {
        // After an error the retry shows the skeleton again. A plain reload keeps the old page until the new data is there.
        if (error != null) {
            error = null
            data = null
        }
        try {
            val fresh = AppContainer.api.get<OverviewDto>(path)
            data = fresh
            gen++
            loadedNow(fresh)
            // Same answer as the widget's: it can use the new data at once.
            if (widget) WidgetRefresh.poke(context)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Keep the stored page when there is one.
            if (data == null) error = e
        }
    }

    // A lazy list: only the visible part of the day is built.
    val loaded = data
    val live = if (loaded != null) rememberHeuteLive(loaded, gen) else null
    Page {
        val failed = error
        when {
            failed != null -> item(key = "error") { ErrorState(failed, { nav.rerender() }) }
            loaded == null || live == null -> item(key = "skeleton") { SkeletonPage(5) }
            else -> heuteItems(loaded, gen, live, nav, onStep, onToday)
        }
    }
}

/** State of the open day that lives longer than one list item: clock, bus, and the check boxes. */
@Stable
private class HeuteLive(val toggle: (HomeworkDto, Boolean) -> Unit) {
    /** Device clock for the current lesson. */
    var clock by mutableStateOf(LocalDateTime.now())

    /** The last bus answer, or null. */
    var bus by mutableStateOf<BusDto?>(null)

    /** Homework done state, changed at once on a tap (optimistic, no revert on failure). */
    val doneOverride = mutableStateMapOf<String, Boolean>()
}

/** Makes the [HeuteLive] of one load and runs the clock, the bus and the prefetch while the page shows. */
@Composable
private fun rememberHeuteLive(data: OverviewDto, gen: Int): HeuteLive {
    val day = data.day
    val showBus = day.date == data.today && day.school_day
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val live = remember(gen) {
        lateinit var self: HeuteLive
        self = HeuteLive { h, checked ->
            self.doneOverride[h.id] = checked
            AppContainer.scope.launch {
                try {
                    AppContainer.api.send("POST", "/homework/${Uri.encode(h.id)}", body("done" to checked))
                    WidgetSource.homeworkDone(h.id, checked)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    toast(e.message ?: "Das hat nicht geklappt.", ToastKind.Error)
                }
            }
        }
        self
    }

    // Device clock for the current lesson (heute.js updateNow, every 30 s), only in the foreground.
    LaunchedEffect(live) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                live.clock = LocalDateTime.now()
                delay(30_000)
            }
        }
    }

    // The days next to this one load in the background, so that a step opens at once.
    LaunchedEffect(gen) {
        delay(PREFETCH_DELAY_MS) // after the screen transition, so that it stays smooth
        for (date in listOf(data.prev_school_day, data.following_school_day)) {
            if (!date.isNullOrEmpty()) AppContainer.api.prefetch<OverviewDto>("/overview" + query("date" to date))
        }
    }

    // Bus tile: loaded apart from the overview and again every 60 s, only today on a school day.
    if (showBus) {
        LaunchedEffect(live) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    live.bus = try {
                        AppContainer.api.get<BusDto>("/bus")
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        null
                    }
                    delay(60_000)
                }
            }
        }
    }
    return live
}

/** The day as list items, in the order of heute.js. Each block is one item with a fixed key. */
@OptIn(ExperimentalLayoutApi::class)
private fun LazyListScope.heuteItems(
    data: OverviewDto,
    gen: Int,
    live: HeuteLive,
    nav: AppNavigator,
    onStep: (Int) -> Unit,
    onToday: () -> Unit,
) {
    val day = data.day
    val isToday = day.date == data.today
    val showBus = isToday && day.school_day
    val bold = SpanStyle(fontWeight = FontWeight.Bold)

    // Day bar: relative day, class, demo tag, "Zu heute", and the stepper.
    item(key = "daybar") {
        val c = SchulTheme.colors
        DayBar(
            Modifier,
            eyebrow = {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    val center = Modifier.align(Alignment.CenterVertically)
                    Text(relativeDay(day.date, data.today), center)
                    classPart(data)?.let { Text(it, center) }
                    if (data.status.demo) Tag("Demo", center, tone = Tone.Yellow)
                    if (!isToday) {
                        Text(
                            "Zu heute",
                            center.tap(onClick = onToday),
                            color = c.ink,
                            textDecoration = TextDecoration.Underline,
                        )
                    }
                }
            },
            actions = {
                Stepper(
                    onPrev = { onStep(-1) },
                    onNext = { onStep(1) },
                    prevLabel = stepLabel("Vorheriger Schultag", data.prev_school_day),
                    nextLabel = stepLabel("Nächster Schultag", data.following_school_day),
                )
            },
        )
    }

    // Header: "Montag, *7. Dezember*" and the lede.
    item(key = "head") {
        val c = SchulTheme.colors
        val t = SchulTheme.type
        val (weekday, rest) = splitLabel(day.label)
        val intro = lede(day)
        Column(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 18.dp)) {
            Text(
                if (rest != null) displayTitle("$weekday, ", rest) else displayTitle(weekday),
                Modifier.semantics { heading() },
                style = t.display.copy(fontSize = displaySize().sp),
                color = c.ink,
            )
            if (intro.isNotEmpty()) Text(intro, Modifier.padding(top = 10.dp).widthIn(max = 560.dp), style = t.lede, color = c.muted)
        }
    }

    // Notices
    data.status.last_error?.takeIf { it.isNotEmpty() }?.let { err ->
        item(key = "error-notice") {
            Notice(Modifier.padding(bottom = 18.dp), Tone.Red, "warning-circle") {
                Text(buildAnnotatedString {
                    withStyle(bold) { append("Letzter Abruf fehlgeschlagen.") }
                    append(" ")
                    append(err)
                })
            }
        }
    }
    if (data.unexcused_absences > 0) {
        item(key = "absences") {
            LinkNotice(
                plural(data.unexcused_absences, "Fehlzeit", "Fehlzeiten") + " nicht entschuldigt",
                Tone.Yellow,
                "warning-circle",
                onClick = { nav.navigate("#/aufgaben?tab=fehlzeiten") },
                modifier = Modifier.padding(bottom = 12.dp),
            )
        }
    }
    if (showLeaves(day)) {
        item(key = "leaves") {
            Column {
                day.leaves.forEach { l ->
                    Notice(Modifier.padding(bottom = 12.dp), Tone.Blue, "door-open") {
                        Text(buildAnnotatedString {
                            withStyle(bold) { append("Beurlaubt") }
                            append(" · ")
                            append(leaveSpan(l))
                            if (l.reason.isNotEmpty()) append(" · ${l.reason}")
                        })
                    }
                }
            }
        }
    }
    if (showBus) {
        item(key = "bus") {
            val c = SchulTheme.colors
            val busNow = live.bus
            if (busNow != null && busVisible(busNow)) {
                Notice(Modifier.padding(bottom = 12.dp), busTone(busNow.state), "map-pin") {
                    Text(buildAnnotatedString {
                        withStyle(bold) { append(busHead(busNow.state)) }
                        append(" · ")
                        append(busNow.text)
                        if (busNow.stop.isNotEmpty()) {
                            append(" ")
                            withStyle(SpanStyle(color = c.faint)) { append("(${busNow.stop})") }
                        }
                    })
                }
            }
        }
    }

    // Break card (holidays and weekends without lessons)
    val brk = day.brk
    if (brk != null && day.lessons.isEmpty()) {
        item(key = "break") {
            val c = SchulTheme.colors
            val t = SchulTheme.type
            BreakCard(brk.name, Modifier) {
                if (brk.kind != "weekend" && brk.until.length >= 10) {
                    Text("Frei bis ${shortDate(brk.until)}", Modifier.padding(top = 6.dp), color = c.muted)
                }
                Row(Modifier.padding(top = 18.dp)) {
                    ButtonBox({ nav.navigate("#/heute" + query("date" to brk.back)) }) {
                        Text("Ersten Schultag ansehen", style = t.button)
                        Icon("arrow-right", size = IconSize.Sm)
                    }
                }
            }
        }
    }

    if (day.lessons.isNotEmpty()) {
        item(key = "glance") { GlanceRow(glanceItems(day), Modifier) }
        item(key = "lessons") {
            Section(title = "Stunden") {
                LessonsCard(day, live.clock, nav)
                if (!data.has_courses) {
                    LinkButton("+ Eigenen Unterricht eintragen", { editCourse(null, nav) }, Modifier.padding(top = 6.dp))
                }
            }
        }
    }

    item(key = "eva") { EvaSection(day, live.doneOverride, live.toggle, nav) }
    item(key = "exams") { ExamsSection(day, data.next_exam, nav) }
    item(key = "homework") { HomeworkSection(day, live.doneOverride, live.toggle, nav) }
    item(key = "events") { EventsSection(day) }
    inboxText(data.unread_letters, data.unread_messages)?.let { text ->
        item(key = "inbox") {
            val c = SchulTheme.colors
            val t = SchulTheme.type
            Section(Modifier) {
                Card(pad = true, onClick = { nav.navigate("#/post") }) {
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        RowIcon("envelope-simple", Tone.Blue)
                        Text(text, Modifier.weight(1f), style = t.rowTitle, color = c.ink)
                        Icon("caret-right", size = IconSize.Sm)
                    }
                }
            }
        }
    }

    item(key = "footer") { Footer(data, gen, nav) }
}

/** The lesson list with gap rows and the live "now" state. */
@Composable
private fun LessonsCard(day: DayDto, clock: LocalDateTime, nav: AppNavigator) {
    val context = LocalContext.current
    val deviceToday = clock.toLocalDate().toString()
    val minutes = clock.hour * 60 + clock.minute
    LessonList {
        lessonItems(day.lessons).forEach { item ->
            when (item) {
                is LessonItem.Gap -> GapRow(item.text)
                is LessonItem.Lesson -> {
                    val l = item.lesson
                    val now = nowState(l, day.date, deviceToday, minutes)
                    LessonRow(
                        hour = lessonHour(l),
                        subject = l.subject,
                        modifier = Modifier,
                        clock = l.start,
                        state = l.state,
                        meta = lessonMeta(l),
                        note = l.comment,
                        now = now != null,
                        progress = now?.progress,
                        tag = {
                            when {
                                now != null -> Tag("noch ${now.left} Min.")
                                l.state == "exam" -> Tag(l.exam_type.ifEmpty { "Klausur" }, tone = Tone.Red)
                                else -> StateTag(l.state)
                            }
                        },
                        // An own lesson opens the sheet that cancels it on this day.
                        onClick = if (l.course_id.isEmpty()) null else ({ toggleCourse(l, context, nav) }),
                        onClickLabel = cancelLabel(l),
                    )
                }
            }
        }
    }
}

/** EVA-Aufgaben: per EVA hour its tasks, or "Noch keine Aufgaben eingestellt". */
@Composable
private fun EvaSection(
    day: DayDto,
    doneOverride: Map<String, Boolean>,
    toggle: (HomeworkDto, Boolean) -> Unit,
    nav: AppNavigator,
) {
    if (day.eva.isEmpty()) return
    Section(Modifier, title = "EVA-Aufgaben", asideLink = "Alle", onAsideLink = { nav.navigate("#/aufgaben") }) {
        ListGroup {
            day.eva.forEach { entry ->
                val tag = evaTag(entry.hour)
                if (entry.tasks.isNotEmpty()) {
                    entry.tasks.forEach { task -> TaskRow(task, doneOverride[task.id] ?: task.done, toggle, tag) }
                } else {
                    TagRow(entry.subject, tag = tag, tagTone = Tone.Violet, sub = "Noch keine Aufgaben eingestellt") {
                        RowIcon("notebook", Tone.Violet)
                    }
                }
            }
        }
    }
}

/** Hausaufgaben due on this day that are not EVA tasks. */
@Composable
private fun HomeworkSection(
    day: DayDto,
    doneOverride: Map<String, Boolean>,
    toggle: (HomeworkDto, Boolean) -> Unit,
    nav: AppNavigator,
) {
    val due = homeworkDue(day)
    if (due.isEmpty()) return
    Section(Modifier, title = "Hausaufgaben", asideLink = "Alle", onAsideLink = { nav.navigate("#/aufgaben") }) {
        ListGroup {
            due.forEach { h -> TaskRow(h, doneOverride[h.id] ?: h.done, toggle, null) }
        }
    }
}

/** heute.js taskRow(): check box, subject (with the EVA tag), text. */
@Composable
private fun TaskRow(h: HomeworkDto, done: Boolean, toggle: (HomeworkDto, Boolean) -> Unit, tag: String?) {
    TagRow(h.subject, tag = tag, tagTone = Tone.Violet, text = h.text, done = done) {
        Check(done, { toggle(h, it) }, contentDescription = "${h.subject} erledigt")
    }
}

/** Klassenarbeiten: today's (red) and the next ones. */
@Composable
private fun ExamsSection(day: DayDto, nextExam: ExamDto?, nav: AppNavigator) {
    val (today, upcoming) = examsToShow(day, nextExam)
    if (today.isEmpty() && upcoming.isEmpty()) return
    Section(Modifier, title = "Klassenarbeiten") {
        ListGroup {
            today.forEach { ExamRow(it, day.date, true, nav) }
            upcoming.forEach { ExamRow(it, day.date, false, nav) }
        }
    }
}

@Composable
private fun ExamRow(e: ExamDto, dayIso: String, highlight: Boolean, nav: AppNavigator) {
    val tone = if (highlight) Tone.Red else Tone.Neutral
    TagRow(
        examTitle(e),
        tag = e.type,
        tagTone = tone,
        sub = examSub(e),
        aside = examAside(e, dayIso),
        onClick = { nav.navigate("#/aufgaben?tab=klausuren") },
    ) { RowIcon("exam", tone) }
}

/** Termine of the day. */
@Composable
private fun EventsSection(day: DayDto) {
    if (day.events.isEmpty()) return
    Section(Modifier, title = "Termine") {
        ListGroup {
            day.events.forEach { ev -> TagRow(ev.title, sub = eventSub(ev)) { RowIcon("calendar-dots", Tone.Green) } }
        }
    }
}

/** "Stand vor 5 Min.", "Jetzt abrufen" (POST /sync) and the next school holiday. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Footer(data: OverviewDto, gen: Int, nav: AppNavigator) {
    val c = SchulTheme.colors
    val t = SchulTheme.type
    var syncing by remember(gen) { mutableStateOf(false) }
    FlowRow(
        Modifier.fillMaxWidth().padding(top = 40.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("Stand ${timeAgo(data.status.last_success)}", style = t.footStatus, color = c.faint)
        Text(
            if (syncing) "Wird abgerufen …" else "Jetzt abrufen",
            Modifier.tap(enabled = !syncing) {
                syncing = true
                AppContainer.scope.launch {
                    try {
                        val result = AppContainer.api.post<SyncResultDto>("/sync")
                        val (text, isError) = syncToast(result)
                        toast(text, if (isError) ToastKind.Error else ToastKind.Info)
                        nav.refreshBadge()
                        nav.rerender()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        toast(e.message ?: "Abruf fehlgeschlagen", ToastKind.Error)
                        syncing = false
                    }
                }
            },
            style = t.footStatus,
            color = if (syncing) c.faint else c.muted,
            textDecoration = TextDecoration.Underline,
        )
        holidayLine(data.holidays, data.today)?.let { Text(it, style = t.footStatus, color = c.faint) }
    }
}
