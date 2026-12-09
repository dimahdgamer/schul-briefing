package de.gayjetlag.schule.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.RowScope
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import de.gayjetlag.schule.nav.DeepLinks
import de.gayjetlag.schule.util.plural

/**
 * The wide home screen widget (4 × 1): three blocks in one row.
 * 1. The current or next lesson (like the small widget).
 * 2. The lesson after it.
 * 3. End of the school day, and the number of changes or of the lessons still to come.
 */
class WideWidget : GlanceAppWidget() {
    override val stateDefinition = PreferencesGlanceStateDefinition

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            // See SchuleWidget: the stamp makes a running session read the data again.
            currentState(SchuleWidget.STAMP)
            WideContent(WidgetRefresh.view())
        }
    }
}

@Composable
private fun WideContent(view: NowNext) {
    val context = LocalContext.current
    Row(
        GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .cornerRadius(18.dp)
            .background(Surface)
            .clickable(actionStartActivity(DeepLinks.intent(context, "/")))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Glance shows at most 10 children in a row. Thus each mark and each divider is one child with its gap inside.
        if (view.now) {
            Box(GlanceModifier.fillMaxHeight().padding(end = 8.dp)) {
                Box(GlanceModifier.width(3.dp).fillMaxHeight().cornerRadius(2.dp).background(Amber)) {}
            }
        }
        Block(compactEyebrow(view.eyebrow), if (view.now) Amber else Muted, view.title, view.detail, view.alert)

        val after = view.after
        if (after != null) {
            Divider()
            Block(compactEyebrow(after.eyebrow), Muted, after.title, after.detail, after.alert)
        }

        val end = view.end
        if (end != null) {
            Divider()
            val info = when {
                view.changes > 0 -> plural(view.changes, "Änderung", "Änderungen")
                view.left > 0 -> "noch ${view.left} Std."
                else -> ""
            }
            Column {
                Small("Schluss", Muted)
                Big(end)
                if (info.isNotEmpty()) Small(info, if (view.changes > 0) Red else Muted)
            }
        }
    }
}

/** One block: small label, subject, room and change. It takes the free width of the row. */
@Composable
private fun RowScope.Block(eyebrow: String, eyebrowColor: ColorProvider, title: String, detail: String, alert: Boolean) {
    Column(GlanceModifier.defaultWeight()) {
        Small(eyebrow, eyebrowColor)
        Big(title)
        if (detail.isNotEmpty()) Small(detail, if (alert) Red else Muted, medium = false)
    }
}

@Composable
private fun Divider() {
    Box(GlanceModifier.fillMaxHeight().padding(horizontal = 8.dp)) {
        Box(GlanceModifier.width(1.dp).fillMaxHeight().background(Line)) {}
    }
}

@Composable
private fun Small(text: String, color: ColorProvider, medium: Boolean = true) {
    Text(
        text,
        style = TextStyle(color = color, fontSize = 11.sp, fontWeight = if (medium) FontWeight.Medium else FontWeight.Normal),
        maxLines = 1,
    )
}

@Composable
private fun Big(text: String) {
    Text(text, style = TextStyle(color = Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold), maxLines = 1)
}

/** Receiver of the wide widget. It uses the same alarms and updates as the small one. */
class WideWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = WideWidget()

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        WidgetRefresh.request(context, fetch = false)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        WidgetRefresh.request(context, fetch = false)
    }
}
