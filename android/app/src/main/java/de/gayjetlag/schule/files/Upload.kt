package de.gayjetlag.schule.files

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import de.gayjetlag.schule.AppContainer
import de.gayjetlag.schule.net.ApiError
import de.gayjetlag.schule.net.await
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.Request
import okhttp3.RequestBody
import okio.BufferedSink
import okio.source
import java.util.concurrent.TimeUnit

/**
 * Uploads a picked file (content:// Uri from the system picker) as the raw request body,
 * like the web's fetch(url, {method: "POST", body: file}). No multipart.
 */
object Upload {

    /** Name and size of a picked file. size is -1 when unknown. */
    data class Picked(val uri: Uri, val name: String, val size: Long, val mime: String?)

    fun describe(context: Context, uri: Uri): Picked {
        var name = uri.lastPathSegment ?: "Datei"
        var size = -1L
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
            ?.use { c ->
                if (c.moveToFirst()) {
                    c.getColumnIndex(OpenableColumns.DISPLAY_NAME).takeIf { it >= 0 }?.let { c.getString(it) }?.let { name = it }
                    c.getColumnIndex(OpenableColumns.SIZE).takeIf { it >= 0 && !c.isNull(it) }?.let { size = c.getLong(it) }
                }
            }
        return Picked(uri, name, size, context.contentResolver.getType(uri))
    }

    /**
     * POSTs the file to an API path (with query, for example "/moodle/assign/1/2/upload?name=a.pdf&draft=0").
     * Returns the parsed JSON answer. Throws ApiError: check status 413 for "too big".
     * onProgress gets (bytes sent, total or -1).
     */
    suspend fun post(
        context: Context,
        path: String,
        uri: Uri,
        onProgress: ((Long, Long) -> Unit)? = null,
    ): JsonElement {
        val api = AppContainer.api
        val picked = describe(context, uri)
        val body = UriBody(context, picked, onProgress)
        // Large files (up to 95 MB): no write or call timeout
        val client = api.client.newBuilder()
            .writeTimeout(0, TimeUnit.MILLISECONDS)
            .readTimeout(5, TimeUnit.MINUTES)
            .callTimeout(0, TimeUnit.MILLISECONDS)
            .build()
        val request = Request.Builder().url(api.url(path)).post(body).build()
        val response = try {
            client.newCall(request).await()
        } catch (e: java.io.IOException) {
            throw ApiError.offline()
        }
        return response.use { res ->
            val bytes = withContext(Dispatchers.IO) { res.body?.bytes() ?: ByteArray(0) }
            val data = if (res.header("Content-Type").orEmpty().contains("application/json"))
                runCatching { api.json.parseToJsonElement(bytes.decodeToString()) }.getOrDefault(JsonNull) else JsonNull
            api.check(res.code, path, data)
            data
        }
    }

    private class UriBody(
        private val context: Context,
        private val picked: Picked,
        private val onProgress: ((Long, Long) -> Unit)?,
    ) : RequestBody() {
        override fun contentType(): MediaType? = (picked.mime ?: "application/octet-stream").toMediaTypeOrNull()
        override fun contentLength(): Long = picked.size

        override fun writeTo(sink: BufferedSink) {
            val input = context.contentResolver.openInputStream(picked.uri) ?: throw java.io.IOException("cannot open file")
            input.source().use { source ->
                var sent = 0L
                val buffer = okio.Buffer()
                while (true) {
                    val read = source.read(buffer, 64 * 1024)
                    if (read == -1L) break
                    sink.write(buffer, read)
                    sent += read
                    onProgress?.invoke(sent, picked.size)
                }
            }
        }
    }
}
