package de.gayjetlag.schule.ui.screens.einstellungen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import de.gayjetlag.schule.AppContainer
import de.gayjetlag.schule.nav.AppNavigator
import de.gayjetlag.schule.nav.HashRoute
import de.gayjetlag.schule.net.dto.BellDto
import de.gayjetlag.schule.ui.components.LocalRevealEnabled
import de.gayjetlag.schule.net.dto.BellHour
import de.gayjetlag.schule.net.dto.FriendsDto
import de.gayjetlag.schule.net.dto.IcalLinks
import de.gayjetlag.schule.net.dto.OwnSettingsDto
import de.gayjetlag.schule.net.dto.PushDevices
import de.gayjetlag.schule.net.dto.SettingsStatus
import de.gayjetlag.schule.ui.components.Button
import de.gayjetlag.schule.ui.components.ButtonKind
import de.gayjetlag.schule.ui.components.CollapsibleGroup
import de.gayjetlag.schule.ui.components.ErrorState
import de.gayjetlag.schule.ui.components.PageHead
import de.gayjetlag.schule.ui.components.ScrollPage
import de.gayjetlag.schule.ui.components.SkeletonPage
import de.gayjetlag.schule.ui.components.reveal
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject

/** Everything the page loads at once (einstellungen.js render). */
private class Loaded(
    val status: SettingsStatus,
    val ical: IcalLinks,
    val devices: Int,
    val bell: List<BellHour>,
    val own: OwnSettingsDto,
    val friends: FriendsDto?,
)

/** The stored answers of all requests with the settings object, or null when one is missing. No network. */
private fun storedLoaded(isOwner: Boolean): Pair<Loaded, JsonObject>? {
    val api = AppContainer.api
    val settings = api.cached<JsonObject>("/settings") ?: return null
    val status = api.cached<SettingsStatus>("/status") ?: return null
    val ical = api.cached<IcalLinks>("/ical") ?: return null
    val devices = api.cached<PushDevices>("/push/devices")?.devices?.size ?: return null
    val bell = api.cached<BellDto>("/bell")?.hours ?: return null
    val own = api.cached<OwnSettingsDto>("/own") ?: return null
    val friends = if (isOwner) (api.cached<FriendsDto>("/friends") ?: return null) else null
    return Loaded(status, ical, devices, bell, own, friends) to settings
}

/** Port of views/einstellungen.js: 11 collapsible groups that save themselves. */
@Composable
fun EinstellungenScreen(route: HashRoute, nav: AppNavigator) {
    val scope = rememberCoroutineScope()
    val push = rememberPushControl()
    // The stored answers show the page at once, the fresh ones replace them (no skeleton on a visit).
    val stored = remember { storedLoaded(nav.isOwner) }
    var data by remember { mutableStateOf(stored?.first) }
    var error by remember { mutableStateOf<Throwable?>(null) }
    var store by remember { mutableStateOf(stored?.let { SettingsStore(it.second, it.first.status.next_briefing) }) }
    val currentStore by rememberUpdatedState(store)

    // Leaving the page sends what is still waiting (the web view's cleanup).
    DisposableEffect(Unit) { onDispose { currentStore?.flushNow() } }

    LaunchedEffect(route, nav.renderTick) {
        // A late PUT must not overwrite what we load now.
        store?.flush()
        val editsBefore = store?.edits ?: 0
        try {
            val api = AppContainer.api
            val loaded = coroutineScope {
                val settings = async { api.get<JsonObject>("/settings") }
                val status = async { api.get<SettingsStatus>("/status") }
                val ical = async { api.get<IcalLinks>("/ical") }
                val devices = async { api.get<PushDevices>("/push/devices").devices.size }
                val bell = async { api.get<BellDto>("/bell").hours }
                val own = async { api.get<OwnSettingsDto>("/own") }
                // Only the owner manages friends.
                val friends = if (nav.isOwner) async { api.get<FriendsDto>("/friends") } else null
                val s = store
                when {
                    s == null -> store = SettingsStore(settings.await(), status.await().next_briefing)
                    // A change made on the stored page while this ran: its PUT answer is the newer state.
                    s.edits != editsBefore -> s.flush()
                    else -> s.reset(settings.await(), status.await().next_briefing)
                }
                Loaded(status.await(), ical.await(), devices.await(), bell.await(), own.await(), friends?.await())
            }
            data = loaded
            error = null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Keep the stored page when there is one.
            if (data == null) error = e
        }
    }

    val beforeReload: suspend () -> Unit = { store?.flush() }
    val d = data
    val st = store
    CompositionLocalProvider(LocalRevealEnabled provides (stored == null)) {
    ScrollPage {
        when {
            d == null && error != null -> ErrorState(error!!, { nav.rerender() })
            d == null || st == null -> SkeletonPage(6)
            else -> {
                PageHead("Einstellungen", Modifier.reveal(0))
                var i = 1
                Group("benachrichtigungen", "Benachrichtigungen", i++) {
                    NotificationsGroup(st, push, d.devices) {
                        scope.launch {
                            beforeReload()
                            nav.rerender()
                        }
                    }
                }
                Group("briefing", "Morgen-Briefing", i++) { BriefingGroup(st, d.bell) }
                Group("bus", "Bus-Check", i++) { BusGroup(st, d.bell) }
                Group("schriftlich", "Schriftliche Fächer", i++) { WrittenGroup(st, d.own.subjects) }
                Group("erinnerungen", "Klausur-Erinnerungen", i++) { RemindersGroup(st) }
                Group("abruf", "Abruf", i++) { PollGroup(st) }
                Group("kalender", "Kalender-Abo", i++) { CalendarGroup(d.ical, nav) }
                Group("unterricht", "Eigener Unterricht", i++) { CoursesGroup(d.own.courses, nav) }
                d.friends?.let { friends ->
                    Group("freunde", "Freunde", i++) { FriendsGroup(friends, nav, beforeReload) }
                }
                Group("darstellung", "Darstellung", i++) { ThemeGroup() }
                Group("konto", "Konto und App", i++) { AccountGroup(d.status, nav, beforeReload) }
                Row(
                    Modifier.fillMaxWidth().padding(top = 28.dp).reveal(i),
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Button("Abmelden", {
                        scope.launch {
                            store?.flush()
                            nav.logout()
                        }
                    }, kind = ButtonKind.Ghost, icon = "sign-out")
                }
            }
        }
    }
    }
}

/** One collapsible group; its open state lives in [OpenGroups]. */
@Composable
private fun Group(key: String, title: String, index: Int, content: @Composable () -> Unit) {
    CollapsibleGroup(title, OpenGroups.isOpen(key), { OpenGroups.set(key, it) }, Modifier.reveal(index)) {
        content()
    }
}
