package de.gayjetlag.schule.widget

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.text.FontWeight
import de.gayjetlag.schule.AppContainer
import de.gayjetlag.schule.R
import de.gayjetlag.schule.net.body
import de.gayjetlag.schule.net.dto.Homework
import de.gayjetlag.schule.net.dto.MoodleDeadline
import de.gayjetlag.schule.util.daysBetween
import de.gayjetlag.schule.util.shortDate
import kotlinx.coroutines.withTimeout

// The task widgets: W4 Hausaufgaben, W5 Nächste Klausur, W6 Bus, W8 Moodle-Fristen.

/** 3 rows in a medium widget (4 × 2), up to 8 in a large one. */
@Composable
private fun rowLimit(): Int = if (LocalSize.current.height < 230.dp) 3 else 8

/** W4: open homework, with a button that marks an item as done. */
class HausaufgabenWidget : SchoolWidget() {
    override suspend fun load(source: WidgetSource, state: Preferences) = source.homework()

    @Composable
    override fun Body(view: WidgetView, state: Preferences) {
        val page = view.homework ?: return NoData(HOMEWORK_URL)
        val subject = state[WidgetState.SUBJECT]
        val items = openHomework(page.items, view.today, subject)
        val ticked = state[WidgetState.TICKED].orEmpty()
        val shown = items.take(rowLimit())
        Frame(HOMEWORK_URL) {
            val name = if (subject == null) "Hausaufgaben" else shortSubject(subject)
            Head("$name · ${items.size} offen", view.oldStamp(WidgetView.HOMEWORK))
            if (items.isEmpty()) {
                Message("Alles erledigt")
            } else {
                LazyColumn(GlanceModifier.fillMaxWidth().defaultWeight()) {
                    items(shown) { HomeworkLine(it, view.today, it.id in ticked) }
                }
            }
        }
    }
}

@Composable
private fun HomeworkLine(item: Homework, today: String, ticked: Boolean) {
    val subject = shortSubject(item.subject)
    Row(GlanceModifier.fillMaxWidth().height(36.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            GlanceModifier.size(36.dp).clickable(actionRunCallback<TickHomework>(actionParametersOf(TickHomework.ID to item.id))),
            contentAlignment = Alignment.CenterStart,
        ) {
            Image(
                ImageProvider(if (ticked) R.drawable.ic_widget_checked else R.drawable.ic_widget_circle),
                contentDescription = "Abhaken: $subject, ${item.text}",
                modifier = GlanceModifier.size(22.dp),
                colorFilter = ColorFilter.tint(if (ticked) Ink else Muted),
            )
        }
        Row(GlanceModifier.defaultWeight().clickable(open(HOMEWORK_URL)), verticalAlignment = Alignment.CenterVertically) {
            Label(subject.cut(14), if (ticked) Muted else Ink, 14.sp, FontWeight.Medium, strike = ticked, modifier = GlanceModifier.padding(end = 6.dp))
            if (item.eva) {
                Box(GlanceModifier.padding(end = 6.dp)) {
                    Label("EVA", Violet, 10.sp, FontWeight.Medium, modifier = GlanceModifier.background(VioletBg).cornerRadius(4.dp).padding(horizontal = 4.dp, vertical = 1.dp))
                }
            }
            Label(item.text.replace('\n', ' '), Muted, 13.sp, modifier = GlanceModifier.defaultWeight().padding(end = 6.dp))
            Label(dueLabel(item, today), if (item.due == today) Amber else Muted, 12.sp, FontWeight.Medium)
        }
    }
}

/** The round button of W4: POST /homework/{id}. After an error the row stays and the tick goes away. */
class TickHomework : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val id = parameters[ID] ?: return
        updateAppWidgetState(context, glanceId) { it[WidgetState.TICKED] = it[WidgetState.TICKED].orEmpty() + id }
        HausaufgabenWidget().update(context, glanceId)
        try {
            withTimeout(TIMEOUT_MS) { AppContainer.api.send("POST", "/homework/${Uri.encode(id)}", body("done" to true)) }
            WidgetSource.homeworkDone(id, true)
        } catch (_: Exception) {
            // Also the timeout. The next load shows what the server has.
        }
        updateAppWidgetState(context, glanceId) { it[WidgetState.TICKED] = it[WidgetState.TICKED].orEmpty() - id }
        WidgetRefresh.redrawAll(context)
    }

    companion object {
        val ID = ActionParameters.Key<String>("id")
        private const val TIMEOUT_MS = 8_000L
    }
}

/** W5: the next exam and the days until then. */
class KlausurWidget : SchoolWidget() {
    override suspend fun load(source: WidgetSource, state: Preferences) {
        source.overview()
        source.exams()
    }

    @Composable
    override fun Body(view: WidgetView, state: Preferences) {
        val overview = view.overview
        val exams = view.exams
        if (overview == null && exams == null) return NoData(EXAMS_URL)
        val exam = nextExam(overview, exams, view.today)
        Frame(EXAMS_URL, centered = true) {
            if (exam == null) {
                Message("Keine Klausur eingetragen")
            } else {
                val soon = daysBetween(view.today, exam.date) <= 3
                Label(listOfNotNull("Klausur", view.oldStamp(WidgetView.OVERVIEW)).joinToString(" · "), weight = FontWeight.Medium)
                Label(shortSubject(exam.subject), Ink, 19.sp, FontWeight.Bold)
                Label(examTiming(exam, view.today), if (soon) Amber else Ink, 15.sp, FontWeight.Bold)
                val time = listOf(exam.start, exam.end).filter { it.isNotEmpty() }.joinToString("–").ifEmpty { hourLabel(exam.hour) }
                Label(shortDate(exam.date), size = 13.sp, modifier = GlanceModifier.padding(top = 4.dp))
                if (time.isNotEmpty()) Label(time, size = 13.sp)
            }
        }
    }
}

/** W6: the bus to school. The time of the data always shows, because a widget does not load each minute. */
class BusWidget : SchoolWidget() {
    override suspend fun load(source: WidgetSource, state: Preferences) = source.bus()

    @Composable
    override fun Body(view: WidgetView, state: Preferences) {
        val bus = view.bus ?: return NoData(TODAY_URL)
        Frame(TODAY_URL, centered = true) {
            if (!bus.enabled) {
                Message("Bus-Check aus", "In den Einstellungen einschalten")
            } else {
                val color = when (bus.state) {
                    "ontime" -> Green
                    "late" -> Yellow
                    "cancelled", "missed" -> Red
                    else -> Muted
                }
                val text = if (bus.state == "error") "Auskunft nicht erreichbar" else bus.text
                Label(bus.stop.ifEmpty { "Bus" }, Ink, 14.sp, FontWeight.Bold, lines = 2)
                Label(text, color, 14.sp, FontWeight.Medium, lines = 4, modifier = GlanceModifier.padding(vertical = 4.dp))
                Label(view.stamp(WidgetView.BUS), size = 11.sp)
            }
        }
    }
}

/** W8: Moodle deadlines, overdue ones first. */
class MoodleWidget : SchoolWidget() {
    override suspend fun load(source: WidgetSource, state: Preferences) = source.moodle()

    @Composable
    override fun Body(view: WidgetView, state: Preferences) {
        val moodle = view.moodle ?: return NoData(MOODLE_URL)
        val items = sortedDeadlines(moodle.deadlines)
        val shown = items.take(rowLimit())
        Frame(MOODLE_URL) {
            Head("Moodle-Fristen", view.oldStamp(WidgetView.MOODLE))
            when {
                !moodle.status.connected -> Message("Moodle nicht verbunden", "In der App anmelden")
                items.isEmpty() -> Message("Keine offenen Fristen")
                else -> LazyColumn(GlanceModifier.fillMaxWidth().defaultWeight()) {
                    items(shown) { DeadlineLine(it, view.today) }
                }
            }
        }
    }
}

@Composable
private fun DeadlineLine(item: MoodleDeadline, today: String) {
    val url = if (item.course_id > 0 && item.cmid > 0) "$MOODLE_URL?course=${item.course_id}&assign=${item.cmid}" else MOODLE_URL
    Row(GlanceModifier.fillMaxWidth().padding(vertical = 2.dp).clickable(open(url)), verticalAlignment = Alignment.CenterVertically) {
        Column(GlanceModifier.defaultWeight().padding(end = 8.dp)) {
            Label(item.name, if (item.overdue) Red else Ink, 14.sp, FontWeight.Medium)
            if (item.course.isNotEmpty()) Label(item.course, size = 11.sp)
        }
        Label(deadlineLabel(item, today), if (item.overdue) Red else Muted, 12.sp, FontWeight.Medium)
    }
}

class HausaufgabenWidgetReceiver : SchoolWidgetReceiver(HausaufgabenWidget())
class KlausurWidgetReceiver : SchoolWidgetReceiver(KlausurWidget())
class BusWidgetReceiver : SchoolWidgetReceiver(BusWidget())
class MoodleWidgetReceiver : SchoolWidgetReceiver(MoodleWidget())
