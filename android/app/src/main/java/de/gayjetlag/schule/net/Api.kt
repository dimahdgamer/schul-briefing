package de.gayjetlag.schule.net

import de.gayjetlag.schule.net.dto.EventsPage
import de.gayjetlag.schule.net.dto.Me
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** JSON settings for all DTOs. */
val ApiJson = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
    explicitNulls = false
    isLenient = true
}

/**
 * Client for the server's /api, a port of frontend/js/api.js.
 *
 * Paths are given without "/api", as on the web: api.get<Me>("/me").
 * Errors are ApiError with the same German texts. A 401 (except on /login) also emits [unauthorized].
 * GET answers go through [ResponseCache]: when the network fails, the last good answer comes back.
 */
class Api(
    val baseUrl: String,
    val client: OkHttpClient,
    val cache: ResponseCache,
    val cookies: ClearableCookieJar,
) {
    val json: Json = ApiJson

    private val _unauthorized = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** Emits when the server answers 401: the session is gone, the app shows Login. */
    val unauthorized: SharedFlow<Unit> = _unauthorized.asSharedFlow()

    private val _offline = MutableStateFlow(false)

    /** True after a GET failed for lack of network (an answer from the cache was used, or none). */
    val offline: StateFlow<Boolean> = _offline.asStateFlow()

    /** Full URL for an API path, for images (Coil) and downloads: url("/thread/1/file/2/3"). */
    fun url(path: String): String = "$baseUrl/api$path"

    // ── Typed calls ──────────────────────────────────────────────────

    /**
     * Decoded GET answers in memory (path and type), so that [cached] needs no file and no JSON work.
     * A screen that opens reads it on the main thread; this keeps the first frame of a transition short.
     */
    @PublishedApi
    internal val memory = android.util.LruCache<String, Any>(48)

    @PublishedApi
    internal fun memoryKey(path: String, type: String?): String = "$type $path"

    suspend inline fun <reified T> get(path: String): T {
        val element = send("GET", path)
        // Decoding a large answer takes some ms: not on the main thread.
        val value: T = withContext(Dispatchers.Default) { decode<T>(element) }
        if (value != null && cache.cacheable(path)) memory.put(memoryKey(path, T::class.qualifiedName), value)
        return value
    }

    suspend inline fun <reified T> post(path: String, body: JsonElement? = null): T = decode(send("POST", path, body))

    suspend inline fun <reified T> put(path: String, body: JsonElement? = null): T = decode(send("PUT", path, body))

    suspend inline fun <reified T> delete(path: String, body: JsonElement? = null): T = decode(send("DELETE", path, body))

    /** The last stored GET answer for this path, without network. Null when there is none. */
    inline fun <reified T> cached(path: String): T? {
        val key = memoryKey(path, T::class.qualifiedName)
        (memory.get(key) as? T)?.let { return it }
        val value = cache.read(path)?.let { runCatching { json.decodeFromString<T>(it.decodeToString()) }.getOrNull() }
        if (value != null) memory.put(key, value)
        return value
    }

    /**
     * Loads a GET answer into the cache in the background, so that a later screen shows it at once.
     * Does nothing when the stored answer is younger than [maxAgeMs]. Errors are ignored.
     */
    suspend inline fun <reified T> prefetch(path: String, maxAgeMs: Long = 60_000L) {
        val at = cachedAt(path)
        if (at != null && System.currentTimeMillis() - at < maxAgeMs) return
        try {
            get<T>(path)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
    }

    /**
     * Replaces the stored GET answer for this path, for example after a change that the server confirmed.
     * keepTime: the answer keeps its age, because only a part of it is new.
     */
    inline fun <reified T> storeCached(path: String, value: T, keepTime: Boolean = false) {
        if (value != null) memory.put(memoryKey(path, T::class.qualifiedName), value)
        val at = if (keepTime) cachedAt(path) else null
        cache.write(path, json.encodeToString(value).toByteArray(), at)
    }

    /** Time of the last stored GET answer for this path in epoch milliseconds, or null. */
    fun cachedAt(path: String): Long? = cache.storedAt(path)

    /** Encodes a @Serializable object as a request body. */
    inline fun <reified B> encode(value: B): JsonElement = json.encodeToJsonElement(value)

    @PublishedApi
    internal inline fun <reified T> decode(element: JsonElement): T = json.decodeFromJsonElement(element)

    // ── Untyped core ─────────────────────────────────────────────────

    /**
     * Sends a request and returns the parsed JSON, or JsonNull when the answer is not JSON.
     * A JSON body sets Content-Type application/json. POST, PUT and DELETE without a body send an empty body.
     */
    suspend fun send(method: String, path: String, body: JsonElement? = null): JsonElement {
        val requestBody: RequestBody? = when {
            body != null -> body.toString().toRequestBody(JSON_TYPE)
            method == "GET" -> null
            else -> ByteArray(0).toRequestBody(null)
        }
        val request = Request.Builder().url(url(path)).method(method, requestBody).build()
        val useCache = method == "GET" && cache.cacheable(path)

        // Network first; only a network failure falls back to the stored answer (never an HTTP error).
        val fetched: Pair<Response, ByteArray>? = try {
            val res = client.newCall(request).await()
            try {
                res to withContext(Dispatchers.IO) { res.body?.bytes() ?: ByteArray(0) }
            } finally {
                // close() can read the rest of the body: never on the main thread, also after a cancellation.
                withContext(NonCancellable + Dispatchers.IO) { res.close() }
            }
        } catch (e: IOException) {
            null
        }
        if (fetched == null) {
            _offline.value = true
            val stored = if (useCache) withContext(Dispatchers.IO) { cache.read(path) } else null
            return stored?.let { withContext(Dispatchers.Default) { parse(it) } } ?: throw ApiError.offline()
        }
        val (res, bytes) = fetched
        val isJson = res.header("Content-Type").orEmpty().contains("application/json")
        val data: JsonElement = if (isJson) withContext(Dispatchers.Default) { parse(bytes) } else JsonNull
        check(res.code, path, data)
        if (method == "GET") _offline.value = false
        if (useCache && isJson) withContext(Dispatchers.IO) { cache.write(path, bytes) }
        return data
    }

    /**
     * Runs a prepared request (downloads, uploads) with the same error rules, without the cache.
     * The caller must close the returned response.
     */
    suspend fun execute(request: Request, path: String): Response {
        val response = try {
            client.newCall(request).await()
        } catch (e: IOException) {
            throw ApiError.offline()
        }
        if (!response.isSuccessful) {
            response.use { res ->
                val isJson = res.header("Content-Type").orEmpty().contains("application/json")
                val data = if (isJson) runCatching { parse(res.body!!.bytes()) }.getOrDefault(JsonNull) else JsonNull
                check(res.code, path, data)
            }
        }
        return response
    }

    /** Applies the api.js rules for 401 and non-2xx answers. */
    @PublishedApi
    internal fun check(code: Int, path: String, data: JsonElement) {
        if (code == 401 && path != "/login") {
            _unauthorized.tryEmit(Unit)
            throw ApiError(401, ApiError.NOT_LOGGED_IN)
        }
        if (code !in 200..299) {
            val detail = detailOf(data)
            throw ApiError(code, ApiError.messageFor(code, detail), detail)
        }
    }

    private fun parse(bytes: ByteArray): JsonElement =
        if (bytes.isEmpty()) JsonNull else runCatching { json.parseToJsonElement(bytes.decodeToString()) }.getOrDefault(JsonNull)

    private fun detailOf(data: JsonElement): String? {
        val detail = (data as? JsonObject)?.get("detail") ?: return null
        return when (detail) {
            is JsonPrimitive -> detail.contentOrNull
            // FastAPI validation errors: a list of {msg}
            is JsonArray -> detail.firstOrNull()?.let { runCatching { it.jsonObject["msg"]?.jsonPrimitive?.contentOrNull }.getOrNull() }
            else -> null
        }?.takeIf { it.isNotEmpty() }
    }

    // ── Shared calls ─────────────────────────────────────────────────

    /** GET /me. Offline or on error the app assumes "logged in" and shows the stored state (app.js:177). */
    suspend fun me(): Me = try {
        get<Me>("/me")
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Me(authenticated = true)
    }

    /** POST /login. Throws ApiError with the server's text on a wrong password. */
    suspend fun login(password: String) {
        send("POST", "/login", body("password" to password))
    }

    /** POST /logout (errors ignored), then forget cookie and cached answers. */
    suspend fun logout() {
        try {
            send("POST", "/logout")
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
        clearSession()
    }

    /** Forgets the session cookie and all cached answers. */
    fun clearSession() {
        cookies.clear()
        cache.clear()
        memory.evictAll()
    }

    /** Number of unseen history events for the bell badge (GET /events?limit=1). */
    suspend fun unseenEvents(): Int = get<EventsPage>("/events?limit=1").unseen

    companion object {
        val JSON_TYPE = "application/json".toMediaType()
    }
}

/** Builds a JSON body: body("done" to true, "weekdays" to listOf(0, 3)). */
fun body(vararg pairs: Pair<String, Any?>): JsonObject = JsonObject(pairs.associate { (k, v) -> k to toJson(v) })

/** Converts plain Kotlin values (String, Number, Boolean, null, List, Map, JsonElement) to JSON. */
fun toJson(value: Any?): JsonElement = when (value) {
    null -> JsonNull
    is JsonElement -> value
    is String -> JsonPrimitive(value)
    is Number -> JsonPrimitive(value)
    is Boolean -> JsonPrimitive(value)
    is Map<*, *> -> JsonObject(value.entries.associate { (k, v) -> k.toString() to toJson(v) })
    is Iterable<*> -> JsonArray(value.map { toJson(it) })
    is Array<*> -> JsonArray(value.map { toJson(it) })
    else -> JsonPrimitive(value.toString())
}

/** Runs an OkHttp call without blocking a thread; cancels it when the coroutine is cancelled. */
suspend fun Call.await(): Response = suspendCancellableCoroutine { cont ->
    enqueue(object : Callback {
        override fun onResponse(call: Call, response: Response) {
            // Cancelled at the same moment: this handler runs on the main thread, where close() must not use the network.
            cont.resume(response) { Dispatchers.IO.dispatch(EmptyCoroutineContext) { runCatching { response.close() } } }
        }

        override fun onFailure(call: Call, e: IOException) {
            if (!cont.isCancelled) cont.resumeWithException(e)
        }
    })
    cont.invokeOnCancellation { runCatching { cancel() } }
}
