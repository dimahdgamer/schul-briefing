package de.gayjetlag.schule.ui.screens.einstellungen

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import de.gayjetlag.schule.AppContainer
import de.gayjetlag.schule.nav.AppNavigator
import de.gayjetlag.schule.net.dto.IcalLinks
import de.gayjetlag.schule.ui.components.Button
import de.gayjetlag.schule.ui.components.ButtonKind
import de.gayjetlag.schule.ui.components.ButtonRow
import de.gayjetlag.schule.ui.components.ToastKind
import de.gayjetlag.schule.ui.components.confirm
import de.gayjetlag.schule.ui.components.toast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Copies a text; false when the clipboard failed. */
fun ClipboardManager.copy(text: String): Boolean = try {
    setText(AnnotatedString(text))
    true
} catch (e: Exception) {
    false
}

/** Group 7: Kalender-Abo. */
@Composable
fun CalendarGroup(initial: IcalLinks, nav: AppNavigator) {
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    var ical by remember(initial) { mutableStateOf(initial) }

    fun copy(url: String) {
        if (clipboard.copy(url)) toast("Link kopiert") else toast("Bitte manuell kopieren", ToastKind.Error)
    }

    // webcal: opens the calendar app; without one, copy the https link instead.
    fun open(webcal: String, url: String) {
        if (!nav.openExternal(webcal)) {
            if (clipboard.copy(url)) toast("Keine Kalender-App gefunden. Der Link ist kopiert.", ToastKind.Error, 5000)
            else toast("Keine Kalender-App gefunden.", ToastKind.Error)
        }
    }

    GroupBody {
        FieldCard {
            Field(stack = true, left = {
                FieldHelp("Stundenplan mit Vertretungen, Entfall, EVA, Klausuren und Beurlaubungen im Handy-Kalender. Der Link ist geheim, wer ihn kennt, sieht den Plan.")
            }, below = {
                CopyField(ical.url) { Button("Kopieren", { copy(ical.url) }, small = true, icon = "copy") }
                ButtonRow {
                    Button("Im Kalender öffnen", { open(ical.webcal, ical.url) }, small = true, icon = "calendar-dots")
                    Button("Neuen Link erzeugen", {
                        scope.launch {
                            if (!confirm("Der alte Link funktioniert danach nicht mehr. Fortfahren?")) return@launch
                            try {
                                ical = AppContainer.api.post<IcalLinks>("/ical/regenerate")
                                toast("Neuer Link erzeugt")
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                toast(e.message ?: "Fehler", ToastKind.Error)
                            }
                        }
                    }, kind = ButtonKind.Ghost, small = true)
                }
            })
            val events = ical.events_url
            if (!events.isNullOrEmpty()) {
                Field(stack = true, left = {
                    FieldLabel("Schultermine (optional, eigener Kalender)")
                    FieldHelp("Elternsprechtag, Wandertag … getrennt vom Stundenplan. Ein neuer Link oben erneuert auch diesen.")
                }, below = {
                    CopyField(events) { Button("Kopieren", { copy(events) }, small = true, icon = "copy") }
                    ButtonRow {
                        Button("Im Kalender öffnen", { open(ical.events_webcal.orEmpty(), events) }, small = true, icon = "calendar-dots")
                    }
                })
            }
        }
    }
}
