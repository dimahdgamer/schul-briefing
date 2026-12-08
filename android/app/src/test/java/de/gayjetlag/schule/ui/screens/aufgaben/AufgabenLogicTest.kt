package de.gayjetlag.schule.ui.screens.aufgaben

import de.gayjetlag.schule.net.ApiJson
import de.gayjetlag.schule.net.dto.Absences
import de.gayjetlag.schule.net.dto.EvaStats
import de.gayjetlag.schule.net.dto.Exam
import de.gayjetlag.schule.net.dto.Homework
import de.gayjetlag.schule.net.dto.Leave
import de.gayjetlag.schule.net.dto.OwnData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AufgabenLogicTest {
    // 2026-12-07 is a Monday
    private val today = "2026-12-07"

    private fun hw(id: String, due: String, done: Boolean = false) = Homework(id = id, subject = "Mathe", due = due, done = done)

    @Test
    fun tabs() {
        assertEquals("hausaufgaben", tabOf(null))
        assertEquals("hausaufgaben", tabOf("quatsch"))
        assertEquals("eva", tabOf("eva"))
        assertEquals("#/aufgaben", tabHash("hausaufgaben"))
        assertEquals("#/aufgaben?tab=klausuren", tabHash("klausuren"))
    }

    @Test
    fun homeworkWindowDropsOldAndEmptyDue() {
        val items = listOf(hw("a", "2026-11-23"), hw("b", "2026-11-22"), hw("c", ""), hw("d", "2026-12-09"))
        assertEquals(listOf("a", "d"), homeworkWindow(items, today).map { it.id })
    }

    @Test
    fun homeworkGroupsSortAndOlderLast() {
        val items = listOf(hw("1", "2026-12-01"), hw("2", "2026-12-10"), hw("3", "2026-12-07"), hw("4", "2026-12-08"), hw("5", "2026-12-10"))
        val groups = homeworkGroups(items, today)
        assertEquals(listOf("2026-12-07", "2026-12-08", "2026-12-10", OLDER), groups.map { it.key })
        assertEquals(listOf("Heute", "Morgen", "Donnerstag · Do 10.12.", "Frühere"), groups.map { it.label })
        assertEquals(listOf("2", "5"), groups[2].items.map { it.id })
    }

    @Test
    fun homeworkLabels() {
        assertEquals("Übermorgen · Mi 09.12.", homeworkLabel("2026-12-09", today))
        // 7 days and more: relativeDay already gives the short date, the web repeats it
        assertEquals("Mo 14.12. · Mo 14.12.", homeworkLabel("2026-12-14", today))
    }

    @Test
    fun homeworkTexts() {
        assertEquals("Alles erledigt.", homeworkEmptyText(true, 2))
        assertEquals("Keine Hausaufgaben eingetragen.", homeworkEmptyText(true, 0))
        assertEquals("Keine Hausaufgaben eingetragen.", homeworkEmptyText(false, 2))
        val h = Homework(subject = "Mathe", due = "2026-12-08", assigned = "2026-12-07", teacher = "Mül", due_estimated = true)
        assertEquals("aufgegeben Mo 07.12. · Mül · Fälligkeit geschätzt", homeworkSub(h))
        assertEquals("aufgegeben Di 08.12.", homeworkSub(Homework(due = "2026-12-08")))
    }

    @Test
    fun examTexts() {
        val school = Exam(date = "2026-12-08", subject = "Mathe", hour = "3/4", start = "09:45", end = "11:15")
        assertEquals("3/4. Stunde", examTime(school))
        assertEquals("Mathe", examTitle(school))
        assertEquals("Dienstag, 8. Dezember, 3/4. Stunde", examWhen(school))
        val own = Exam(date = "2026-12-08", subject = "Bio", start = "08:00", end = "09:30")
        assertEquals("08:00–09:30 Uhr", examTime(own))
        assertEquals("08:00 Uhr", examTime(own.copy(end = "")))
        assertEquals("", examTime(own.copy(start = "", end = "")))
        assertEquals("Dienstag, 8. Dezember", examWhen(own.copy(start = "", end = "")))
        val placeholder = Exam(date = "2026-12-08", subject = "kein Unterricht", hour = "5/7")
        assertEquals("5/7. Stunde", examTitle(placeholder))
        assertEquals("Dienstag, 8. Dezember", examWhen(placeholder))
        assertEquals("Tag", dayUnit(1))
        assertEquals("Tage", dayUnit(0))
    }

    @Test
    fun examLists() {
        val items = (1..12).map { Exam(id = "$it", date = "2026-11-%02d".format(it)) } + Exam(id = "x", date = today)
        assertEquals(listOf("x"), upcomingExams(items, today).map { it.id })
        assertEquals((12 downTo 5).map { "$it" }, pastExams(items, today).map { it.id })
    }

    @Test
    fun addMinutesStopsAtMidnight() {
        assertEquals("09:30", addMinutes("08:00", 90))
        assertEquals("23:59", addMinutes("22:29", 90))
        assertEquals("", addMinutes("22:30", 90))
    }

    @Test
    fun leaveTexts() {
        val day = Leave(from = "2026-12-09", to = "2026-12-09", hour_from = "3", hour_to = "6", reason = "Arzt")
        assertEquals("3.–6. Stunde", hoursText(day))
        assertEquals("3. Stunde", hoursText(day.copy(hour_to = "3")))
        assertEquals("3. Stunde", hoursText(day.copy(hour_to = "")))
        assertEquals("", hoursText(day.copy(hour_from = "")))
        assertEquals("Mittwoch, 9. Dezember", leaveDates(day))
        assertEquals("Mi 09.12. bis Fr 11.12.", leaveDates(day.copy(to = "2026-12-11")))
        assertEquals("3.–6. Stunde · Arzt", leaveSub(day))
        assertEquals("ganztägig", leaveSub(day.copy(hour_from = "", reason = "")))
        assertEquals("in 2 Tagen", leaveAside(day, today))
        assertEquals("läuft", leaveAside(day.copy(from = "2026-12-01", to = "2026-12-07"), today))
        assertEquals("", leaveAside(day.copy(from = "2026-12-01", to = "2026-12-06"), today))
    }

    @Test
    fun leaveListsAndSheet() {
        val leaves = listOf(
            Leave(id = "b", from = "2026-12-10", to = "2026-12-10"),
            Leave(id = "a", from = "2026-12-01", to = "2026-12-08"),
            Leave(id = "p", from = "2026-11-01", to = "2026-11-02"),
            Leave(id = "q", from = "2026-11-05", to = "2026-11-05"),
        )
        assertEquals(listOf("a", "b"), upcomingLeaves(leaves, today).map { it.id })
        assertEquals(listOf("q", "p"), pastLeaves(leaves, today).map { it.id })
        assertEquals("", leaveSheetValues(leaves[0])["to"])
        assertEquals("2026-12-08", leaveSheetValues(leaves[1])["to"])
        assertTrue(singleDay(mapOf("from" to "2026-12-10", "to" to "")))
        assertTrue(singleDay(mapOf("from" to "2026-12-10", "to" to "2026-12-10")))
        assertFalse(singleDay(mapOf("from" to "2026-12-10", "to" to "2026-12-11")))
        assertEquals("4", adjustedHourTo("4", "2"))
        assertEquals("4", adjustedHourTo("4", ""))
        assertNull(adjustedHourTo("4", "6"))
        assertNull(adjustedHourTo("", "6"))
        // String order would say "10" < "4"; the web compares numbers
        assertNull(adjustedHourTo("4", "10"))
    }

    @Test
    fun absenceReasons() {
        assertEquals("Deine Schule gibt die Fehlzeiten nicht frei.", absenceReasonText("disabled", null))
        assertEquals("Abruf fehlgeschlagen (Timeout). Die App versucht es später erneut.", absenceReasonText("error", "Timeout"))
        assertEquals("Werden beim nächsten Abruf geladen, das dauert wenige Minuten.", absenceReasonText("waiting", null))
    }

    @Test
    fun numbersLikeJs() {
        assertEquals("12", jsNum(12.0))
        assertEquals("0", jsNum(0.0))
        assertEquals("2,5", jsNum(2.5))
        assertEquals("33,3", jsNum(33.3))
        assertEquals(3, jsRound(2.5))
        assertEquals(-2, jsRound(-2.5))
        assertEquals(0, barPercent(0.0, 0.0))
        assertEquals(100, barPercent(4.0, 4.0))
        assertEquals(3, barPercent(1.0, 100.0))
        assertEquals(0, barPercent(0.0, 10.0))
        assertEquals(50, barPercent(2.0, 4.0))
        // Compare rows: at least 3 when there are hours, even at 0 %
        assertEquals(3, barPercent(0.0, 1.0, hasValue = true))
    }

    @Test
    fun monthNames() {
        assertEquals("Jan", monthName("2026-01"))
        assertEquals("Mär", monthName("2026-03"))
        assertEquals("Sep", monthName("2026-09"))
        assertEquals("Dez", monthName("2026-12"))
        assertEquals("xx", monthName("xx"))
    }

    @Test
    fun dtosDecodeServerShapes() {
        val own = ApiJson.decodeFromString<OwnData>(
            """{"today":"2026-12-07","exams":[],"homework":[{"id":"h1","subject":"Bio","text":"S. 4","assigned":"2026-12-07","due":""}],
               "leaves":[{"id":"l1","from":"2026-12-09","to":"2026-12-09","hour_from":"3","hour_to":"4","reason":""}],
               "courses":[{"id":"c","weekdays":[0,2]}],"subjects":["Bio"],"hours":[{"hour":"1","start":"07:55","end":"08:40"}]}""",
        )
        assertEquals("1", own.hours[0].hour)
        assertEquals("", own.homework[0].due)
        val absences = ApiJson.decodeFromString<Absences>(
            """{"today":"2026-12-07","available":false,"reason":"waiting","error":null,"fetched_at":null,"items":[],"by_subject":[],
               "totals":{"absent":0,"unexcused":0,"total":0},"unexcused_entries":0,"late_entries":0,"has_list":false,"has_statistics":false}""",
        )
        assertEquals("waiting", absences.reason)
        val eva = ApiJson.decodeFromString<EvaStats>(
            """{"today":"2026-12-07","since":"2026-09-01","estimated_until":null,"upcoming_eva":2,
               "totals":{"eva_hours":5,"planned_hours":100,"eva_percent":5.0,"tracked_from":"2026-09-01","eva_days":3,"school_days":50,
                         "weeks":10,"avg_per_week":0.5,"avg_per_school_day":0.1,"avg_per_eva_day":1.7},
               "by_subject":[{"subject":"Mathe","eva":3,"eva_tracked":3,"total":20,"percent_of_subject":15.0,"share_of_eva":60.0}],
               "by_weekday":[{"label":"Mo","eva":1,"eva_tracked":1,"total":5,"percent":20.0}],
               "by_month":[{"month":"2026-09","eva":5,"eva_tracked":5,"total":100,"percent":5.0}]}""",
        )
        assertEquals("5", jsNum(eva.totals.eva_percent))
        assertEquals(15.0, eva.by_subject[0].percent_of_subject, 0.0)
    }
}
