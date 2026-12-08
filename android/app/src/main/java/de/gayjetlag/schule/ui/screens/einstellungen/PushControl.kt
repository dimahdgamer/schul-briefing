package de.gayjetlag.schule.ui.screens.einstellungen

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import de.gayjetlag.schule.AppContainer
import de.gayjetlag.schule.net.body
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.JsonElement
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * The push card of "Benachrichtigungen" talks only to this (push.js on the web).
 * enable() and disable() throw an exception with a German message on failure.
 */
interface PushControl {
    /** False when this device cannot get push at all. */
    val supported: Boolean

    /** Active on this device: permission granted and registered with the server. */
    val enabled: Boolean

    /** The user blocked notifications; only the system settings can change that. */
    val permissionDenied: Boolean

    suspend fun enable()
    suspend fun disable()
}

/**
 * Hook for the push channel (FCM). The main session can set [PushRegistrar.current] to its own
 * implementation; the default [FcmRegistrar] works when Firebase is set up.
 *
 * Server contract (backend/app/main.py):
 * - POST /push/fcm/register {token} → {ok, enabled}; the token goes to the account of this session.
 * - POST /push/fcm/unregister {token} → {ok}.
 */
interface PushRegistrar {
    /** False when this build has no push channel (for example no google-services.json). */
    val available: Boolean

    /** Gets the device token and registers it with the server. Throws on failure. */
    suspend fun register()

    /** Unregisters the device token. Errors are swallowed, like push.js disablePush. */
    suspend fun unregister()

    /** True when register() succeeded and unregister() was not called since. */
    suspend fun isRegistered(): Boolean

    companion object {
        /** The registrar in use. Replace it to plug in another channel. */
        @Volatile
        var current: PushRegistrar = FcmRegistrar
    }
}

/** Default registrar: Firebase Cloud Messaging token to /push/fcm/register. */
object FcmRegistrar : PushRegistrar {
    private const val KEY = "pushRegistered"

    override val available: Boolean
        get() = runCatching { FirebaseApp.getApps(appContext ?: return false).isNotEmpty() }.getOrDefault(false)

    /** Set by the screen, so that [available] can check FirebaseApp without a context parameter. */
    internal var appContext: Context? = null

    override suspend fun register() {
        val token = token()
        AppContainer.api.post<JsonElement>("/push/fcm/register", body("token" to token))
        AppContainer.prefs.setBool(KEY, true)
    }

    override suspend fun unregister() {
        try {
            val token = token()
            AppContainer.api.post<JsonElement>("/push/fcm/unregister", body("token" to token))
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            // Like push.js: errors when unsubscribing do not matter.
        }
        AppContainer.prefs.setBool(KEY, false)
    }

    override suspend fun isRegistered(): Boolean = AppContainer.prefs.bool(KEY, false).first()

    private suspend fun token(): String = suspendCancellableCoroutine { cont ->
        FirebaseMessaging.getInstance().token.addOnCompleteListener { task ->
            if (task.isSuccessful && task.result != null) cont.resume(task.result)
            else cont.resumeWithException(task.exception ?: IllegalStateException("Kein Push-Token"))
        }
    }
}

private fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}

/** Android implementation: runtime permission (Android 13+) plus the registrar. */
class AndroidPushControl internal constructor(
    private val context: Context,
    private val ask: suspend () -> Boolean,
) : PushControl {
    private val registrar get() = PushRegistrar.current

    /** Bumped after enable/disable so that Compose reads the state again. */
    var version by mutableIntStateOf(0)
        private set
    private var registered by mutableStateOf(false)
    private var deniedAfterAsk by mutableStateOf(false)

    // Every Android device can show notifications. Without a push channel, enable() says so.
    override val supported: Boolean get() = true

    private val granted: Boolean
        get() = if (Build.VERSION.SDK_INT >= 33) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        } else NotificationManagerCompat.from(context).areNotificationsEnabled()

    override val enabled: Boolean get() = registered && granted

    override val permissionDenied: Boolean
        get() = when {
            granted -> false
            Build.VERSION.SDK_INT < 33 -> true
            else -> deniedAfterAsk
        }

    /** Reads the stored state; call before showing the card. */
    suspend fun load() {
        registered = registrar.isRegistered()
        if (Build.VERSION.SDK_INT >= 33 && !granted) {
            val activity = context.findActivity()
            // Asked before and no rationale any more: the system will not show the dialog again.
            val asked = AppContainer.prefs.bool(ASKED, false).first()
            deniedAfterAsk = asked && activity != null &&
                !ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.POST_NOTIFICATIONS)
        }
        version++
    }

    override suspend fun enable() {
        if (!registrar.available) throw IllegalStateException(NO_CHANNEL)
        if (!granted) {
            AppContainer.prefs.setBool(ASKED, true)
            if (!ask()) {
                load()
                throw IllegalStateException(NOT_ALLOWED)
            }
        }
        registrar.register()
        load()
    }

    override suspend fun disable() {
        registrar.unregister()
        load()
    }

    companion object {
        private const val ASKED = "pushAsked"
        const val NO_CHANNEL = "Push über Firebase ist in dieser App-Version nicht eingerichtet."
        const val NOT_ALLOWED = "Benachrichtigungen wurden nicht erlaubt. Das lässt sich in den Systemeinstellungen ändern."
    }
}

/** Remembers the push control of the screen with its permission launcher. */
@Composable
fun rememberPushControl(): AndroidPushControl {
    val context = LocalContext.current
    FcmRegistrar.appContext = context.applicationContext
    val waiting = remember { arrayOfNulls<CompletableDeferred<Boolean>>(1) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        waiting[0]?.complete(ok)
        waiting[0] = null
    }
    return remember(context) {
        AndroidPushControl(context) {
            if (Build.VERSION.SDK_INT < 33) {
                NotificationManagerCompat.from(context).areNotificationsEnabled()
            } else {
                val result = CompletableDeferred<Boolean>()
                waiting[0] = result
                launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
                result.await()
            }
        }
    }
}
