package de.gayjetlag.schule.ui.screens.aufgaben

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import de.gayjetlag.schule.AppContainer
import de.gayjetlag.schule.data.Prefs
import de.gayjetlag.schule.nav.AppNavigator
import de.gayjetlag.schule.nav.HashRoute
import de.gayjetlag.schule.net.dto.Absences
import de.gayjetlag.schule.net.dto.EvaCompare
import de.gayjetlag.schule.net.dto.EvaStats
import de.gayjetlag.schule.net.dto.ExamsPage
import de.gayjetlag.schule.net.dto.HomeworkPage
import de.gayjetlag.schule.net.dto.OwnData
import de.gayjetlag.schule.ui.components.ErrorState
import de.gayjetlag.schule.ui.components.ScrollPage
import de.gayjetlag.schule.ui.components.LocalRevealEnabled
import de.gayjetlag.schule.ui.components.SkeletonPage
import de.gayjetlag.schule.ui.components.reveal
import de.gayjetlag.schule.ui.theme.SchulTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first

/** Loaded data of one tab, with the preferences it was drawn with. */
private sealed interface TabData {
    data class Homework(val page: HomeworkPage, val hideDone: Boolean) : TabData
    data class Exams(val page: ExamsPage) : TabData
    data class Leaves(val own: OwnData) : TabData
    data class Fehlzeiten(val data: Absences, val onlyUnexcused: Boolean) : TabData
    data class Eva(val stats: EvaStats, val compare: EvaCompare) : TabData
}

/** Loads the endpoint of the tab (aufgaben.js render()). */
private suspend fun loadTab(tab: String): TabData {
    val api = AppContainer.api
    val prefs = AppContainer.prefs
    return when (tab) {
        "klausuren" -> TabData.Exams(api.get<ExamsPage>("/exams"))
        "beurlaubung" -> TabData.Leaves(api.get<OwnData>("/own"))
        "fehlzeiten" -> TabData.Fehlzeiten(api.get<Absences>("/absences"), prefs.bool(Prefs.ONLY_UNEXCUSED).first())
        "eva" -> TabData.Eva(api.get<EvaStats>("/eva"), api.get<EvaCompare>("/eva/compare"))
        else -> TabData.Homework(api.get<HomeworkPage>("/homework"), prefs.bool(Prefs.HIDE_DONE).first())
    }
}

/**
 * Aufgaben: Hausaufgaben, Klausuren, Beurlaubung, Fehlzeiten and EVA (frontend/js/views/aufgaben.js).
 * The first tab comes from the route parameter "tab". The skeleton shows only until the first tab loaded.
 * A tab change stays on this page: the head and the tabs stay, the old body stays until the new one
 * loaded, then the bodies cross-fade. A tab that loaded before shows at once and then refreshes.
 */
@Composable
fun AufgabenScreen(route: HashRoute, nav: AppNavigator) {
    var tab by rememberSaveable(route) { mutableStateOf(tabOf(route["tab"])) }
    // After the first tab change, the bodies do not play their reveal animation again.
    var switched by rememberSaveable(route) { mutableStateOf(false) }
    val loaded = remember(route) { mutableStateMapOf<String, TabData>() }
    var shown by remember(route) { mutableStateOf<String?>(null) }
    var failed by remember(route) { mutableStateOf<Pair<String, Exception>?>(null) }
    val chrome = remember(route) { AufgabenChrome() }
    val reduced = SchulTheme.reducedMotion

    LaunchedEffect(tab, nav.renderTick) {
        failed = null
        if (tab in loaded) shown = tab
        try {
            loaded[tab] = loadTab(tab)
            shown = tab
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (tab !in loaded) failed = tab to e
        }
    }

    ScrollPage {
        val current = shown
        val error = failed
        when {
            current == null && error != null -> ErrorState(error.second, { nav.rerender() })
            current == null -> SkeletonPage(4)
            else -> CompositionLocalProvider(LocalAufgabenChrome provides chrome) {
                Column(Modifier.fillMaxWidth()) {
                    AufgabenHead(Modifier.reveal(0), chrome.actions[current])
                    AufgabenTabs(tab, { if (it != tab) { tab = it; switched = true } }, Modifier.reveal(0))
                    if (error != null && error.first == tab) {
                        ErrorState(error.second, { nav.rerender() })
                    } else {
                        Crossfade(current, animationSpec = tween(if (reduced) 0 else TAB_FADE), label = "tab") { t ->
                            CompositionLocalProvider(LocalRevealEnabled provides !switched) {
                                Column(Modifier.fillMaxWidth()) {
                                    loaded[t]?.let { TabBody(it, nav) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Duration of the cross-fade between two tab bodies (ms). */
private const val TAB_FADE = 180

@Composable
private fun TabBody(d: TabData, nav: AppNavigator) {
    when (d) {
        is TabData.Homework -> HomeworkTab(d.page, d.hideDone, nav)
        is TabData.Exams -> ExamsTab(d.page, nav)
        is TabData.Leaves -> LeavesTab(d.own, nav)
        is TabData.Fehlzeiten -> AbsencesTab(d.data, d.onlyUnexcused, nav)
        is TabData.Eva -> EvaTab(d.stats, d.compare, nav)
    }
}
