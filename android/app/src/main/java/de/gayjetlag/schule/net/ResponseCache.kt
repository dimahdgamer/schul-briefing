package de.gayjetlag.schule.net

import java.io.File
import java.security.MessageDigest

/**
 * Last good answer of every GET /api/... URL on disk, like the service worker (sw.js):
 * network first, and only when the network fails the stored answer is used.
 * Thread messages (/thread/...) and the guest pages are never stored.
 * Api uses it automatically; screens do not have to call it.
 */
class ResponseCache(private val dir: File) {

    init {
        dir.mkdirs()
    }

    /** True when answers for this API path (without "/api") may be stored. */
    fun cacheable(path: String): Boolean =
        !path.startsWith("/thread/") && !path.startsWith("/invite/") && !path.startsWith("/friend/")

    fun read(path: String): ByteArray? = file(path).takeIf { it.isFile }?.let { runCatching { it.readBytes() }.getOrNull() }

    /** Time of the stored answer in epoch milliseconds, or null when there is none. */
    fun storedAt(path: String): Long? = file(path).takeIf { it.isFile }?.lastModified()

    /** Stores an answer. at = its time in epoch milliseconds, null = now. */
    fun write(path: String, body: ByteArray, at: Long? = null) {
        if (!cacheable(path)) return
        runCatching {
            val target = file(path)
            val tmp = File(dir, target.name + ".tmp")
            tmp.writeBytes(body)
            if (at != null) tmp.setLastModified(at)
            tmp.renameTo(target)
        }
    }

    fun remove(path: String) {
        file(path).delete()
    }

    /** Removes all stored answers (on logout: the data belongs to one account). */
    fun clear() {
        dir.listFiles()?.forEach { it.delete() }
    }

    private fun file(path: String): File {
        val hash = MessageDigest.getInstance("SHA-256").digest(path.toByteArray())
            .joinToString("") { String.format(java.util.Locale.ROOT, "%02x", it) }
        return File(dir, "$hash.json")
    }
}
