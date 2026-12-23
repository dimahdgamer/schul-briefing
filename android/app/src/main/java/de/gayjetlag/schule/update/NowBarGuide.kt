package de.gayjetlag.schule.update

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import de.gayjetlag.schule.AppContainer
import de.gayjetlag.schule.data.Prefs
import de.gayjetlag.schule.ui.components.Button
import de.gayjetlag.schule.ui.components.ButtonKind
import de.gayjetlag.schule.ui.components.Icon
import de.gayjetlag.schule.ui.components.IconSize
import de.gayjetlag.schule.ui.components.Text
import de.gayjetlag.schule.ui.components.ToastKind
import de.gayjetlag.schule.ui.components.toast
import de.gayjetlag.schule.ui.theme.LocalReducedMotion
import de.gayjetlag.schule.ui.theme.Motion
import de.gayjetlag.schule.ui.theme.Radii
import de.gayjetlag.schule.ui.theme.SchulColors
import de.gayjetlag.schule.ui.theme.SchulTheme
import de.gayjetlag.schule.widget.LiveLesson
import de.gayjetlag.schule.widget.WidgetRefresh
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * True when the app asks after an update if the user wants the Now Bar.
 * Only one time, only on a Samsung phone with Android 16 or later, and not when the switch is on already.
 */
fun offerNowBar(samsung: Boolean, sdk: Int, updated: Boolean, seen: Boolean, switchOn: Boolean): Boolean =
    samsung && sdk >= NowBarGuide.MIN_SDK && updated && !seen && !switchOn

/**
 * The guide for the Now Bar of Samsung phones. Samsung shows only the apps of its own list there.
 * A switch in the developer options opens the Now Bar for all apps, and only the user can set it.
 */
object NowBarGuide {
    const val MIN_SDK = 36
    internal enum class Page { Offer, Steps }

    internal var page by mutableStateOf<Page?>(null)

    /** False on phones that have no Now Bar for this app. */
    val supported: Boolean get() = samsung && Build.VERSION.SDK_INT >= MIN_SDK
    private val samsung get() = Build.MANUFACTURER.equals("samsung", ignoreCase = true)

    /** Shows the question one time after an app update. Not after a new installation. */
    suspend fun offerAfterUpdate(context: Context) {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        val updated = info.lastUpdateTime > info.firstInstallTime
        val seen = AppContainer.prefs.bool(Prefs.NOW_BAR_SEEN).first()
        if (page == null && offerNowBar(samsung, Build.VERSION.SDK_INT, updated, seen, switchOn(context) == true)) page = Page.Offer
    }

    fun open() {
        page = Page.Steps
    }

    fun developerOptions(context: Context): Boolean =
        Settings.Global.getInt(context.contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1

    /** True when the phone lets this app into the Now Bar: only the switch in this app decides then. */
    fun ready(context: Context): Boolean = LiveLesson.granted(context) && developerOptions(context) && switchOn(context) == true

    /** The switch in this app. The Samsung switch does not change, because other apps can use it too. */
    fun set(context: Context, on: Boolean) {
        AppContainer.scope.launch {
            AppContainer.prefs.setBool(Prefs.NOW_BAR, on)
            WidgetRefresh.poke(context)
        }
    }

    /** The state of the Samsung switch. Null when the phone does not let the app read it. */
    fun switchOn(context: Context): Boolean? =
        runCatching { Settings.Secure.getInt(context.contentResolver, "enable_notification_nowbar_test", 0) == 1 }.getOrNull()
}

/** Draws the open guide. The shell places it over the screens. */
@Composable
fun NowBarGuideHost() {
    val page = NowBarGuide.page ?: return
    val c = SchulTheme.colors
    val reduced = LocalReducedMotion.current
    val anim = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(Unit) { anim.animateTo(1f, tween(if (reduced) 0 else Motion.SHEET_IN, easing = Motion.ease)) }

    fun close() {
        val offered = NowBarGuide.page == NowBarGuide.Page.Offer
        NowBarGuide.page = null
        AppContainer.scope.launch { AppContainer.prefs.setBool(Prefs.NOW_BAR_SEEN, true) }
        if (offered) toast("Später geht es unter Einstellungen → Benachrichtigungen.")
    }

    BackHandler { close() }
    val wide = LocalConfiguration.current.screenWidthDp >= 640
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = anim.value }
            .background(SchulColors.Backdrop)
            .clickable(remember { MutableInteractionSource() }, null) { close() }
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
                .semantics { paneTitle = "Now Bar" }
                .verticalScroll(rememberScrollState())
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            when (page) {
                NowBarGuide.Page.Offer -> Offer(::close)
                NowBarGuide.Page.Steps -> Steps(::close)
            }
            if (!wide) Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
        }
    }
}

@Composable
private fun Offer(close: () -> Unit) {
    val c = SchulTheme.colors
    val t = SchulTheme.type
    Text("Deine Stunde in der Now Bar", Modifier.semantics { heading() }, style = t.sheetTitle, color = c.ink)
    NowBarPicture()
    Text(
        "Fach, Raum und Uhrzeit stehen dann unten auf dem Sperrbildschirm. Samsung erlaubt das erst, wenn du einmal einen Schalter in den Einstellungen umlegst.",
        style = t.body,
        color = c.text,
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
        Button("Nein danke", close, kind = ButtonKind.Ghost)
        Button("Zeig mir wie", { NowBarGuide.open() }, kind = ButtonKind.Primary)
    }
}

/** A small picture of the Now Bar with an example lesson. */
@Composable
private fun NowBarPicture() {
    val c = SchulTheme.colors
    val t = SchulTheme.type
    Box(Modifier.fillMaxWidth().background(c.sunken, Radii.lg).padding(vertical = 22.dp), contentAlignment = Alignment.Center) {
        Row(
            Modifier.background(c.ink, CircleShape).padding(start = 10.dp, end = 26.dp, top = 9.dp, bottom = 9.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(36.dp).background(c.amber, CircleShape), contentAlignment = Alignment.Center) {
                Icon("student", size = IconSize.Sm, tint = Color(0xFF111111))
            }
            Column {
                Text("Mathe", style = t.rowTitle, color = c.surface)
                Text("bis 09:25 · A112", style = t.lessonMeta, color = c.surface)
            }
        }
    }
}

@Composable
private fun Steps(close: () -> Unit) {
    val context = LocalContext.current
    val c = SchulTheme.colors
    val t = SchulTheme.type
    val liveOn by AppContainer.prefs.bool(Prefs.LIVE_LESSON).collectAsState(false)
    val nowBar by AppContainer.prefs.bool(Prefs.NOW_BAR, true).collectAsState(true)
    // The user comes back from the Settings app: read the switches again.
    var granted by remember { mutableStateOf(LiveLesson.granted(context)) }
    var developer by remember { mutableStateOf(NowBarGuide.developerOptions(context)) }
    var switchOn by remember { mutableStateOf(NowBarGuide.switchOn(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        granted = LiveLesson.granted(context)
        developer = NowBarGuide.developerOptions(context)
        switchOn = NowBarGuide.switchOn(context)
    }
    fun turnOn() {
        granted = true
        AppContainer.scope.launch {
            AppContainer.prefs.setBool(Prefs.LIVE_LESSON, true)
            AppContainer.prefs.setBool(Prefs.NOW_BAR, true)
            WidgetRefresh.poke(context)
        }
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) turnOn() else toast("Erlaube Benachrichtigungen für diese App in den Android-Einstellungen.", ToastKind.Error, 5000)
    }
    val first = liveOn && granted
    val last = developer && switchOn == true

    Text("Now Bar einrichten", Modifier.semantics { heading() }, style = t.sheetTitle, color = c.ink)
    Step(1, "Laufende Stunde einschalten", "Die App zeigt dann während der Schulzeit eine stille Benachrichtigung.", first) {
        Button("Einschalten", {
            if (LiveLesson.granted(context)) turnOn()
            else if (Build.VERSION.SDK_INT >= 33) launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }, small = true)
    }
    Step(2, "Entwickleroptionen freischalten", "Öffne „Softwareinformationen“ und tippe siebenmal auf „Buildnummer“. Danach kommst du mit Zurück wieder hierher.", developer) {
        Button("Telefoninfo öffnen", { context.openSettings(Settings.ACTION_DEVICE_INFO_SETTINGS) }, small = true)
    }
    Step(3, "Schalter umlegen", "Tippe ganz unten auf „Weitere Einstellungen“. Schalte dort unter „Apps“ den Punkt „Live-Benachrichtig. für alle Apps“ ein.", last) {
        Button("Entwickleroptionen öffnen", { context.openSettings(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS) }, small = true, enabled = developer)
    }
    Text(
        if (first && last && nowBar) "Fertig. In der nächsten Stunde steht dein Fach in der Now Bar."
        else if (first && last) "Die Now Bar ist aus. Die laufende Stunde kommt als normale Benachrichtigung."
        else "Lass die Entwickleroptionen an, sonst schaltet Samsung die Anzeige wieder aus. Ändere dort sonst nichts. Manche Banking-Apps melden sich, wenn sie an sind.",
        style = t.bodySmall,
        color = if (first && last && nowBar) c.green else c.muted,
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
        if (first && last) {
            Button(if (nowBar) "Now Bar ausschalten" else "Now Bar einschalten", { NowBarGuide.set(context, !nowBar) }, kind = ButtonKind.Ghost)
        }
        Button(if (first && last) "Fertig" else "Schließen", close, kind = ButtonKind.Primary)
    }
}

/** One step: number or check mark, text, and a button while the step is not done. */
@Composable
private fun Step(number: Int, title: String, text: String, done: Boolean, action: @Composable () -> Unit) {
    val c = SchulTheme.colors
    val t = SchulTheme.type
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(28.dp).background(if (done) c.greenBg else c.border, CircleShape), contentAlignment = Alignment.Center) {
            if (done) Icon("check", size = IconSize.Sm, tint = c.green, contentDescription = "Erledigt")
            else Text(number.toString(), style = t.buttonSmall, color = c.ink)
        }
        Column(Modifier.weight(1f).padding(top = 3.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = t.rowTitle, color = c.ink)
            if (!done) {
                Text(text, style = t.bodySmall, color = c.muted)
                Box(Modifier.padding(top = 6.dp)) { action() }
            }
        }
    }
}

private fun Context.openSettings(action: String) {
    try {
        startActivity(Intent(action))
    } catch (_: ActivityNotFoundException) {
        toast("Öffne die Einstellungen bitte selbst.", ToastKind.Error, 5000)
    }
}
