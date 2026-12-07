package de.gayjetlag.schule.ui.screens.woche

import de.gayjetlag.schule.net.ApiJson
import de.gayjetlag.schule.net.dto.EventDto
import de.gayjetlag.schule.net.dto.ExamDto
import de.gayjetlag.schule.net.dto.LeaveDto
import de.gayjetlag.schule.net.dto.LessonDto
import de.gayjetlag.schule.net.dto.WeekDayDto
import de.gayjetlag.schule.net.dto.WeekDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WocheLogicTest {
    @Test
    fun decodesDemoWeek() {
        val week = ApiJson.decodeFromString(WeekDto.serializer(), WEEK_JSON)
        assertEquals("2026-12-07", week.monday)
        assertEquals(5, week.days.size)
        assertEquals("07.12.", dayNumber(week.days[0].short))
        assertEquals("1–2", week.days[0].lessons[0].hour)
        assertEquals("3", week.days[3].exams[0].span)
        assertEquals("KW 50 · 07.12.–11.12.", weekRange(week.monday))
        assertEquals(0, weekChanges(week.days))
        // Thursday: the exam (09:45) stands before the lesson at the same time.
        val rows = timelineRows(week.days[3])
        val exam = rows.indexOfFirst { it is MiniRow.Exam }
        assertEquals(MiniRow.Exam("3", "Mathematik", "Klassenarbeit"), rows[exam])
    }

    @Test
    fun headings() {
        assertEquals("Diese Woche", weekHeading("2026-12-07", "2026-12-07"))
        assertEquals("Kommende Woche", weekHeading("2026-12-14", "2026-12-07"))
        assertEquals("Vergangene Woche", weekHeading("2026-11-30", "2026-12-07"))
        assertNull(changesPart(0))
        assertEquals("· 1 Änderung", changesPart(1))
        assertEquals("· 3 Änderungen", changesPart(3))
        val days = listOf(
            WeekDayDto(lessons = listOf(LessonDto(state = "cancelled"), LessonDto(state = "leave"), LessonDto(state = "regular"))),
            WeekDayDto(lessons = listOf(LessonDto(state = "substitution"))),
        )
        assertEquals(2, weekChanges(days))
    }

    @Test
    fun timelineSortAndLabels() {
        val day = WeekDayDto(
            lessons = listOf(
                LessonDto(hour = "3", start = "09:45", subject = "Deutsch", room = "A1"),
                LessonDto(hour = "", start = "", subject = "Ohne Zeit", state = "external"),
                LessonDto(hour = "1", start = "07:55", subject = "Bio", state = "substitution", teacher = "Meyer"),
            ),
            exams = listOf(
                ExamDto(subject = "Mathe", start = "09:45", end = "10:30", type = "Klausur"),
                ExamDto(subject = "Englisch", type = "Test"),
            ),
            leaves = listOf(LeaveDto(hours = "")),
        )
        val rows = timelineRows(day)
        assertEquals(MiniRow.Leave("ganztägig"), rows[0])
        assertEquals(MiniRow.Exam("", "Englisch", "Test"), rows[1])
        assertEquals("Vertr. Meyer", (rows[2] as MiniRow.Lesson).right)
        assertEquals(MiniRow.Exam("", "Mathe", "Klausur · 09:45–10:30"), rows[3])
        assertEquals("A1", (rows[4] as MiniRow.Lesson).right)
        assertEquals("Extern", (rows[5] as MiniRow.Lesson).right)

        // A lesson with state "leave" hides all leave rows.
        val onLeave = day.copy(lessons = listOf(LessonDto(state = "leave", start = "08:00")), exams = emptyList())
        assertEquals(MiniRow.Lesson(onLeave.lessons[0], "Beurlaubt"), timelineRows(onLeave).first())
    }

    @Test
    fun examRows() {
        assertEquals(MiniRow.Exam("5–7", "Klausur", "Klausur"), examRow(ExamDto(subject = "kein Unterricht", hour = "5/7", type = "Klausur")))
        assertEquals(MiniRow.Exam("3–5", "Mathe", "Klausur"), examRow(ExamDto(subject = "Mathe", span = "3–5", hour = "3", type = "Klausur", start = "09:45", end = "11:15")))
        assertEquals(MiniRow.Exam("", "Mathe", "08:00"), examRow(ExamDto(subject = "Mathe", start = "08:00")))
    }

    @Test
    fun dayBodies() {
        assertEquals(DayBody.Note("Weihnachtsferien"), dayBody(WeekDayDto(holiday = "Weihnachtsferien")))
        assertEquals(DayBody.Note("Kein Unterricht eingetragen"), dayBody(WeekDayDto()))
        val events = dayBody(
            WeekDayDto(events = listOf(EventDto(title = "Fest", all_day = true), EventDto(title = "Elternabend", start = "2026-12-08T19:00:00+01:00")))
        ) as DayBody.Timeline
        assertEquals(emptyList<MiniRow>(), events.rows)
        assertEquals(listOf(MiniRow.Event("Fest", ""), MiniRow.Event("Elternabend", "19:00")), events.events)
    }
}
