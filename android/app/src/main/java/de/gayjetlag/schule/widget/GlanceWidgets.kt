package de.gayjetlag.schule.widget

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.GlanceModifier
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.RowScope
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import de.gayjetlag.schule.util.daysBetween
import de.gayjetlag.schule.util.inDays
import de.gayjetlag.schule.util.minutesOf
import de.gayjetlag.schule.util.plural
import de.gayjetlag.schule.util.query

// The overview widgets: W11 Ferien, W12 Post, W13 Schulblick.

/** W11: school days until the next holidays, or the days off that are left. */
class FerienWidget : SchoolWidget() {
    override suspend fun load(source: WidgetSource, state: Preferences) = source.overview()

    @Composable
    override fun Body(view: WidgetView, state: Preferences) {
        val overview = view.overview ?: return NoData(WEEK_URL)
        val holiday = holidayCount(overview, view.today)
        Frame(WEEK_URL, centered = true) {
            if (holiday == null) {
                Message("Keine Ferien eingetragen")
            } else {
                Label(holiday.name, Ink, 14.sp, FontWeight.Medium, lines = 2)
                Label((if (holiday.ongoing) "Noch " else "") + holiday.count, Ink, 30.sp, FontWeight.Bold)
                val unit = when {
                    holiday.ongoing -> if (holiday.count == 1) "Tag frei" else "Tage frei"
                    else -> if (holiday.count == 1) "Schultag" else "Schultage"
                }
                Label(listOfNotNull(unit, view.oldStamp(WidgetView.OVERVIEW)).joinToString(" · "), size = 13.sp)
            }
        }
    }
}

/** W12: unread messages and letters. Only for the owner. */
class PostWidget : SchoolWidget() {
    override suspend fun load(source: WidgetSource, state: Preferences) = source.post()

    @Composable
    override fun Body(view: WidgetView, state: Preferences) {
        if (!view.isOwner) return Frame(POST_URL, centered = true) { Message("Nur für den Besitzer") }
        val overview = view.overview ?: return NoData(POST_URL)
        val messages = overview.unread_messages
        val letters = overview.unread_letters
        val thread = if (messages > 0) latestUnread(view.inbox) else null
        val url = POST_URL + query("thread" to thread?.subscription_id)
        Frame(url, centered = true) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (messages + letters > 0) Dot()
                Label(listOfNotNull("Post", view.oldStamp(WidgetView.OVERVIEW)).joinToString(" · "), weight = FontWeight.Medium)
            }
            if (messages + letters == 0) {
                Message("Keine neue Post")
            } else {
                if (messages > 0) Label(plural(messages, "Nachricht", "Nachrichten"), Ink, 16.sp, FontWeight.Bold)
                if (letters > 0) Label(plural(letters, "Brief", "Briefe"), Ink, 16.sp, FontWeight.Bold)
                if (thread != null) {
                    Label(
                        listOf(thread.sender, thread.subject).filter { it.isNotEmpty() }.joinToString(" · "), size = 13.sp,
                        modifier = GlanceModifier.padding(top = 4.dp),
                    )
                }
            }
        }
    }
}

private data class TileData(
    val title: String,
    val value: String,
    val url: String,
    val caption: String = "",
    val alert: Boolean = false,
)

/** W13: four tiles. A large widget also shows the next 3 lessons. */
class SchulblickWidget : SchoolWidget() {
    override suspend fun load(source: WidgetSource, state: Preferences) {
        source.overview()
        source.me()
    }

    @Composable
    override fun Body(view: WidgetView, state: Preferences) {
        val tiles = tiles(view) ?: return NoData(TODAY_URL)
        val large = LocalSize.current.height >= 230.dp
        Frame(TODAY_URL, padding = 10.dp) {
            view.oldStamp(WidgetView.OVERVIEW)?.let { Label(it, size = 11.sp, modifier = GlanceModifier.padding(bottom = 4.dp)) }
            if (large) {
                tiles.chunked(2).forEach { pair ->
                    Row(GlanceModifier.fillMaxWidth().defaultWeight()) { pair.forEach { Tile(it, large = true) } }
                }
                NextLessons(view)
            } else {
                Row(GlanceModifier.fillMaxWidth().defaultWeight()) { tiles.forEach { Tile(it, large = false) } }
            }
        }
    }

    private fun tiles(view: WidgetView): List<TileData>? {
        val overview = view.overview ?: return null
        val lesson = view.lesson
        val exam = nextExam(overview, null, view.today)
        val days = exam?.let { daysBetween(view.today, it.date) } ?: 0
        val unread = overview.unread_messages + overview.unread_letters
        return listOf(
            TileData(compactEyebrow(lesson.eyebrow), lesson.title, TODAY_URL, alert = lesson.alert || lesson.changes > 0),
            TileData("Aufgaben", overview.open_homework.toString(), HOMEWORK_URL, "offen"),
            if (exam == null) TileData("Klausur", "–", EXAMS_URL)
            else TileData("Klausur", shortSubject(exam.subject), EXAMS_URL, if (days > 1) "in $days T." else inDays(exam.date, view.today), days <= 3),
            if (view.isOwner) TileData("Post", unread.toString(), POST_URL, "ungelesen", unread > 0)
            else TileData("Schluss", lesson.end ?: "–", TODAY_URL),
        )
    }
}

@Composable
private fun RowScope.Tile(tile: TileData, large: Boolean) {
    Box(GlanceModifier.defaultWeight().fillMaxHeight().padding(2.dp)) {
        Column(
            GlanceModifier.fillMaxSize().cornerRadius(10.dp).background(Sunken).clickable(open(tile.url))
                .padding(horizontal = if (large) 10.dp else 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (tile.alert) Dot()
                Label(tile.title, size = if (large) 12.sp else 10.sp, weight = FontWeight.Medium, lines = 2)
            }
            val number = tile.value.toIntOrNull() != null
            // Android breaks a long word at any letter: only a text of more than one word gets 2 lines.
            val size = when {
                number -> 20.sp
                large -> 16.sp
                tile.value.length > 8 -> 10.sp
                else -> 12.sp
            }
            Label(tile.value, Ink, size, FontWeight.Bold, lines = if (' ' in tile.value) 2 else 1)
            if (tile.caption.isNotEmpty()) Label(tile.caption, size = if (large) 12.sp else 10.sp)
        }
    }
}

/** The next 3 lessons of the shown day that are not over. */
@Composable
private fun NextLessons(view: WidgetView) {
    val day = view.day(false) ?: return
    val lessons = realLessons(day).filter { day.date != view.today || minutesOf(it.end)!! > view.minutes }.take(3)
    if (lessons.isEmpty()) return
    Column(GlanceModifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, top = 6.dp)) {
        lessons.forEach { lesson ->
            Row(GlanceModifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                Label(lesson.start, size = 12.sp, modifier = GlanceModifier.width(44.dp))
                Label(shortSubject(lesson.subject), Ink, 14.sp, FontWeight.Medium, modifier = GlanceModifier.defaultWeight().padding(end = 6.dp))
                Label(lessonDetail(lesson).cut(22), if (hasChange(lesson)) stateColor(lesson.state) else Muted, 12.sp)
            }
        }
    }
}

class FerienWidgetReceiver : SchoolWidgetReceiver(FerienWidget())
class PostWidgetReceiver : SchoolWidgetReceiver(PostWidget())
class SchulblickWidgetReceiver : SchoolWidgetReceiver(SchulblickWidget())
