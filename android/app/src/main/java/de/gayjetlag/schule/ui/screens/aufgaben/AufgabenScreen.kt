package de.gayjetlag.schule.ui.screens.aufgaben

import androidx.compose.runtime.Composable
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
import de.gayjetlag.schule.ui.components.SkeletonPage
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

private sealed interface Load {
    data object Loading : Load
    data class Failed(val error: Exception) : Load
    data class Ready(val data: TabData) : Load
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
 * The tab comes from the route parameter "tab". While a tab loads, the skeleton replaces the whole page.
 */
@Composable
fun AufgabenScreen(route: HashRoute, nav: AppNavigator) {
    val tab = tabOf(route["tab"])
    var load by remember(route) { mutableStateOf<Load>(Load.Loading) }
    LaunchedEffect(route, nav.renderTick) {
        load = Load.Loading
        load = try {
            Load.Ready(loadTab(tab))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Load.Failed(e)
        }
    }
    ScrollPage {
        when (val state = load) {
            Load.Loading -> SkeletonPage(4)
            is Load.Failed -> ErrorState(state.error, { nav.rerender() })
            is Load.Ready -> when (val d = state.data) {
                is TabData.Homework -> HomeworkTab(d.page, d.hideDone, nav)
                is TabData.Exams -> ExamsTab(d.page, nav)
                is TabData.Leaves -> LeavesTab(d.own, nav)
                is TabData.Fehlzeiten -> AbsencesTab(d.data, d.onlyUnexcused, nav)
                is TabData.Eva -> EvaTab(d.stats, d.compare, nav)
            }
        }
    }
}
