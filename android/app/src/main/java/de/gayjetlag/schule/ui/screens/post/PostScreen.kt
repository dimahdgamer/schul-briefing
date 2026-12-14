package de.gayjetlag.schule.ui.screens.post

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import de.gayjetlag.schule.AppContainer
import de.gayjetlag.schule.nav.AppNavigator
import de.gayjetlag.schule.nav.HashRoute
import de.gayjetlag.schule.net.dto.Inbox
import de.gayjetlag.schule.net.dto.InboxLetter
import de.gayjetlag.schule.net.dto.InboxThread
import de.gayjetlag.schule.ui.components.EmptyState
import de.gayjetlag.schule.ui.components.ErrorState
import de.gayjetlag.schule.ui.components.Icon
import de.gayjetlag.schule.ui.components.IconSize
import de.gayjetlag.schule.ui.components.ListGroup
import de.gayjetlag.schule.ui.components.ListRow
import de.gayjetlag.schule.ui.components.PageHead
import de.gayjetlag.schule.ui.components.ScrollPage
import de.gayjetlag.schule.ui.components.Section
import de.gayjetlag.schule.ui.components.SkeletonPage
import de.gayjetlag.schule.ui.components.Tag
import de.gayjetlag.schule.ui.components.Text
import de.gayjetlag.schule.ui.components.Tone
import de.gayjetlag.schule.ui.components.reveal
import de.gayjetlag.schule.ui.theme.SchulTheme
import de.gayjetlag.schule.util.timeAgo
import kotlinx.coroutines.CancellationException

private sealed interface ListLoad {
    data object Loading : ListLoad
    data class Failed(val error: Throwable) : ListLoad
    data class Ready(val inbox: Inbox) : ListLoad
}

/** Port of frontend/js/views/post.js: the inbox, or one conversation with ?thread=<subscription_id>. */
@Composable
fun PostScreen(route: HashRoute, nav: AppNavigator) {
    val thread = route["thread"]
    if (!thread.isNullOrEmpty()) ThreadView(thread, nav) else InboxView(route, nav)
}

@Composable
private fun InboxView(route: HashRoute, nav: AppNavigator) {
    var load by remember {
        mutableStateOf<ListLoad>(AppContainer.api.cached<Inbox>("/inbox")?.let { ListLoad.Ready(it) } ?: ListLoad.Loading)
    }
    LaunchedEffect(route, nav.renderTick) {
        // A stored or older page stays until the new answer is there.
        if (load is ListLoad.Failed) load = ListLoad.Loading
        try {
            load = ListLoad.Ready(AppContainer.api.get<Inbox>("/inbox"))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (load !is ListLoad.Ready) load = ListLoad.Failed(e)
        }
    }
    when (val l = load) {
        ListLoad.Loading -> ScrollPage { SkeletonPage(rows = 5) }
        is ListLoad.Failed -> ScrollPage { ErrorState(l.error, onRetry = { nav.rerender() }) }
        is ListLoad.Ready -> InboxList(l.inbox, nav)
    }
}

@Composable
private fun InboxList(inbox: Inbox, nav: AppNavigator) {
    val c = SchulTheme.colors
    val t = SchulTheme.type
    val unread = unreadTotal(inbox.threads, inbox.letters)
    ScrollPage {
        PageHead("Post", Modifier.reveal(0), aside = if (unread > 0) "$unread ungelesen" else null)
        Section(Modifier.reveal(1), title = "Nachrichten", aside = inbox.threads.size.toString()) {
            if (inbox.threads.isEmpty()) {
                EmptyState(null, text = "Keine Nachrichten vorhanden.")
            } else {
                ListGroup { inbox.threads.take(30).forEach { ThreadRow(it, nav) } }
            }
        }
        Section(Modifier.reveal(2), title = "Elternbriefe", aside = inbox.letters.size.toString()) {
            if (inbox.letters.isEmpty()) {
                EmptyState(null, text = "Keine Briefe vorhanden.")
            } else {
                ListGroup { inbox.letters.take(30).forEach { LetterRow(it, nav) } }
            }
        }
        Text(
            "Nachrichten öffnen hier und gelten in Schulmanager dann als gelesen. " +
                "Briefe öffnen in Schulmanager, erst dort gilt ein Brief als gelesen.",
            Modifier.fillMaxWidth().padding(top = 40.dp),
            style = t.footStatus,
            color = c.faint,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun ThreadRow(thread: InboxThread, nav: AppNavigator) {
    val inApp = !thread.subscription_id.isNullOrEmpty()
    val unread = thread.unread > 0
    ListRow(
        title = thread.subject,
        modifier = if (unread) Modifier.semantics { stateDescription = "ungelesen" } else Modifier,
        sub = threadSub(thread).ifEmpty { null },
        icon = "chat-circle-text",
        iconTone = if (unread) Tone.Blue else Tone.Neutral,
        unread = unread,
        aside = if (unread) null else timeAgo(thread.last_at),
        onClick = {
            // Messages open in the app. Without a number (data from before the update) they open in Schulmanager.
            if (inApp) nav.navigate(HashRoute("post", mapOf("thread" to thread.subscription_id!!)))
            else nav.openExternal(thread.url)
        },
        trailing = if (unread) ({ Tag("${thread.unread} neu", tone = Tone.Blue) }) else null,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LetterRow(letter: InboxLetter, nav: AppNavigator) {
    val c = SchulTheme.colors
    val t = SchulTheme.type
    val meta = letterMeta(letter)
    val deadline = letterDeadline(letter)
    ListRow(
        title = letter.title,
        modifier = if (letter.unread) Modifier.semantics { stateDescription = "ungelesen" } else Modifier,
        icon = "envelope-simple",
        iconTone = if (letter.unread) Tone.Blue else Tone.Neutral,
        unread = letter.unread,
        // A letter counts as read only in Schulmanager, so it always opens there.
        onClick = { nav.openExternal(letter.url) },
        trailing = { Icon("arrow-right", size = IconSize.Sm) },
        extra = {
            FlowRow(
                Modifier.padding(top = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                if (meta.isNotEmpty()) Text(meta, Modifier.align(Alignment.CenterVertically), style = t.rowSub, color = c.muted)
                if (deadline != null) Tag(deadline, Modifier.align(Alignment.CenterVertically), tone = Tone.Yellow)
            }
        },
    )
}
