package de.gayjetlag.schule.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.glance.GlanceModifier
import androidx.glance.currentState
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.LocalContext
import androidx.glance.LocalSize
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
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import android.appwidget.AppWidgetManager
import de.gayjetlag.schule.nav.DeepLinks
import de.gayjetlag.schule.util.plural

// Colours of ui/theme/Color.kt (light, dark). The widget follows the system dark mode.
internal val Surface = ColorProvider(Color(0xFFFFFFFF), Color(0xFF1C1C1B))
internal val Ink = ColorProvider(Color(0xFF111111), Color(0xFFF2F0EB))
internal val Muted = ColorProvider(Color(0xFF787774), Color(0xFF9C9A95))
internal val Red = ColorProvider(Color(0xFF9F2F2D), Color(0xFFF0A3A1))
internal val Amber = ColorProvider(Color(0xFFE0A526), Color(0xFFE8B349))
internal val Line = ColorProvider(Color(0xFFEAEAEA), Color(0x14FFFFFF))

private val SMALL = DpSize(110.dp, 40.dp)
private val WIDE = DpSize(220.dp, 100.dp)

/** Home screen widget: the current or next lesson with room and change, and the lesson after it. */
class SchuleWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(SMALL, WIDE))

    override val stateDefinition = PreferencesGlanceStateDefinition

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            // Glance keeps a running session and only recomposes when its state changes.
            // WidgetRefresh writes a new stamp on each update, so the data are read again here.
            currentState(STAMP)
            Content(WidgetRefresh.view())
        }
    }

    companion object {
        val STAMP = longPreferencesKey("stamp")
    }
}

@Composable
private fun Content(view: NowNext) {
    val context = LocalContext.current
    val wide = LocalSize.current.width >= WIDE.width && LocalSize.current.height >= WIDE.height
    Row(
        GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .cornerRadius(18.dp)
            .background(Surface)
            .clickable(actionStartActivity(DeepLinks.intent(context, "/")))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Amber bar = a lesson runs now, like the amber cell of the logo.
        if (view.now) {
            Box(GlanceModifier.width(3.dp).fillMaxHeight().cornerRadius(2.dp).background(Amber)) {}
            Spacer(GlanceModifier.width(10.dp))
        }
        Column(GlanceModifier.defaultWeight()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    view.eyebrow,
                    style = TextStyle(color = if (view.now) Amber else Muted, fontSize = 12.sp, fontWeight = FontWeight.Medium),
                    maxLines = 1,
                )
                if (wide && view.changes > 0) {
                    Text(
                        "  ·  " + plural(view.changes, "Änderung", "Änderungen"),
                        style = TextStyle(color = Red, fontSize = 12.sp, fontWeight = FontWeight.Medium),
                        maxLines = 1,
                    )
                }
            }
            Text(
                view.title,
                style = TextStyle(color = Ink, fontSize = if (wide) 20.sp else 16.sp, fontWeight = FontWeight.Bold),
                maxLines = 1,
            )
            if (view.detail.isNotEmpty()) {
                Text(
                    view.detail,
                    style = TextStyle(color = if (view.alert) Red else Muted, fontSize = 13.sp),
                    maxLines = 1,
                )
            }
            val next = view.next
            if (wide && next != null) {
                Spacer(GlanceModifier.height(6.dp))
                Text(next, style = TextStyle(color = Muted, fontSize = 13.sp), maxLines = 1)
            }
        }
    }
}

/** Receiver of the widget. A new or resized widget also gets the alarms and the periodic update. */
class SchuleWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = SchuleWidget()

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        WidgetRefresh.request(context, fetch = false)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        // The last widget is gone: stop the alarms, unless the notification still needs them.
        WidgetRefresh.request(context, fetch = false)
    }
}
