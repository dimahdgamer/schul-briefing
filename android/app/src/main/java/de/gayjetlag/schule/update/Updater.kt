package de.gayjetlag.schule.update

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import androidx.core.content.FileProvider
import de.gayjetlag.schule.AppContainer
import de.gayjetlag.schule.BuildConfig
import de.gayjetlag.schule.files.FileOpener
import de.gayjetlag.schule.net.ApiError
import de.gayjetlag.schule.net.ApiJson
import de.gayjetlag.schule.net.await
import de.gayjetlag.schule.ui.components.confirm
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/** GET /api/app/version: the newest APK on the server (backend/app/apk.py). */
@Serializable
data class AppVersion(
    val versionCode: Int,
    val versionName: String = "",
    val notes: String = "",
    val size: Long = 0,
    val sha256: String = "",
    val url: String,
)

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val version: AppVersion) : UpdateState
    data class Downloading(val version: AppVersion, val percent: Int) : UpdateState
    /** The APK is downloaded, but Android must first permit this app to install apps. */
    data class NeedsPermission(val version: AppVersion) : UpdateState
    data class Failed(val message: String) : UpdateState
}

/**
 * In-app update without Play Store: the server holds the newest APK, this object finds, downloads
 * and opens it. Android then shows its own install dialog. The new APK must have the same signing key.
 */
object Updater {
    private const val CHECK_EVERY_MS = 6 * 60 * 60 * 1000L
    private const val SKIPPED = "updateSkipped"

    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    private var lastCheck = 0L
    private var pending: File? = null

    private fun apkFile(context: Context) = File(File(context.cacheDir, "update").apply { mkdirs() }, "schule.apk")

    /** Asks the server for the newest version. Returns it only when it is newer than this app. */
    suspend fun check(): AppVersion? {
        _state.value = UpdateState.Checking
        lastCheck = SystemClock.elapsedRealtime()
        return try {
            val version = fetchVersion()
            if (version != null && version.versionCode > BuildConfig.VERSION_CODE) {
                _state.value = UpdateState.Available(version)
                version
            } else {
                _state.value = UpdateState.UpToDate
                null
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.value = UpdateState.Failed(e.message?.takeIf { it.isNotEmpty() } ?: "Prüfen fehlgeschlagen.")
            null
        }
    }

    /**
     * Automatic check at start and when the app comes back, at most every 6 hours. Offers a new version
     * once; after "Später" it asks again only for a still newer version (Einstellungen always shows it).
     */
    suspend fun checkAndOffer(context: Context) {
        val busy = _state.value is UpdateState.Downloading || _state.value is UpdateState.Checking
        if (busy || SystemClock.elapsedRealtime() - lastCheck < CHECK_EVERY_MS && lastCheck != 0L) return
        val version = check() ?: return
        val skipped = AppContainer.prefs.string(SKIPPED).first()?.toIntOrNull() ?: 0
        if (version.versionCode <= skipped) return
        val notes = version.notes.takeIf { it.isNotBlank() }?.let { "\n\n$it" }.orEmpty()
        if (confirm("Version ${version.versionName} ist da.$notes", okLabel = "Installieren", cancelLabel = "Später")) {
            install(context, version)
        } else {
            AppContainer.prefs.setString(SKIPPED, version.versionCode.toString())
        }
    }

    /** Downloads the APK (with progress and SHA-256 check) and opens the Android installer. */
    suspend fun install(context: Context, version: AppVersion) {
        if (_state.value is UpdateState.Downloading) return
        val app = context.applicationContext
        try {
            val file = download(app, version)
            pending = file
            openInstaller(app, version, file)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.value = UpdateState.Failed(e.message?.takeIf { it.isNotEmpty() } ?: "Download fehlgeschlagen.")
        }
    }

    /** Call when the app comes back: after the user permitted installs in the settings, continue. */
    fun resume(context: Context) {
        val current = _state.value as? UpdateState.NeedsPermission ?: return
        val file = pending ?: return
        if (file.exists() && context.packageManager.canRequestPackageInstalls()) {
            openInstaller(context.applicationContext, current.version, file)
        }
    }

    private fun openInstaller(context: Context, version: AppVersion, file: File) {
        if (!context.packageManager.canRequestPackageInstalls()) {
            _state.value = UpdateState.NeedsPermission(version)
            val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                context.startActivity(intent)
            } catch (_: ActivityNotFoundException) {
                _state.value = UpdateState.Failed("Bitte in den Android-Einstellungen erlauben, dass Schule Apps installiert.")
            }
            return
        }
        val uri = FileProvider.getUriForFile(context, FileOpener.authority(context), file)
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        _state.value = UpdateState.Available(version)
        try {
            context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            _state.value = UpdateState.Failed("Kein Installer gefunden.")
        }
    }

    private suspend fun fetchVersion(): AppVersion? {
        val api = AppContainer.api
        val request = Request.Builder().url(api.url("/app/version")).get().build()
        val response = try {
            api.client.newCall(request).await()
        } catch (e: IOException) {
            throw ApiError.offline()
        }
        return response.use { res ->
            when {
                res.code == 404 -> null
                !res.isSuccessful -> throw ApiError(res.code, ApiError.messageFor(res.code, null))
                else -> withContext(Dispatchers.IO) { ApiJson.decodeFromString<AppVersion>(res.body!!.string()) }
            }
        }
    }

    private suspend fun download(context: Context, version: AppVersion): File {
        val api = AppContainer.api
        _state.value = UpdateState.Downloading(version, 0)
        val request = Request.Builder().url(api.baseUrl + version.url).get().build()
        val response = try {
            api.client.newCall(request).await()
        } catch (e: IOException) {
            throw ApiError.offline()
        }
        return response.use { res ->
            if (!res.isSuccessful) throw ApiError(res.code, ApiError.messageFor(res.code, null))
            val body = res.body ?: throw ApiError(0, "Leere Antwort vom Server.")
            val total = body.contentLength().takeIf { it > 0 } ?: version.size
            val file = apkFile(context)
            withContext(Dispatchers.IO) {
                val digest = MessageDigest.getInstance("SHA-256")
                try {
                    file.outputStream().use { out ->
                        body.byteStream().use { input ->
                            val buffer = ByteArray(64 * 1024)
                            var done = 0L
                            var shown = -1
                            while (true) {
                                val n = input.read(buffer)
                                if (n < 0) break
                                out.write(buffer, 0, n)
                                digest.update(buffer, 0, n)
                                done += n
                                val percent = if (total > 0) (done * 100 / total).toInt().coerceIn(0, 100) else 0
                                if (percent != shown) {
                                    shown = percent
                                    _state.value = UpdateState.Downloading(version, percent)
                                }
                            }
                        }
                    }
                } catch (e: IOException) {
                    file.delete()
                    throw ApiError.offline()
                }
                val hash = digest.digest().joinToString("") { "%02x".format(it) }
                if (version.sha256.isNotEmpty() && !hash.equals(version.sha256, ignoreCase = true)) {
                    file.delete()
                    throw ApiError(0, "Die heruntergeladene Datei ist beschädigt. Bitte noch einmal versuchen.")
                }
            }
            file
        }
    }
}
