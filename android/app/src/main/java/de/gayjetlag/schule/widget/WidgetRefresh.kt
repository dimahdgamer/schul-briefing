package de.gayjetlag.schule.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.glance.appwidget.GlanceAppWidgetManager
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
import de.gayjetlag.schule.net.dto.OverviewDto
import de.gayjetlag.schule.util.daysBetween
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.TimeUnit

/**
 * Keeps the widget and the "Laufende Stunde" notification up to date.
 * - Data: the last answer of GET /overview in the API cache (the same one the Heute screen uses).
 *   It is loaded again when it is older than 30 minutes, from yesterday, or when today's lessons are over.
 * - Time: an alarm at the next lesson start or end (nextBoundary), plus a periodic update every hour.
 * - When there is no widget and the notification is off, all alarms and periodic work stop.
 */
object WidgetRefresh {
    const val PATH = "/overview"
    private const val MAX_AGE_MS = 30 * 60_000L
    private const val FETCH_TIMEOUT_MS = 8_000L
    private const val PERIODIC = "widget-periodic"
    private const val ONCE = "widget-once"
    private const val KEY_FETCH = "fetch"

    private val lock = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private fun minutesOf(time: LocalDateTime) = time.hour * 60 + time.minute

    /** What the widget shows now, from the cache only. */
    fun view(now: LocalDateTime = LocalDateTime.now()): NowNext =
        nowNext(AppContainer.api.cached<OverviewDto>(PATH)?.day, now.toLocalDate().toString(), minutesOf(now))

    /** Updates at once in the app process, for example after the Heute screen loaded new data. */
    fun poke(context: Context) {
        val app = context.applicationContext
        scope.launch { runCatching { run(app, fetch = false) } }
    }

    /** Updates through WorkManager (from receivers and the push service, which may not run long). */
    fun request(context: Context, fetch: Boolean) {
        val work = OneTimeWorkRequestBuilder<WidgetWorker>()
            .setInputData(workDataOf(KEY_FETCH to fetch))
            .build()
        // A request that loads data replaces a waiting one that does not.
        val policy = if (fetch) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP
        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(ONCE, policy, work)
    }

    suspend fun run(context: Context, fetch: Boolean) = lock.withLock {
        val app = context.applicationContext
        val manager = GlanceAppWidgetManager(app)
        val hasWidget = manager.getGlanceIds(SchuleWidget::class.java).isNotEmpty() ||
            manager.getGlanceIds(WideWidget::class.java).isNotEmpty()
        val liveOn = AppContainer.prefs.bool(Prefs.LIVE_LESSON).first()
        if (!hasWidget && !liveOn) {
            stop(app)
            LiveLesson.cancel(app)
            return@withLock
        }

        val api = AppContainer.api
        val cached = api.cached<OverviewDto>(PATH)
        // Without data there is no session either (the cache is cleared on logout): do not ask the server.
        if (cached != null) {
            val now = LocalDateTime.now()
            val today = now.toLocalDate().toString()
            val age = System.currentTimeMillis() - (api.cachedAt(PATH) ?: 0L)
            val old = age > MAX_AGE_MS ||
                daysBetween(today, cached.day.date.ifEmpty { today }) < 0 ||
                (dayIsOver(cached.day, today, minutesOf(now)) && age > 60_000L)
            if (fetch || old) load()
        }

        val now = LocalDateTime.now()
        val day = api.cached<OverviewDto>(PATH)?.day
        val today = now.toLocalDate().toString()
        updateWidgets(app)
        LiveLesson.update(app, nowNext(day, today, minutesOf(now)), liveOn, now)
        schedule(app, nextBoundary(day, today, minutesOf(now)), now)
        ensurePeriodic(app)
    }

    /** Writes a new stamp into every widget's state, so that a running Glance session reads the data again. */
    private suspend fun updateWidgets(context: Context) {
        val manager = GlanceAppWidgetManager(context)
        val stamp = System.currentTimeMillis()
        listOf(SchuleWidget(), WideWidget()).forEach { widget ->
            manager.getGlanceIds(widget.javaClass).forEach { id ->
                updateAppWidgetState(context, id) { it[SchuleWidget.STAMP] = stamp }
                widget.update(context, id)
            }
        }
    }

    /** GET /overview fills the cache. Errors keep the old data. */
    private suspend fun load() {
        try {
            withTimeout(FETCH_TIMEOUT_MS) { AppContainer.api.get<OverviewDto>(PATH) }
        } catch (_: TimeoutCancellationException) {
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
    }

    /**
     * An alarm one second after the boundary minute, so that the new minute counts.
     * Without the exact-alarm permission (Android 12 and later) the alarm comes in a window of 1 minute.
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

/** The alarm at a lesson start or end. */
class LessonAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        WidgetRefresh.inReceiver(this) { WidgetRefresh.run(context, fetch = false) }
    }
}

/** Restart, app update, or a changed clock or time zone: alarms are lost or wrong, so set them again. */
class SystemEventReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        WidgetRefresh.request(context, fetch = false)
    }
}
