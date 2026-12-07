package de.gayjetlag.schule.net

import de.gayjetlag.schule.net.dto.Me
import kotlinx.coroutines.runBlocking
import okhttp3.Cookie
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * Talks to a running server. Skipped unless SCHULE_SMOKE_URL is set, for example:
 * SCHULE_SMOKE_URL=http://localhost:8000 SCHULE_SMOKE_PASSWORD=test ./gradlew testDebugUnitTest
 */
class ServerSmokeTest {
    @get:Rule val tmp = TemporaryFolder()

    private class MemoryJar : ClearableCookieJar {
        val map = LinkedHashMap<String, Cookie>()
        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) = cookies.forEach { map[it.name] = it }
        override fun loadForRequest(url: HttpUrl) = map.values.toList()
        override fun clear() = map.clear()
    }

    @Test fun loginMeEventsLogout() = runBlocking {
        val base = System.getenv("SCHULE_SMOKE_URL")
        assumeTrue(!base.isNullOrEmpty())
        val jar = MemoryJar()
        val api = Api(base!!, OkHttpClient.Builder().cookieJar(jar).build(), ResponseCache(tmp.newFolder()), jar)

        assertEquals(false, api.get<Me>("/me").authenticated)
        val wrong = runCatching { api.login("definitely-wrong") }.exceptionOrNull() as ApiError
        assertTrue(wrong.status == 401 || wrong.status == 429)
        assertTrue(wrong.message.isNotEmpty())

        api.login(System.getenv("SCHULE_SMOKE_PASSWORD") ?: "test")
        assertTrue("session cookie", jar.map.containsKey("schule_session"))
        val me = api.get<Me>("/me")
        assertEquals(true, me.authenticated)
        assertEquals("owner", me.role)
        assertTrue(api.unseenEvents() >= 0)
        api.send("GET", "/overview")
        api.send("POST", "/events/seen")

        api.logout()
        assertTrue(jar.map.isEmpty())
        assertEquals(false, api.get<Me>("/me").authenticated)
    }
}
