package de.gayjetlag.schule.nav

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HashRouteTest {
    @Test fun parsesWebForms() {
        assertEquals(HashRoute("heute", mapOf("date" to "2026-12-07")), HashRoute.parse("/#/heute?date=2026-12-07"))
        assertEquals(HashRoute("post", mapOf("thread" to "abc")), HashRoute.parse("#/post?thread=abc"))
        assertEquals(HashRoute("moodle", mapOf("course" to "1", "assign" to "2")), HashRoute.parse("/#/moodle?course=1&assign=2"))
        assertEquals(HashRoute("aufgaben", mapOf("tab" to "klausuren")), HashRoute.parse("/#/aufgaben?tab=klausuren"))
        assertEquals(HashRoute("verlauf"), HashRoute.parse("#verlauf"))
        assertEquals(HashRoute("woche"), HashRoute.parse("woche"))
        assertEquals(HashRoute("heute"), HashRoute.parse("/"))
        assertEquals(HashRoute("heute"), HashRoute.parse(""))
        assertEquals(HashRoute("heute"), HashRoute.parse(null))
        assertEquals(HashRoute("post", mapOf("thread" to "x")), HashRoute.parse("https://schule.gayjetlag.de/#/post?thread=x"))
    }

    @Test fun decodesAndEncodes() {
        val r = HashRoute.parse("#/heute?q=a+b%26c")
        assertEquals("a b&c", r["q"])
        assertEquals("#/heute?q=a+b%26c", r.hash)
        assertEquals("#/moodle?course=1&assign=2", HashRoute.parse("/#/moodle?course=1&assign=2").hash)
        assertEquals("#/heute", HashRoute("heute", mapOf("date" to "")).hash)
    }

    @Test fun routes() {
        assertEquals(Route.Moodle, HashRoute.parse("#/moodle").route)
        assertNull(HashRoute.parse("#/unbekannt").route)
        assertEquals(HashRoute("heute", mapOf("date" to "2026-12-08")), HashRoute("heute").with("date" to "2026-12-08"))
        assertEquals(HashRoute("heute"), HashRoute("heute", mapOf("date" to "x")).with("date" to null))
    }
}
