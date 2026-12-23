package de.gayjetlag.schule.widget

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import de.gayjetlag.schule.R
import de.gayjetlag.schule.nav.DeepLinks
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * The optional "Laufende Stunde" notification (Einstellungen → Benachrichtigungen, off by default).
 * It shows on school days from LIVE_LEAD minutes before the first lesson to the end of the last one:
 * subject and room, the lesson after it, and a countdown to the end of the lesson or the start of the next one.
 * The countdown runs in the system, so the notification changes only at lesson starts and ends.
 * It is a Live Update: Android 16 and later show the countdown in the status bar and the full text on the
 * lock screen. Samsung shows it in the Now Bar only when the user permits it (see NowBarGuide).
 */
object LiveLesson {
    const val CHANNEL = "now"
    private const val TAG = "live-lesson"
    private const val ID = 1

    /** Notification.EXTRA_REQUEST_PROMOTED_ONGOING. The name is here because the app compiles with API 35. */
    private const val REQUEST_PROMOTED = "android.requestPromotedOngoing"

    /** A dark amber: Samsung writes white text on this color in the status bar. */
    private const val COLOR = 0xFF9A6700.toInt()

    /** Samsung puts the countdown directly after the title. These no-break spaces keep them apart. */
    private val TITLE_GAP = if (Build.MANUFACTURER.equals("samsung", ignoreCase = true)) "\u00A0\u00A0" else ""

    fun createChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(CHANNEL, "Laufende Stunde", NotificationManager.IMPORTANCE_LOW).apply {
            description = "Fach, Raum und Restzeit während der Schulzeit"
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    fun granted(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= 33) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        } else NotificationManagerCompat.from(context).areNotificationsEnabled()

    fun update(context: Context, view: NowNext, enabled: Boolean, now: LocalDateTime, promoted: Boolean = true) {
        if (!enabled || !view.live || !granted(context)) {
            cancel(context)
            return
        }
        createChannel(context)
        try {
            NotificationManagerCompat.from(context).notify(TAG, ID, build(context, view, now, promoted))
        } catch (_: SecurityException) {
            // Permission was taken away in the meantime.
        }
    }

    /** promoted = false: a usual notification, not in the Now Bar and not in the status bar. */
    internal fun build(context: Context, view: NowNext, now: LocalDateTime, promoted: Boolean = true): Notification {
        val tap = PendingIntent.getActivity(
            context,
            TAG.hashCode(),
            DeepLinks.intent(context, "/"),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        // Collapsed: subject, then time, room and change. Expanded: also the lesson after it.
        // There is no sub text, because Samsung shows it as one more line.
        val text = liveText(view)
        val long = listOf(text, view.next.orEmpty()).filter { it.isNotEmpty() }.joinToString("\n")
        val builder = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(COLOR)
            .setContentTitle(view.title + TITLE_GAP)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(long))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(tap)
            .addExtras(Bundle().apply { putBoolean(REQUEST_PROMOTED, promoted) })
        view.countdownTo?.let { minute ->
            val at = now.toLocalDate().atStartOfDay(ZoneId.systemDefault()).plusMinutes(minute.toLong()).toInstant().toEpochMilli()
            builder.setWhen(at).setShowWhen(true).setUsesChronometer(true).setChronometerCountDown(true)
            // At the end of the countdown the system removes the notification and sends the delete intent.
            // That comes on time, but the alarm of WidgetRefresh can be 10 minutes late.
            val left = at - now.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            builder.setTimeoutAfter(maxOf(0L, left) + 1_000L).setDeleteIntent(WidgetRefresh.boundaryIntent(context, at))
        }
        return builder.build()
    }

    fun cancel(context: Context) {
        NotificationManagerCompat.from(context).cancel(TAG, ID)
    }
}
