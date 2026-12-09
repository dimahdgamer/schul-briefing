package de.gayjetlag.schule.push

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import de.gayjetlag.schule.R
import de.gayjetlag.schule.nav.DeepLinks
import de.gayjetlag.schule.widget.LiveLesson
import java.time.OffsetDateTime

/** One push from the server: the same fields as the Web Push payload (push.py). */
data class PushMessage(val title: String, val body: String, val url: String, val tag: String, val ts: String)

/**
 * Shows server pushes as Android notifications.
 * - One channel per category, so the user can mute a category in the system settings.
 * - The same tag replaces the old notification (like the service worker with renotify).
 * - A tap opens the app on the hash route in "url".
 */
object Notifications {
    // Channel id to German name. The order is the order in the system settings.
    private val CHANNELS = linkedMapOf(
        "lessons" to "Stundenplan",
        "exams" to "Klassenarbeiten",
        "homework" to "Hausaufgaben",
        "absences" to "Fehlzeiten",
        "letters" to "Elternbriefe",
        "messages" to "Nachrichten",
        "calendar" to "Termine",
        "briefing" to "Briefing",
        "reminder" to "Erinnerungen",
        "bus" to "Bus",
        "moodle" to "Moodle",
        "system" to "System",
    )

    /** Channel for a tag. Tags look like "lessons-2026-12-08", "briefing-morning", "moodle-d-12". */
    fun channelOf(tag: String): String {
        val head = tag.substringBefore('-')
        return when {
            head in CHANNELS -> head
            head == "sammel" -> "lessons" // more than 4 changes at once
            else -> "system" // test, friend errors, unknown
        }
    }

    fun createChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val channels = CHANNELS.map { (id, name) ->
            NotificationChannel(id, name, NotificationManager.IMPORTANCE_HIGH)
        }
        manager.createNotificationChannels(channels)
        LiveLesson.createChannel(context)
    }

    fun show(context: Context, msg: PushMessage) {
        createChannels(context)
        val url = msg.url.ifBlank { "/" }
        val tag = msg.tag.ifBlank { "untagged-${msg.ts.ifBlank { System.currentTimeMillis().toString() }}" }
        val tap = PendingIntent.getActivity(
            context,
            tag.hashCode(),
            DeepLinks.intent(context, url),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = NotificationCompat.Builder(context, channelOf(msg.tag))
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(0xFFE8B349.toInt()) // amber, the "now" cell of the logo
            .setContentTitle(msg.title)
            .setContentText(msg.body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(msg.body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(tap)
        whenMillis(msg.ts)?.let { builder.setWhen(it).setShowWhen(true) }
        if (msg.tag.isNotBlank()) builder.setOnlyAlertOnce(false) // renotify like the web
        try {
            NotificationManagerCompat.from(context).notify(tag, 0, builder.build())
        } catch (_: SecurityException) {
            // POST_NOTIFICATIONS is not granted: nothing to show.
        }
    }

    private fun whenMillis(ts: String): Long? =
        runCatching { OffsetDateTime.parse(ts).toInstant().toEpochMilli() }.getOrNull()
}
