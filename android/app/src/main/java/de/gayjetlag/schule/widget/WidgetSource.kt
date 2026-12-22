package de.gayjetlag.schule.widget

import de.gayjetlag.schule.AppContainer
import de.gayjetlag.schule.net.dto.BusDto
import de.gayjetlag.schule.net.dto.DayDto
import de.gayjetlag.schule.net.dto.ExamsPage
import de.gayjetlag.schule.net.dto.HomeworkPage
import de.gayjetlag.schule.net.dto.Inbox
import de.gayjetlag.schule.net.dto.Me
import de.gayjetlag.schule.net.dto.MoodleOverview
import de.gayjetlag.schule.net.dto.OverviewDto
import de.gayjetlag.schule.net.dto.SettingsDto
import de.gayjetlag.schule.net.dto.WeekDto
import de.gayjetlag.schule.util.addDays
import de.gayjetlag.schule.util.query
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap

private fun api() = AppContainer.api

/**
 * What the widgets show at one time, from the cache of the app only (no network).
 * The paths are the same as in the screens, so that both use the same stored answers.
 */
class WidgetView(now: LocalDateTime = LocalDateTime.now()) {
    val today: String = now.toLocalDate().toString()
    val minutes: Int = now.hour * 60 + now.minute

    val overview: OverviewDto? get() = api().cached(OVERVIEW)
    val lesson: NowNext get() = nowNext(overview?.day, today, minutes)
    val homework: HomeworkPage? get() = api().cached(HOMEWORK)
    val exams: ExamsPage? get() = api().cached(EXAMS)
    val bus: BusDto? get() = api().cached(BUS)
    val moodle: MoodleOverview? get() = api().cached(MOODLE)
    val inbox: Inbox? get() = api().cached(INBOX)
    val week: WeekDto? get() = api().cached(weekPath)

    /** False for a friend with an own view. */
    val isOwner: Boolean get() = api().cached<Me>(ME)?.isOwner ?: true

    val weekPath: String get() = WEEK + query("start" to widgetMonday(overview?.day, today, minutes))

    /** W3: the default day of the server, or always tomorrow. */
    fun dayPath(tomorrow: Boolean): String = if (tomorrow) dated(addDays(today, 1)) else OVERVIEW

    fun day(tomorrow: Boolean): DayDto? =
        api().cached<OverviewDto>(dayPath(tomorrow))?.day?.takeIf { it.date >= today }

    /** W7: the paths of today and of the next school day. */
    val changePaths: List<String>
        get() {
            val current = overview ?: return listOf(OVERVIEW)
            return if (current.day.date == today) listOf(OVERVIEW, dated(current.following_school_day))
            else listOf(dated(today), OVERVIEW)
        }

    val changeDays: List<DayDto>
        get() = changePaths.mapNotNull { api().cached<OverviewDto>(it)?.day }
            .filter { it.date >= today }.distinctBy { it.date }

    /** "Stand 07:12" when the answer is old, because the server was not available. Else null. */
    fun oldStamp(path: String): String? {
        val at = api().cachedAt(path) ?: return null
        return if (System.currentTimeMillis() - at > OLD_MS) stamp(path) else null
    }

    /** "Stand 07:12", or "" when there is no answer. */
    fun stamp(path: String): String {
        val time = Instant.ofEpochMilli(api().cachedAt(path) ?: return "").atZone(ZoneId.systemDefault())
        return "Stand %02d:%02d".format(time.hour, time.minute)
    }

    /** The time in which the bus widget loads more often. */
    val busWindow: IntRange?
        get() = busWindow(overview?.day, today, bus?.wanted, api().cached<SettingsDto>("/settings")?.bus_watch ?: 90)

    companion object {
        const val OVERVIEW = "/overview"
        const val HOMEWORK = "/homework"
        const val EXAMS = "/exams"
        const val BUS = "/bus"
        const val MOODLE = "/moodle"
        const val INBOX = "/inbox"
        const val ME = "/me"
        const val WEEK = "/week"

        /** A load starts after 30 minutes. A little more time, so that the stamp does not show before it. */
        private const val OLD_MS = 35 * 60_000L

        fun dated(date: String): String = OVERVIEW + query("date" to date)
    }
}

/**
 * Loads the answers that the widgets on the home screen need, for one update.
 * An answer loads only when it is missing, older than 30 minutes or from another day (force: always),
 * and only one time for all widgets. Errors keep the old answer.
 */
class WidgetSource(private val now: LocalDateTime, private val force: Boolean) {
    private val view get() = WidgetView(now)
    private val locks = ConcurrentHashMap<String, Mutex>()
    private val checked = ConcurrentHashMap.newKeySet<String>()

    private suspend fun fresh(path: String, old: Boolean = false, maxAge: Long = MAX_AGE_MS, load: suspend (String) -> Unit) {
        locks.computeIfAbsent(path) { Mutex() }.withLock {
            if (!checked.add(path)) return
            val at = api().cachedAt(path)
            val current = at != null && System.currentTimeMillis() - at <= maxAge &&
                Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate() == now.toLocalDate()
            if (current && !old && !force) return
            try {
                load(path)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
    }

    suspend fun overview() {
        val v = view
        val day = v.overview?.day
        val age = System.currentTimeMillis() - (api().cachedAt(WidgetView.OVERVIEW) ?: 0L)
        // After the last lesson the server gives the next school day.
        val over = dayIsOver(day, v.today, v.minutes) && age > 60_000L
        val past = day != null && day.date.isNotEmpty() && day.date < v.today
        fresh(WidgetView.OVERVIEW, old = over || past) { api().get<OverviewDto>(it) }
    }

    private suspend fun dated(path: String) = if (path == WidgetView.OVERVIEW) overview() else {
        fresh(path) { api().get<OverviewDto>(it) }
    }

    suspend fun day(tomorrow: Boolean) = dated(view.dayPath(tomorrow))

    suspend fun changes() {
        overview()
        view.changePaths.forEach { dated(it) }
    }

    suspend fun homework() = fresh(WidgetView.HOMEWORK) { api().get<HomeworkPage>(it) }

    suspend fun exams() = fresh(WidgetView.EXAMS) { api().get<ExamsPage>(it) }

    suspend fun moodle() = fresh(WidgetView.MOODLE) { api().get<MoodleOverview>(it) }

    suspend fun bus() {
        overview()
        val v = view
        val often = v.busWindow?.contains(v.minutes) == true
        fresh(WidgetView.BUS, maxAge = if (often) BUS_AGE_MS else MAX_AGE_MS) { api().get<BusDto>(it) }
    }

    suspend fun week() {
        overview()
        fresh(view.weekPath) { api().get<WeekDto>(it) }
    }

    /** The inbox is only for the owner. */
    suspend fun post() {
        me()
        if (!view.isOwner) return
        overview()
        fresh(WidgetView.INBOX) { api().get<Inbox>(it) }
    }

    suspend fun me() = fresh(WidgetView.ME) { api().get<Me>(it) }

    companion object {
        const val MAX_AGE_MS = 30 * 60_000L
        private const val BUS_AGE_MS = 14 * 60_000L

        /** After the server confirmed a homework change: puts it into the stored answers, which keep their age. */
        fun homeworkDone(id: String, done: Boolean) {
            val today = LocalDateTime.now().toLocalDate().toString()
            val page = api().cached<HomeworkPage>(WidgetView.HOMEWORK)
            val item = page?.items?.firstOrNull { it.id == id }
            if (page != null && item != null) {
                val items = page.items.map { if (it.id == id) it.copy(done = done) else it }
                api().storeCached(WidgetView.HOMEWORK, page.copy(items = items), keepTime = true)
            }
            val overview = api().cached<OverviewDto>(WidgetView.OVERVIEW) ?: return
            val wasOpen = item?.takeIf { it.due >= today }?.let { !it.done }
            api().storeCached(WidgetView.OVERVIEW, withHomeworkDone(overview, id, done, wasOpen), keepTime = true)
        }
    }
}
