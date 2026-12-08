package de.gayjetlag.schule.ui.screens.einstellungen

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import de.gayjetlag.schule.AppContainer
import de.gayjetlag.schule.net.toJson
import de.gayjetlag.schule.ui.components.Chips
import de.gayjetlag.schule.ui.components.Segmented
import de.gayjetlag.schule.ui.theme.ThemeMode
import kotlinx.coroutines.launch

/** Group 4: Schriftliche Fächer. */
@Composable
fun WrittenGroup(store: SettingsStore, subjects: List<String>) {
    val written = store.s.written_subjects
    val choices = subjectChoices(subjects, written)
    GroupBody {
        FieldCard {
            Field(stack = true, left = {
                FieldHelp("Wähle die Fächer, in denen du Klausuren schreibst. Klassenarbeiten aus Schulmanager in allen anderen Fächern werden dann ausgeblendet, auch bei Erinnerungen und Meldungen. Nichts gewählt: alle werden gezeigt. Eigene Klausuren bleiben immer sichtbar.")
            }, below = {
                if (choices.isEmpty()) {
                    FieldHelp("Noch keine Fächer bekannt, sie erscheinen nach dem ersten Abruf.")
                } else {
                    Chips(choices.map { it to it }, written.toSet(), { picked ->
                        // Order of the chips, like the web reads the pressed buttons
                        store.save(patch("written_subjects", toJson(choices.filter { it in picked })))
                    }, label = "Schriftliche Fächer")
                }
            })
        }
    }
}

/** Group 5: Klausur-Erinnerungen. */
@Composable
fun RemindersGroup(store: SettingsStore) {
    val s = store.s
    GroupBody {
        FieldCard {
            ToggleRow(store, "reminder_enabled", s.reminder_enabled, "Erinnern", a11y = "Klausur-Erinnerungen")
            SettingRow("Uhrzeit") { TimeSetting(store, "reminder_time", s.reminder_time) }
            Field(stack = true, left = { FieldLabel("Tage vorher") }, below = {
                Chips(
                    REMINDER_DAYS.map { it.toString() to it.toString() },
                    s.reminder_days.map { it.toString() }.toSet(),
                    { picked ->
                        store.save(patch("reminder_days", toJson(REMINDER_DAYS.filter { it.toString() in picked })))
                    },
                    label = "Tage vorher",
                )
            })
        }
    }
}

/** Group 6: Abruf. */
@Composable
fun PollGroup(store: SettingsStore) {
    val s = store.s
    GroupBody {
        FieldCard {
            SettingRow("Intervall an Schultagen", "Wie oft Schulmanager abgefragt wird") {
                NumberSelect(store, "poll_interval", s.poll_interval, listOf(10, 15, 20, 30, 60), ::pollLabel)
            }
            SettingRow("Intervall Wochenende & Ferien") {
                NumberSelect(store, "weekend_poll_interval", s.weekend_poll_interval, listOf(30, 60, 120, 240), ::weekendPollLabel)
            }
            SettingRow("Abrufen ab", "Nachts wird nicht abgefragt") { TimeSetting(store, "poll_start", s.poll_start) }
            SettingRow("Abrufen bis") { TimeSetting(store, "poll_end", s.poll_end) }
        }
    }
}

/** Group 10: Darstellung. Stored on the device only (DataStore "theme"). */
@Composable
fun ThemeGroup() {
    val scope = rememberCoroutineScope()
    val theme by AppContainer.prefs.theme.collectAsState(ThemeMode.System)
    GroupBody {
        FieldCard {
            WrapSettingRow("Farbschema") {
                Segmented(
                    ThemeMode.entries.map { it.key to it.label },
                    theme.key,
                    { key -> scope.launch { AppContainer.prefs.setTheme(ThemeMode.of(key)) } },
                )
            }
        }
    }
}
