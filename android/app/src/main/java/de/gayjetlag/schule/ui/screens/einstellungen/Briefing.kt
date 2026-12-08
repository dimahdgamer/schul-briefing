package de.gayjetlag.schule.ui.screens.einstellungen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import de.gayjetlag.schule.AppContainer
import de.gayjetlag.schule.net.dto.BellHour
import de.gayjetlag.schule.net.dto.BriefingPreview
import de.gayjetlag.schule.net.dto.BriefingPush
import de.gayjetlag.schule.net.dto.Delivered
import de.gayjetlag.schule.ui.components.Button
import de.gayjetlag.schule.ui.components.ButtonKind
import de.gayjetlag.schule.ui.components.ButtonRow
import de.gayjetlag.schule.ui.components.Notice
import de.gayjetlag.schule.ui.components.Segmented
import de.gayjetlag.schule.ui.components.Text
import de.gayjetlag.schule.ui.components.TimeInput
import de.gayjetlag.schule.ui.components.ToastKind
import de.gayjetlag.schule.ui.components.toast
import de.gayjetlag.schule.ui.theme.GeistMono
import de.gayjetlag.schule.ui.theme.Radii
import de.gayjetlag.schule.ui.theme.SchulTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** "N. Stunde start" with the number in mono and the start muted mono. */
@Composable
fun HourLabel(h: BellHour) {
    val c = SchulTheme.colors
    Text(
        buildAnnotatedString {
            withStyle(SpanStyle(fontFamily = GeistMono)) { append("${h.hour}.") }
            append(" Stunde ")
            withStyle(SpanStyle(fontFamily = GeistMono, color = c.muted)) { append(h.start) }
        },
        style = SchulTheme.type.body.copy(fontSize = SchulTheme.type.notice.fontSize),
        color = c.ink,
    )
}

/** Group 2: Morgen-Briefing. */
@Composable
fun BriefingGroup(store: SettingsStore, bell: List<BellHour>) {
    val s = store.s
    val auto = s.briefing_mode == "auto"
    val scope = rememberCoroutineScope()
    var preview by remember { mutableStateOf<BriefingPush?>(null) }
    GroupBody {
        FieldCard {
            ToggleRow(store, "briefing_enabled", s.briefing_enabled, "Briefing am Morgen", "Nur an Schultagen")
            WrapSettingRow("Uhrzeit") {
                Segmented(
                    listOf("auto" to "Nach erster Stunde", "fixed" to "Fest"),
                    if (auto) "auto" else "fixed",
                    { mode -> store.save(patch("briefing_mode", mode)) },
                )
            }
            if (auto) {
                Field(stack = true, left = {
                    FieldHelp("Je nach erster Stunde laut Plan. Fällt sie aus, gilt trotzdem ihre Uhrzeit. Ohne eingetragenen Unterricht gilt die feste Uhrzeit.")
                }, below = {
                    HourGrid(bell.filter { it.hour in s.briefing_by_hour }) { h ->
                        TimeInput(
                            s.briefing_by_hour[h.hour].orEmpty(),
                            { v ->
                                if (v.isNotEmpty()) store.save(patch("briefing_by_hour", JsonObject(mapOf(h.hour to JsonPrimitive(v)))))
                            },
                            Modifier.width(104.dp),
                            minHeight = 36.dp,
                        )
                    }
                })
            }
            SettingRow(if (auto) "Feste Uhrzeit (Ersatz)" else "Feste Uhrzeit") {
                TimeSetting(store, "briefing_time", s.briefing_time)
            }
            Field(left = { FieldHelp(segs(nextBriefingText(store.next, s.briefing_enabled))) })
            ToggleRow(store, "evening_enabled", s.evening_enabled, "Abend-Vorschau", "Am Vorabend eines Schultags")
            SettingRow("Uhrzeit") { TimeSetting(store, "evening_time", s.evening_time) }
            Field(stack = true, below = {
                ButtonRow {
                    for ((kind, label) in listOf("morning" to "Vorschau Morgen", "evening" to "Vorschau Abend")) {
                        Button(label, {
                            scope.launch {
                                try {
                                    preview = AppContainer.api.get<BriefingPreview>("/briefing/$kind").push
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    toast(e.message ?: "Fehler", ToastKind.Error)
                                }
                            }
                        }, small = true)
                    }
                    Button("Briefing jetzt senden", {
                        scope.launch {
                            try {
                                val n = AppContainer.api.post<Delivered>("/briefing/morning/send").delivered
                                if (n > 0) toast("Briefing gesendet") else toast("Kein Gerät registriert", ToastKind.Error)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                toast(e.message ?: "Fehler", ToastKind.Error)
                            }
                        }
                    }, kind = ButtonKind.Ghost, small = true, icon = "bell-ringing")
                }
                preview?.let { p ->
                    Notice(Modifier.padding(top = 12.dp)) {
                        Text(p.title, style = SchulTheme.type.notice.copy(fontWeight = FontWeight(600)))
                        Spacer(Modifier.padding(top = 4.dp))
                        Text(p.body)
                    }
                }
            })
        }
    }
}

/** .hour-grid: auto-fill columns of at least 190dp, gap 8, margin 12 top and bottom. */
@Composable
fun HourGrid(hours: List<BellHour>, input: @Composable (BellHour) -> Unit) {
    val c = SchulTheme.colors
    BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
        val columns = ((maxWidth.value + 8f) / (190f + 8f)).toInt().coerceAtLeast(1)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            hours.chunked(columns).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { h ->
                        Row(
                            Modifier
                                .weight(1f)
                                .background(c.surface2, Radii.sm)
                                .border(1.dp, c.border, Radii.sm)
                                .padding(start = 12.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            HourLabel(h)
                            input(h)
                        }
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}
