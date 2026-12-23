package de.gayjetlag.schule.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.datastore.preferences.core.Preferences
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import de.gayjetlag.schule.AppContainer
import de.gayjetlag.schule.data.Prefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.TimeUnit

/**
 * Keeps the widgets and the "Laufende Stunde" notification up to date.
 * - Data: the last answers in the API cache (the same ones the screens use). WidgetSource loads them again
 *   when they are older than 30 minutes, from yesterday, or when today's lessons are over.
 *   Only the answers that the placed widgets need are loaded.
 * - Time: an alarm at the next lesson start or end (nextBoundary), plus a periodic update every hour.
 *   With a bus widget, also an alarm every 15 minutes while the server watches the bus.
 * - When there is no widget and the notification is off, all alarms and periodic work stop.
 */
object WidgetRefresh {
    private val WIDGETS: List<SchoolWidget> = listOf(
        SchuleWidget(), WideWidget(), TagesplanWidget(), HausaufgabenWidget(), KlausurWidget(), BusWidget(),
        AenderungenWidget(), MoodleWidget(), WocheWidget(), BeginnSchlussWidget(), FerienWidget(), PostWidget(),
        SchulblickWidget(),
        StundeLockWidget(), BeginnLockWidget(), KlausurLockWidget(), KlausurTageLockWidget(), FerienLockWidget(), BusLockWidget(),
    )

    private const val FETCH_TIMEOUT_MS = 8_000L
    private const val PERIODIC = "widget-periodic"
    private const val ONCE = "widget-once"
    private const val KEY_FETCH = "fetch"

    private val lock = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /**
     * Updates at once in the app process, for example after the Heute screen loaded new data.
     * fetch: load the data again, also when they are not old.
     */
    fun poke(context: Context, fetch: Boolean = false) {
        val app = context.applicationContext
        scope.launch { runCatching { run(app, fetch) } }
    }

    /** Updates through WorkManager (from receivers and the push service, which may not run long). */
    fun request(context: Context, fetch: Boolean) {
        val work = OneTimeWorkRequestBuilder<WidgetWorker>()
            .setInputData(workDataOf(KEY_FETCH to fetch))
            .build()
        // A request that loads data replaces a waiting one that does not. The others wait for a running one:
        // it possibly does not know a widget that was added a moment ago.
        val policy = if (fetch) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.APPEND_OR_REPLACE
        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(ONCE, policy, work)
    }

    suspend fun run(context: Context, fetch: Boolean) = lock.withLock {
        val app = context.applicationContext
        val manager = GlanceAppWidgetManager(app)
        val placed = WIDGETS.flatMap { widget -> manager.getGlanceIds(widget.javaClass).map { widget to it } }
        val liveOn = AppContainer.prefs.bool(Prefs.LIVE_LESSON).first()
        val nowBar = AppContainer.prefs.bool(Prefs.NOW_BAR, true).first()
        if (placed.isEmpty() && !liveOn) {
            stop(app)
            LiveLesson.cancel(app)
            return@withLock
        }

        // First from the cache: a load can take some seconds, and the notification of the last lesson is already gone.
        if (liveOn) LocalDateTime.now().let { LiveLesson.update(app, WidgetView(it).lesson, true, it, nowBar) }

        // Without data there is no session either (the cache is cleared on logout): do not ask the server.
        if (WidgetView().overview != null) {
            val source = WidgetSource(LocalDateTime.now(), force = fetch)
            withTimeoutOrNull(FETCH_TIMEOUT_MS) {
                coroutineScope {
                    launch { source.overview() }
                    placed.forEach { (widget, id) ->
                        launch { widget.load(source, widget.getAppWidgetState<Preferences>(app, id)) }
                    }
                }
            }
        }

        val now = LocalDateTime.now()
        val view = WidgetView(now)
        placed.forEach { (widget, id) -> redraw(app, widget, id) }
        LiveLesson.update(app, view.lesson, liveOn, now, nowBar)
        val lesson = nextBoundary(view.overview?.day, view.today, view.minutes)
        val bus = if (placed.any { it.first is BusWidget || it.first is BusLockWidget }) nextBusUpdate(view.busWindow, view.minutes) else null
        schedule(app, minOf(lesson, bus ?: lesson), now)
        ensurePeriodic(app)
    }

    /** Draws all widgets again from the cache, without a load. */
    suspend fun redrawAll(context: Context) {
        val app = context.applicationContext
        val manager = GlanceAppWidgetManager(app)
        WIDGETS.forEach { widget -> manager.getGlanceIds(widget.javaClass).forEach { redraw(app, widget, it) } }
    }

    /** Writes a new stamp into the widget's state, so that a running Glance session reads the data again. */
    private suspend fun redraw(context: Context, widget: SchoolWidget, id: GlanceId) {
        updateAppWidgetState(context, id) { it[WidgetState.STAMP] = System.currentTimeMillis() }
        widget.update(context, id)
    }

    /**
     * An alarm one second after the boundary minute, so that the new minute counts.
     * Without the exact-alarm permission (Android 12 and later) the alarm comes in a window. The system makes it 10 minutes
     * long or longer. The live notification does not wait for it (see boundaryIntent).
     * In Doze it can come later, but at the latest when the screen comes on.
     */
    private fun schedule(context: Context, boundary: Int, now: LocalDateTime) {
        val zone = ZoneId.systemDefault()
        val at = now.toLocalDate().atStartOfDay(zone).plusMinutes(boundary.toLong()).plusSeconds(1).toInstant().toEpochMilli()
        val alarms = context.getSystemService(AlarmManager::class.java) ?: return
        val intent = alarmIntent(context)
        if (Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()) {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent)
        } else {
            alarms.setWindow(AlarmManager.RTC_WAKEUP, at, 60_000L, intent)
        }
    }

    private fun ensurePeriodic(context: Context) {
        val work = PeriodicWorkRequestBuilder<WidgetWorker>(1, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, work)
    }

    private fun stop(context: Context) {
        context.getSystemService(AlarmManager::class.java)?.cancel(alarmIntent(context))
        WorkManager.getInstance(context).cancelUniqueWork(PERIODIC)
    }

    private fun alarmIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context,
        0,
        Intent(context, LessonAlarmReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    /** For the live notification: an update when it goes away at the time at (epoch milliseconds). */
    internal fun boundaryIntent(context: Context, at: Long): PendingIntent = PendingIntent.getBroadcast(
        context,
        1,
        Intent(context, LessonAlarmReceiver::class.java).putExtra(LessonAlarmReceiver.NOT_BEFORE, at),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    /** Runs a receiver's work in the background, inside the time the system gives a receiver. */
    internal fun inReceiver(receiver: BroadcastReceiver, block: suspend () -> Unit) {
        val pending = receiver.goAsync()
        scope.launch {
            try {
                block()
            } catch (_: Exception) {
            } finally {
                pending.finish()
            }
        }
    }

    internal fun fetchOf(params: WorkerParameters) = params.inputData.getBoolean(KEY_FETCH, false)
}

/** One update through WorkManager. */
class WidgetWorker(context: Context, private val params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        WidgetRefresh.run(applicationContext, WidgetRefresh.fetchOf(params))
        return Result.success()
    }
}

/** The alarm at a lesson start or end, or the end of the live notification. */
class LessonAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // The user swiped the live notification away: do not show it again before the next lesson.
        if (System.currentTimeMillis() < intent.getLongExtra(NOT_BEFORE, 0L)) return
        WidgetRefresh.inReceiver(this) { WidgetRefresh.run(context, fetch = false) }
    }

    companion object {
        const val NOT_BEFORE = "notBefore"
    }
}

/** Restart, app update, or a changed clock or time zone: alarms are lost or wrong, so set them again. */
class SystemEventReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        WidgetRefresh.request(context, fetch = false)
    }
}
