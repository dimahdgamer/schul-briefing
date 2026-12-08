@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package de.gayjetlag.schule.ui.screens.einstellungen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import de.gayjetlag.schule.AppContainer
import de.gayjetlag.schule.net.ApiJson
import de.gayjetlag.schule.net.dto.BellHour
import de.gayjetlag.schule.net.dto.BusChoice
import de.gayjetlag.schule.net.dto.BusChoices
import de.gayjetlag.schule.net.dto.BusStop
import de.gayjetlag.schule.net.dto.BusStops
import de.gayjetlag.schule.net.dto.BusTestResult
import de.gayjetlag.schule.ui.components.Button
import de.gayjetlag.schule.ui.components.ButtonBox
import de.gayjetlag.schule.ui.components.ButtonKind
import de.gayjetlag.schule.ui.components.ButtonRow
import de.gayjetlag.schule.ui.components.Input
import de.gayjetlag.schule.ui.components.Select
import de.gayjetlag.schule.ui.components.Switch
import de.gayjetlag.schule.ui.components.Text
import de.gayjetlag.schule.ui.components.ToastKind
import de.gayjetlag.schule.ui.components.toast
import de.gayjetlag.schule.ui.theme.SchulTheme
import de.gayjetlag.schule.util.query
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.encodeToJsonElement

/** State of the choices box under one hour. */
private sealed interface Choices {
    data object Loading : Choices
    data class Hint(val text: String) : Choices
    data class Items(val intro: String, val data: BusChoices) : Choices
}

/** Saved entry for a picked departure or journey (einstellungen.js saveConnection input). */
internal fun busEntry(item: BusChoice, journeys: Boolean, stop: BusStop, dest: BusStop): JsonObject {
    val map = mutableMapOf<String, JsonElement>(
        "stop_id" to JsonPrimitive(stop.id),
        "stop_name" to JsonPrimitive(stop.name),
        "line" to JsonPrimitive(if (journeys) item.legs.firstOrNull()?.line.orEmpty() else item.line),
        "direction" to JsonPrimitive(if (journeys) item.legs.firstOrNull()?.direction.orEmpty() else item.direction),
        "time" to JsonPrimitive(item.time),
    )
    if (journeys) {
        map["legs"] = ApiJson.encodeToJsonElement(item.legs)
        map["dest_name"] = JsonPrimitive(dest.name)
    }
    return JsonObject(map)
}

/** Group 3: Bus-Check. */
@Composable
fun BusGroup(store: SettingsStore, bell: List<BellHour>) {
    val s = store.s
    val scope = rememberCoroutineScope()
    val stop = BusStop(s.bus_stop_id, s.bus_stop_name)
    val dest = BusStop(s.bus_dest_id, s.bus_dest_name)
    val choices = remember { mutableStateMapOf<String, Choices>() }

    fun saveConnection(hour: String, entry: JsonObject?) {
        scope.launch {
            try {
                val body = JsonObject(mapOf("bus_by_hour" to JsonObject(mapOf(hour to (entry ?: JsonNull)))))
                store.accept(AppContainer.api.put<JsonObject>("/settings", body))
                choices.remove(hour)
                toast(if (entry != null) "Verbindung für die $hour. Stunde gespeichert" else "Verbindung entfernt")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                toast(e.message ?: "Fehler", ToastKind.Error)
            }
        }
    }

    fun pick(hour: String) {
        if (stop.id.isEmpty()) {
            toast("Bitte zuerst oben eine Haltestelle suchen und wählen", ToastKind.Error)
            return
        }
        choices[hour] = Choices.Loading
        scope.launch {
            try {
                val data = AppContainer.api.get<BusChoices>(
                    "/bus/choices" + query("stop" to stop.id, "hour" to hour, "dest" to dest.id.ifEmpty { null }),
                )
                choices[hour] = if (data.items.isEmpty()) {
                    Choices.Hint(busChoicesEmpty(data.journeys, stop.name, dest.name, data.start))
                } else {
                    Choices.Items(busChoicesIntro(data.journeys, stop.name, dest.name, data.date), data)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                choices.remove(hour)
                toast(e.message ?: "Fehler", ToastKind.Error)
            }
        }
    }

    GroupBody {
        FieldCard {
            Field(left = {
                FieldLabel("Bus-Check")
                FieldHelp("Zeigt in Heute, ob dein Bus pünktlich ist, und meldet sich vor der Abfahrt")
            }, right = {
                Switch(s.bus_enabled, { store.save(patch("bus_enabled", it)) }, contentDescription = "Bus-Check")
            })
            Field(stack = true, left = {
                FieldLabel("Haltestelle: ${s.bus_stop_name.ifEmpty { "keine gewählt" }}")
            }, below = {
                StopSearch("Haltestelle suchen") { picked ->
                    store.save(mapOf("bus_stop_id" to JsonPrimitive(picked.id), "bus_stop_name" to JsonPrimitive(picked.name)))
                }
            })
            Field(stack = true, left = {
                BusHead {
                    FieldLabel("Ziel: ${s.bus_dest_name.ifEmpty { "keins" }}", Modifier.align(Alignment.CenterVertically))
                    if (s.bus_dest_id.isNotEmpty()) {
                        Button("Ziel entfernen", {
                            store.save(mapOf("bus_dest_id" to JsonPrimitive(""), "bus_dest_name" to JsonPrimitive("")))
                        }, kind = ButtonKind.Ghost, small = true)
                    }
                }
                FieldHelp("Optional. Mit Ziel wählst du bei „je nach erster Stunde“ ganze Verbindungen, auch mit Umstieg.")
            }, below = {
                StopSearch("Ziel suchen, z. B. Klemensplatz") { picked ->
                    store.save(mapOf("bus_dest_id" to JsonPrimitive(picked.id), "bus_dest_name" to JsonPrimitive(picked.name)))
                }
            })
            // In the web, the mode blocks are not .field siblings, so there are no lines around them.
            Column(Modifier.fillMaxWidth()) {
                SettingRow("Abfahrt") {
                    Select(
                        s.bus_mode,
                        listOf("by_hour" to "je nach erster Stunde", "fixed" to "feste Uhrzeit", "auto" to "vor der 1. Stunde"),
                        { store.save(patch("bus_mode", it)) },
                    )
                }
                if (s.bus_mode == "by_hour") {
                    FieldCard {
                        Field(left = {
                            FieldHelp("Für jede Stunde, mit der dein Tag beginnen kann, eine Abfahrt wählen. Die Liste zeigt die Abfahrten der Haltestelle oben vor Beginn der Stunde, mit Ziel die Verbindungen dorthin (auch mit Umstieg). Es gilt die erste Stunde, die wirklich stattfindet.")
                        })
                        bell.filter { it.hour in s.briefing_by_hour }.forEach { h ->
                            HourConnection(
                                h,
                                s.bus_by_hour[h.hour],
                                choices[h.hour],
                                onPick = { pick(h.hour) },
                                onClear = { saveConnection(h.hour, null) },
                                onChoose = { item, journeys -> saveConnection(h.hour, busEntry(item, journeys, stop, dest)) },
                            )
                        }
                    }
                } else {
                    FieldCard {
                        Field(left = {
                            FieldLabel("Linie")
                            FieldHelp("z. B. 7 oder SB 15. Leer: jede Linie")
                        }, right = {
                            TextSetting(store, "bus_line", s.bus_line, Modifier.width(160.dp), maxLength = 40)
                        })
                        SettingRow("Uhrzeit der Abfahrt") { TimeSetting(store, "bus_time", s.bus_time) }
                        SettingRow("Abfahrt vor Schulbeginn", "Nur bei „vor der 1. Stunde“") {
                            NumberSelect(store, "bus_offset", s.bus_offset, listOf(20, 30, 40, 50, 60, 75, 90)) { "$it Min." }
                        }
                    }
                }
                SettingRow("Überwachen ab", "Ab dann prüft die App alle 2 Minuten. Verspätung, Ausfall oder verpasster Anschluss kommen sofort.") {
                    NumberSelect(store, "bus_watch", s.bus_watch, listOf(30, 45, 60, 90, 120, 180)) { "$it Min. vorher" }
                }
            }
            SettingRow("„Pünktlich“ melden", "Nur bei Meldung „immer“") {
                NumberSelect(store, "bus_lead", s.bus_lead, listOf(5, 10, 15, 20, 30, 45, 60)) { "$it Min. vorher" }
            }
            SettingRow("Meldung") {
                Select(
                    s.bus_push,
                    listOf("problems" to "nur bei Verspätung oder Ausfall", "always" to "immer", "off" to "keine"),
                    { store.save(patch("bus_push", it)) },
                )
            }
            Field(left = {
                FieldHelp("Die Fahrplandaten kommen von einer öffentlichen Auskunft und können fehlen.")
            }, right = {
                Button("Jetzt testen", {
                    scope.launch {
                        try {
                            val r = AppContainer.api.post<BusTestResult>("/bus/test")
                            val (text, error) = busTestToast(r.sent, r.delivered, r.text)
                            toast(text, if (error) ToastKind.Error else ToastKind.Info)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            toast(e.message ?: "Fehler", ToastKind.Error)
                        }
                    }
                }, kind = ButtonKind.Ghost, small = true)
            })
        }
    }
}

/** .bus-hour-head: items spaced apart, wrapping, gap 10. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BusHead(content: @Composable androidx.compose.foundation.layout.FlowRowScope.() -> Unit) {
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(10.dp),
        content = content,
    )
}

/** Search field plus "Suchen" and the result buttons (stopSearch). */
@Composable
private fun StopSearch(placeholder: String, onPick: (BusStop) -> Unit) {
    val scope = rememberCoroutineScope()
    var q by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<BusStop>?>(null) }
    val search = {
        scope.launch {
            try {
                results = AppContainer.api.get<BusStops>("/bus/stops" + query("q" to q)).items
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                toast(e.message ?: "Fehler", ToastKind.Error)
            }
        }
        Unit
    }
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Input(
                q, { q = it }, Modifier.weight(1f), placeholder = placeholder, maxLength = 60,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { search() }),
            )
            Button("Suchen", { search() }, small = true)
        }
        results?.let { items ->
            ButtonRow {
                if (items.isEmpty()) FieldHelp("Nichts gefunden.")
                items.forEach { item ->
                    Button(item.name, {
                        results = null
                        onPick(item)
                    }, kind = ButtonKind.Ghost, small = true)
                }
            }
        }
    }
}

/** One hour of the "je nach erster Stunde" list. */
@Composable
private fun HourConnection(
    h: BellHour,
    entry: de.gayjetlag.schule.net.dto.BusEntry?,
    state: Choices?,
    onPick: () -> Unit,
    onClear: () -> Unit,
    onChoose: (BusChoice, Boolean) -> Unit,
) {
    Field(stack = true, left = {
        BusHead {
            Row(Modifier.align(Alignment.CenterVertically)) { HourLabel(h) }
            ButtonRow {
                Button("Wählen", onPick, small = true)
                if (entry != null) Button("Entfernen", onClear, kind = ButtonKind.Ghost, small = true)
            }
        }
        FieldHelp(segs(busConnectionText(entry)))
    }, below = {
        when (state) {
            null -> Unit
            Choices.Loading -> FieldHelp("Abfahrten werden geladen …")
            is Choices.Hint -> FieldHelp(state.text)
            is Choices.Items -> ButtonRow {
                FieldHelp(state.intro, Modifier.fillMaxWidth())
                state.data.items.forEach { item ->
                    val journeys = state.data.journeys
                    // .bus-journey: full width, left aligned, wraps
                    ButtonBox(
                        { onChoose(item, journeys) },
                        if (journeys) Modifier.fillMaxWidth() else Modifier,
                        kind = ButtonKind.Ghost,
                        small = true,
                    ) {
                        Text(
                            segs(busChoiceText(item, journeys)),
                            if (journeys) Modifier.weight(1f).padding(vertical = 6.dp) else Modifier,
                            style = SchulTheme.type.buttonSmall,
                            maxLines = if (journeys) Int.MAX_VALUE else 1,
                        )
                    }
                }
            }
        }
    })
}
