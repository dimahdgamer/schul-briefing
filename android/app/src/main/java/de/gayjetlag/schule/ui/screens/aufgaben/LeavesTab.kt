package de.gayjetlag.schule.ui.screens.aufgaben

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import de.gayjetlag.schule.nav.AppNavigator
import de.gayjetlag.schule.net.dto.Leave
import de.gayjetlag.schule.net.dto.OwnData
import de.gayjetlag.schule.ui.components.EmptyState
import de.gayjetlag.schule.ui.components.IconButton
import de.gayjetlag.schule.ui.components.ListGroup
import de.gayjetlag.schule.ui.components.ListRow
import de.gayjetlag.schule.ui.components.Section
import de.gayjetlag.schule.ui.components.Text
import de.gayjetlag.schule.ui.components.Tone
import de.gayjetlag.schule.ui.components.reveal
import de.gayjetlag.schule.ui.theme.SchulTheme

@Composable
internal fun LeavesTab(data: OwnData, nav: AppNavigator) {
    val scope = rememberCoroutineScope()
    val today = data.today
    val upcoming = upcomingLeaves(data.leaves, today)
    val past = pastLeaves(data.leaves, today)

    @Composable
    fun row(l: Leave, i: Int) {
        val aside = leaveAside(l, today)
        // The aside and the button sit under the text, so the dates keep the full width on phones.
        ListRow(
            title = leaveDates(l),
            modifier = Modifier.reveal(i),
            sub = leaveSub(l),
            icon = "door-open",
            iconTone = Tone.Blue,
            extra = {
                Row(
                    Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (aside.isNotEmpty()) {
                        Text(aside, style = SchulTheme.type.rowAside, color = SchulTheme.colors.faint)
                    } else {
                        Spacer(Modifier.width(0.dp))
                    }
                    EditButton { editLeave(l, nav, scope) }
                }
            },
        )
    }

    AufgabenFrame("beurlaubung", nav, actions = {
        IconButton("plus", "Beurlaubung eintragen", { editLeave(null, nav, scope) }, bordered = true)
    }) {
        if (upcoming.isEmpty() && past.isEmpty()) {
            EmptyState(
                "Keine Beurlaubungen", Modifier.reveal(0),
                text = "Trage ein, wenn die Schule dich freistellt. Dann gibt es an diesen Tagen kein Briefing.",
            )
        } else {
            if (upcoming.isNotEmpty()) {
                ListGroup { upcoming.forEachIndexed { i, l -> key(l.id, i) { row(l, i) } } }
            } else {
                EmptyState("Nichts geplant", text = "Keine kommende Beurlaubung.")
            }
            if (past.isNotEmpty()) {
                Section(title = "Vergangene") {
                    ListGroup { past.forEachIndexed { i, l -> key(l.id, i) { row(l, i) } } }
                }
            }
        }
    }
}
