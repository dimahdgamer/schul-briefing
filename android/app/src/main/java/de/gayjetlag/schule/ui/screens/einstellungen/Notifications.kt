package de.gayjetlag.schule.ui.screens.einstellungen

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.platform.LocalContext
import de.gayjetlag.schule.AppContainer
import de.gayjetlag.schule.data.Prefs
import de.gayjetlag.schule.ui.components.Switch
import de.gayjetlag.schule.update.NowBarGuide
import de.gayjetlag.schule.widget.LiveLesson
import de.gayjetlag.schule.widget.WidgetRefresh
import de.gayjetlag.schule.net.dto.Delivered
import de.gayjetlag.schule.net.dto.SettingsDto
import de.gayjetlag.schule.ui.components.Button
import de.gayjetlag.schule.ui.components.ButtonKind
import de.gayjetlag.schule.ui.components.GroupLabel
import de.gayjetlag.schule.ui.components.Notice
import de.gayjetlag.schule.ui.components.ToastKind
import de.gayjetlag.schule.ui.components.toast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Value of a notify_* key. */
private fun SettingsDto.notify(key: String): Boolean = when (key) {
    "notify_lessons" -> notify_lessons
    "notify_exams" -> notify_exams
    "notify_homework" -> notify_homework
    "notify_letters" -> notify_letters
    "notify_messages" -> notify_messages
    "notify_calendar" -> notify_calendar
    "notify_absences" -> notify_absences
    "notify_moodle" -> notify_moodle
    else -> false
}

/** Group 1: push card and the "Sofort melden bei" toggles. */
@Composable
fun NotificationsGroup(store: SettingsStore, push: AndroidPushControl, devices: Int, onChanged: () -> Unit) {
    GroupBody {
        PushCard(push, devices, onChanged)
        Column {
            GroupLabel("Sofort melden bei")
            FieldCard {
                notifyRows().forEach { (key, label, help) ->
                    ToggleRow(store, key, store.s.notify(key), label, help)
                }
            }
        }
        LiveLessonCard()
    }
}

/** The "Laufende Stunde" switch. It is stored on this device only, not on the server. */
@Composable
internal fun LiveLessonCard() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val on by AppContainer.prefs.bool(Prefs.LIVE_LESSON).collectAsState(false)
    val nowBar by AppContainer.prefs.bool(Prefs.NOW_BAR, true).collectAsState(true)
    // The user can change the Samsung switch in the Settings app: read it again.
    var ready by remember { mutableStateOf(NowBarGuide.ready(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { ready = NowBarGuide.ready(context) }
    fun set(value: Boolean) {
        scope.launch {
            AppContainer.prefs.setBool(Prefs.LIVE_LESSON, value)
            WidgetRefresh.poke(context)
        }
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) set(true) else toast(AndroidPushControl.NOT_ALLOWED, ToastKind.Error, 5000)
    }
    Column {
        GroupLabel("Auf diesem Gerät")
        FieldCard {
            SettingRow("Laufende Stunde", "Fach, Raum und Restzeit als Benachrichtigung, solange Unterricht ist") {
                Switch(on, { value ->
                    when {
                        !value -> set(false)
                        LiveLesson.granted(context) -> set(true)
                        Build.VERSION.SDK_INT >= 33 -> launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        else -> toast(AndroidPushControl.NOT_ALLOWED, ToastKind.Error, 5000)
                    }
                }, contentDescription = "Laufende Stunde")
            }
            if (NowBarGuide.supported) {
                SettingRow("Now Bar", "Die laufende Stunde unten auf dem Sperrbildschirm und oben in der Statusleiste") {
                    if (on && ready) Switch(nowBar, { NowBarGuide.set(context, it) }, contentDescription = "Now Bar")
                    else Button("Einrichten", { NowBarGuide.open() }, small = true)
                }
            }
        }
    }
}

@Composable
private fun PushCard(push: AndroidPushControl, devices: Int, onChanged: () -> Unit) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(push) { push.load() }
    // Back from the system settings or the permission dialog: read the state again.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { scope.launch { push.load() } }
    // Read version so that a changed permission recomposes this card.
    push.version
    if (!push.supported) {
        FieldCard {
            Notice("Dieses Gerät unterstützt keine Push-Benachrichtigungen.", Modifier.padding(20.dp), icon = "warning-circle")
        }
        return
    }
    val active = push.enabled
    val denied = push.permissionDenied
    FieldCard {
        Field(left = {
            FieldLabel(if (active) "Auf diesem Gerät aktiv" else "Auf diesem Gerät aus")
            FieldHelp(if (denied) "Blockiert. Bitte in den Systemeinstellungen erlauben." else devicesText(devices))
        }, right = {
            Button(
                if (active) "Deaktivieren" else "Aktivieren",
                {
                    busy = true
                    scope.launch {
                        try {
                            if (active) {
                                push.disable()
                                toast("Benachrichtigungen auf diesem Gerät deaktiviert")
                            } else {
                                push.enable()
                                toast("Benachrichtigungen aktiviert")
                            }
                            onChanged()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            toast(e.message ?: "Das hat nicht geklappt.", ToastKind.Error, 5000)
                        } finally {
                            busy = false
                        }
                    }
                },
                kind = if (active) ButtonKind.Default else ButtonKind.Primary,
                small = true,
                enabled = !denied && !busy,
            )
        })
        Field(left = {
            FieldLabel("Testnachricht")
            FieldHelp("An alle Geräte")
        }, right = {
            Button("Senden", {
                scope.launch {
                    try {
                        val n = AppContainer.api.post<Delivered>("/push/test").delivered
                        val text = deliveredText(n)
                        if (text != null) toast(text) else toast("Kein Gerät registriert", ToastKind.Error)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        toast(e.message ?: "Fehler", ToastKind.Error)
                    }
                }
            }, small = true, icon = "bell-ringing")
        })
    }
}
