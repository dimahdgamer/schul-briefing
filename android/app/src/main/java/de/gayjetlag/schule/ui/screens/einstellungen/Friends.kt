package de.gayjetlag.schule.ui.screens.einstellungen

import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalClipboardManager
import de.gayjetlag.schule.AppContainer
import de.gayjetlag.schule.nav.AppNavigator
import de.gayjetlag.schule.net.body
import de.gayjetlag.schule.net.dto.FriendDto
import de.gayjetlag.schule.net.dto.FriendsDto
import de.gayjetlag.schule.net.dto.InviteDto
import de.gayjetlag.schule.net.dto.PageLink
import de.gayjetlag.schule.net.dto.SyncResult
import de.gayjetlag.schule.ui.components.Button
import de.gayjetlag.schule.ui.components.ButtonKind
import de.gayjetlag.schule.ui.components.ButtonRow
import de.gayjetlag.schule.ui.components.SheetField
import de.gayjetlag.schule.ui.components.Tag
import de.gayjetlag.schule.ui.components.ToastKind
import de.gayjetlag.schule.ui.components.Tone
import de.gayjetlag.schule.ui.components.confirm
import de.gayjetlag.schule.ui.components.openSheet
import de.gayjetlag.schule.ui.components.toast
import de.gayjetlag.schule.util.longDate
import de.gayjetlag.schule.util.timeAgo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement
import java.net.URLEncoder

private fun enc(s: String) = URLEncoder.encode(s, Charsets.UTF_8).replace("+", "%20")

private val FRIEND_STATE = mapOf(
    "ok" to ("aktiv" to Tone.Green),
    "waiting" to ("wartet" to Tone.Yellow),
    "needs_login" to ("Login erneuern" to Tone.Red),
)

private val FRIEND_UI = mapOf(
    "offered" to ("Oberfläche angeboten" to Tone.Yellow),
    "on" to ("Oberfläche aktiv" to Tone.Blue),
)

/** Group 9 (owner only): Freunde. */
@Composable
fun FriendsGroup(data: FriendsDto, nav: AppNavigator, beforeReload: suspend () -> Unit) {
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val syncing = remember { mutableStateMapOf<String, Boolean>() }

    /** Runs a request; errors become an error toast. */
    fun act(block: suspend () -> Unit) {
        scope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                toast(e.message ?: "Fehler", ToastKind.Error)
            }
        }
    }

    suspend fun reload() {
        beforeReload()
        nav.rerender()
    }

    fun toggleUi(f: FriendDto) {
        val offered = f.ui == "off"
        scope.launch {
            if (!offered && f.ui == "on" && !confirm(friendWithdrawText(f.label))) return@launch
            act {
                AppContainer.api.post<JsonElement>("/friends/${enc(f.id)}/ui", body("offered" to offered))
                toast(if (offered) "Angeboten: dein Freund muss auf seiner Seite zustimmen" else "Zurückgezogen")
                reload()
            }
        }
    }

    fun reset(f: FriendDto) {
        scope.launch {
            if (!confirm(friendResetText(f.label))) return@launch
            act {
                AppContainer.api.post<JsonElement>("/friends/${enc(f.id)}/reset-access")
                toast("Zurückgesetzt: dein Freund holt sich den neuen Code auf seiner Seite")
                reload()
            }
        }
    }

    fun pageLink(f: FriendDto) {
        scope.launch {
            try {
                val url = AppContainer.api.get<PageLink>("/friends/${enc(f.id)}/page-link").url
                if (clipboard.copy(url)) toast("Seiten-Link kopiert. Schick ihn deinem Freund, er ist sein Zugang.")
                else toast("Kopieren hat nicht geklappt", ToastKind.Error)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                toast(e.message ?: "Kopieren hat nicht geklappt", ToastKind.Error)
            }
        }
    }

    fun sync(f: FriendDto) {
        syncing[f.id] = true
        scope.launch {
            try {
                val r = AppContainer.api.post<SyncResult>("/friends/${enc(f.id)}/sync")
                toast(if (r.ok) "Abgerufen" else r.error ?: "Abruf fehlgeschlagen", if (r.ok) ToastKind.Info else ToastKind.Error)
                reload()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                toast(e.message ?: "Fehler", ToastKind.Error)
                syncing.remove(f.id)
            }
        }
    }

    fun remove(f: FriendDto) {
        scope.launch {
            if (!confirm(friendRemoveText(f.label))) return@launch
            act {
                AppContainer.api.delete<JsonElement>("/friends/${enc(f.id)}")
                toast("Entfernt")
                reload()
            }
        }
    }

    fun revoke(i: InviteDto) {
        scope.launch {
            if (!confirm("Die Einladung widerrufen? Der Link funktioniert dann nicht mehr.")) return@launch
            act {
                AppContainer.api.delete<JsonElement>("/friends/invite/${enc(i.token)}")
                reload()
            }
        }
    }

    fun invite() {
        openSheet(
            title = "Freund einladen",
            fields = listOf(SheetField("label", "Name (nur für dich sichtbar)", required = true, maxLength = 40, placeholder = "z. B. Max")),
            submitLabel = "Einladung erzeugen",
            onSubmit = { values ->
                AppContainer.api.post<JsonElement>("/friends/invite", body("label" to values["label"]))
                toast("Einladung erzeugt, jetzt teilen")
                reload()
            },
        )
    }

    GroupBody {
        FieldCard {
            Field(stack = true, left = {
                FieldHelp("Freunde bekommen ihren Stundenplan als Kalender-Link. Über deinen Einladungslink geben sie ihr Schulmanager-Login selbst ein, du siehst es nie. Abgerufen werden Stundenplan, Klassenarbeiten und Schultermine, etwa stündlich. Eine eigene App-Oberfläche kannst du anbieten, sie wird erst aktiv, wenn dein Freund zustimmt, und ruft dann auch Hausaufgaben und Fehlzeiten ab.")
            })
            data.friends.forEach { f ->
                Field(stack = true, left = {
                    LabelWithTags(f.label) {
                        FRIEND_STATE[f.state]?.let { (text, tone) -> Tag(text, tone = tone) }
                        FRIEND_UI[f.ui]?.let { (text, tone) -> Tag(text, tone = tone) }
                    }
                    FieldHelp(friendStatusLine(f) { timeAgo(it) })
                    FieldHelp(friendUiLine(f))
                }, below = {
                    ButtonRow {
                        Button(if (f.ui == "off") "Oberfläche anbieten" else "Oberfläche zurückziehen", { toggleUi(f) }, small = true)
                        if (f.ui == "on") Button("Zugang zurücksetzen", { reset(f) }, small = true)
                        Button("Seiten-Link kopieren", { pageLink(f) }, small = true)
                        Button("Abrufen", { sync(f) }, small = true, enabled = f.state != "needs_login" && syncing[f.id] != true)
                        Button("Entfernen", { remove(f) }, kind = ButtonKind.Ghost, small = true)
                    }
                })
            }
            data.invites.forEach { i ->
                Field(left = {
                    LabelWithTags(i.label) { Tag("Einladung offen") }
                    FieldHelp("gültig bis ${longDate(i.expires.take(10))}")
                }, right = {
                    ButtonRow {
                        Button("Teilen", {
                            nav.share("Hier kannst du deinen Stundenplan als Kalender einrichten: ${i.url}", "Schulkalender")
                        }, small = true)
                        Button("Widerrufen", { revoke(i) }, kind = ButtonKind.Ghost, small = true)
                    }
                })
            }
            if (data.friends.isEmpty() && data.invites.isEmpty()) {
                Field(left = { FieldHelp("Noch niemand eingeladen.") })
            }
            Field(left = { Button("+ Freund einladen", { invite() }, small = true) })
        }
    }
}
