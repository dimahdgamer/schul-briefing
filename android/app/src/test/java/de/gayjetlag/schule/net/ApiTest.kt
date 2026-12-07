package de.gayjetlag.schule.net

import de.gayjetlag.schule.net.dto.Me
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Cookie
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ApiTest {
    @get:Rule val tmp = TemporaryFolder()

    private lateinit var server: MockWebServer
    private lateinit var api: Api

    private class MemoryJar : ClearableCookieJar {
        val cookies = mutableListOf<Cookie>()
        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) { this.cookies += cookies }
        override fun loadForRequest(url: HttpUrl) = cookies.toList()
        override fun clear() = cookies.clear()
    }

    @Before fun setUp() {
        server = MockWebServer()
        server.start()
        val jar = MemoryJar()
        api = Api(server.url("/").toString().trimEnd('/'), OkHttpClient.Builder().cookieJar(jar).build(), ResponseCache(tmp.newFolder("cache")), jar)
    }

    @After fun tearDown() {
        server.shutdown()
    }

    private fun json(code: Int, body: String) =
        MockResponse().setResponseCode(code).setHeader("Content-Type", "application/json").setBody(body)

    private suspend fun expectError(block: suspend () -> Unit): ApiError {
        try {
            block()
        } catch (e: ApiError) {
            return e
        }
        fail("no ApiError")
        throw IllegalStateException()
    }

    @Test fun typedGetAndJsonBody() = runBlocking {
        server.enqueue(json(200, """{"authenticated":true,"role":"friend","extra":1}"""))
        val me = api.get<Me>("/me")
        assertEquals(true, me.authenticated)
        assertEquals("friend", me.role)
        assertEquals("/api/me", server.takeRequest().path)

        server.enqueue(json(200, """{"ok":true}"""))
        api.post<kotlinx.serialization.json.JsonElement>("/homework/1", body("done" to true))
        val req = server.takeRequest()
        assertEquals("POST", req.method)
        assertTrue(req.getHeader("Content-Type")!!.startsWith("application/json"))
        assertEquals("""{"done":true}""", req.body.readUtf8())
    }

    @Test fun bodylessPostSendsEmptyBody() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(200).setBody("ok"))
        val result = api.send("POST", "/sync")
        assertEquals(JsonNull, result)
        val req = server.takeRequest()
        assertEquals("0", req.getHeader("Content-Length"))
    }

    @Test fun errorMessages() = runBlocking {
        server.enqueue(json(400, """{"detail":"Ungültiges Datum"}"""))
        assertEquals("Ungültiges Datum", expectError { api.send("GET", "/overview?date=x") }.message)
        server.enqueue(MockResponse().setResponseCode(502).setBody("<html>bad gateway</html>"))
        assertEquals("Der Server antwortet gerade nicht (502). Bitte gleich noch einmal versuchen.", expectError { api.send("GET", "/a") }.message)
        server.enqueue(MockResponse().setResponseCode(404).setBody("nope"))
        val e = expectError { api.send("GET", "/b") }
        assertEquals("Fehler 404", e.message)
        assertEquals(404, e.status)
    }

    @Test fun unauthorizedEmitsExceptOnLogin() = runBlocking {
        val got = async { kotlinx.coroutines.withTimeoutOrNull(2000) { api.unauthorized.first() } }
        kotlinx.coroutines.yield()
        server.enqueue(json(401, """{"detail":"x"}"""))
        assertEquals("Nicht angemeldet", expectError { api.send("GET", "/overview") }.message)
        assertEquals(Unit, got.await())

        server.enqueue(json(401, """{"detail":"Falsches Passwort"}"""))
        assertEquals("Falsches Passwort", expectError { api.login("x") }.message)
    }

    @Test fun cacheServesLastAnswerWhenOffline() = runBlocking {
        server.enqueue(json(200, """{"value":1}"""))
        assertEquals("1", api.send("GET", "/overview").let { (it as kotlinx.serialization.json.JsonObject)["value"]!!.jsonPrimitive.content })
        server.enqueue(json(200, """{"secret":1}"""))
        api.send("GET", "/thread/abc")
        server.shutdown()
        val cached = api.send("GET", "/overview")
        assertEquals("1", (cached as kotlinx.serialization.json.JsonObject)["value"]!!.jsonPrimitive.content)
        assertTrue(api.offline.value)
        assertEquals(ApiError.NO_CONNECTION, expectError { api.send("GET", "/thread/abc") }.message)
        assertEquals(ApiError.NO_CONNECTION, expectError { api.send("GET", "/never") }.message)
        // me() falls back to "logged in" when offline
        assertEquals(true, api.me().authenticated)
    }

    @Test fun httpErrorIsNotHiddenByCache() = runBlocking {
        server.enqueue(json(200, """{"value":1}"""))
        api.send("GET", "/overview")
        server.enqueue(json(500, """{"detail":"kaputt"}"""))
        assertEquals("kaputt", expectError { api.send("GET", "/overview") }.message)
    }
}

