package de.gayjetlag.schule.ui.screens.aufgaben

import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import de.gayjetlag.schule.nav.AppNavigator
import de.gayjetlag.schule.net.dto.Leave
import de.gayjetlag.schule.net.dto.OwnData
import de.gayjetlag.schule.ui.components.EmptyState
import de.gayjetlag.schule.ui.components.ListGroup
import de.gayjetlag.schule.ui.components.ListRow
import de.gayjetlag.schule.ui.components.Section
import de.gayjetlag.schule.ui.components.Tone
import de.gayjetlag.schule.ui.components.reveal

@Composable
internal fun LeavesTab(data: OwnData, nav: AppNavigator) {
    val scope = rememberCoroutineScope()
    val today = data.today
    val upcoming = upcomingLeaves(data.leaves, today)
    val past = pastLeaves(data.leaves, today)

    @Composable
    fun row(l: Leave, i: Int) {
        val aside = leaveAside(l, today)
        ListRow(
            title = leaveDates(l),
            modifier = Modifier.reveal(i),
            sub = leaveSub(l),
            aside = aside.ifEmpty { null },
            icon = "door-open",
            iconTone = Tone.Blue,
            trailing = { EditButton { editLeave(l, nav, scope) } },
        )
    }

    AufgabenFrame("beurlaubung", nav, actions = {
        HeadButton("+ Eintragen", { editLeave(null, nav, scope) })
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
