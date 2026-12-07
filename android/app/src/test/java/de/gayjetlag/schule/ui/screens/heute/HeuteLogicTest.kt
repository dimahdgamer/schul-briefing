package de.gayjetlag.schule.ui.screens.heute

import de.gayjetlag.schule.net.ApiJson
import de.gayjetlag.schule.net.dto.BusDto
import de.gayjetlag.schule.net.dto.CourseDto
import de.gayjetlag.schule.net.dto.DayDto
import de.gayjetlag.schule.net.dto.EvaEntryDto
import de.gayjetlag.schule.net.dto.EventDto
import de.gayjetlag.schule.net.dto.ExamDto
import de.gayjetlag.schule.net.dto.HolidayDto
import de.gayjetlag.schule.net.dto.HomeworkDto
import de.gayjetlag.schule.net.dto.LeaveDto
import de.gayjetlag.schule.net.dto.LessonDto
import de.gayjetlag.schule.net.dto.OverviewDto
import de.gayjetlag.schule.net.dto.SyncResultDto
import de.gayjetlag.schule.ui.components.MetaItem
import de.gayjetlag.schule.ui.components.Tone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HeuteLogicTest {
    private fun lesson(start: String, end: String, state: String = "regular", hour: String = "1") =
        LessonDto(hour = hour, start = start, end = end, subject = "Mathe", state = state)

    @Test
    fun decodesDemoOverview() {
        val data = ApiJson.decodeFromString(OverviewDto.serializer(), OVERVIEW_JSON)
        assertEquals("2026-12-07", data.today)
        assertEquals("9b", data.status.className)
        assertTrue(data.status.demo)
        assertEquals(7, data.day.lessons.size)
        assertEquals("1", data.day.lessons[0].hour)
        assertEquals("3", data.next_exam?.hour)
        assertEquals("6", data.day.eva[0].hour)
        assertEquals(2, data.unexcused_absences)
        assertEquals("", lede(data.day))
        assertEquals("Weihnachtsferien in 16 Tagen", holidayLine(data.holidays, data.today))
        assertEquals("1 ungelesener Elternbrief und 1 neue Nachricht", inboxText(data.unread_letters, data.unread_messages))
    }

    @Test
    fun decodesBreakDay() {
        val data = ApiJson.decodeFromString(OverviewDto.serializer(), OVERVIEW_BREAK_JSON)
        val brk = data.day.brk!!
        assertEquals("Weihnachtsferien", brk.name)
        assertEquals("2027-01-07", brk.back)
        assertEquals("", lede(data.day))
        assertNull(data.status.className)
    }

    @Test
    fun gapRowsFollowTheFreeLessonRules() {
        val items = lessonItems(
            listOf(
                lesson("07:55", "08:40"),
                lesson("08:40", "09:25"),
                lesson("09:45", "10:30"),
                lesson("12:20", "13:05", "eva"),
                lesson("13:30", "14:15"),
                lesson("14:30", "15:15", "cancelled"),
            )
        )
        val gaps = items.filterIsInstance<LessonItem.Gap>().map { it.text }
        assertEquals(listOf("Pause · 20 Min.", "Freistunde · 180 Min."), gaps)
        assertEquals(8, items.size)
        // The gap stands before the lesson it leads to.
        assertTrue(items[2] is LessonItem.Gap)
        assertEquals(2, (items[3] as LessonItem.Lesson).index)
    }

    @Test
    fun metaLineInWebOrder() {
        val sub = LessonDto(
            start = "08:00", end = "09:30", subject = "Bio", state = "substitution", original_subject = "Chemie",
            teacher = "Meyer", course = "BI G1", room = "N1", lesson_count = 2,
        )
        assertEquals(
            listOf(
                MetaItem("08:00–09:30 Uhr", mono = true),
                MetaItem("statt Chemie", faint = true),
                MetaItem("Meyer"),
                MetaItem("BI G1", mono = true),
                MetaItem("N1", mono = true),
            ),
            lessonMeta(sub),
        )
        val room = LessonDto(subject = "Bio", course = "Bio", state = "room-change", room = "A2", original_room = "A1")
        assertEquals(listOf(MetaItem("A2", mono = true, was = "statt A1")), lessonMeta(room))
        // Same subject as before: no "statt" part. Empty teacher: no part.
        assertEquals(emptyList<MetaItem>(), lessonMeta(LessonDto(subject = "Bio", state = "substitution", original_subject = "Bio")))
    }

    @Test
    fun hourColumn() {
        assertEquals("K", lessonHour(LessonDto(state = "exam")))
        assertEquals("T", lessonHour(LessonDto(state = "exam", exam_type = "test")))
        assertEquals("–", lessonHour(LessonDto(hour = "")))
        assertEquals("1–2", lessonHour(LessonDto(hour = "1–2")))
    }

    @Test
    fun nowStateOnlyForTodaysRunningLessons() {
        val l = lesson("08:00", "08:45")
        assertEquals(NowState(15f / 45f, 30), nowState(l, "2026-12-07", "2026-12-07", 8 * 60 + 15))
        assertNull(nowState(l, "2026-12-07", "2026-12-08", 8 * 60 + 15))
        assertNull(nowState(l, "2026-12-07", "2026-12-07", 8 * 60 + 45))
        assertNull(nowState(lesson("08:00", "08:45", "cancelled"), "2026-12-07", "2026-12-07", 8 * 60 + 15))
    }

    @Test
    fun ledeTexts() {
        assertEquals("Für diesen Tag ist kein Unterricht eingetragen.", lede(DayDto()))
        assertEquals("Für diesen Tag liegen noch keine Stundenplandaten vor.", lede(DayDto(in_window = false)))
        assertEquals("Du bist beurlaubt und musst nicht in die Schule.", lede(DayDto(full_leave = true, school_day = true)))
        val cancelled = listOf(lesson("08:00", "08:45", "cancelled"))
        assertEquals("Der gesamte Unterricht fällt aus.", lede(DayDto(lessons = cancelled, all_cancelled = true)))
        assertEquals(
            "Nur EVA oder Entfall, du musst nicht in die Schule.",
            lede(DayDto(lessons = cancelled, all_cancelled = true, has_eva = true)),
        )
        assertEquals(
            "Du bist beurlaubt und musst nicht in die Schule.",
            lede(DayDto(lessons = listOf(lesson("08:00", "08:45", "leave")), all_cancelled = true)),
        )
    }

    @Test
    fun examsSection() {
        val day = DayDto(
            date = "2026-12-07",
            exams_upcoming = listOf(
                ExamDto(id = "a", date = "2026-12-07"),
                ExamDto(id = "b", date = "2026-12-08"),
                ExamDto(id = "c", date = "2026-12-09"),
                ExamDto(id = "d", date = "2026-12-10"),
                ExamDto(id = "e", date = "2026-12-11"),
            ),
        )
        assertEquals(listOf("b", "c", "d"), examsToShow(day, null).second.map { it.id })
        val next = ExamDto(id = "x", date = "2027-01-20")
        assertEquals(listOf("x"), examsToShow(DayDto(date = "2026-12-07"), next).second.map { it.id })
        assertEquals(emptyList<ExamDto>(), examsToShow(DayDto(date = "2027-01-20"), next).second)

        val placeholder = ExamDto(subject = "kein Unterricht", hour = "5/7", date = "2026-12-10", type = "Klausur")
        assertEquals("5/7. Stunde", examTitle(placeholder))
        assertEquals("Do 10.12., 5/7. Stunde", examSub(placeholder))
        val manual = ExamDto(subject = "Mathe", date = "2026-12-10", start = "10:00", end = "11:30", manual = true, comment = "Kapitel 3")
        assertEquals("Do 10.12., 10:00–11:30 Uhr · Kapitel 3", examSub(manual))
        assertEquals("in 3 Tagen", examAside(manual, "2026-12-07"))
    }

    @Test
    fun homeworkWithoutEvaTasks() {
        val task = HomeworkDto(id = "1")
        val day = DayDto(eva = listOf(EvaEntryDto(tasks = listOf(task))), homework_due = listOf(task, HomeworkDto(id = "2")))
        assertEquals(listOf("2"), homeworkDue(day).map { it.id })
        assertEquals("6. Std", evaTag("6"))
        assertEquals("EVA", evaTag(""))
    }

    @Test
    fun smallTexts() {
        assertEquals("ganztägig", eventSub(EventDto(all_day = true)))
        assertEquals("10:15 Uhr · Aula", eventSub(EventDto(start = "2026-12-08T10:15:00+01:00", location = "Aula")))
        assertEquals("ganztägig", leaveSpan(LeaveDto(from = "2026-12-08", to = "2026-12-08")))
        assertEquals("bis Fr 11.12.", leaveSpan(LeaveDto(from = "2026-12-08", to = "2026-12-11")))
        assertEquals("3.–4. Std", leaveSpan(LeaveDto(from = "2026-12-08", to = "2026-12-08", hours = "3.–4. Std")))
        assertNull(inboxText(0, 0))
        assertEquals("2 neue Nachrichten", inboxText(0, 2))
        assertEquals("Vorheriger Schultag, Mo 07.12.", stepLabel("Vorheriger Schultag", "2026-12-07"))
        assertEquals("Montag" to "7. Dezember", splitLabel("Montag, 7. Dezember"))
        assertNull(holidayLine(listOf(HolidayDto("Neujahr", "2027-01-01", kind = "public")), "2026-12-07"))
    }

    @Test
    fun busAndSync() {
        assertEquals(Tone.Green, busTone("ontime"))
        assertEquals(Tone.Red, busTone("missed"))
        assertEquals(Tone.Blue, busTone(null))
        assertEquals("Anschluss verpasst", busHead("missed"))
        assertEquals("Bus", busHead("unknown"))
        assertFalse(busVisible(BusDto(enabled = false)))
        assertFalse(busVisible(BusDto(enabled = true, state = "none")))
        assertTrue(busVisible(BusDto(enabled = true, state = "late")))

        assertEquals("1 Änderung gefunden" to false, syncToast(SyncResultDto(ok = true, changes = 1)))
        assertEquals("Keine Änderungen" to false, syncToast(SyncResultDto(ok = true)))
        assertEquals("Abruf fehlgeschlagen" to true, syncToast(SyncResultDto(ok = false)))
        assertEquals("Gesperrt" to true, syncToast(SyncResultDto(ok = false, error = "Gesperrt")))
    }

    @Test
    fun courseSheetValues() {
        val course = CourseDto("own-1", "Russisch", listOf(0, 3), "14:00", "15:30", "", "", "")
        val values = courseValues(course)
        assertEquals("0,3", values["weekdays"])
        assertEquals("Russisch", values["subject"])
        assertEquals(emptyMap<String, String?>(), courseValues(null))
        assertEquals(listOf(0, 3), parseWeekdays("0,3"))
        assertEquals(emptyList<Int>(), parseWeekdays(""))
    }
}
