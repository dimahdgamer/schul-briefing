package de.gayjetlag.schule.net

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKeys
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl

/**
 * Cookie jar that keeps cookies across app starts, encrypted with the Android keystore.
 * Every Set-Cookie (the session slides on each answer) replaces the stored value.
 */
/** Cookie jar that can forget everything (logout). */
interface ClearableCookieJar : CookieJar {
    fun clear()
}

class PersistentCookieJar(context: Context) : ClearableCookieJar {

    @Serializable
    private data class Stored(
        val name: String,
        val value: String,
        val expiresAt: Long,
        val domain: String,
        val path: String,
        val secure: Boolean,
        val httpOnly: Boolean,
        val hostOnly: Boolean,
        val persistent: Boolean,
    )

    private val prefs: SharedPreferences = openPrefs(context.applicationContext)
    private val json = Json { ignoreUnknownKeys = true }
    private val cookies = LinkedHashMap<String, Cookie>()

    init {
        val now = System.currentTimeMillis()
        prefs.all.forEach { (key, raw) ->
            val cookie = runCatching { json.decodeFromString<Stored>(raw as String).toCookie() }.getOrNull()
            if (cookie == null || cookie.expiresAt < now) prefs.edit().remove(key).apply()
            else cookies[key] = cookie
        }
    }

    @Synchronized
    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        val edit = prefs.edit()
        val now = System.currentTimeMillis()
        for (cookie in cookies) {
            val key = keyOf(cookie)
            if (cookie.expiresAt < now) {
                this.cookies.remove(key)
                edit.remove(key)
            } else {
                this.cookies[key] = cookie
                edit.putString(key, json.encodeToString(cookie.toStored()))
            }
        }
        edit.apply()
    }

    @Synchronized
    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val now = System.currentTimeMillis()
        val expired = cookies.filterValues { it.expiresAt < now }.keys
        if (expired.isNotEmpty()) {
            val edit = prefs.edit()
            expired.forEach { cookies.remove(it); edit.remove(it) }
            edit.apply()
        }
        return cookies.values.filter { it.matches(url) }
    }

    /** True when a cookie for this host exists (does not prove that the session is valid). */
    @Synchronized
    fun hasCookies(): Boolean = cookies.isNotEmpty()

    @Synchronized
    override fun clear() {
        cookies.clear()
        prefs.edit().clear().commit()
    }

    private fun keyOf(c: Cookie) = "${c.name}|${c.domain}|${c.path}"

    private fun Cookie.toStored() =
        Stored(name, value, expiresAt, domain, path, secure, httpOnly, hostOnly, persistent)

    private fun Stored.toCookie(): Cookie = Cookie.Builder()
        .name(name)
        .value(value)
        .expiresAt(expiresAt)
        .path(path)
        .apply { if (hostOnly) hostOnlyDomain(domain) else domain(domain) }
        .apply { if (secure) secure() }
        .apply { if (httpOnly) httpOnly() }
        .build()

    private companion object {
        const val FILE = "cookies"

        fun openPrefs(context: Context): SharedPreferences = try {
            create(context)
        } catch (e: Exception) {
            // The keystore key can be lost (for example after a restore). Start again without cookies.
            Log.w("Schule", "Cookie store broken, reset", e)
            context.deleteSharedPreferences(FILE)
            runCatching { create(context) }.getOrElse { context.getSharedPreferences("${FILE}_plain", Context.MODE_PRIVATE) }
        }

        fun create(context: Context): SharedPreferences {
            val key = MasterKeys.getOrCreate(MasterKeys.AES256_GCM_SPEC)
            return EncryptedSharedPreferences.create(
                FILE, key, context,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
            )
        }
    }
}
