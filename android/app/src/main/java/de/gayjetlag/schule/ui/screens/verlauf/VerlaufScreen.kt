package de.gayjetlag.schule.ui.screens.verlauf

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import de.gayjetlag.schule.AppContainer
import de.gayjetlag.schule.nav.AppNavigator
import de.gayjetlag.schule.nav.HashRoute
import de.gayjetlag.schule.net.dto.VerlaufEvent
import de.gayjetlag.schule.net.dto.VerlaufPage
import de.gayjetlag.schule.ui.components.Button
import de.gayjetlag.schule.ui.components.EmptyState
import de.gayjetlag.schule.ui.components.ErrorState
import de.gayjetlag.schule.ui.components.Icon
import de.gayjetlag.schule.ui.components.IconSize
import de.gayjetlag.schule.ui.components.ListGroup
import de.gayjetlag.schule.ui.components.ListRow
import de.gayjetlag.schule.ui.components.Page
import de.gayjetlag.schule.ui.components.PageHead
import de.gayjetlag.schule.ui.components.RowIcon
import de.gayjetlag.schule.ui.components.ScrollPage
import de.gayjetlag.schule.ui.components.SkeletonPage
import de.gayjetlag.schule.ui.components.Text
import de.gayjetlag.schule.ui.components.reveal
import de.gayjetlag.schule.ui.theme.SchulTheme
import de.gayjetlag.schule.util.timeOf
import de.gayjetlag.schule.util.todayIso
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private const val LIMIT = 40

private sealed interface Load {
    data object Loading : Load
    data class Failed(val error: Throwable) : Load
    /** fresh is false for the stored answer that shows until the server answers. */
    data class Ready(val page: VerlaufPage, val fresh: Boolean) : Load
}

private const val PATH = "/events?limit=$LIMIT"

/** Port of frontend/js/views/verlauf.js: the history of changes and notifications. */
@Composable
fun VerlaufScreen(route: HashRoute, nav: AppNavigator) {
    var load by remember {
        mutableStateOf<Load>(AppContainer.api.cached<VerlaufPage>(PATH)?.let { Load.Ready(it, fresh = false) } ?: Load.Loading)
    }
    LaunchedEffect(route, nav.renderTick) {
        // A stored or older page stays until the new answer is there.
        if (load is Load.Failed) load = Load.Loading
        try {
            load = Load.Ready(AppContainer.api.get<VerlaufPage>(PATH), fresh = true)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (load !is Load.Ready) load = Load.Failed(e)
        }
    }
    when (val l = load) {
        Load.Loading -> ScrollPage { SkeletonPage(rows = 6) }
        is Load.Failed -> ScrollPage { ErrorState(l.error, onRetry = { nav.rerender() }) }
        is Load.Ready -> Timeline(l.page, l.fresh, nav)
    }
}

@Composable
private fun Timeline(page: VerlaufPage, fresh: Boolean, nav: AppNavigator) {
    val scope = rememberCoroutineScope()
    val today = remember { todayIso() }
    // A new page (the fresh answer after the stored one) replaces the list in place: the scroll position stays.
    var items by remember(page) { mutableStateOf(page.items) }
    var canMore by remember(page) { mutableStateOf(page.items.size >= LIMIT) }
    var loadingMore by remember { mutableStateOf(false) }
    val groups = remember(items) { groupByDay(items, today) }
    // Only the first page fades in, like the web where the timeline block is revealed once.
    val revealGroups = remember { groupByDay(page.items, today).size }

    // Only the fresh answer marks the events as seen: the stored one can miss new events.
    LaunchedEffect(page, fresh) {
        if (fresh && page.unseen > 0) {
            try {
                AppContainer.api.send("POST", "/events/seen")
                nav.refreshBadge()
                // The next visit must not show these events as new again.
                AppContainer.api.storeCached(PATH, page.copy(unseen = 0, items = page.items.map { it.copy(seen = true) }))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Errors are ignored, like on the web
            }
        }
    }

    fun loadMore() {
        val last = items.lastOrNull() ?: return
        loadingMore = true
        scope.launch {
            try {
                val more = AppContainer.api.get<VerlaufPage>("/events?limit=$LIMIT&before=${last.id}")
                val known = items.map { it.id }.toHashSet()
                items = items + more.items.filter { it.id !in known }
                if (more.items.size < LIMIT) canMore = false
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // The button is enabled again
            }
            loadingMore = false
        }
    }

    Page {
        item(key = "head") {
            PageHead("Verlauf", Modifier.reveal(0), aside = if (page.unseen > 0) "${page.unseen} neu" else null)
        }
        if (items.isEmpty()) {
            item(key = "empty") {
                EmptyState("Noch ruhig", Modifier.reveal(1), text = "Änderungen im Schulmanager erscheinen hier.")
            }
        }
        groups.forEachIndexed { index, group ->
            item(key = "day:${group.items.first().id}") {
                DayBlock(group, first = index == 0, nav, if (index < revealGroups) Modifier.reveal(1) else Modifier)
            }
        }
        if (canMore && items.isNotEmpty()) {
            item(key = "more") {
                Row(Modifier.fillMaxWidth().padding(top = 20.dp), horizontalArrangement = Arrangement.Center) {
                    Button("Ältere laden", ::loadMore, enabled = !loadingMore)
                }
            }
        }
    }
}

/** .timeline-day heading and its list. */
@Composable
private fun DayBlock(group: DayGroup, first: Boolean, nav: AppNavigator, modifier: Modifier) {
    val c = SchulTheme.colors
    val t = SchulTheme.type
    Column(modifier.fillMaxWidth()) {
        Text(
            group.heading,
            Modifier.padding(top = if (first) 0.dp else 26.dp, bottom = 10.dp).semantics { heading() },
            style = t.sectionTitle.copy(letterSpacing = t.body.letterSpacing),
            color = c.ink,
        )
        ListGroup {
            group.items.forEach { EventRow(it, nav) }
        }
    }
}

@Composable
private fun EventRow(item: VerlaufEvent, nav: AppNavigator) {
    val c = SchulTheme.colors
    val t = SchulTheme.type
    val cat = categoryOf(item.category)
    val link = eventLink(item.url)
    ListRow(
        title = item.title,
        text = item.body.ifEmpty { null },
        unseen = !item.seen,
        onClick = link?.let { { nav.navigate(it) } },
        leading = { RowIcon(cat.icon, cat.tone, Modifier.semantics { contentDescription = cat.label }) },
        trailing = {
            Column(horizontalAlignment = Alignment.End) {
                Text(timeOf(item.created_at), style = t.rowAside, color = c.faint)
                if (item.pushed) Icon("bell-simple", size = IconSize.Sm, tint = c.faint)
            }
        },
    )
}
