package de.gayjetlag.schule.widget

import de.gayjetlag.schule.net.ApiJson
import de.gayjetlag.schule.net.dto.BreakDto
import de.gayjetlag.schule.net.dto.DayDto
import de.gayjetlag.schule.net.dto.LessonDto
import de.gayjetlag.schule.net.dto.OverviewDto
import de.gayjetlag.schule.ui.screens.heute.OVERVIEW_BREAK_JSON
import de.gayjetlag.schule.ui.screens.heute.OVERVIEW_JSON
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NowNextTest {
    // Demo day 2026-12-08: E 07:55, PH 08:40, PH 09:45, D 10:30, SP 11:35, SP (EVA) 12:20, IF 13:30-14:15.
    private val day: DayDto = ApiJson.decodeFromString(OverviewDto.serializer(), OVERVIEW_JSON).day
    private val today = "2026-12-08"

    private fun at(hhmm: String): Int = hhmm.substringBefore(':').toInt() * 60 + hhmm.substringAfter(':').toInt()

    @Test
    fun evening_before_shows_the_first_lesson_of_tomorrow() {
        val v = nowNext(day, "2026-12-07", at("23:55"))
        assertEquals("Morgen · Beginn 07:55", v.eyebrow)
        assertEquals("Englisch", v.title)
        assertEquals("A115", v.detail)
        assertEquals("Danach: Physik · N12 · 08:40", v.next)
        assertEquals(1, v.changes)
        assertFalse(v.now)
        assertFalse(v.live)
        assertNull(v.countdownTo)
    }

    @Test
    fun early_morning_says_heute_and_soon_says_gleich() {
        val early = nowNext(day, today, at("06:00"))
        assertEquals("Heute · Beginn 07:55", early.eyebrow)
        assertFalse(early.live)
        assertEquals(at("07:55"), early.countdownTo)

        val soon = nowNext(day, today, at("07:30"))
        assertEquals("Gleich · 07:55", soon.eyebrow)
        assertFalse(soon.live)
        assertTrue(nowNext(day, today, at("07:40")).live)
    }

    @Test
    fun during_a_lesson() {
        val v = nowNext(day, today, at("08:00"))
        assertEquals("Jetzt · bis 08:40", v.eyebrow)
        assertEquals("Englisch", v.title)
        assertEquals("Danach: Physik · N12 · 08:40", v.next)
        assertTrue(v.now)
        assertTrue(v.live)
        assertEquals(at("08:40"), v.countdownTo)
    }

    @Test
    fun the_next_lesson_starts_at_the_end_of_the_current_one() {
        val v = nowNext(day, today, at("08:40"))
        assertEquals("Physik", v.title)
        assertEquals("Jetzt · bis 09:25", v.eyebrow)
    }

    @Test
    fun short_break_and_free_period() {
        val pause = nowNext(day, today, at("09:30"))
        assertEquals("Pause · bis 09:45", pause.eyebrow)
        assertEquals("Physik", pause.title)
        assertFalse(pause.now)
        assertTrue(pause.live)

        // Sport in hour 6 is EVA: it does not count, so 12:20-13:30 is a free period.
        val free = nowNext(day, today, at("12:30"))
        assertEquals("Freistunde · bis 13:30", free.eyebrow)
        assertEquals("Informatik", free.title)
        assertTrue(free.live)
    }

    @Test
    fun next_line_skips_eva() {
        val v = nowNext(day, today, at("11:40"))
        assertEquals("Sport", v.title)
        assertEquals("Danach: Informatik · C014 · 13:30", v.next)
    }

    @Test
    fun after_the_last_lesson() {
        val v = nowNext(day, today, at("14:20"))
        assertEquals("Heute · Schluss 14:15", v.eyebrow)
        assertEquals("Unterricht vorbei", v.title)
        assertFalse(v.live)
        assertTrue(dayIsOver(day, today, at("14:15")))
        assertFalse(dayIsOver(day, today, at("14:14")))
        assertFalse(dayIsOver(day, "2026-12-07", at("23:00")))
    }

    @Test
    fun old_data_and_no_data() {
        assertEquals("Nicht aktuell", nowNext(day, "2026-12-09", at("08:00")).title)
        assertEquals("Keine Daten", nowNext(null, today, at("08:00")).title)
    }

    @Test
    fun exam_in_the_holidays_is_shown_with_its_date() {
        val holiday = ApiJson.decodeFromString(OverviewDto.serializer(), OVERVIEW_BREAK_JSON).day
        val v = nowNext(holiday, today, at("12:00"))
        assertEquals("Mi 23.12. · Beginn 11:35", v.eyebrow)
        assertEquals("Deutsch", v.title)
        assertEquals("Klausur", v.detail)
        assertTrue(v.alert)
    }

    @Test
    fun holidays_without_lessons() {
        val d = DayDto(date = "2026-12-23", brk = BreakDto("Weihnachtsferien", "2027-01-06", "2027-01-07", "school"))
        val v = nowNext(d, today, at("12:00"))
        assertEquals("Weihnachtsferien", v.title)
        assertEquals("Wieder ab Do 07.01.", v.detail)
    }

    @Test
    fun full_leave() {
        val d = DayDto(
            date = today,
            school_day = true,
            full_leave = true,
            lessons = listOf(LessonDto(hour = "1", start = "07:55", end = "08:40", subject = "Mathe", state = "leave")),
        )
        val v = nowNext(d, today, at("08:00"))
        assertEquals("Kein Unterricht", v.title)
        assertEquals("Du bist beurlaubt und musst nicht in die Schule.", v.detail)
        assertFalse(v.live)
    }

    @Test
    fun detail_texts() {
        assertEquals("A112 statt A115", lessonDetail(LessonDto(room = "A112", original_room = "A115", state = "room-change")))
        assertEquals(
            "R1 · statt Mathe",
            lessonDetail(LessonDto(subject = "Bio", room = "R1", original_subject = "Mathe", state = "substitution")),
        )
        assertEquals("R1 · Vertretung", lessonDetail(LessonDto(subject = "Bio", room = "R1", original_subject = "Bio", state = "substitution")))
        assertEquals("Turnhalle · Extern", lessonDetail(LessonDto(room = "Turnhalle", state = "external")))
        assertEquals("", lessonDetail(LessonDto()))
    }

    @Test
    fun wide_widget_fields() {
        val evening = nowNext(day, "2026-12-07", at("23:55"))
        assertEquals(Slot("Danach · 08:40", "Physik", "N12", false), evening.after)
        assertEquals("14:15", evening.end)
        assertEquals(6, evening.left) // the EVA hour does not count

        val pause = nowNext(day, today, at("09:30"))
        assertEquals(Slot("Danach · 10:30", "Deutsch", "A112", false), pause.after)
        assertEquals(4, pause.left)

        val during = nowNext(day, today, at("13:40"))
        assertNull(during.after)
        assertEquals(1, during.left)

        val over = nowNext(day, today, at("14:20"))
        assertNull(over.after)
        assertEquals("14:15", over.end)
        assertEquals(0, over.left)

        assertNull(nowNext(null, today, at("08:00")).end)
    }

    @Test
    fun short_subjects() {
        assertEquals("Religion", shortSubject("Katholische Religionslehre"))
        assertEquals("Religion", shortSubject("Evangelische Religionslehre"))
        assertEquals("Philosophie", shortSubject("Praktische Philosophie"))
        assertEquals("Sowi", shortSubject("Sozialwissenschaften"))
        assertEquals("Mathematik", shortSubject("Mathematik"))
        assertEquals("Deutsch", shortSubject("Deutsch"))
    }

    @Test
    fun compact_eyebrows() {
        assertEquals("Pause bis 11:35", compactEyebrow("Pause · bis 11:35"))
        assertEquals("Jetzt bis 11:15", compactEyebrow("Jetzt · bis 11:15"))
        assertEquals("Frei bis 12:20", compactEyebrow("Freistunde · bis 12:20"))
        assertEquals("Morgen ab 07:55", compactEyebrow("Morgen · Beginn 07:55"))
        assertEquals("Gleich 07:55", compactEyebrow("Gleich · 07:55"))
        assertEquals("Danach 11:35", compactEyebrow("Danach · 11:35"))
    }

    @Test
    fun boundaries() {
        assertEquals(at("06:55"), nextBoundary(day, today, at("06:00")))
        assertEquals(at("07:40"), nextBoundary(day, today, at("06:55")))
        assertEquals(at("07:55"), nextBoundary(day, today, at("07:40")))
        assertEquals(at("08:25"), nextBoundary(day, today, at("08:00")))
        assertEquals(MIDNIGHT, nextBoundary(day, today, at("14:15")))
        assertEquals(MIDNIGHT, nextBoundary(day, "2026-12-07", at("10:00")))
        assertEquals(MIDNIGHT, nextBoundary(null, today, at("10:00")))
    }
}
