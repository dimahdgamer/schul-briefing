package de.gayjetlag.schule.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class DatesTest {
    private val berlin = ZoneId.of("Europe/Berlin")

    @Test fun parseAndIso() {
        assertEquals("2026-12-07", isoDate(parseDate("2026-12-07T08:15:00")))
        assertEquals("2026-12-08", addDays("2026-12-07", 1))
        assertEquals("2027-01-01", addDays("2026-12-31", 1))
        assertEquals("2026-11-30", addDays("2026-12-01", -1))
        assertEquals(7, daysBetween("2026-12-07", "2026-12-14"))
        assertEquals(-1, daysBetween("2026-12-07", "2026-12-06"))
        // Across the DST change in March
        assertEquals(1, daysBetween("2027-03-27", "2027-03-28"))
    }

    @Test fun longAndShortDate() {
        assertEquals("Montag, 7. Dezember", longDate("2026-12-07"))
        assertEquals("Mo 07.12.", shortDate("2026-12-07"))
        assertEquals("So 03.01.", shortDate("2027-01-03"))
        assertEquals("Mittwoch, 4. März", longDate("2026-03-04"))
    }

    @Test fun relativeDays() {
        val today = "2026-12-07"
        assertEquals("Heute", relativeDay("2026-12-07", today))
        assertEquals("Morgen", relativeDay("2026-12-08", today))
        assertEquals("Gestern", relativeDay("2026-12-06", today))
        assertEquals("Übermorgen", relativeDay("2026-12-09", today))
        assertEquals("Donnerstag", relativeDay("2026-12-10", today))
        assertEquals("Sonntag", relativeDay("2026-12-13", today))
        assertEquals("Mo 14.12.", relativeDay("2026-12-14", today))
        assertEquals("Fr 04.12.", relativeDay("2026-12-04", today))
    }

    @Test fun inDaysTexts() {
        assertEquals("heute", inDays("2026-12-07", "2026-12-07"))
        assertEquals("morgen", inDays("2026-12-08", "2026-12-07"))
        assertEquals("vor 3 Tagen", inDays("2026-12-04", "2026-12-07"))
        assertEquals("vor 1 Tagen", inDays("2026-12-06", "2026-12-07"))
        assertEquals("in 5 Tagen", inDays("2026-12-12", "2026-12-07"))
    }

    @Test fun weeks() {
        assertEquals(50, isoWeek("2026-12-07"))
        assertEquals(53, isoWeek("2027-01-01"))
        assertEquals(1, isoWeek("2027-01-04"))
        assertEquals(1, isoWeek("2025-12-29"))
        assertEquals("2026-12-07", mondayOf("2026-12-07"))
        assertEquals("2026-12-07", mondayOf("2026-12-13"))
        assertEquals("2026-11-30", mondayOf("2026-12-06"))
    }

    @Test fun times() {
        assertEquals("", timeOf(null, berlin))
        assertEquals("", timeOf("", berlin))
        assertEquals("09:15", timeOf("2026-12-07T08:15:00+00:00", berlin))
        assertEquals("09:15", timeOf("2026-12-07T08:15:00Z", berlin))
        assertEquals("08:15", timeOf("2026-12-07T08:15:00", berlin))
        assertEquals("08:15", timeOf("2026-12-07 08:15:00.123456", berlin))
        assertEquals(8 * 60 + 15, minutesOf("08:15"))
        assertNull(minutesOf(""))
        assertNull(minutesOf(null))
    }

    @Test fun timeAgoTexts() {
        val now = Instant.parse("2026-12-07T12:00:00Z")
        assertEquals("noch nie", timeAgo(null, now, berlin))
        assertEquals("gerade eben", timeAgo("2026-12-07T11:59:30Z", now, berlin))
        assertEquals("gerade eben", timeAgo("2026-12-07T12:05:00Z", now, berlin))
        assertEquals("vor 1 Min.", timeAgo("2026-12-07T11:59:00Z", now, berlin))
        assertEquals("vor 45 Min.", timeAgo("2026-12-07T11:15:00Z", now, berlin))
        assertEquals("vor 2 Std.", timeAgo("2026-12-07T10:00:00Z", now, berlin))
        // 59.5 minutes rounds to 60, 60 minutes to 1 hour
        assertEquals("vor 1 Std.", timeAgo("2026-12-07T11:00:00Z", now, berlin))
        assertEquals("05.12. 13:00", timeAgo("2026-12-05T12:00:00Z", now, berlin))
    }
}
