package de.gayjetlag.schule.widget

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.GlanceModifier
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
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
import de.gayjetlag.schule.util.plural

private val SMALL = DpSize(110.dp, 40.dp)
private val WIDE = DpSize(220.dp, 100.dp)

/** W1: the current or next lesson with room and change, and the lesson after it. */
class SchuleWidget : SchoolWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(SMALL, WIDE))

    override suspend fun load(source: WidgetSource, state: Preferences) = source.overview()

    @Composable
    override fun Body(view: WidgetView, state: Preferences) = Content(view.lesson, view.oldStamp(WidgetView.OVERVIEW))
}

@Composable
private fun Content(view: NowNext, stamp: String?) {
    val wide = LocalSize.current.width >= WIDE.width && LocalSize.current.height >= WIDE.height
    Row(
        GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .cornerRadius(18.dp)
            .background(Surface)
            .clickable(open(TODAY_URL))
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
                    listOfNotNull(view.eyebrow, stamp).joinToString(" · "),
                    style = TextStyle(color = if (view.now) Amber else Muted, fontSize = 12.sp, fontWeight = FontWeight.Medium),
                    maxLines = 1,
                )
                if (wide && view.changes > 0) {
                    Text(
                        "  ·  " + plural(view.changes, "Änderung", "Änderungen"),
                        style = TextStyle(color = Yellow, fontSize = 12.sp, fontWeight = FontWeight.Medium),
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
                    style = TextStyle(color = if (view.alert) Yellow else Muted, fontSize = 13.sp),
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

class SchuleWidgetReceiver : SchoolWidgetReceiver(SchuleWidget())
