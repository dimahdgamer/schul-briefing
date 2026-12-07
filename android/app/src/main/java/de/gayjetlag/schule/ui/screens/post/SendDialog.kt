package de.gayjetlag.schule.ui.screens.post

import android.view.WindowManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import de.gayjetlag.schule.ui.components.Button
import de.gayjetlag.schule.ui.components.ButtonKind
import de.gayjetlag.schule.ui.components.Text
import de.gayjetlag.schule.ui.theme.LocalReducedMotion
import de.gayjetlag.schule.ui.theme.Motion
import de.gayjetlag.schule.ui.theme.Radii
import de.gayjetlag.schule.ui.theme.SchulColors
import de.gayjetlag.schule.ui.theme.SchulTheme

/**
 * post.js confirmSend(): "Nachricht senden?" with the conversation, the recipients and the exact text.
 * It looks like the bottom sheet. While sending, Abbrechen, back and a tap outside do nothing.
 * error = message of the last failed try; the button then reads "Erneut senden".
 */
@Composable
internal fun SendDialog(
    subject: String,
    to: String,
    text: String,
    sending: Boolean,
    error: String?,
    onSend: () -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = { if (!sending) onDismiss() },
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        // A full-screen window without the platform dim: the backdrop below is drawn like the sheet's.
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            window?.let {
                it.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
                it.setDimAmount(0f)
                it.setWindowAnimations(0)
            }
        }
        SendSheet(subject, to, text, sending, error, onSend, onDismiss)
    }
}

@Composable
private fun SendSheet(
    subject: String,
    to: String,
    text: String,
    sending: Boolean,
    error: String?,
    onSend: () -> Unit,
    onDismiss: () -> Unit,
) {
    val c = SchulTheme.colors
    val t = SchulTheme.type
    val reduced = LocalReducedMotion.current
    val config = LocalConfiguration.current
    val wide = config.screenWidthDp >= 640
    val anim = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(Unit) { anim.animateTo(1f, tween(if (reduced) 0 else Motion.SHEET_IN, easing = Motion.ease)) }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = anim.value }
            .background(SchulColors.Backdrop)
            .clickable(remember { MutableInteractionSource() }, null) { if (!sending) onDismiss() }
            .statusBarsPadding(),
        contentAlignment = if (wide) Alignment.Center else Alignment.BottomCenter,
    ) {
        val shape = if (wide) Radii.lg else Radii.sheet
        Column(
            Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .heightIn(max = maxHeight * 0.92f)
                .graphicsLayer { translationY = (1f - anim.value) * 28f * density }
                .background(c.surface, shape)
                .border(1.dp, c.border, shape)
                .clickable(remember { MutableInteractionSource() }, null) {}
                .semantics { paneTitle = "Nachricht senden?" }
                .verticalScroll(rememberScrollState())
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Nachricht senden?", Modifier.weight(1f).semantics { heading() }, style = t.sheetTitle, color = c.ink)
                Button("Abbrechen", onDismiss, kind = ButtonKind.Ghost, small = true, enabled = !sending)
            }
            if (error != null) {
                Text(
                    error,
                    Modifier
                        .fillMaxWidth()
                        .background(c.redBg, Radii.sm)
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                        .semantics { liveRegion = LiveRegionMode.Assertive },
                    style = t.notice,
                    color = c.red,
                )
            }
            // .send-facts: term 104dp wide in muted, value in ink 550
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Fact("Unterhaltung", subject)
                if (to.isNotEmpty()) Fact("Empfänger", to)
            }
            // .send-preview: the text exactly as it will arrive, at most 40% of the screen high
            Text(
                text,
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = (config.screenHeightDp * 0.4f).dp)
                    .background(c.sunken, Radii.sm)
                    .border(1.dp, c.border, Radii.sm)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                style = t.msgText,
                color = c.text,
            )
            Text("Eine gesendete Nachricht lässt sich nicht zurückholen.", style = t.fieldHelp, color = c.muted)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier)
                Button(
                    when {
                        sending -> "Sende …"
                        error != null -> "Erneut senden"
                        else -> "Jetzt senden"
                    },
                    onSend,
                    kind = ButtonKind.Primary,
                    enabled = !sending,
                    minWidth = 140.dp,
                )
            }
            if (!wide) Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
        }
    }
}

@Composable
private fun Fact(term: String, value: String) {
    val c = SchulTheme.colors
    val t = SchulTheme.type
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(term, Modifier.width(104.dp), style = t.rowSub, color = c.muted)
        Text(value, Modifier.weight(1f), style = t.rowTitle, color = c.ink)
    }
}
