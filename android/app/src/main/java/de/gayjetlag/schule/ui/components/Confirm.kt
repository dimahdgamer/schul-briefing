package de.gayjetlag.schule.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import de.gayjetlag.schule.ui.theme.LocalReducedMotion
import de.gayjetlag.schule.ui.theme.Motion
import de.gayjetlag.schule.ui.theme.SchulColors
import de.gayjetlag.schule.ui.theme.SchulTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CancellationException

/** State of the one open confirm dialog. */
object Dialogs {
    internal class Request(
        val text: String,
        val okLabel: String,
        val cancelLabel: String,
        val result: CompletableDeferred<Boolean>,
    )

    internal var current by mutableStateOf<Request?>(null)

    /** Closes the open dialog with this answer (false = Abbrechen). */
    fun answer(ok: Boolean) {
        val r = current ?: return
        current = null
        r.result.complete(ok)
    }
}

/**
 * Replacement for window.confirm(text): suspends until the user taps OK (true) or Abbrechen (false).
 * Keep the web text as is, for example confirm("Diesen Eintrag wirklich löschen?").
 */
suspend fun confirm(text: String, okLabel: String = "OK", cancelLabel: String = "Abbrechen"): Boolean {
    Dialogs.current?.result?.complete(false)
    val request = Dialogs.Request(text, okLabel, cancelLabel, CompletableDeferred())
    Dialogs.current = request
    return try {
        request.result.await()
    } catch (e: CancellationException) {
        if (Dialogs.current === request) Dialogs.current = null
        throw e
    }
}

/** Draws the confirm dialog: backdrop .45, centred card, Abbrechen (ghost) and OK (primary). */
@Composable
fun ConfirmHost() {
    val request = Dialogs.current ?: return
    val c = SchulTheme.colors
    val reduced = LocalReducedMotion.current
    val anim = remember(request) { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(request) { anim.animateTo(1f, tween(if (reduced) 0 else Motion.SHEET_IN, easing = Motion.ease)) }
    BackHandler { Dialogs.answer(false) }
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = anim.value }
            .background(SchulColors.Backdrop)
            .clickable(remember { MutableInteractionSource() }, null) { Dialogs.answer(false) }
            .systemBarsPadding()
            .imePadding()
            .padding(16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .graphicsLayer { translationY = (1f - anim.value) * 28f * density }
                .surfaceBox()
                .clickable(remember { MutableInteractionSource() }, null) {}
                .semantics { paneTitle = "Bestätigen" }
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Text(
                request.text,
                Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                style = SchulTheme.type.body,
                color = c.ink,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                Button(request.cancelLabel, { Dialogs.answer(false) }, kind = ButtonKind.Ghost)
                Button(request.okLabel, { Dialogs.answer(true) }, kind = ButtonKind.Primary)
            }
        }
    }
}
