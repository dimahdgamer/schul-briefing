package de.gayjetlag.schule.ui.screens.aufgaben

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import de.gayjetlag.schule.ui.components.Skeleton
import de.gayjetlag.schule.ui.theme.Motion
import kotlinx.coroutines.launch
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

/** The stored answers of a tab, or null when one is missing. Nothing goes over the network. */
private suspend fun storedTab(tab: String): TabData? {
    val api = AppContainer.api
    val prefs = AppContainer.prefs
    return when (tab) {
        "klausuren" -> api.cached<ExamsPage>("/exams")?.let { TabData.Exams(it) }
        "beurlaubung" -> api.cached<OwnData>("/own")?.let { TabData.Leaves(it) }
        "fehlzeiten" -> api.cached<Absences>("/absences")?.let { TabData.Fehlzeiten(it, prefs.bool(Prefs.ONLY_UNEXCUSED).first()) }
        "eva" -> {
            val stats = api.cached<EvaStats>("/eva")
            val compare = api.cached<EvaCompare>("/eva/compare")
            if (stats != null && compare != null) TabData.Eva(stats, compare) else null
        }
        else -> api.cached<HomeworkPage>("/homework")?.let { TabData.Homework(it, prefs.bool(Prefs.HIDE_DONE).first()) }
    }
}

/**
 * Aufgaben: Hausaufgaben, Klausuren, Beurlaubung, Fehlzeiten and EVA (frontend/js/views/aufgaben.js).
 * The first tab comes from the route parameter "tab". The skeleton page shows only until the first tab loaded.
 * A tab change stays on this page: the head and the tabs stay, the body slides in from the side of the new tab.
 * A horizontal swipe on the page goes to the next or the previous tab. A tab that loaded before
 * shows at once and then refreshes; a new tab shows skeleton rows until its data comes.
 */
@Composable
fun AufgabenScreen(route: HashRoute, nav: AppNavigator) {
    var tab by rememberSaveable(route) { mutableStateOf(tabOf(route["tab"])) }
    // After the first tab change, the bodies do not play their reveal animation again.
    var switched by rememberSaveable(route) { mutableStateOf(false) }
    val loaded = remember(route) { mutableStateMapOf<String, TabData>() }
    var failed by remember(route) { mutableStateOf<Pair<String, Exception>?>(null) }
    val chrome = remember(route) { AufgabenChrome() }
    val reduced = SchulTheme.reducedMotion
    val scope = rememberCoroutineScope()
    // Horizontal offset of the body while a finger drags it (px).
    val drag = remember { Animatable(0f) }
    val swipeMin = with(LocalDensity.current) { 72.dp.toPx() }
    val select: (String) -> Unit = { if (it != tab) { tab = it; switched = true } }

    LaunchedEffect(tab, nav.renderTick) {
        failed = null
        // The stored answer shows first (no skeleton), the fresh one replaces it.
        if (tab !in loaded) storedTab(tab)?.let { loaded[tab] = it }
        try {
            loaded[tab] = loadTab(tab)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (tab !in loaded) failed = tab to e
        }
    }

    val swipe = Modifier.draggable(
        orientation = Orientation.Horizontal,
        enabled = loaded.isNotEmpty(),
        state = rememberDraggableState { delta ->
            val i = TABS.indexOf(tab)
            // At the first and the last tab the body moves less: there is no tab on that side.
            val edge = (delta > 0 && i == 0) || (delta < 0 && i == TABS.lastIndex)
            scope.launch { drag.snapTo(drag.value + if (edge) delta * 0.25f else delta * 0.5f) }
        },
        onDragStopped = { velocity ->
            val i = TABS.indexOf(tab)
            val moved = drag.value
            val next = when {
                (moved < -swipeMin / 2 || velocity < -1200f) && i < TABS.lastIndex -> i + 1
                (moved > swipeMin / 2 || velocity > 1200f) && i > 0 -> i - 1
                else -> i
            }
            if (next != i) select(TABS[next])
            drag.animateTo(0f, tween(SLIDE, easing = Motion.ease))
        },
    )

    ScrollPage(swipe) {
        val error = failed
        when {
            loaded.isEmpty() && error != null -> ErrorState(error.second, { nav.rerender() })
            loaded.isEmpty() -> SkeletonPage(4)
            else -> CompositionLocalProvider(LocalAufgabenChrome provides chrome) {
                Column(Modifier.fillMaxWidth()) {
                    AufgabenHead(Modifier.reveal(0), chrome.actions[tab])
                    AufgabenTabs(tab, select, Modifier.reveal(0))
                    AnimatedContent(
                        targetState = tab,
                        modifier = Modifier.fillMaxWidth().graphicsLayer { translationX = drag.value },
                        transitionSpec = {
                            if (reduced) {
                                EnterTransition.None togetherWith ExitTransition.None
                            } else {
                                val dir = if (TABS.indexOf(targetState) > TABS.indexOf(initialState)) 1 else -1
                                val spec = tween<IntOffset>(SLIDE, easing = Motion.ease)
                                (slideInHorizontally(spec) { dir * it } + fadeIn(tween(SLIDE / 2, SLIDE / 4)))
                                    .togetherWith(slideOutHorizontally(spec) { -dir * it } + fadeOut(tween(SLIDE / 2)))
                                    .using(SizeTransform(clip = true) { _, _ -> tween(SLIDE, easing = Motion.ease) })
                            }
                        },
                        label = "tab",
                    ) { t ->
                        CompositionLocalProvider(LocalRevealEnabled provides !switched) {
                            Column(Modifier.fillMaxWidth()) {
                                val d = loaded[t]
                                when {
                                    d != null -> TabBody(d, nav)
                                    error != null && error.first == t -> ErrorState(error.second, { nav.rerender() })
                                    else -> BodySkeleton()
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Duration of the slide between two tab bodies (ms). */
private const val SLIDE = 320

/** Skeleton rows for a tab body that did not load yet. */
@Composable
private fun BodySkeleton() {
    Column(Modifier.fillMaxWidth()) {
        repeat(4) {
            Skeleton(Modifier.fillMaxWidth().height(64.dp))
            Spacer(Modifier.height(10.dp))
        }
    }
}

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
