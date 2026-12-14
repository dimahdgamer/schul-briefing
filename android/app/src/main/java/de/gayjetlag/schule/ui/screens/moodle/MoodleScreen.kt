package de.gayjetlag.schule.ui.screens.moodle

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import de.gayjetlag.schule.AppContainer
import de.gayjetlag.schule.nav.AppNavigator
import de.gayjetlag.schule.nav.HashRoute
import de.gayjetlag.schule.net.body
import de.gayjetlag.schule.net.dto.MoodleAssignment
import de.gayjetlag.schule.net.dto.MoodleCourse
import de.gayjetlag.schule.net.dto.MoodleCourseDetail
import de.gayjetlag.schule.net.dto.MoodleDeadline
import de.gayjetlag.schule.net.dto.MoodleOverview
import de.gayjetlag.schule.net.dto.MoodleStatus
import de.gayjetlag.schule.ui.components.Button
import de.gayjetlag.schule.ui.components.ButtonKind
import de.gayjetlag.schule.ui.components.Card
import de.gayjetlag.schule.ui.components.EmptyState
import de.gayjetlag.schule.ui.components.ErrorState
import de.gayjetlag.schule.ui.components.Input
import de.gayjetlag.schule.ui.components.ListGroup
import de.gayjetlag.schule.ui.components.PageHead
import de.gayjetlag.schule.ui.components.PasswordField
import de.gayjetlag.schule.ui.components.ScrollPage
import de.gayjetlag.schule.ui.components.SkeletonPage
import de.gayjetlag.schule.ui.components.TabItem
import de.gayjetlag.schule.ui.components.Text
import de.gayjetlag.schule.ui.components.ToastKind
import de.gayjetlag.schule.ui.components.UnderlineTabs
import de.gayjetlag.schule.ui.components.confirm
import de.gayjetlag.schule.ui.components.reveal
import de.gayjetlag.schule.ui.components.tap
import de.gayjetlag.schule.ui.components.toast
import de.gayjetlag.schule.ui.theme.SchulTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** What the screen shows. Ready keeps the old data on screen while a reload runs. */
private sealed interface MoodleLoad {
    data object Loading : MoodleLoad
    data class Failed(val error: Exception) : MoodleLoad
    data class Ready(
        val data: MoodleOverview,
        val detail: MoodleCourseDetail? = null,
        val assignment: MoodleAssignment? = null,
    ) : MoodleLoad
}

/** Port of frontend/js/views/moodle.js: connect, Fristen, Kurse, course contents and assignment submission. */
@Composable
fun MoodleScreen(route: HashRoute, nav: AppNavigator) {
    val courseId = digitsOrNull(route["course"])
    val cmid = if (courseId != null) digitsOrNull(route["assign"]) else null
    // The overview shows from the stored answer at once; a course or an assignment loads first.
    var state by remember(route) {
        val stored = if (courseId == null) AppContainer.api.cached<MoodleOverview>("/moodle") else null
        mutableStateOf<MoodleLoad>(stored?.let { MoodleLoad.Ready(it, null, null) } ?: MoodleLoad.Loading)
    }
    // A new generation makes the submission form empty (after a successful submit).
    var formGen by remember(route) { mutableIntStateOf(0) }
    val form = remember(courseId, cmid, formGen) { AssignForm() }

    LaunchedEffect(route, nav.renderTick) {
        if (state !is MoodleLoad.Ready) state = MoodleLoad.Loading
        state = try {
            val api = AppContainer.api
            val data = api.get<MoodleOverview>("/moodle")
            var detail: MoodleCourseDetail? = null
            var assignment: MoodleAssignment? = null
            if (courseId != null && data.status.connected && !data.status.needs_login) {
                if (cmid != null) assignment = api.get("/moodle/assign/$courseId/$cmid")
                else detail = api.get("/moodle/courses/$courseId")
            }
            MoodleLoad.Ready(data, detail, assignment)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            MoodleLoad.Failed(e)
        }
    }

    when (val s = state) {
        MoodleLoad.Loading -> ScrollPage { SkeletonPage(5) }
        is MoodleLoad.Failed -> ScrollPage { ErrorState(s.error, { nav.rerender() }) }
        is MoodleLoad.Ready -> {
            val status = s.data.status
            when {
                !status.available -> NotAvailable()
                !status.connected || status.needs_login -> ConnectView(status, nav)
                s.assignment != null -> AssignView(s.assignment, s.data.today, form, nav) { formGen++ }
                s.detail != null -> CourseView(s.detail, nav)
                else -> ListView(s.data, route["tab"], nav)
            }
        }
    }
}

@Composable
private fun NotAvailable() {
    ScrollPage {
        PageHead("Moodle", Modifier.reveal(0))
        EmptyState(
            "Nicht eingerichtet",
            Modifier.reveal(0),
            text = "Für diese App ist kein Moodle hinterlegt (MOODLE_URL in der .env).",
        )
    }
}

// ── Verbinden ────────────────────────────────────────────────────────

@Composable
private fun ConnectView(status: MoodleStatus, nav: AppNavigator) {
    val c = SchulTheme.colors
    val t = SchulTheme.type
    val scope = rememberCoroutineScope()
    val passwordFocus = remember { FocusRequester() }
    var username by remember { mutableStateOf(status.username.orEmpty()) }
    var password by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    fun submit() {
        if (busy) return
        val user = username.trim()
        if (user.isEmpty() || password.isEmpty()) {
            error = "Bitte Benutzername und Passwort eingeben."
            return
        }
        busy = true
        error = ""
        scope.launch {
            try {
                AppContainer.api.send("POST", "/moodle/connect", body("username" to user, "password" to password))
                toast("Moodle verbunden")
                nav.rerender()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message.orEmpty()
                busy = false
            }
        }
    }

    ScrollPage {
        PageHead("Moodle", Modifier.reveal(0))
        Card(Modifier.reveal(0), pad = true) {
            Text(
                if (status.needs_login) "Die Moodle-Anmeldung ist abgelaufen. Bitte melde dich neu an."
                else "Verbinde dein Moodle-Konto. Danach siehst du hier deine Fristen, Kurse und Dateien.",
                Modifier.padding(top = 15.dp),
                style = t.body,
            )
            Column(Modifier.fillMaxWidth().padding(vertical = 15.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Benutzername", style = t.fieldLabel, color = c.ink)
                Input(
                    username,
                    { username = it },
                    Modifier.fillMaxWidth(),
                    large = true,
                    minHeight = 46.dp,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.None,
                        autoCorrectEnabled = false,
                        keyboardType = KeyboardType.Text,
                        imeAction = ImeAction.Next,
                    ),
                    keyboardActions = KeyboardActions(onNext = { runCatching { passwordFocus.requestFocus() } }),
                )
                Text("Passwort", style = t.fieldLabel, color = c.ink)
                PasswordField(
                    password,
                    { password = it },
                    Modifier.fillMaxWidth(),
                    placeholder = "Moodle-Passwort",
                    large = true,
                    minHeight = 46.dp,
                    imeAction = ImeAction.Go,
                    onDone = ::submit,
                    focusRequester = passwordFocus,
                )
                Text(
                    error,
                    Modifier.heightIn(min = 20.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    style = t.formError,
                    color = c.red,
                )
                Button(
                    if (busy) "Verbinde …" else "Verbinden",
                    ::submit,
                    Modifier.fillMaxWidth().padding(top = 4.dp),
                    kind = ButtonKind.Primary,
                    large = true,
                    enabled = !busy,
                )
            }
            MutedText(
                "Die App speichert nur einen Zugangsschlüssel von Moodle, nicht dein Passwort. " +
                    "Du kannst die Verbindung jederzeit trennen.",
                top = 0.dp,
            )
        }
    }
}

// ── Liste: Fristen und Kurse ─────────────────────────────────────────

@Composable
private fun ListView(data: MoodleOverview, tabParam: String?, nav: AppNavigator) {
    val scope = rememberCoroutineScope()
    val tab = if (tabParam == "kurse" || tabParam == "fristen") tabParam else "fristen"
    var refreshing by remember { mutableStateOf(false) }

    ScrollPage {
        PageHead("Moodle", Modifier.reveal(0), actions = {
            Button(
                "Aktualisieren",
                {
                    refreshing = true
                    scope.launch {
                        try {
                            AppContainer.api.send("POST", "/moodle/refresh")
                            toast("Moodle aktualisiert")
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            toast(e.message.orEmpty(), ToastKind.Error)
                        }
                        refreshing = false
                        nav.rerender()
                    }
                },
                small = true,
                icon = "arrows-clockwise",
                enabled = !refreshing,
            )
        })
        UnderlineTabs(
            listOf(TabItem("fristen", "Fristen", data.deadlines.size), TabItem("kurse", "Kurse")),
            tab,
            { key -> if (key != tab) nav.navigate(if (key == "kurse") "#/moodle?tab=kurse" else "#/moodle") },
            Modifier.reveal(0),
        )
        if (tab == "kurse") {
            CoursesView(data, nav)
            Footer(data.status, nav)
        } else {
            DeadlinesView(data, nav)
        }
    }
}

@Composable
private fun DeadlinesView(data: MoodleOverview, nav: AppNavigator) {
    if (data.deadlines.isEmpty()) {
        EmptyState("Nichts offen", Modifier.reveal(0), text = "In Moodle ist gerade keine Abgabe fällig.")
        return
    }
    groupDeadlines(data.deadlines, data.today).forEachIndexed { gi, (key, items) ->
        MdlSection(groupLabel(key, data.today), Modifier.reveal(gi), top = if (gi == 0) 10.dp else 28.dp) {
            ListGroup {
                items.forEach { d -> DeadlineRow(d, key, data.today, nav) }
            }
        }
    }
}

@Composable
private fun DeadlineRow(d: MoodleDeadline, key: String, today: String, nav: AppNavigator) {
    val own = opensInApp(d)
    val open = { nav.navigate(assignHash(d.course_id, d.cmid)) }
    MdlRow(
        onClick = if (own) open else null,
        leading = { MdlRowIcon(deadlineIcon(d.module), deadlineTone(key, d, today)) },
    ) {
        RowTitle(d.name)
        RowSub(deadlineSub(d))
        if (own) {
            // The whole row opens the assignment; the button is only a hint (pointer-events: none on the web).
            Box(Modifier.padding(top = 10.dp)) {
                Button(d.action?.takeIf { it.isNotEmpty() } ?: "Öffnen", open, small = true)
            }
        } else {
            ExternalButton(d.url, "In Moodle öffnen", nav, Modifier.padding(top = 10.dp))
        }
    }
}

/** Shared pin toggle of the course list and the course view (PUT /moodle/courses/{id}). */
@Composable
fun rememberPinToggle(nav: AppNavigator): PinToggle {
    val scope = rememberCoroutineScope()
    return remember(nav, scope) { PinToggle(nav, scope) }
}

class PinToggle(private val nav: AppNavigator, private val scope: kotlinx.coroutines.CoroutineScope) {
    val busy = mutableStateListOf<Long>()

    fun toggle(course: MoodleCourse) {
        if (course.id in busy) return
        val selected = !course.selected
        busy.add(course.id)
        if (selected) toast("Kurs wird geladen …")
        scope.launch {
            try {
                AppContainer.api.send("PUT", "/moodle/courses/${course.id}", body("selected" to selected))
                toast(if (selected) "Wird jetzt automatisch aktualisiert" else "Offline-Dateien entfernt")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                toast(e.message.orEmpty(), ToastKind.Error)
            }
            busy.remove(course.id)
            nav.rerender()
        }
    }
}

@Composable
private fun CoursesView(data: MoodleOverview, nav: AppNavigator) {
    if (data.courses.isEmpty()) {
        EmptyState("Keine Kurse", Modifier.reveal(0), text = "Du bist in Moodle in keinem Kurs eingeschrieben.")
        return
    }
    val pins = rememberPinToggle(nav)
    val pinned = data.courses.filter { it.selected }
    val rest = data.courses.filter { !it.selected }
    MdlSection("Automatisch aktualisiert", Modifier.reveal(0), aside = "${pinned.size} von ${data.status.max_selected}", top = 10.dp) {
        if (pinned.isNotEmpty()) {
            ListGroup { pinned.forEach { CourseRow(it, pins, nav) } }
        } else {
            MutedText(
                "Tippe bei einem Kurs auf die Nadel. Die App lädt dann alle Dateien des Kurses auf den Server, " +
                    "prüft ihn alle paar Minuten und meldet neue Dateien.",
                top = 5.dp,
                bottom = 0.dp,
            )
        }
    }
    if (rest.isNotEmpty()) {
        MdlSection("Weitere Kurse", Modifier.reveal(0), aside = rest.size.toString()) {
            MutedText("Werden erst beim Öffnen geladen.", top = 5.dp)
            ListGroup { rest.forEach { CourseRow(it, pins, nav) } }
        }
    }
}

@Composable
private fun CourseRow(course: MoodleCourse, pins: PinToggle, nav: AppNavigator) {
    MdlRow(
        mainModifier = Modifier.tap { nav.navigate("#/moodle?course=${course.id}") },
        trailing = { PinButton(course.selected, course.name, course.id !in pins.busy) { pins.toggle(course) } },
    ) {
        RowTitle(course.name)
        val sub = courseSub(course)
        if (sub.isNotEmpty()) RowSub(sub)
    }
}

@Composable
private fun Footer(status: MoodleStatus, nav: AppNavigator) {
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxWidth().padding(top = 24.dp)) {
        Text(footerLines(status).joinToString("\n"), style = SchulTheme.type.body, color = SchulTheme.colors.muted)
        Button(
            "Moodle trennen",
            {
                scope.launch {
                    if (!confirm("Moodle trennen? Die Auswahl und alle offline gespeicherten Dateien werden gelöscht.")) return@launch
                    try {
                        AppContainer.api.send("POST", "/moodle/disconnect")
                        toast("Moodle getrennt")
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        toast(e.message.orEmpty(), ToastKind.Error)
                    }
                    nav.rerender()
                }
            },
            Modifier.padding(top = 15.dp),
            kind = ButtonKind.Ghost,
            small = true,
        )
    }
}
