package de.gayjetlag.schule.ui.screens.einstellungen

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import de.gayjetlag.schule.AppContainer
import de.gayjetlag.schule.BuildConfig
import de.gayjetlag.schule.nav.AppNavigator
import de.gayjetlag.schule.net.dto.SettingsStatus
import de.gayjetlag.schule.net.dto.SyncLog
import de.gayjetlag.schule.net.dto.SyncResult
import de.gayjetlag.schule.update.UpdateState
import de.gayjetlag.schule.update.Updater
import de.gayjetlag.schule.ui.components.Button
import de.gayjetlag.schule.ui.components.ButtonKind
import de.gayjetlag.schule.ui.components.Notice
import de.gayjetlag.schule.ui.components.Tag
import de.gayjetlag.schule.ui.components.Text
import de.gayjetlag.schule.ui.components.ToastKind
import de.gayjetlag.schule.ui.components.Tone
import de.gayjetlag.schule.ui.components.toast
import de.gayjetlag.schule.ui.theme.GeistMono
import de.gayjetlag.schule.ui.theme.SchulTheme
import de.gayjetlag.schule.util.timeAgo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** Group 11: Konto und App. */
@Composable
fun AccountGroup(status: SettingsStatus, nav: AppNavigator, beforeReload: suspend () -> Unit) {
    GroupBody {
        StatusCard(status, nav, beforeReload)
        AppCard(nav)
    }
}

@Composable
private fun StatusCard(status: SettingsStatus, nav: AppNavigator, beforeReload: suspend () -> Unit) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    val account = status.account
    FieldCard {
        Field(left = {
            val name = account?.name?.takeIf { it.isNotEmpty() } ?: "Schulmanager-Konto"
            if (status.demo) LabelWithTags(name) { Tag("Demo", tone = Tone.Yellow) } else FieldLabel(name)
            FieldHelp(accountLine(account?.className, timeAgo(status.last_success)))
        }, right = {
            Button("Abrufen", {
                busy = true
                scope.launch {
                    try {
                        val r = AppContainer.api.post<SyncResult>("/sync")
                        toast(if (r.ok) "Abruf fertig: ${r.changes} Änderungen" else r.error ?: "Fehler", if (r.ok) ToastKind.Info else ToastKind.Error)
                        beforeReload()
                        nav.rerender()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        toast(e.message ?: "Fehler", ToastKind.Error)
                        busy = false
                    }
                }
            }, small = true, icon = "arrows-clockwise", enabled = !busy)
        })
        val lastError = status.last_error
        if (!lastError.isNullOrEmpty()) {
            Field(left = { Notice(lastError, tone = Tone.Red, icon = "warning-circle") })
        }
        if (status.disabled_modules.isNotEmpty()) {
            Field(left = {
                FieldHelp("Bei deiner Schule nicht freigeschaltet: " + status.disabled_modules.joinToString(", ") { moduleName(it) })
            })
        }
        if (status.module_errors.isNotEmpty()) {
            Field(left = {
                FieldHelp("Nicht verfügbar: " + status.module_errors.entries.joinToString(", ") { (k, v) ->
                    "${moduleName(k)} (${(v as? JsonPrimitive)?.contentOrNull ?: v.toString()})"
                })
            })
        }
        val syncs = status.syncs.take(5)
        if (syncs.isNotEmpty()) {
            Field(stack = true, below = { SyncTable(syncs) })
        }
    }
}

/** .data-table of the last syncs; the result cell can be a red "Fehler" tag, which DataTable cannot show. */
@Composable
private fun SyncTable(syncs: List<SyncLog>) {
    val c = SchulTheme.colors
    val t = SchulTheme.type
    val weights = listOf(1.2f, 1f, 1f)
    val line = @Composable { Box(Modifier.fillMaxWidth().height(1.dp).background(c.border)) }
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Abruf", "Auslöser", "Ergebnis").forEachIndexed { i, h ->
                Text(
                    h.uppercase(), Modifier.weight(weights[i]), style = t.tableHead, color = c.faint,
                    textAlign = if (i == 2) TextAlign.End else TextAlign.Start, maxLines = 1,
                )
            }
        }
        line()
        syncs.forEach { s ->
            Row(
                Modifier.fillMaxWidth().padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(timeAgo(s.started_at), Modifier.weight(weights[0]), style = t.tableDate, color = c.muted)
                Text(TRIGGER_LABEL[s.trigger] ?: s.trigger.orEmpty(), Modifier.weight(weights[1]), style = t.tableCell, color = c.text)
                Box(Modifier.weight(weights[2]), contentAlignment = Alignment.CenterEnd) {
                    if (s.ok == 1) Text("${s.changes} Änd.", style = t.tableCell, color = c.text, textAlign = TextAlign.End)
                    else Tag("Fehler", tone = Tone.Red)
                }
            }
            line()
        }
    }
}

/** App card: app version on this device, the server commit, and the in-app update (update/Updater.kt). */
@Composable
private fun AppCard(nav: AppNavigator) {
    val me = nav.me
    val server = me?.commit?.takeIf { it.isNotEmpty() } ?: me?.build?.takeIf { it.isNotEmpty() } ?: "–"
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val update by Updater.state.collectAsState()
    FieldCard {
        Field(left = {
            FieldLabel(buildAnnotatedString {
                append("Version ")
                withStyle(SpanStyle(fontFamily = GeistMono)) { append(BuildConfig.VERSION_NAME) }
            })
            FieldHelp(buildAnnotatedString {
                append("Auf dem Server: ")
                withStyle(SpanStyle(fontFamily = GeistMono)) { append(server) }
                append(" · Auf diesem Gerät: ")
                withStyle(SpanStyle(fontFamily = GeistMono)) { append(BuildConfig.VERSION_NAME) }
            })
        })
        Field(
            left = {
                FieldLabel("Updates")
                FieldHelp(
                    when (val u = update) {
                        UpdateState.Idle -> "Die App sucht selbst nach neuen Versionen."
                        UpdateState.Checking -> "Wird geprüft …"
                        UpdateState.UpToDate -> "Du hast die neueste Version."
                        is UpdateState.Available -> "Version ${u.version.versionName} ist da."
                        is UpdateState.Downloading -> "Wird geladen … ${u.percent} %"
                        is UpdateState.NeedsPermission -> "Erlaube Schule in den Android-Einstellungen, Apps zu installieren. Dann geht es weiter."
                        is UpdateState.Failed -> u.message
                    }
                )
            },
            right = {
                when (val u = update) {
                    is UpdateState.Available -> Button("Installieren", onClick = {
                        scope.launch { Updater.install(context, u.version) }
                    }, kind = ButtonKind.Primary, small = true)
                    is UpdateState.NeedsPermission -> Button("Installieren", onClick = {
                        scope.launch { Updater.install(context, u.version) }
                    }, small = true)
                    UpdateState.Checking, is UpdateState.Downloading -> Unit
                    else -> Button("Prüfen", onClick = { scope.launch { Updater.check() } }, small = true)
                }
            },
        )
    }
}

/** Sync triggers as the server stores them, in German (same as TRIGGER_LABEL in einstellungen.js). */
private val TRIGGER_LABEL = mapOf(
    "schedule" to "Zeitplan",
    "manual" to "Von Hand",
    "setup" to "Einrichtung",
    "startup" to "Serverstart",
    "briefing" to "Morgen-Briefing",
    "evening" to "Abend",
)
