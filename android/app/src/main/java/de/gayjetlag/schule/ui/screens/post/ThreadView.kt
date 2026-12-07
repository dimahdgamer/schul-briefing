package de.gayjetlag.schule.ui.screens.post

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import de.gayjetlag.schule.AppContainer
import de.gayjetlag.schule.files.FileOpener
import de.gayjetlag.schule.nav.AppNavigator
import de.gayjetlag.schule.nav.HashRoute
import de.gayjetlag.schule.nav.Route
import de.gayjetlag.schule.net.body
import de.gayjetlag.schule.net.dto.SendResult
import de.gayjetlag.schule.net.dto.ThreadAttachment
import de.gayjetlag.schule.net.dto.ThreadMessage
import de.gayjetlag.schule.net.dto.ThreadPage
import de.gayjetlag.schule.ui.components.Button
import de.gayjetlag.schule.ui.components.ButtonKind
import de.gayjetlag.schule.ui.components.EmptyState
import de.gayjetlag.schule.ui.components.ErrorState
import de.gayjetlag.schule.ui.components.FileChip
import de.gayjetlag.schule.ui.components.Input
import de.gayjetlag.schule.ui.components.LocalShellInsets
import de.gayjetlag.schule.ui.components.MessageBubble
import de.gayjetlag.schule.ui.components.Page
import de.gayjetlag.schule.ui.components.ScrollPage
import de.gayjetlag.schule.ui.components.SkeletonPage
import de.gayjetlag.schule.ui.components.Text
import de.gayjetlag.schule.ui.components.ToastKind
import de.gayjetlag.schule.ui.components.reveal
import de.gayjetlag.schule.ui.components.tap
import de.gayjetlag.schule.ui.components.toast
import de.gayjetlag.schule.ui.theme.Radii
import de.gayjetlag.schule.ui.theme.SchulTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.UUID

/** Reply drafts for the app session, like sessionStorage "reply-draft:<id>" on the web. */
private object Drafts {
    private val map = HashMap<String, String>()
    fun get(id: String): String = map[id] ?: ""
    fun set(id: String, text: String) {
        if (text.isEmpty()) map.remove(id) else map[id] = text
    }
}

/** One send attempt: the same text keeps its request_id, so a retry never sends twice. */
private data class Attempt(val text: String, val id: String)

private sealed interface ThreadLoad {
    data object Loading : ThreadLoad
    data class Failed(val error: Throwable) : ThreadLoad
    data class Ready(val page: ThreadPage, val gen: Int) : ThreadLoad
}

// Fixed items before the messages: back, title, meta, "load older". The messages start at this index.
private const val FIRST_MESSAGE = 4

/** One conversation (post.js renderThread). */
@Composable
internal fun ThreadView(id: String, nav: AppNavigator) {
    val path = "/thread/${Uri.encode(id)}"
    var load by remember(id) { mutableStateOf<ThreadLoad>(ThreadLoad.Loading) }
    var gen by remember { mutableStateOf(0) }
    // The draft and the attempt live above the loaded content, so a reload keeps them.
    var draft by rememberSaveable(id) { mutableStateOf(Drafts.get(id)) }
    val attempt = remember(id) { mutableStateOf<Attempt?>(null) }
    LaunchedEffect(id, nav.renderTick) {
        load = ThreadLoad.Loading
        load = try {
            ThreadLoad.Ready(AppContainer.api.get<ThreadPage>(path), ++gen)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ThreadLoad.Failed(e)
        }
    }
    when (val l = load) {
        ThreadLoad.Loading -> ScrollPage { SkeletonPage(rows = 4) }
        is ThreadLoad.Failed -> ScrollPage {
            BackToPost(nav)
            ErrorState(l.error, onRetry = { nav.rerender() })
        }
        is ThreadLoad.Ready -> key(l.gen) {
            ThreadContent(
                id = id,
                path = path,
                page = l.page,
                nav = nav,
                draft = draft,
                onDraft = {
                    draft = it
                    Drafts.set(id, it)
                },
                attempt = attempt,
            )
        }
    }
}

/** .thread-nav: the ghost "Post" button. Goes back when the list is the previous screen. */
@Composable
private fun BackToPost(nav: AppNavigator, modifier: Modifier = Modifier) {
    Box(modifier.padding(top = 2.dp).offset(x = (-12).dp)) {
        Button("Post", {
            val prev = nav.controller.previousBackStackEntry
            val prevIsList = prev?.destination?.route == AppNavigator.pattern(Route.Post) &&
                HashRoute.parseQuery(prev.arguments?.getString("q").orEmpty())["thread"].isNullOrEmpty()
            if (prevIsList) nav.back() else nav.navigate(HashRoute("post"), replace = true)
        }, kind = ButtonKind.Ghost, small = true, icon = "arrow-left")
    }
}

@Composable
private fun ThreadContent(
    id: String,
    path: String,
    page: ThreadPage,
    nav: AppNavigator,
    draft: String,
    onDraft: (String) -> Unit,
    attempt: androidx.compose.runtime.MutableState<Attempt?>,
) {
    val c = SchulTheme.colors
    val t = SchulTheme.type
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val density = LocalDensity.current
    val shellBottom = LocalShellInsets.current.bottom
    val thread = page.thread
    val subscriptionId = thread.subscription_id.ifEmpty { id }

    var items by remember { mutableStateOf(page.items.distinctBy { it.id }) }
    var more by remember { mutableStateOf(page.more) }
    var loadingMore by remember { mutableStateOf(false) }
    var foot by remember { mutableStateOf("Beim Öffnen gilt die Unterhaltung in Schulmanager als gelesen.") }
    val failedImages = remember { mutableStateMapOf<String, Boolean>() }
    val busyFiles = remember { mutableStateMapOf<String, Boolean>() }
    var dialogText by remember { mutableStateOf<String?>(null) }
    var sending by remember { mutableStateOf(false) }
    var sendError by remember { mutableStateOf<String?>(null) }

    /** Like scrollIntoView({block: "end"}) on the newest message, above the tab bar plus 24dp. */
    suspend fun scrollToNewest() {
        val index = FIRST_MESSAGE + (items.size - 1).coerceAtLeast(0)
        snapshotFlow { listState.layoutInfo.totalItemsCount }.first { it > index }
        listState.scrollToItem(index)
        val info = listState.layoutInfo
        val item = info.visibleItemsInfo.firstOrNull { it.index == index } ?: return
        val bottom = item.offset + item.size - info.viewportStartOffset
        val target = info.viewportSize.height - with(density) { (shellBottom + 24.dp).toPx() }
        listState.scrollBy(bottom - target)
    }

    LaunchedEffect(Unit) { scrollToNewest() }

    // Like Schulmanager: opening the conversation reads it, up to the newest message shown.
    LaunchedEffect(Unit) {
        val last = items.lastOrNull() ?: return@LaunchedEffect
        if (thread.unread <= 0) return@LaunchedEffect
        try {
            AppContainer.api.send("POST", "$path/read", body("message_id" to last.id))
            foot = "In Schulmanager als gelesen markiert."
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            toast(e.message?.ifEmpty { null } ?: "Konnte nicht als gelesen markiert werden.", ToastKind.Error)
        }
    }

    fun loadOlder() {
        val oldest = items.firstOrNull() ?: return
        loadingMore = true
        scope.launch {
            try {
                val older = AppContainer.api.get<ThreadPage>("$path?before=${Uri.encode(oldest.id)}")
                // The text being read stays in place: remember where the old first message is now.
                val info = listState.layoutInfo
                val anchor = info.visibleItemsInfo.firstOrNull { it.key == "m:${oldest.id}" }
                val anchorOffset = anchor?.offset ?: (info.viewportEndOffset)
                val known = items.map { it.id }.toHashSet()
                items = older.items.filter { it.id !in known }.distinctBy { it.id } + items
                more = older.more
                val newIndex = FIRST_MESSAGE + items.indexOfFirst { it.id == oldest.id }
                snapshotFlow { listState.layoutInfo.totalItemsCount }.first { it > newIndex }
                listState.scrollToItem(newIndex)
                listState.scrollBy(-anchorOffset.toFloat())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                toast(e.message?.ifEmpty { null } ?: "Konnte nicht geladen werden.", ToastKind.Error)
            }
            loadingMore = false
        }
    }

    fun openFile(key: String, action: suspend (Context) -> Unit) {
        if (busyFiles[key] == true) return
        busyFiles[key] = true
        scope.launch {
            try {
                action(context)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                toast(e.message?.ifEmpty { null } ?: "Das hat nicht geklappt.", ToastKind.Error)
            } finally {
                busyFiles.remove(key)
            }
        }
    }

    fun view(key: String, filePath: String, name: String) = openFile(key) { ctx ->
        if (!FileOpener.view(ctx, filePath, name)) toast("Keine App zum Öffnen dieser Datei gefunden.", ToastKind.Error)
    }

    fun save(key: String, filePath: String, name: String) = openFile(key) { ctx ->
        val saved = FileOpener.saveToDownloads(ctx, "$filePath?download=1", name)
        toast("$saved in Downloads gespeichert.")
    }

    fun submit() {
        val text = draft.trim()
        if (text.isEmpty()) return
        if (attempt.value?.text != text) attempt.value = Attempt(text, UUID.randomUUID().toString())
        sendError = null
        dialogText = text
    }

    fun send() {
        val text = dialogText ?: return
        val requestId = attempt.value?.takeIf { it.text == text }?.id ?: UUID.randomUUID().toString().also {
            attempt.value = Attempt(text, it)
        }
        sending = true
        sendError = null
        scope.launch {
            try {
                val result = AppContainer.api.post<SendResult>("$path/send", body("text" to text, "request_id" to requestId))
                attempt.value = null
                onDraft("")
                dialogText = null
                val message = result.message
                if (message == null) {
                    // Unexpected answer from Schulmanager: load the conversation again
                    nav.rerender()
                } else {
                    if (items.none { it.id == message.id }) items = items + message
                    toast(if (result.duplicate) "Diese Nachricht war schon gesendet." else "Nachricht gesendet.")
                    scrollToNewest()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                sendError = e.message?.ifEmpty { null } ?: "Das hat nicht geklappt."
            } finally {
                sending = false
            }
        }
    }

    val meta = threadMeta(thread)
    Page(state = listState) {
        item(key = "back") { BackToPost(nav, Modifier.reveal(0)) }
        item(key = "title") {
            Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(top = 6.dp, bottom = 14.dp).reveal(0)) {
                Text(thread.subject, Modifier.semantics { heading() }, style = t.threadTitle, color = c.ink)
            }
        }
        item(key = "meta") {
            if (meta.isNotEmpty()) {
                Text(
                    meta,
                    Modifier.padding(bottom = 20.dp).reveal(0),
                    style = t.body.copy(fontSize = 13.5.sp),
                    color = c.muted,
                )
            }
        }
        item(key = "more") {
            if (more) {
                Row(Modifier.fillMaxWidth().padding(bottom = 14.dp), horizontalArrangement = Arrangement.Center) {
                    Button("Ältere Nachrichten laden", ::loadOlder, small = true, enabled = !loadingMore)
                }
            }
        }
        if (items.isEmpty()) {
            item(key = "none") { EmptyState(null, text = "Keine Nachrichten in dieser Unterhaltung.") }
        }
        items.forEachIndexed { index, m ->
            item(key = "m:${m.id}") {
                Message(
                    m,
                    Modifier.padding(top = if (index == 0) 0.dp else 10.dp),
                    nav,
                ) { file ->
                    val fileKey = "${m.id}/${file.id}"
                    val filePath = filePath(subscriptionId, m.id, file.id)
                    Attachment(
                        file = file,
                        url = AppContainer.api.url(filePath),
                        failed = failedImages[fileKey] == true,
                        onFailed = { failedImages[fileKey] = true },
                        onView = { view(fileKey, filePath, file.name) },
                        onSave = { save(fileKey, filePath, file.name) },
                    )
                }
            }
        }
        item(key = "compose") {
            if (thread.can_answer) {
                ComposeBox(draft, onDraft, ::submit)
            } else {
                Text(
                    "In dieser Unterhaltung sind keine Antworten möglich.",
                    Modifier.padding(top = 22.dp),
                    style = t.body.copy(fontSize = 13.5.sp),
                    color = c.muted,
                )
            }
        }
        item(key = "actions") {
            Row(Modifier.padding(top = 22.dp)) {
                Button("In Schulmanager öffnen", { nav.openExternal(thread.url) }, small = true, icon = "arrow-right")
            }
        }
        item(key = "foot") {
            Text(
                foot,
                Modifier.fillMaxWidth().padding(top = 40.dp),
                style = t.footStatus,
                color = c.faint,
                textAlign = TextAlign.Center,
            )
        }
    }

    val pending = dialogText
    if (pending != null) {
        SendDialog(
            subject = thread.subject,
            to = sendTo(thread),
            text = pending,
            sending = sending,
            error = sendError,
            onSend = ::send,
            onDismiss = {
                dialogText = null
                sendError = null
            },
        )
    }
}

/** .msg with "Ich" or the sender, the time, the linked text and the attachments. */
@Composable
private fun Message(
    m: ThreadMessage,
    modifier: Modifier,
    nav: AppNavigator,
    attachment: @Composable (ThreadAttachment) -> Unit,
) {
    val blue = SchulTheme.colors.blue
    val text = remember(m.text, blue) { linked(m.text, blue) { nav.openExternal(it) } }
    MessageBubble(
        name = if (m.mine) "Ich" else m.sender.ifEmpty { "Unbekannt" },
        time = messageTime(m.at),
        text = text,
        modifier = modifier,
        mine = m.mine,
        files = if (m.attachments.isEmpty()) null else ({ m.attachments.forEach { attachment(it) } }),
    )
}

/** The message text with clickable http(s) links (blue, underlined). Links open outside the app. */
private fun linked(text: String, color: androidx.compose.ui.graphics.Color, open: (String) -> Unit): AnnotatedString =
    buildAnnotatedString {
        val style = TextLinkStyles(SpanStyle(color = color, textDecoration = TextDecoration.Underline))
        for (part in linkParts(text)) {
            val url = part.url
            if (url == null) {
                append(part.text)
            } else {
                withLink(LinkAnnotation.Clickable(url, style) { open(url) }) { append(part.text) }
            }
        }
    }

/**
 * Images inline (tap = view), PDF as an "Ansehen" chip, everything else as a download chip.
 * An image that fails to load becomes a download chip.
 */
@Composable
private fun Attachment(
    file: ThreadAttachment,
    url: String,
    failed: Boolean,
    onFailed: () -> Unit,
    onView: () -> Unit,
    onSave: () -> Unit,
) {
    val c = SchulTheme.colors
    val context = LocalContext.current
    val size = fileSize(file.size).ifEmpty { null }
    when {
        file.type in PREVIEW_IMAGES && !failed -> {
            val request = remember(url) { ImageRequest.Builder(context).data(url).build() }
            AsyncImage(
                model = request,
                contentDescription = file.name,
                contentScale = ContentScale.Fit,
                onError = { onFailed() },
                modifier = Modifier
                    .heightIn(max = 300.dp)
                    .clip(Radii.r6)
                    .background(c.sunken, Radii.r6)
                    .border(1.dp, c.border, Radii.r6)
                    .tap(onClickLabel = "Ansehen", onClick = onView),
            )
        }
        !failed && file.type == "application/pdf" -> FileChip(file.name, onView, size = size, icon = "eye")
        else -> FileChip(file.name, onSave, size = size, icon = "download-simple")
    }
}

/** .compose: label, growing text field (84 to 260dp), hint, counter from 2500 characters, send button. */
@Composable
private fun ComposeBox(text: String, onText: (String) -> Unit, onSubmit: () -> Unit) {
    val c = SchulTheme.colors
    val t = SchulTheme.type
    Column(Modifier.fillMaxWidth().padding(top = 22.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Antworten", style = t.fieldLabel, color = c.ink)
        Input(
            value = text,
            onValueChange = onText,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 260.dp)
                .onPreviewKeyEvent {
                    // Ctrl or Cmd+Enter sends (hardware keyboards). Enter alone makes a new line.
                    if (it.type == KeyEventType.KeyDown && it.key == Key.Enter && (it.isCtrlPressed || it.isMetaPressed)) {
                        onSubmit()
                        true
                    } else {
                        false
                    }
                },
            placeholder = "Antwort schreiben …",
            large = true,
            minHeight = 84.dp,
            singleLine = false,
            maxLength = MESSAGE_LIMIT,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            textStyle = t.inputLarge.copy(lineHeight = 1.5.em),
        )
        val count = countLabel(text.length)
        ComposeFoot {
            Text("Enter macht eine neue Zeile. Gesendet wird erst nach deiner Bestätigung.", style = t.fieldHelp, color = c.muted)
            if (count != null) Text(count, style = t.footStatus, color = c.faint)
            Button("Senden …", onSubmit, kind = ButtonKind.Primary, small = true, enabled = text.isNotBlank())
        }
    }
}

/**
 * .compose-foot: flex-wrap with space-between, gap 8/12. The first child (the hint) has flex 1 1 220px,
 * the others keep their size. Lines fill greedily like CSS flex-wrap.
 */
@Composable
private fun ComposeFoot(content: @Composable () -> Unit) {
    Layout(content, Modifier.fillMaxWidth()) { measurables, constraints ->
        val maxW = constraints.maxWidth
        val gapX = 12.dp.roundToPx()
        val gapY = 8.dp.roundToPx()
        val fixed = measurables.drop(1).map { it.measure(Constraints(maxWidth = maxW)) }
        val widths = listOf(minOf(220.dp.roundToPx(), maxW)) + fixed.map { it.width }
        val lines = mutableListOf<MutableList<Int>>()
        var line = mutableListOf<Int>()
        var used = 0
        widths.forEachIndexed { i, w ->
            if (line.isNotEmpty() && used + gapX + w > maxW) {
                lines += line
                line = mutableListOf()
                used = 0
            }
            used = if (line.isEmpty()) w else used + gapX + w
            line += i
        }
        lines += line
        // The hint grows into the free space of its line
        val hintLine = lines.first { 0 in it }
        val others = hintLine.filter { it != 0 }.sumOf { widths[it] } + gapX * (hintLine.size - 1)
        val hintW = (maxW - others).coerceAtLeast(0)
        val hint = measurables[0].measure(Constraints(minWidth = hintW, maxWidth = hintW))
        val placeables = listOf(hint) + fixed
        val heights = lines.map { l -> l.maxOf { placeables[it].height } }
        layout(maxW, heights.sum() + gapY * (lines.size - 1)) {
            var y = 0
            lines.forEachIndexed { li, l ->
                val free = maxW - l.sumOf { placeables[it].width }
                val spacing = if (l.size > 1) free / (l.size - 1) else 0
                var x = 0
                l.forEach { i ->
                    val p = placeables[i]
                    p.place(x, y + (heights[li] - p.height) / 2)
                    x += p.width + spacing
                }
                y += heights[li] + gapY
            }
        }
    }
}
