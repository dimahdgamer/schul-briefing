package de.gayjetlag.schule.ui.screens.verlauf

import de.gayjetlag.schule.net.dto.VerlaufEvent
import de.gayjetlag.schule.ui.components.Tone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.ZoneId

class VerlaufLogicTest {
    private val berlin = ZoneId.of("Europe/Berlin")

    private fun ev(id: Long, at: String?) = VerlaufEvent(id = id, created_at = at)

    @Test fun groupsByLocalDay() {
        val items = listOf(
            ev(6, "2026-12-07T20:00:00+01:00"),
            ev(5, "2026-12-06T23:30:00Z"), // 00:30 on the 7th in Berlin
            ev(4, "2026-12-06T10:00:00+01:00"),
            ev(3, "2026-12-03T10:00:00+01:00"),
            ev(2, "2026-11-20T10:00:00+01:00"),
            ev(1, "2026-11-20 08:00:00"), // no offset = local time
        )
        val groups = groupByDay(items, "2026-12-07", berlin)
        assertEquals(listOf("Heute", "Gestern", "Do 03.12.", "Fr 20.11."), groups.map { it.heading })
        assertEquals(listOf(listOf(6L, 5L), listOf(4L), listOf(3L), listOf(2L, 1L)), groups.map { g -> g.items.map { it.id } })
        assertEquals("2026-12-07", groups[0].day)
    }

    @Test fun runsOnly() {
        // Like the web: a day that comes back later gets a second heading
        val items = listOf(ev(3, "2026-12-07T10:00:00+01:00"), ev(2, "2026-12-06T10:00:00+01:00"), ev(1, "2026-12-07T09:00:00+01:00"))
        assertEquals(listOf("Heute", "Gestern", "Heute"), groupByDay(items, "2026-12-07", berlin).map { it.heading })
    }

    @Test fun brokenAndEmpty() {
        assertEquals(emptyList<DayGroup>(), groupByDay(emptyList(), "2026-12-07", berlin))
        val groups = groupByDay(listOf(ev(1, null), ev(2, "kaputt")), "2026-12-07", berlin)
        assertEquals(1, groups.size)
        assertEquals("", groups[0].heading)
    }

    @Test fun categories() {
        assertEquals(Category("calendar-x", Tone.Yellow, "Stundenplan"), categoryOf("lessons"))
        assertEquals(Category("student", Tone.Violet, "Moodle"), categoryOf("moodle"))
        assertEquals(Category("bell-simple", Tone.Neutral, "neu"), categoryOf("neu"))
        assertEquals(11, CATEGORIES.size)
    }

    @Test fun links() {
        assertEquals("#/post?thread=12", eventLink("/#/post?thread=12"))
        assertEquals("#/aufgaben?tab=klausuren", eventLink("/#/aufgaben?tab=klausuren"))
        assertNull(eventLink("/"))
        assertNull(eventLink("https://example.org"))
        assertNull(eventLink(null))
    }
}
