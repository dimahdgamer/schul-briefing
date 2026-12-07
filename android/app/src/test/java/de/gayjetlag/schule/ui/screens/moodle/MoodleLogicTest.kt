package de.gayjetlag.schule.ui.screens.moodle

import de.gayjetlag.schule.net.ApiError
import de.gayjetlag.schule.net.ApiJson
import de.gayjetlag.schule.net.dto.MoodleAssignInfo
import de.gayjetlag.schule.net.dto.MoodleAssignment
import de.gayjetlag.schule.net.dto.MoodleCourse
import de.gayjetlag.schule.net.dto.MoodleCourseDetail
import de.gayjetlag.schule.net.dto.MoodleDeadline
import de.gayjetlag.schule.net.dto.MoodleFile
import de.gayjetlag.schule.net.dto.MoodleModule
import de.gayjetlag.schule.net.dto.MoodleOverview
import de.gayjetlag.schule.net.dto.MoodleStatus
import de.gayjetlag.schule.ui.components.Tone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class MoodleLogicTest {
    private val today = "2026-12-07" // a Monday

    @Test fun sizes() {
        assertEquals("", mdlSize(0))
        assertEquals("1 KB", mdlSize(100))
        assertEquals("2 KB", mdlSize(1536)) // Math.round(1.5) = 2
        assertEquals("1024 KB", mdlSize(1024 * 1024 - 1))
        assertEquals("1,5 MB", mdlSize(1572864))
        assertEquals("10 MB", mdlSize(10L * 1024 * 1024))
        assertEquals("95 MB", mdlSize(95L * 1024 * 1024))
    }

    @Test fun dayLabels() {
        // One-word labels get the date, also Heute and Morgen (the web's /^\p{L}+$/ test).
        assertEquals("Heute, 07.12.", dayLabel("2026-12-07", today))
        assertEquals("Morgen, 08.12.", dayLabel("2026-12-08", today))
        assertEquals("Übermorgen, 09.12.", dayLabel("2026-12-09", today))
        assertEquals("Gestern, 06.12.", dayLabel("2026-12-06", today))
        assertEquals("Freitag, 11.12.", dayLabel("2026-12-11", today))
        assertEquals("Mo 14.12.", dayLabel("2026-12-14", today))
        assertEquals("Übermorgen, 09.12. um 23:59 Uhr", dueText("2026-12-09T23:59+01:00", today))
        assertEquals("Do 31.12. um 08:00 Uhr", dueText("2026-12-31T08:00+01:00", today))
        assertEquals("", dueText(null, today))
    }

    @Test fun hosts() {
        assertEquals("example.org", host("https://www.example.org/a?b=1"))
        assertEquals("moodle.schule.de", host("https://moodle.schule.de/mod/url/view.php?id=4"))
        assertEquals("", host(""))
        assertEquals("", host("kein link"))
    }

    private fun d(date: String, overdue: Boolean = false, name: String = date, module: String = "assign", cmid: Long = 7) =
        MoodleDeadline(name = name, course = "Mathe", course_id = 3, module = module, date = date, time = "23:59",
            overdue = overdue, cmid = cmid)

    @Test fun grouping() {
        val list = listOf(
            d("2026-12-09", name = "a"),
            d("2026-12-08", name = "b"),
            d("2026-12-05", name = "c"), // past date: overdue even without the flag
            d("2026-12-09", name = "e"),
            d("2026-12-10", overdue = true, name = "f"),
        )
        val groups = groupDeadlines(list, today)
        assertEquals(listOf(OVERDUE, "2026-12-08", "2026-12-09"), groups.map { it.first })
        assertEquals(listOf("c", "f"), groups[0].second.map { it.name })
        assertEquals(listOf("a", "e"), groups[2].second.map { it.name })
        assertEquals("Überfällig", groupLabel(OVERDUE, today))
        assertEquals("Morgen, 08.12.", groupLabel("2026-12-08", today))
    }

    @Test fun deadlineRows() {
        assertEquals(Tone.Red, deadlineTone(OVERDUE, d("2026-12-09"), today))
        assertEquals(Tone.Yellow, deadlineTone("2026-12-07", d("2026-12-07"), today))
        assertEquals(Tone.Yellow, deadlineTone("2026-12-08", d("2026-12-08"), today))
        assertEquals(Tone.Neutral, deadlineTone("2026-12-09", d("2026-12-09"), today))
        assertEquals("exam", deadlineIcon("quiz"))
        assertEquals("notebook", deadlineIcon("assign"))
        assertEquals("Mathe · bis 23:59 Uhr · Aufgabe", deadlineSub(d("2026-12-09")))
        assertEquals("Mathe · bis 23:59 Uhr", deadlineSub(d("2026-12-09", module = "bigbluebutton")))
        assertTrue(opensInApp(d("2026-12-09")))
        assertFalse(opensInApp(d("2026-12-09", cmid = 0)))
        assertFalse(opensInApp(d("2026-12-09", module = "quiz")))
        assertEquals("#/moodle?course=3&assign=7", assignHash(3, 7))
    }

    @Test fun courseTexts() {
        val now = Instant.parse("2026-12-07T12:00:00Z")
        assertEquals("3 Dateien offline · geprüft vor 5 Min.",
            courseSub(MoodleCourse(selected = true, files = 3, checked_at = "2026-12-07T11:55:00Z"), now))
        assertEquals("geprüft noch nie", courseSub(MoodleCourse(selected = true), now))
        assertEquals("M-LK", courseSub(MoodleCourse(short = "M-LK"), now))
        assertEquals(
            listOf("Max Muster · Schul-Moodle", "Stand noch nie · Letzter Fehler: Anmeldung abgelaufen", "Offline gespeichert: nichts"),
            footerLines(MoodleStatus(user = "Max Muster", site = "Schul-Moodle", last_error = "Anmeldung abgelaufen"), now),
        )
        assertEquals("Offline gespeichert: 2,0 MB", footerLines(MoodleStatus(mirror_bytes = 2L * 1024 * 1024), now)[2])
        assertEquals("Nicht ausgewählt: Dateien kommen beim Antippen direkt aus Moodle. Stand gerade eben.",
            courseStateLine(false, "2026-12-07T11:59:50Z", now))
        assertEquals("Automatisch aktualisieren", pinLabel(false))
        assertEquals("Nicht mehr automatisch aktualisieren", pinLabel(true))
    }

    @Test fun moduleRules() {
        val file = MoodleFile(id = "a".repeat(24), name = "Blatt.pdf", size = 2048, folder = "Woche 1", mtime = "2026-12-01T10:00+01:00")
        assertEquals("Woche 1 · 2 KB · 01.12.", fileMeta(file))
        assertEquals("", fileMeta(MoodleFile()))

        val single = MoodleModule(type = "resource", name = "Blatt", files = listOf(file))
        assertEquals(ModuleKind.SingleFile, moduleKind(single))
        val empty = MoodleModule(type = "resource", name = "Leer")
        assertEquals(ModuleKind.Generic, moduleKind(empty))
        assertFalse(showHead(empty))
        assertTrue(showHead(MoodleModule(type = "resource", files = listOf(file, file))))
        assertTrue(showHead(MoodleModule(type = "forum")))

        val url = MoodleModule(type = "url", name = "Duden", link = "https://www.duden.de/x", url = "https://moodle.x/mod/url/view.php?id=1")
        assertEquals("https://www.duden.de/x", openUrl(url))
        assertEquals("Link · duden.de", headSub(url))
        assertEquals("link", headIcon("url"))

        val quiz = MoodleModule(type = "quiz", name = "Test 1", url = "https://moodle.x/mod/quiz/view.php?id=2")
        assertEquals("https://moodle.x/mod/quiz/view.php?id=2", openUrl(quiz))
        assertEquals("Test · in Moodle", headSub(quiz))

        val quizText = quiz.copy(text = "Bitte vorbereiten")
        assertEquals("", openUrl(quizText))
        assertEquals("Test", headSub(quizText))
        assertNull(headSub(MoodleModule(type = "bigbluebuttonbn", url = "https://moodle.x/b")))

        assertEquals(ModuleKind.Plain, moduleKind(MoodleModule(type = "label")))
        assertEquals(ModuleKind.Plain, moduleKind(MoodleModule(type = "files")))
        assertEquals(ModuleKind.Subsection, moduleKind(MoodleModule(type = "subsection")))
        val assign = MoodleModule(type = "assign", assign = MoodleAssignInfo(due = "2026-12-09T23:59+01:00"))
        assertEquals(ModuleKind.Assign, moduleKind(assign))
        assertEquals("Aufgabe · bis 09.12. 23:59 Uhr", assignRowSub(assign))
        assertEquals("Aufgabe", assignRowSub(MoodleModule(type = "assign")))
    }

    @Test fun assignmentTiles() {
        val a = MoodleAssignment(
            assign = MoodleAssignInfo(due = "2026-12-09T23:59+01:00", cutoff = "2026-12-10T12:00+01:00"),
            status = "draft",
        )
        assertEquals("Übermorgen, 09.12. um 23:59 Uhr", dueValue(a, today))
        assertEquals("Letzte Abgabe Donnerstag, 10.12. um 12:00 Uhr", dueNote(a, today))
        val ext = a.copy(extension = "2026-12-14T08:00+01:00")
        assertEquals("Mo 14.12. um 08:00 Uhr", dueValue(ext, today))
        assertEquals("verlängert", dueNote(ext, today))
        assertEquals("ohne Frist", dueValue(MoodleAssignment(), today))
        assertNull(dueNote(MoodleAssignment(), today))
        assertEquals("Entwurf, noch nicht abgegeben", statusLabel("draft"))
        assertEquals("odd", statusLabel("odd"))
        assertEquals("", statusNote(a, today))
        assertEquals(" · Bewertung: 12 Punkte", statusNote(a.copy(grade = "12 Punkte"), today))
        assertEquals("zuletzt Heute, 07.12. um 09:30 Uhr", statusNote(a.copy(modified = "2026-12-07T09:30+01:00"), today))
    }

    @Test fun limitsAndAccept() {
        assertEquals("höchstens 1 Datei · je 20 MB · Erlaubt: .pdf, .docx",
            limitsLine(MoodleAssignInfo(max_files = 1, max_bytes = 20L * 1024 * 1024, types = ".pdf,.docx")))
        assertEquals("höchstens 3 Dateien", limitsLine(MoodleAssignInfo(max_files = 3)))
        assertEquals("", limitsLine(MoodleAssignInfo()))
        assertEquals(listOf("pdf", "docx"), acceptExtensions(".pdf, .DOCX"))
        assertNull(acceptExtensions(".pdf,document"))
        assertNull(acceptExtensions(""))
    }

    @Test fun validation() {
        val info = MoodleAssignInfo(file_enabled = true, max_files = 2, max_bytes = 1000)
        assertEquals("Höchstens 2 Dateien erlaubt.", validateSubmission(info, listOf(1, 1), 1, null, false, false, true))
        assertEquals("Höchstens 1 Datei erlaubt.",
            validateSubmission(info.copy(max_files = 1), listOf(1, 1), 0, null, false, false, true))
        assertEquals("Eine Datei ist größer als 1 KB.", validateSubmission(info, listOf(2000), 0, null, false, false, true))
        // Unknown size (-1) passes the size check.
        assertNull(validateSubmission(info, listOf(-1), 0, null, false, false, true))
        assertEquals("Bitte mindestens eine Datei auswählen.", validateSubmission(info, emptyList(), 0, "  ", false, false, true))
        assertEquals("Bitte einen Text eingeben.",
            validateSubmission(MoodleAssignInfo(text_enabled = true), emptyList(), 0, "", false, false, true))
        assertEquals("Bitte die Erklärung bestätigen.", validateSubmission(info, emptyList(), 1, null, true, false, true))
        // A draft does not need the statement.
        assertNull(validateSubmission(info, emptyList(), 1, null, true, false, false))
        assertNull(validateSubmission(info, listOf(10), 1, null, true, true, true))
    }

    @Test fun confirmTexts() {
        assertEquals("Jetzt abgeben: „Aufsatz“?\nDateien:\n• alt.pdf\n• neu.pdf\nWird entfernt:\n• weg.pdf",
            confirmText("Aufsatz", true, listOf("alt.pdf", "neu.pdf"), listOf("weg.pdf")))
        assertEquals("Als Entwurf speichern: „Aufsatz“?", confirmText("Aufsatz", false, emptyList(), emptyList()))
    }

    @Test fun uploadErrors() {
        assertEquals("Die Datei ist zu groß für die App (höchstens 95 MB).",
            uploadErrorText(ApiError(413, "x", "Die Datei ist zu groß für die App (höchstens 95 MB)."), "a.pdf"))
        assertEquals("a.pdf ist zu groß zum Hochladen.", uploadErrorText(ApiError(413, "Fehler 413"), "a.pdf"))
        assertEquals("Hochladen fehlgeschlagen (500)", uploadErrorText(ApiError(500, "Fehler 500"), "a.pdf"))
        assertEquals(ApiError.NO_CONNECTION, uploadErrorText(ApiError.offline(), "a.pdf"))
    }

    @Test fun ids() {
        assertEquals(12L, digitsOrNull("12"))
        assertNull(digitsOrNull("12a"))
        assertNull(digitsOrNull(""))
        assertNull(digitsOrNull(null))
        assertNull(digitsOrNull("-1"))
    }

    @Test fun decodesOverview() {
        val json = """
            {"today":"2026-12-07","now":"2026-12-07T10:00+01:00",
             "status":{"available":true,"connected":true,"needs_login":false,"site":"Moodle","user":"Max","username":"max",
                       "last_success":"2026-12-07T09:58:00+01:00","last_error":null,"mirror_bytes":123456789,
                       "mirror_cap":1073741824,"max_selected":10},
             "deadlines":[{"id":"55","name":"Aufsatz","course_id":3,"course":"Deutsch","module":"assign",
                           "due":"2026-12-09T23:59+01:00","date":"2026-12-09","time":"23:59","overdue":false,
                           "action":"Abgabe hinzufügen","url":"https://m.x/mod/assign/view.php?id=7","cmid":7}],
             "courses":[{"id":3,"name":"Deutsch","short":"D-GK","favourite":true,"hidden":false,"selected":true,
                         "checked_at":null,"files":4}]}
        """.trimIndent()
        val o = ApiJson.decodeFromString(MoodleOverview.serializer(), json)
        assertEquals(123456789L, o.status.mirror_bytes)
        assertEquals(7L, o.deadlines[0].cmid)
        assertEquals("55", o.deadlines[0].id)
        assertTrue(o.courses[0].selected)
        assertNull(o.courses[0].checked_at)
    }

    @Test fun decodesCourseAndAssignment() {
        val course = """
            {"course":{"id":3,"name":"Deutsch","short":"D","favourite":false,"hidden":false,"selected":false},
             "checked_at":"2026-12-07T09:00:00+01:00","fetched_at":"2026-12-07T09:00:00+01:00",
             "sections":[{"name":"Allgemeines","summary":"","links":[{"label":"Duden","url":"https://www.duden.de"}],
               "modules":[
                 {"id":0,"name":"","type":"files","url":"","text":"","links":[],"link":"",
                  "files":[{"id":"0123456789abcdef01234567","name":"a.pdf","folder":"","size":3000000000,"mtime":null,
                            "mime":"application/pdf","stored":false,"skip":null}]},
                 {"id":9,"name":"Teil 2","type":"subsection","url":"https://m.x/mod/subsection/view.php?id=9","text":"Hinweis",
                  "links":[],"link":"","files":[],
                  "modules":[{"id":10,"name":"Aufsatz","type":"assign","url":"https://m.x/mod/assign/view.php?id=10",
                              "text":"","links":[],"link":"","files":[],
                              "assign":{"id":4,"due":null,"cutoff":null,"opens":null,"file_enabled":true,"max_files":2,
                                        "max_bytes":0,"types":"","text_enabled":false,"text_limit":0,"drafts":true,
                                        "statement":"","nosubmissions":false}}]}]}]}
        """.trimIndent()
        val detail = ApiJson.decodeFromString(MoodleCourseDetail.serializer(), course)
        val modules = detail.sections[0].modules
        assertEquals(3000000000L, modules[0].files[0].size)
        assertNull(modules[0].files[0].skip)
        assertEquals(ModuleKind.Subsection, moduleKind(modules[1]))
        assertEquals(10L, modules[1].modules[0].id)
        assertNull(modules[1].modules[0].assign?.due)

        val assign = """
            {"course":{"id":3,"name":"Deutsch","short":"D","favourite":false,"hidden":false,"selected":false},
             "cmid":10,"name":"Aufsatz","text":"Schreibe …","links":[],"files":[],"url":"https://m.x/mod/assign/view.php?id=10",
             "assign":{"id":4,"due":"2026-12-09T23:59+01:00","cutoff":null,"opens":null,"file_enabled":true,"max_files":2,
                       "max_bytes":1048576,"types":".pdf","text_enabled":true,"text_limit":0,"drafts":false,
                       "statement":"Ich versichere …","nosubmissions":false},
             "status":"submitted","modified":"2026-12-06T18:00+01:00",
             "submitted_files":[{"id":"0123456789abcdef01234567","name":"aufsatz.pdf","size":2048,"mime":"application/pdf"}],
             "submitted_text":"","can_edit":true,"can_submit":true,"locked":false,"grading":"notgraded","grade":"",
             "feedback":"","extension":null}
        """.trimIndent()
        val a = ApiJson.decodeFromString(MoodleAssignment.serializer(), assign)
        assertEquals(10L, a.cmid)
        assertEquals(1048576L, a.assign.max_bytes)
        assertEquals("aufsatz.pdf", a.submitted_files[0].name)
        assertNull(a.extension)
    }
}
