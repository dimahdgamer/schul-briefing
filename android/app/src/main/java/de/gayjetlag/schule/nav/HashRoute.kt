package de.gayjetlag.schule.nav

import java.net.URLDecoder
import java.net.URLEncoder

/** The screens of the app (app.js ROUTES plus login). key = name in the hash. */
enum class Route(val key: String, val title: String) {
    Heute("heute", "Heute"),
    Woche("woche", "Woche"),
    Aufgaben("aufgaben", "Aufgaben"),
    Moodle("moodle", "Moodle"),
    Post("post", "Post"),
    Verlauf("verlauf", "Verlauf"),
    Einstellungen("einstellungen", "Einstellungen"),
    Login("login", "Anmelden");

    companion object {
        fun of(key: String): Route? = entries.firstOrNull { it.key == key }
    }
}

/**
 * A web hash route like "#/moodle?course=1&assign=2": name plus query parameters.
 * Parse with HashRoute.parse(), turn back into a string with .hash.
 */
data class HashRoute(val name: String, val params: Map<String, String> = emptyMap()) {

    /** The known screen, or null for an unknown name (the app then shows Heute). */
    val route: Route? get() = Route.of(name)

    operator fun get(key: String): String? = params[key]

    /** "#/name?k=v" (parameters in insertion order, empty values dropped). */
    val hash: String get() = "#/$name$queryString"

    /** "?k=v&..." or "". */
    val queryString: String
        get() {
            val parts = params.filter { it.value.isNotEmpty() }.map { (k, v) -> enc(k) + "=" + enc(v) }
            return if (parts.isEmpty()) "" else "?" + parts.joinToString("&")
        }

    /** Copy with changed parameters; a null value removes the key. */
    fun with(vararg changes: Pair<String, String?>): HashRoute {
        val p = LinkedHashMap(params)
        changes.forEach { (k, v) -> if (v.isNullOrEmpty()) p.remove(k) else p[k] = v }
        return copy(params = p)
    }

    override fun toString(): String = hash

    companion object {
        const val DEFAULT = "heute"

        /**
         * Parses "/#/heute?date=2026-12-07", "#/post?thread=abc", "#heute", "heute?x=1",
         * a full URL with a hash, or "/" (= heute). Like app.js parseHash().
         */
        fun parse(input: String?): HashRoute {
            var s = input?.trim().orEmpty()
            val hashAt = s.indexOf('#')
            s = when {
                hashAt >= 0 -> s.substring(hashAt + 1)
                s.startsWith("/") -> s.removePrefix("/")
                else -> s
            }
            s = s.removePrefix("/")
            val path = s.substringBefore('?')
            val qs = if ('?' in s) s.substringAfter('?') else ""
            return HashRoute(path.ifEmpty { DEFAULT }, parseQuery(qs))
        }

        /** URLSearchParams-like parsing: "+" is a space, later keys win. */
        fun parseQuery(qs: String): Map<String, String> {
            val out = LinkedHashMap<String, String>()
            qs.split('&').filter { it.isNotEmpty() }.forEach { part ->
                val k = part.substringBefore('=')
                val v = if ('=' in part) part.substringAfter('=') else ""
                out[dec(k)] = dec(v)
            }
            return out
        }

        private fun enc(s: String) = URLEncoder.encode(s, Charsets.UTF_8)
        private fun dec(s: String) = runCatching { URLDecoder.decode(s, Charsets.UTF_8) }.getOrDefault(s)
    }
}
