package de.gayjetlag.schule.files

import android.content.ActivityNotFoundException
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import de.gayjetlag.schule.AppContainer
import de.gayjetlag.schule.net.ApiError
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.IOException
import java.net.URLDecoder

/**
 * Authenticated downloads of server files (Moodle files, message attachments).
 * Paths are API paths without "/api", for example "/moodle/files/12/abc...".
 */
object FileOpener {

    /** A downloaded file in the app cache. */
    data class Downloaded(val file: File, val name: String, val mime: String)

    /**
     * Downloads the file into the cache and opens it with a viewer app (ACTION_VIEW via FileProvider).
     * Returns false when no app can open it. Throws ApiError on HTTP or network errors.
     */
    suspend fun view(context: Context, path: String, fallbackName: String = "Datei"): Boolean {
        val d = download(context, path, fallbackName)
        val uri = FileProvider.getUriForFile(context, authority(context), d.file)
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, d.mime)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(Intent.createChooser(intent, d.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        } catch (_: ActivityNotFoundException) {
            false
        }
    }

    /** Shares a downloaded file with the Android share sheet. */
    suspend fun share(context: Context, path: String, fallbackName: String = "Datei") {
        val d = download(context, path, fallbackName)
        val uri = FileProvider.getUriForFile(context, authority(context), d.file)
        val intent = Intent(Intent.ACTION_SEND).setType(d.mime).putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(Intent.createChooser(intent, d.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /**
     * Saves the file into the public Downloads folder (MediaStore, no permission needed).
     * Returns the file name that was used.
     */
    suspend fun saveToDownloads(context: Context, path: String, fallbackName: String = "Datei"): String {
        val api = AppContainer.api
        val request = Request.Builder().url(api.url(path)).get().build()
        val response = api.execute(request, path)
        return response.use { res ->
            val name = fileName(res, fallbackName)
            val mime = mimeOf(res, name)
            withContext(Dispatchers.IO) {
                val resolver = context.contentResolver
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, name)
                    put(MediaStore.Downloads.MIME_TYPE, mime)
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: throw ApiError(0, "Die Datei ließ sich nicht speichern.")
                try {
                    resolver.openOutputStream(uri)!!.use { out -> res.body!!.byteStream().use { it.copyTo(out) } }
                    values.clear()
                    values.put(MediaStore.Downloads.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                } catch (e: IOException) {
                    resolver.delete(uri, null, null)
                    throw ApiError.offline()
                }
            }
            name
        }
    }

    /** Downloads into cacheDir/files/ with the session cookie. */
    suspend fun download(context: Context, path: String, fallbackName: String = "Datei"): Downloaded {
        val api = AppContainer.api
        val request = Request.Builder().url(api.url(path)).get().build()
        val response = api.execute(request, path)
        return response.use { res ->
            val name = fileName(res, fallbackName)
            val mime = mimeOf(res, name)
            withContext(Dispatchers.IO) {
                val dir = File(context.cacheDir, "files").apply { mkdirs() }
                val file = File(dir, safe(name))
                try {
                    file.outputStream().use { out -> res.body!!.byteStream().use { it.copyTo(out) } }
                } catch (e: IOException) {
                    file.delete()
                    throw ApiError.offline()
                }
                Downloaded(file, name, mime)
            }
        }
    }

    /** Opens a content:// or file Uri that is already on the device. */
    fun openUri(context: Context, uri: Uri, mime: String?): Boolean = try {
        context.startActivity(
            Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime ?: "*/*")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        true
    } catch (_: ActivityNotFoundException) {
        false
    }

    fun authority(context: Context) = "${context.packageName}.files"

    /** File name from Content-Disposition (filename*=UTF-8''... first, then filename="..."). */
    fun fileName(res: Response, fallback: String): String {
        val cd = res.header("Content-Disposition").orEmpty()
        Regex("""filename\*=UTF-8''([^;]+)""", RegexOption.IGNORE_CASE).find(cd)?.let {
            return URLDecoder.decode(it.groupValues[1].replace("+", "%2B"), "UTF-8")
        }
        Regex("""filename="?([^";]+)"?""", RegexOption.IGNORE_CASE).find(cd)?.let { return it.groupValues[1] }
        return fallback
    }

    private fun mimeOf(res: Response, name: String): String {
        val header = res.header("Content-Type")?.substringBefore(';')?.trim()
        if (!header.isNullOrEmpty() && header != "application/octet-stream") return header
        val ext = name.substringAfterLast('.', "").lowercase()
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
    }

    private fun safe(name: String) = name.replace(Regex("""[/\\:*?"<>|\u0000]"""), "_").take(120).ifBlank { "Datei" }
}
