package de.gayjetlag.schule.ui.screens.moodle

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import de.gayjetlag.schule.AppContainer
import de.gayjetlag.schule.nav.AppNavigator
import de.gayjetlag.schule.net.dto.MoodleCourseDetail
import de.gayjetlag.schule.net.dto.MoodleModule
import de.gayjetlag.schule.net.dto.MoodleSection
import de.gayjetlag.schule.ui.components.Button
import de.gayjetlag.schule.ui.components.EmptyState
import de.gayjetlag.schule.ui.components.Icon
import de.gayjetlag.schule.ui.components.IconSize
import de.gayjetlag.schule.ui.components.ListGroup
import de.gayjetlag.schule.ui.components.ScrollPage
import de.gayjetlag.schule.ui.components.Text
import de.gayjetlag.schule.ui.components.ToastKind
import de.gayjetlag.schule.ui.components.reveal
import de.gayjetlag.schule.ui.components.toast
import de.gayjetlag.schule.ui.theme.SchulTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** courseView(): back to Kurse, title with Aktualisieren and pin, state line and the sections. */
@Composable
fun CourseView(detail: MoodleCourseDetail, nav: AppNavigator) {
    val course = detail.course
    val scope = rememberCoroutineScope()
    val pins = rememberPinToggle(nav)
    val files = rememberFileActions()
    var refreshing by remember { mutableStateOf(false) }

    ScrollPage {
        BackLink("Kurse") { nav.navigate("#/moodle?tab=kurse") }
        CourseHead(course.name, Modifier.reveal(0)) {
            Button(
                "Aktualisieren",
                {
                    refreshing = true
                    scope.launch {
                        try {
                            AppContainer.api.send("GET", "/moodle/courses/${course.id}?refresh=1")
                            toast("Kurs aktualisiert")
                            nav.rerender()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            toast(e.message.orEmpty(), ToastKind.Error)
                        }
                        refreshing = false
                    }
                },
                small = true,
                icon = "arrows-clockwise",
                enabled = !refreshing,
            )
            PinButton(course.selected, course.name, course.id !in pins.busy) { pins.toggle(course) }
        }
        MutedText(courseStateLine(course.selected, detail.checked_at), Modifier.reveal(0), bottom = 0.dp)
        if (detail.sections.isEmpty()) {
            EmptyState("Leer", Modifier.padding(top = 15.dp), text = "In diesem Kurs ist nichts sichtbar.")
        }
        detail.sections.forEachIndexed { i, s -> CourseSection(course.id, s, i, files, nav) }
    }
}

@Composable
private fun CourseSection(courseId: Long, s: MoodleSection, index: Int, files: FileActions, nav: AppNavigator) {
    MdlSection(s.name, Modifier.reveal(minOf(index, 8))) {
        if (!s.summary.isNullOrEmpty()) TextBlock(s.summary, collapse = true, color = SchulTheme.colors.muted)
        // The web draws an empty bordered list here when there is nothing; this port leaves it out.
        if (s.modules.isNotEmpty() || s.links.isNotEmpty()) {
            ListGroup {
                s.modules.forEach { m -> ModuleRows(courseId, m, files, nav) }
                s.links.forEach { LinkRow(it, nav) }
            }
        }
    }
}

/** moduleBlock(): one or more rows of the section list (head row, then file rows, then link rows). */
@Composable
fun ModuleRows(courseId: Long, m: MoodleModule, files: FileActions, nav: AppNavigator) {
    val c = SchulTheme.colors
    when (moduleKind(m)) {
        ModuleKind.Subsection -> SubsectionRow(courseId, m, files, nav)
        ModuleKind.Plain -> {
            if (!m.text.isNullOrEmpty()) MdlRow { TextBlock(m.text, collapse = false) }
            FileAndLinkRows(courseId, m, files, nav)
        }
        ModuleKind.Assign -> MdlRow(
            onClick = { nav.navigate(assignHash(courseId, m.id)) },
            leading = { MdlRowIcon("notebook", small = true) },
            trailing = { Icon("caret-right", size = IconSize.Sm, tint = c.text) },
        ) {
            RowTitle(m.name)
            RowSub(assignRowSub(m))
        }
        ModuleKind.SingleFile -> FileAndLinkRows(courseId, m, files, nav)
        ModuleKind.Generic -> {
            if (showHead(m)) {
                val hasRows = m.files.isNotEmpty() || m.links.isNotEmpty()
                val open = openUrl(m)
                MdlRow(
                    bottom = if (hasRows) 0.dp else 14.dp,
                    leading = { MdlRowIcon(headIcon(m.type), small = true) },
                    trailing = if (open.isNotEmpty()) {
                        { ExternalButton(open, if (!m.link.isNullOrEmpty()) "Öffnen" else "In Moodle", nav) }
                    } else null,
                ) {
                    // .mdl-module-head: muted 13.5sp title when files or links follow
                    RowTitle(m.name, if (hasRows) c.muted else c.ink, small = hasRows)
                    headSub(m)?.let { RowSub(it) }
                    TextBlock(m.text, collapse = true)
                }
            }
            FileAndLinkRows(courseId, m, files, nav)
        }
    }
}

@Composable
private fun FileAndLinkRows(courseId: Long, m: MoodleModule, files: FileActions, nav: AppNavigator) {
    m.files.forEach { FileRow(courseId, it, files) }
    m.links.forEach { LinkRow(it, nav) }
}

/** .mdl-sub: a collapsible block (open at first) with its own inner list, 4dp padding, radius 7 and 4. */
@Composable
private fun SubsectionRow(courseId: Long, m: MoodleModule, files: FileActions, nav: AppNavigator) {
    val c = SchulTheme.colors
    var open by rememberSaveable("mdl-sub-${m.id}") { mutableStateOf(true) }
    Column(Modifier.fillMaxWidth().padding(4.dp)) {
        SummaryLine(
            m.name,
            open,
            { open = !open },
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            style = subSummaryStyle(),
            color = c.ink,
        )
        if (open) {
            if (!m.text.isNullOrEmpty()) {
                Text(
                    m.text,
                    Modifier.padding(start = 12.dp, end = 12.dp, bottom = 8.dp),
                    style = SchulTheme.type.body,
                    color = c.muted,
                )
            }
            if (m.modules.isNotEmpty() || m.links.isNotEmpty()) {
                CompositionLocalProvider(LocalInSub provides true) {
                    ListGroup(shape = RoundedCornerShape(7.dp)) {
                        m.modules.forEach { ModuleRows(courseId, it, files, nav) }
                        m.links.forEach { LinkRow(it, nav) }
                    }
                }
            }
        }
    }
}
