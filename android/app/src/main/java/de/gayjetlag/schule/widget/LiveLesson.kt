package de.gayjetlag.schule.widget

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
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
 */
object LiveLesson {
    const val CHANNEL = "now"
    private const val TAG = "live-lesson"
    private const val ID = 1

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

    fun update(context: Context, view: NowNext, enabled: Boolean, now: LocalDateTime) {
        if (!enabled || !view.live || !granted(context)) {
            cancel(context)
            return
        }
        createChannel(context)
        val tap = PendingIntent.getActivity(
            context,
            TAG.hashCode(),
            DeepLinks.intent(context, "/"),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        // Header: only "Jetzt", "Pause", "Gleich" or "Freistunde", the countdown shows the time.
        // Collapsed: subject, then room and change. Expanded: also the lesson after it.
        val text = view.detail.ifEmpty { view.next.orEmpty() }
        val long = listOf(view.detail, view.next.orEmpty()).filter { it.isNotEmpty() }.joinToString("\n")
        val builder = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(0xFFE8B349.toInt())
            .setContentTitle(view.title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(long))
            .setSubText(view.eyebrow.substringBefore(" · "))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(tap)
        view.countdownTo?.let { minute ->
            val at = now.toLocalDate().atStartOfDay(ZoneId.systemDefault()).plusMinutes(minute.toLong()).toInstant().toEpochMilli()
            builder.setWhen(at).setShowWhen(true).setUsesChronometer(true).setChronometerCountDown(true)
        }
        try {
            NotificationManagerCompat.from(context).notify(TAG, ID, builder.build())
        } catch (_: SecurityException) {
            // Permission was taken away in the meantime.
        }
    }

    fun cancel(context: Context) {
        NotificationManagerCompat.from(context).cancel(TAG, ID)
    }
}
