@file:OptIn(ExperimentalLayoutApi::class)

package de.gayjetlag.schule.ui.screens.aufgaben

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import de.gayjetlag.schule.nav.AppNavigator
import de.gayjetlag.schule.net.dto.Exam
import de.gayjetlag.schule.net.dto.ExamsPage
import de.gayjetlag.schule.ui.components.EmptyState
import de.gayjetlag.schule.ui.components.Icon
import de.gayjetlag.schule.ui.components.IconSize
import de.gayjetlag.schule.ui.components.IconButton
import de.gayjetlag.schule.ui.components.ListGroup
import de.gayjetlag.schule.ui.components.ListRow
import de.gayjetlag.schule.ui.components.Section
import de.gayjetlag.schule.ui.components.Text
import de.gayjetlag.schule.ui.components.Tone
import de.gayjetlag.schule.ui.components.reveal
import de.gayjetlag.schule.ui.theme.Radii
import de.gayjetlag.schule.ui.theme.SchulTheme
import de.gayjetlag.schule.util.daysBetween
import de.gayjetlag.schule.util.inDays
import de.gayjetlag.schule.util.shortDate

@Composable
internal fun ExamsTab(data: ExamsPage, nav: AppNavigator) {
    val scope = rememberCoroutineScope()
    val today = data.today
    val upcoming = upcomingExams(data.items, today)
    val past = pastExams(data.items, today)
    val edit: (Exam) -> Unit = { editExam(it, nav, scope) }

    AufgabenFrame("klausuren", nav, actions = {
        IconButton("plus", "Klausur eintragen", { editExam(null, nav, scope) }, bordered = true)
    }) {
        if (upcoming.isEmpty() && past.isEmpty()) {
            EmptyState("Keine Arbeiten", Modifier.reveal(0), text = "Noch nichts eingetragen.")
        } else {
            if (upcoming.isNotEmpty()) {
                ListGroup {
                    upcoming.forEachIndexed { i, e -> key(e.id, i) { ExamCard(e, today, Modifier.reveal(i)) { edit(e) } } }
                }
            } else {
                EmptyState("Nichts in Sicht", text = "Keine kommenden Arbeiten.")
            }
            if (past.isNotEmpty()) {
                Section(title = "Zuletzt geschrieben") {
                    ListGroup {
                        past.forEachIndexed { i, e -> key(e.id, i) { PastExamRow(e) { edit(e) } } }
                    }
                }
            }
        }
    }
}

/**
 * li.exam (design.md §6 "Exam card"): count box (76dp column, 70dp high, red when 3 days or less)
 * and the subject in serif 26sp, then the type tag with the date, the comment and the edit action.
 */
@Composable
private fun ExamCard(e: Exam, today: String, modifier: Modifier, onEdit: () -> Unit) {
    val c = SchulTheme.colors
    val t = SchulTheme.type
    val days = runCatching { daysBetween(today, e.date) }.getOrDefault(0)
    val soon = days <= 3
    val spoken = runCatching { inDays(e.date, today) }.getOrDefault("")
    Row(
        modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The screen reader gets "in N Tagen" instead of the number (the hidden span on the web)
        Column(
            Modifier
                .width(76.dp)
                .height(70.dp)
                .background(if (soon) c.redBg else c.sunken, Radii.r6)
                .clearAndSetSemantics { contentDescription = spoken },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(days.toString(), style = t.examCountN, color = if (soon) c.red else c.ink, maxLines = 1)
            Text(
                dayUnit(days).uppercase(),
                Modifier.padding(top = 4.dp),
                style = t.examCountU,
                color = if (soon) c.red else c.muted,
                maxLines = 1,
            )
        }
        Column(Modifier.weight(1f)) {
            Text(examTitle(e), style = t.examSubject, color = c.ink)
            TaggedText(
                listOf(Seg.TagSeg(e.type, if (soon) Tone.Red else Tone.Neutral), Seg.Plain(" " + examWhen(e))),
                t.rowSub, c.muted, Modifier.padding(top = 2.dp),
            )
            if (e.comment.isNotEmpty()) Text(e.comment, Modifier.padding(top = 4.dp), style = t.rowText, color = c.text)
            if (e.manual) {
                // Like the inline .exam-actions on the web: if the row is too narrow
                // (for example with the system "bold text" setting), the button wraps.
                FlowRow(Modifier.padding(top = 8.dp)) {
                    TaggedText(listOf(Seg.Plain("selbst eingetragen", ownTagStyle()), Seg.Plain(" ")), t.body, c.text, Modifier.align(Alignment.CenterVertically))
                    EditButton(onEdit)
                }
            }
        }
    }
}

/** Row of "Zuletzt geschrieben": check icon, title, "<type> · <shortDate>". */
@Composable
private fun PastExamRow(e: Exam, onEdit: () -> Unit) {
    val c = SchulTheme.colors
    ListRow(
        title = examTitle(e),
        sub = "${e.type} · ${runCatching { shortDate(e.date) }.getOrDefault(e.date)}",
        leading = {
            Box(Modifier.size(34.dp).background(c.sunken, Radii.r6), contentAlignment = Alignment.Center) {
                Icon("check", size = IconSize.Sm, tint = c.muted)
            }
        },
        trailing = if (e.manual) ({ EditButton(onEdit) }) else null,
    )
}
