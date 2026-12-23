package de.gayjetlag.schule.widget

import de.gayjetlag.schule.net.ApiJson
import de.gayjetlag.schule.net.dto.BreakDto
import de.gayjetlag.schule.net.dto.DayDto
import de.gayjetlag.schule.net.dto.ExamDto
import de.gayjetlag.schule.net.dto.HolidayDto
import de.gayjetlag.schule.net.dto.Homework
import de.gayjetlag.schule.net.dto.HomeworkDto
import de.gayjetlag.schule.net.dto.Inbox
import de.gayjetlag.schule.net.dto.InboxThread
import de.gayjetlag.schule.net.dto.LessonDto
import de.gayjetlag.schule.net.dto.MoodleDeadline
import de.gayjetlag.schule.net.dto.OverviewDto
import de.gayjetlag.schule.net.dto.WeekDayDto
import de.gayjetlag.schule.net.dto.WeekDto
import de.gayjetlag.schule.ui.screens.woche.weekChanges
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetLogicTest {
    private val monday = "2026-12-07"

    private fun lesson(hour: String, start: String, end: String, state: String = "regular", subject: String = "Mathematik", count: Int = 1) =
        LessonDto(id = "$hour$start", date = monday, hour = hour, start = start, end = end, subject = subject, room = "A1", state = state, lesson_count = count)

    @Test
    fun own_course_fields_decode() {
        val day = ApiJson.decodeFromString(
            DayDto.serializer(),
            """{"date":"$monday","lessons":[{"subject":"Russisch","state":"cancelled","course_id":"c1","own_cancelled":true}],
               "changes":[{"subject":"Physik","state":"eva","hour":"6"}]}""",
        )
        assertEquals("c1", day.lessons[0].course_id)
        assertTrue(day.lessons[0].own_cancelled)
        assertEquals(ChangeLine("6. Physik", "EVA", "eva"), changeLines(day).single())
        assertEquals(0, weekChanges(listOf(WeekDayDto(lessons = day.lessons))))
    }

    @Test
    fun plan_has_gaps_and_missing_exams() {
        val day = DayDto(
            date = monday,
            lessons = listOf(lesson("1", "07:55", "08:40"), lesson("2", "08:40", "09:25", "cancelled"), lesson("3", "09:45", "10:30")),
            exams_today = listOf(ExamDto(id = "9", subject = "Deutsch", start = "10:30", end = "12:00", type = "Klausur")),
        )
        val rows = planRows(day)
        assertEquals(5, rows.size)
        assertEquals(PlanRow.Gap, rows[2]) // the cancelled lesson is free time
        assertEquals("exam", (rows[4] as PlanRow.Lesson).lesson.state)
    }

    @Test
    fun running_and_past() {
        val l = lesson("1", "07:55", "08:40")
        assertTrue(isRunning(l, monday, monday, 475))
        assertFalse(isRunning(l, monday, monday, 520))
        assertTrue(isPast(l, monday, monday, 520))
        assertFalse(isPast(l, "2026-12-08", monday, 520))
        assertFalse(isRunning(l.copy(state = "eva"), monday, monday, 480))
    }

    @Test
    fun homework_filter_and_due() {
        fun hw(id: String, due: String, done: Boolean = false, subject: String = "Deutsch") = Homework(id = id, subject = subject, due = due, done = done)
        val items = listOf(hw("a", "2026-12-10"), hw("b", monday), hw("c", "2026-12-06"), hw("d", monday, done = true), hw("e", "2026-12-08", subject = "Physik"))
        assertEquals(listOf("b", "e", "a"), openHomework(items, monday, null).map { it.id })
        assertEquals(listOf("e"), openHomework(items, monday, "Physik").map { it.id })
        assertEquals("heute", dueLabel(items[1], monday))
        assertEquals("morgen", dueLabel(items[4], monday))
        assertEquals("Do", dueLabel(items[0], monday))
        assertEquals("ca. 22.12.", dueLabel(hw("f", "2026-12-22").copy(due_estimated = true), monday))
    }

    @Test
    fun exam_timing() {
        assertEquals("heute 3.–4. Std.", examTiming(ExamDto(date = monday, hour = "3/4"), monday))
        assertEquals("heute", examTiming(ExamDto(date = monday), monday))
        assertEquals("in 5 Tagen", examTiming(ExamDto(date = "2026-12-12", hour = "3"), monday))
        assertNull(nextExam(OverviewDto(next_exam = ExamDto(date = "2026-12-01")), null, monday))
    }

    @Test
    fun deadlines_overdue_first() {
        val a = MoodleDeadline(name = "a", date = monday, time = "23:59")
        val b = MoodleDeadline(name = "b", date = "2026-12-20")
        val c = MoodleDeadline(name = "c", date = "2026-12-01", overdue = true)
        assertEquals(listOf("c", "a", "b"), sortedDeadlines(listOf(b, a, c)).map { it.name })
        assertEquals("heute 23:59", deadlineLabel(a, monday))
        assertEquals("So 20.12.", deadlineLabel(b, monday))
    }

    @Test
    fun week_changes_on_friday_after_school() {
        val friday = "2026-12-11"
        val day = DayDto(date = friday, end = "13:10", lessons = listOf(lesson("1", "07:55", "13:10")))
        assertEquals(monday, widgetMonday(day, friday, 600))
        assertEquals("2026-12-14", widgetMonday(day, friday, 800))
        assertEquals("2026-12-14", widgetMonday(null, "2026-12-13", 600))
        assertEquals("2026-12-14", widgetMonday(DayDto(date = "2026-12-14"), friday, 600))
    }

    @Test
    fun week_grid_spreads_double_lessons_and_exams() {
        val week = WeekDto(
            monday = monday,
            days = listOf(
                WeekDayDto(
                    date = monday,
                    lessons = listOf(lesson("1–2", "07:55", "09:25", count = 2), lesson("10", "16:00", "16:45")),
                    exams = listOf(ExamDto(subject = "Deutsch", hour = "2", start = "08:40", type = "Klausur")),
                ),
            ),
        )
        val grid = weekGrid(week)
        assertEquals(5, grid.days.size)
        assertEquals(listOf("1", "2", "10"), grid.hours)
        assertEquals("exam", grid.cells[0]["2"]?.state)
        assertEquals("A1", grid.cells[0]["2"]?.room)
        assertTrue(grid.cells[1].isEmpty())
    }

    @Test
    fun hour_notes() {
        assertEquals("später los · früher Schluss", hourNotes(DayDto(late_start = true, early_end = true)))
        assertEquals("beurlaubt", hourNotes(DayDto(full_leave = true, all_cancelled = true)))
        assertEquals("Kein Unterricht", hourNotes(DayDto()))
    }

    @Test
    fun holiday_countdown() {
        val christmas = HolidayDto("Weihnachtsferien", "2026-12-23", "2027-01-06", "school")
        val overview = OverviewDto(day = DayDto(date = "2026-12-17"), holidays = listOf(christmas), next_school_day = "2027-01-07")
        // Fr 18., Mo 21. and Di 22.
        assertEquals(HolidayCount("Weihnachtsferien", 3, false), holidayCount(overview, "2026-12-17"))
        assertEquals(HolidayCount("Weihnachtsferien", 9, true), holidayCount(overview, "2026-12-29"))
        val inBreak = overview.copy(day = DayDto(date = "2027-01-05", brk = BreakDto("Weihnachtsferien", "2027-01-06", "2027-01-07", "school")))
        assertEquals(2, holidayCount(inBreak, "2027-01-05")?.count)
        assertNull(holidayCount(OverviewDto(), "2026-12-17"))
    }

    @Test
    fun newest_unread_thread() {
        val inbox = Inbox(
            threads = listOf(
                InboxThread(id = "1", unread = 1, last_at = "2026-12-01T10:00:00Z"),
                InboxThread(id = "2", unread = 2, last_at = "2026-12-05T10:00:00Z"),
                InboxThread(id = "3", unread = 0, last_at = "2026-12-06T10:00:00Z"),
            ),
        )
        assertEquals("2", latestUnread(inbox)?.id)
    }

    @Test
    fun bus_window_and_updates() {
        val day = DayDto(date = monday, school_day = true)
        val window = busWindow(day, monday, "07:30", 60)
        assertEquals(390..480, window)
        assertEquals(390, nextBusUpdate(window, 300))
        assertEquals(415, nextBusUpdate(window, 400))
        assertNull(nextBusUpdate(window, 480))
        assertNull(busWindow(day, "2026-12-08", "07:30", 60))
        assertNull(busWindow(day, monday, null, 60))
    }

    @Test
    fun homework_done_changes_the_overview() {
        val overview = OverviewDto(open_homework = 3, day = DayDto(homework_due = listOf(HomeworkDto(id = "a"))))
        val done = withHomeworkDone(overview, "a", done = true, wasOpen = true)
        assertEquals(2, done.open_homework)
        assertTrue(done.day.homework_due[0].done)
        assertEquals(3, withHomeworkDone(overview, "a", done = true, wasOpen = null).open_homework)
        assertEquals(4, withHomeworkDone(overview, "a", done = false, wasOpen = false).open_homework)
    }

    // Lock screen

    @Test
    fun lockHoursShowTheNoteBeforeTheChanges() {
        val lesson = LessonDto(start = "07:55", end = "08:40", subject = "Mathe", state = "regular")
        val day = DayDto(date = "2026-12-15", lessons = listOf(lesson), changes = listOf(lesson))
        assertEquals(LockLines("Heute", "07:55–08:40", "1 Änderung"), lockHours(day, "2026-12-15"))
        assertEquals("später los", lockHours(day.copy(late_start = true), "2026-12-15").bottom)
        assertEquals("Kein Unterricht", lockHours(DayDto(date = "2026-12-15"), "2026-12-15").title)
    }

    @Test
    fun lockCirclesCountDays() {
        fun exam(date: String) = lockExam(ExamDto(subject = "Englisch", date = date), "2026-12-15")
        assertEquals(LockCircle("heute", "Klausur"), exam("2026-12-15"))
        assertEquals(LockCircle("1", "Tag"), exam("2026-12-16"))
        assertEquals(LockCircle("5", "Tage"), exam("2026-12-20"))
        assertEquals(LockCircle("–", "Klausur"), lockExam(null, "2026-12-15"))
        assertEquals(LockCircle("4", "Schultage"), lockHolidays(HolidayCount("Weihnachtsferien", 4, false)))
        assertEquals(LockCircle("1", "Tag frei"), lockHolidays(HolidayCount("Weihnachtsferien", 1, true)))
    }

    @Test
    fun liveTextStartsWithTheTime() {
        fun text(eyebrow: String, detail: String = "A112") = liveText(NowNext(eyebrow, "Mathe", detail))
        assertEquals("bis 09:25 · A112", text("Jetzt · bis 09:25"))
        assertEquals("Pause bis 09:45 · A112", text("Pause · bis 09:45"))
        assertEquals("Frei bis 11:35 · A112", text("Freistunde · bis 11:35"))
        assertEquals("ab 07:55 · A112", text("Gleich · 07:55"))
        assertEquals("bis 09:25", text("Jetzt · bis 09:25", ""))
    }
}
