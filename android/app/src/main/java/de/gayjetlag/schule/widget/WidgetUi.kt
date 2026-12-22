package de.gayjetlag.schule.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ColumnScope
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextDecoration
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import de.gayjetlag.schule.nav.DeepLinks
import de.gayjetlag.schule.ui.theme.DarkSchulColors
import de.gayjetlag.schule.ui.theme.LightSchulColors
import de.gayjetlag.schule.ui.theme.SchulColors
import de.gayjetlag.schule.util.STATE_LABEL

// Shared parts of all home screen widgets: base classes, colours, texts and the frame.

/** Values in the state of one placed widget. */
object WidgetState {
    /** Changes on each update, so that a running Glance session reads the data again. */
    val STAMP = longPreferencesKey("stamp")

    /** W3: "Immer morgen". */
    val TOMORROW = booleanPreferencesKey("tomorrow")

    /** W4: only this subject. Not set: all subjects. */
    val SUBJECT = stringPreferencesKey("subject")

    /** W4: ids of the items whose tick is on its way to the server. */
    val TICKED = stringSetPreferencesKey("ticked")
}

/** One kind of widget. [load] gets its data from the server when they are old, [Body] draws from the cache. */
abstract class SchoolWidget : GlanceAppWidget() {
    override val stateDefinition = PreferencesGlanceStateDefinition
    override val sizeMode: SizeMode = SizeMode.Exact

    abstract suspend fun load(source: WidgetSource, state: Preferences)

    @Composable
    abstract fun Body(view: WidgetView, state: Preferences)

    final override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            // Glance keeps a running session and only recomposes when its state changes.
            // WidgetRefresh writes a new stamp on each update, so the data are read again here.
            val state = currentState<Preferences>()
            Body(WidgetView(), state)
        }
    }
}

/** Receiver of a widget. A new or resized widget also gets the alarms and the periodic update. */
abstract class SchoolWidgetReceiver(override val glanceAppWidget: GlanceAppWidget) : GlanceAppWidgetReceiver() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        WidgetRefresh.request(context, fetch = false)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        // The last widget of this kind is gone: stop the alarms, unless something else needs them.
        WidgetRefresh.request(context, fetch = false)
    }
}

// ── Colours: the tokens of ui/theme/Color.kt. The widgets follow the system dark mode. ──

private fun token(pick: (SchulColors) -> Color): ColorProvider =
    ColorProvider(day = pick(LightSchulColors), night = pick(DarkSchulColors))

internal val Surface = token { it.surface }
internal val Sunken = token { it.sunken }
internal val Ink = token { it.ink }
internal val Muted = token { it.muted }
internal val Line = token { it.border }
internal val Amber = token { it.amber }
internal val NowFill = token { it.nowFill }
internal val Red = token { it.red }
internal val Yellow = token { it.yellow }
internal val YellowBg = token { it.opaque(it.yellowBg) }
internal val Green = token { it.green }
internal val Blue = token { it.blue }
internal val Violet = token { it.violet }
internal val VioletBg = token { it.opaque(it.violetBg) }

/** Text colour of a lesson state. A room change is yellow like each other change. */
internal fun stateColor(state: String): ColorProvider = if (state == "room-change") Yellow else when (STATE_LABEL[state]?.second) {
    "red" -> Red
    "yellow" -> Yellow
    "blue" -> Blue
    "violet" -> Violet
    "green" -> Green
    else -> Muted
}

// ── Links ────────────────────────────────────────────────────────────

internal const val TODAY_URL = "/#/heute"
internal const val WEEK_URL = "/#/woche"
internal const val HOMEWORK_URL = "/#/aufgaben?tab=hausaufgaben"
internal const val EXAMS_URL = "/#/aufgaben?tab=klausuren"
internal const val MOODLE_URL = "/#/moodle"
internal const val POST_URL = "/#/post"

internal fun dayUrl(date: String) = "$TODAY_URL?date=$date"

@Composable
internal fun open(url: String): Action = actionStartActivity(DeepLinks.intent(LocalContext.current, url))

// ── Texts ────────────────────────────────────────────────────────────

/** One text. The default is one line of small text. */
@Composable
internal fun Label(
    text: String,
    color: ColorProvider = Muted,
    size: TextUnit = 12.sp,
    weight: FontWeight = FontWeight.Normal,
    lines: Int = 1,
    strike: Boolean = false,
    align: TextAlign = TextAlign.Start,
    modifier: GlanceModifier = GlanceModifier,
) {
    Text(
        text,
        modifier,
        TextStyle(
            color = color,
            fontSize = size,
            fontWeight = weight,
            textAlign = align,
            textDecoration = if (strike) TextDecoration.LineThrough else TextDecoration.None,
        ),
        maxLines = lines,
    )
}

/** Cuts a text that must leave space for the text next to it. */
internal fun String.cut(max: Int): String = if (length <= max) this else take(max - 1).trimEnd() + "…"

// ── Frame ────────────────────────────────────────────────────────────

/** The card of a widget. A tap opens [url]. A list in it needs its own tap targets, because it takes the taps. */
@Composable
internal fun Frame(
    url: String,
    padding: Dp = 14.dp,
    vertical: Dp = 12.dp,
    centered: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .cornerRadius(18.dp)
            .background(Surface)
            .clickable(open(url))
            .padding(horizontal = padding, vertical = vertical),
        verticalAlignment = if (centered) Alignment.CenterVertically else Alignment.Top,
        content = content,
    )
}

/** Title of a list widget, with a small text on the right (for example the time of old data). */
@Composable
internal fun Head(title: String, aside: String? = null) {
    Row(GlanceModifier.fillMaxWidth().padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Label(title, Ink, 15.sp, FontWeight.Bold, modifier = GlanceModifier.defaultWeight())
        if (!aside.isNullOrEmpty()) Label(aside, Muted, 12.sp)
    }
}

/** One message instead of the content: "Keine offenen Fristen". */
@Composable
internal fun Message(title: String, text: String = "") {
    Label(title, Ink, 16.sp, FontWeight.Medium, lines = 2)
    if (text.isNotEmpty()) Label(text, Muted, 13.sp, lines = 3)
}

@Composable
internal fun NoData(url: String) = Frame(url, centered = true) { Message("Keine Daten", "App öffnen zum Laden") }

@Composable
internal fun Dot(color: ColorProvider = Amber) {
    Box(GlanceModifier.padding(end = 5.dp)) {
        Box(GlanceModifier.size(7.dp).cornerRadius(4.dp).background(color)) {}
    }
}
