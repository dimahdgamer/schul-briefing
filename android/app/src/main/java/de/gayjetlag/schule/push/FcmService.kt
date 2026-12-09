package de.gayjetlag.schule.push

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import de.gayjetlag.schule.AppContainer
import de.gayjetlag.schule.nav.DeepLinks
import de.gayjetlag.schule.ui.screens.einstellungen.FcmRegistrar
import de.gayjetlag.schule.widget.WidgetRefresh
import kotlinx.coroutines.launch

/** Receives the data-only FCM messages of the server (push.py FcmSender). */
class FcmService : FirebaseMessagingService() {

    override fun onMessageReceived(message: RemoteMessage) {
        val d = message.data
        val msg = PushMessage(
            title = d["title"].orEmpty(),
            body = d["body"].orEmpty(),
            url = d["url"].orEmpty(),
            tag = d["tag"].orEmpty(),
            ts = d["ts"].orEmpty(),
        )
        if (msg.title.isBlank() && msg.body.isBlank()) return
        Notifications.show(applicationContext, msg)
        DeepLinks.onPush() // refresh the badge and the open screen
        // The timetable or the briefing changed: load the day again for the widget.
        val channel = Notifications.channelOf(msg.tag)
        if (channel == "lessons" || channel == "briefing") WidgetRefresh.request(applicationContext, fetch = true)
    }

    /** A new token: tell the server again, but only when push is switched on for this device. */
    override fun onNewToken(token: String) {
        FcmRegistrar.appContext = applicationContext
        AppContainer.scope.launch {
            runCatching { if (FcmRegistrar.isRegistered()) FcmRegistrar.register() }
        }
    }
}
