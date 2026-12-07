package de.gayjetlag.schule.nav

import android.content.Intent
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * One entry point for routes that come from outside: notification taps, launcher shortcuts,
 * and later FCM. The URL waits until boot is done and, if needed, until login succeeded.
 */
object DeepLinks {
    /** Intent extra with a hash route like "/#/post?thread=abc". */
    const val EXTRA_URL = "url"

    private val _pending = MutableStateFlow<String?>(null)
    val pending: StateFlow<String?> = _pending.asStateFlow()

    private val _push = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** Emits when a push message arrives while the app runs (refresh badge and view, like sw.js "push"). */
    val push: SharedFlow<Unit> = _push.asSharedFlow()

    /** Reads the "url" extra (or an https URL with a hash) from an intent. */
    fun handle(intent: Intent?) {
        val url = intent?.getStringExtra(EXTRA_URL)
            ?: intent?.dataString?.takeIf { '#' in it }
        if (!url.isNullOrBlank()) open(url)
    }

    /** Queues a route to open. */
    fun open(url: String) {
        _pending.value = url
    }

    /** Takes the queued route (or null). */
    fun take(): String? = _pending.value.also { _pending.value = null }

    /** For the FCM service: a message arrived while the app is in use. */
    fun onPush() {
        _push.tryEmit(Unit)
    }

    /** An intent that opens the app on this route (for notifications and shortcuts). */
    fun intent(context: android.content.Context, url: String): Intent =
        Intent(context, de.gayjetlag.schule.MainActivity::class.java)
            .setAction(Intent.ACTION_VIEW)
            .putExtra(EXTRA_URL, url)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
}
