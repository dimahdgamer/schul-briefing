package de.gayjetlag.schule.ui.screens.aufgaben

import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import de.gayjetlag.schule.AppContainer
import de.gayjetlag.schule.data.Prefs
import de.gayjetlag.schule.nav.AppNavigator
import de.gayjetlag.schule.net.body
import de.gayjetlag.schule.net.dto.Homework
import de.gayjetlag.schule.net.dto.HomeworkPage
import de.gayjetlag.schule.ui.components.Check
import de.gayjetlag.schule.ui.components.CollapsibleGroup
import de.gayjetlag.schule.ui.components.DividedColumn
import de.gayjetlag.schule.ui.components.EmptyState
import de.gayjetlag.schule.ui.components.IconButton
import de.gayjetlag.schule.ui.components.ListGroup
import de.gayjetlag.schule.ui.components.Section
import de.gayjetlag.schule.ui.components.Text
import de.gayjetlag.schule.ui.components.ToastKind
import de.gayjetlag.schule.ui.components.Tone
import de.gayjetlag.schule.ui.components.toast
import de.gayjetlag.schule.ui.theme.SchulTheme
import de.gayjetlag.schule.widget.WidgetSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement

/** Open state of "Frühere": kept for the session, like the module variable olderOpen on the web. */
private var olderOpen by mutableStateOf(false)

@Composable
internal fun HomeworkTab(data: HomeworkPage, hideDoneAtLoad: Boolean, nav: AppNavigator) {
    val scope = rememberCoroutineScope()
    val today = data.today
    var hideDone by remember(data) { mutableStateOf(hideDoneAtLoad) }
    // Local done state (optimistic) and rows that stay 450 ms after they were ticked while hiding is on
    val done = remember(data) { mutableStateMapOf<String, Boolean>() }
    val lingering = remember(data) { mutableStateMapOf<String, Unit>() }

    val items = data.items.map { h -> done[h.id]?.let { h.copy(done = it) } ?: h }
    val window = homeworkWindow(items, today)
    val visible = window.filter { !(hideDone && it.done && it.id !in lingering) }

    fun toggle(h: Homework, checked: Boolean) {
        done[h.id] = checked
        val removeLater = hideDone && checked
        if (removeLater) lingering[h.id] = Unit
        // App scope: the request must finish even if the screen goes away
        AppContainer.scope.launch {
            try {
                AppContainer.api.post<JsonElement>("/homework/${Uri.encode(h.id)}", body("done" to checked))
                WidgetSource.homeworkDone(h.id, checked)
                if (removeLater) {
                    delay(450)
                    lingering.remove(h.id)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                toast(e.message ?: e.toString(), ToastKind.Error)
            }
        }
    }

    AufgabenFrame("hausaufgaben", nav, actions = {
        IconButton("plus", "Hausaufgabe eintragen", { editHomework(null, nav, scope) }, bordered = true)
        // The icon shows the action of the next click: hide done items, or show them again
        IconButton(
            if (hideDone) "eye" else "eye-slash",
            if (hideDone) "Erledigte zeigen" else "Erledigte ausblenden",
            {
                hideDone = !hideDone
                lingering.clear()
                val value = hideDone
                AppContainer.scope.launch { AppContainer.prefs.setBool(Prefs.HIDE_DONE, value) }
            },
            bordered = true,
        )
    }) {
        if (visible.isEmpty()) {
            EmptyState("Nichts zu tun", Modifier, text = homeworkEmptyText(hideDone, window.size))
        } else homeworkGroups(visible, today).forEachIndexed { gi, group ->
            // The first block sits 28dp below the tabs, as with CSS margin collapsing
            val first = if (gi == 0) Modifier.pullUp(18.dp) else Modifier
            key(group.key) {
                val rows: @Composable () -> Unit = {
                    group.items.forEach { h ->
                        key(h.id) { HomeworkRow(h, { toggle(h, it) }, { editHomework(h.id, nav, scope) }) }
                    }
                }
                if (group.key == OLDER) {
                    // Older items are mostly done or over: closed, so the open ones stay on top
                    CollapsibleGroup(
                        group.label, olderOpen, { olderOpen = it },
                        first, meta = group.items.size.toString(), section = true,
                    ) { DividedColumn(Modifier.fillMaxWidth()) { rows() } }
                } else {
                    Section(first, title = group.label, aside = group.items.size.toString()) {
                        ListGroup { rows() }
                    }
                }
            }
        }
    }
}

/** Homework row: checkbox, subject, text, sub line with tags, and "Bearbeiten" for manual entries. */
@Composable
private fun HomeworkRow(h: Homework, onCheck: (Boolean) -> Unit, onEdit: () -> Unit) {
    val c = SchulTheme.colors
    val t = SchulTheme.type
    val strike = if (h.done) TextDecoration.LineThrough else null
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Check(h.done, onCheck, contentDescription = "${h.subject} erledigt")
        Column(Modifier.weight(1f)) {
            Text(h.subject, style = t.rowTitle, color = if (h.done) c.faint else c.ink, textDecoration = strike)
            Text(h.text, Modifier.padding(top = 4.dp), style = t.rowText, color = if (h.done) c.faint else c.text, textDecoration = strike)
            val segments = buildList {
                if (h.manual) {
                    add(Seg.Plain("selbst eingetragen", ownTagStyle()))
                    add(Seg.Plain(" "))
                }
                add(Seg.Plain(homeworkSub(h)))
                if (h.eva) {
                    add(Seg.Plain(" · "))
                    add(Seg.TagSeg("EVA", Tone.Violet))
                }
            }
            TaggedText(segments, t.rowSub, c.muted, Modifier.padding(top = 2.dp))
        }
        if (h.manual) EditButton(onEdit)
    }
}
