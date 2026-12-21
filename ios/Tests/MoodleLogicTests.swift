import XCTest
@testable import Schule

final class MoodleLogicTests: XCTestCase {
    let today = "2026-12-07"

    func testSizes() {
        XCTAssertEqual(mdlSize(0), "")
        XCTAssertEqual(mdlSize(100), "1 KB")
        XCTAssertEqual(mdlSize(1536), "2 KB")
        XCTAssertEqual(mdlSize(1024 * 1024 - 1), "1024 KB")
        XCTAssertEqual(mdlSize(1572864), "1,5 MB")
        XCTAssertEqual(mdlSize(10 * 1024 * 1024), "10 MB")
        XCTAssertEqual(mdlSize(95 * 1024 * 1024), "95 MB")
    }

    func testDayLabels() {
        XCTAssertEqual(dayLabel("2026-12-07", today), "Heute, 07.12.")
        XCTAssertEqual(dayLabel("2026-12-08", today), "Morgen, 08.12.")
        XCTAssertEqual(dayLabel("2026-12-09", today), "Übermorgen, 09.12.")
        XCTAssertEqual(dayLabel("2026-12-06", today), "Gestern, 06.12.")
        XCTAssertEqual(dayLabel("2026-12-11", today), "Freitag, 11.12.")
        XCTAssertEqual(dayLabel("2026-12-14", today), "Mo 14.12.")
        XCTAssertEqual(dueText("2026-12-09T23:59+01:00", today), "Übermorgen, 09.12. um 23:59 Uhr")
        XCTAssertEqual(dueText("2026-12-31T08:00+01:00", today), "Do 31.12. um 08:00 Uhr")
        XCTAssertEqual(dueText(nil, today), "")
    }

    func testHosts() {
        XCTAssertEqual(host("https://www.example.org/a?b=1"), "example.org")
        XCTAssertEqual(host("https://moodle.schule.de/mod/url/view.php?id=4"), "moodle.schule.de")
        XCTAssertEqual(host(""), "")
        XCTAssertEqual(host("kein link"), "")
    }

    private func deadline(_ date: String, overdue: Bool = false, name: String? = nil,
                          module: String = "assign", cmid: Int64 = 7) -> MoodleDeadline {
        MoodleDeadline(name: name ?? date, courseId: 3, course: "Mathe", module: module,
                       date: date, time: "23:59", overdue: overdue, cmid: cmid)
    }

    func testGrouping() {
        let groups = groupDeadlines([
            deadline("2026-12-09", name: "a"), deadline("2026-12-08", name: "b"),
            deadline("2026-12-05", name: "c"), deadline("2026-12-09", name: "e"),
            deadline("2026-12-10", overdue: true, name: "f")
        ], today)
        XCTAssertEqual(groups.map { $0.key }, [OVERDUE, "2026-12-08", "2026-12-09"])
        XCTAssertEqual(groups[0].items.map(\.name), ["c", "f"])
        XCTAssertEqual(groups[2].items.map(\.name), ["a", "e"])
        XCTAssertEqual(groupLabel(OVERDUE, today), "Überfällig")
        XCTAssertEqual(groupLabel("2026-12-08", today), "Morgen, 08.12.")
    }

    func testDeadlineRows() {
        XCTAssertEqual(deadlineTone(OVERDUE, deadline("2026-12-09"), today), .red)
        XCTAssertEqual(deadlineTone("2026-12-07", deadline("2026-12-07"), today), .yellow)
        XCTAssertEqual(deadlineTone("2026-12-08", deadline("2026-12-08"), today), .yellow)
        XCTAssertEqual(deadlineTone("2026-12-09", deadline("2026-12-09"), today), .neutral)
        XCTAssertEqual(deadlineIcon("quiz"), "exam")
        XCTAssertEqual(deadlineIcon("assign"), "notebook")
        XCTAssertEqual(deadlineSub(deadline("2026-12-09")), "Mathe · bis 23:59 Uhr · Aufgabe")
        XCTAssertEqual(deadlineSub(deadline("2026-12-09", module: "bigbluebutton")), "Mathe · bis 23:59 Uhr")
        XCTAssertTrue(opensInApp(deadline("2026-12-09")))
        XCTAssertFalse(opensInApp(deadline("2026-12-09", cmid: 0)))
        XCTAssertFalse(opensInApp(deadline("2026-12-09", module: "quiz")))
        XCTAssertEqual(assignHash(3, 7), "#/moodle?course=3&assign=7")
    }

    func testCourseTexts() throws {
        let now = try XCTUnwrap(parseTimestamp("2026-12-07T12:00:00Z"))
        XCTAssertEqual(courseSub(MoodleCourse(selected: true, checkedAt: "2026-12-07T11:55:00Z", files: 3), now),
                       "3 Dateien offline · geprüft vor 5 Min.")
        XCTAssertEqual(courseSub(MoodleCourse(selected: true), now), "geprüft noch nie")
        XCTAssertEqual(courseSub(MoodleCourse(short: "M-LK"), now), "M-LK")
        let status = MoodleStatus(site: "Schul-Moodle", user: "Max Muster", lastError: "Anmeldung abgelaufen")
        XCTAssertEqual(footerLines(status, now), [
            "Max Muster · Schul-Moodle", "Stand noch nie · Letzter Fehler: Anmeldung abgelaufen", "Offline gespeichert: nichts"
        ])
        XCTAssertEqual(footerLines(MoodleStatus(mirrorBytes: 2 * 1024 * 1024), now)[2], "Offline gespeichert: 2,0 MB")
        XCTAssertEqual(courseStateLine(false, "2026-12-07T11:59:50Z", now),
                       "Nicht ausgewählt: Dateien kommen beim Antippen direkt aus Moodle. Stand gerade eben.")
        XCTAssertEqual(pinLabel(false), "Automatisch aktualisieren")
        XCTAssertEqual(pinLabel(true), "Nicht mehr automatisch aktualisieren")
    }

    func testModuleRules() {
        let file = MoodleFile(id: String(repeating: "a", count: 24), name: "Blatt.pdf", folder: "Woche 1",
                              size: 2048, mtime: "2026-12-01T10:00+01:00")
        XCTAssertEqual(fileMeta(file), "Woche 1 · 2 KB · 01.12.")
        XCTAssertEqual(fileMeta(MoodleFile()), "")
        XCTAssertEqual(moduleKind(MoodleModule(type: "resource", name: "Blatt", files: [file])), .singleFile)
        let empty = MoodleModule(type: "resource", name: "Leer")
        XCTAssertEqual(moduleKind(empty), .generic)
        XCTAssertFalse(showHead(empty))
        XCTAssertTrue(showHead(MoodleModule(type: "resource", files: [file, file])))
        XCTAssertTrue(showHead(MoodleModule(type: "forum")))
        let link = MoodleModule(type: "url", name: "Duden", link: "https://www.duden.de/x",
                                url: "https://moodle.x/mod/url/view.php?id=1")
        XCTAssertEqual(openUrl(link), "https://www.duden.de/x")
        XCTAssertEqual(headSub(link), "Link · duden.de")
        XCTAssertEqual(headIcon("url"), "link")
        var quiz = MoodleModule(type: "quiz", name: "Test 1", url: "https://moodle.x/mod/quiz/view.php?id=2")
        XCTAssertEqual(openUrl(quiz), "https://moodle.x/mod/quiz/view.php?id=2")
        XCTAssertEqual(headSub(quiz), "Test · in Moodle")
        quiz.text = "Bitte vorbereiten"
        XCTAssertEqual(openUrl(quiz), "")
        XCTAssertEqual(headSub(quiz), "Test")
        XCTAssertNil(headSub(MoodleModule(type: "bigbluebuttonbn", url: "https://moodle.x/b")))
        XCTAssertEqual(moduleKind(MoodleModule(type: "label")), .plain)
        XCTAssertEqual(moduleKind(MoodleModule(type: "files")), .plain)
        XCTAssertEqual(moduleKind(MoodleModule(type: "subsection")), .subsection)
        let assignment = MoodleModule(type: "assign", assign: MoodleAssignInfo(due: "2026-12-09T23:59+01:00"))
        XCTAssertEqual(moduleKind(assignment), .assign)
        XCTAssertEqual(assignRowSub(assignment), "Aufgabe · bis 09.12. 23:59 Uhr")
        XCTAssertEqual(assignRowSub(MoodleModule(type: "assign")), "Aufgabe")
    }

    func testAssignmentTiles() {
        var assignment = MoodleAssignment(
            assign: MoodleAssignInfo(due: "2026-12-09T23:59+01:00", cutoff: "2026-12-10T12:00+01:00"),
            status: "draft"
        )
        XCTAssertEqual(dueValue(assignment, today), "Übermorgen, 09.12. um 23:59 Uhr")
        XCTAssertEqual(dueNote(assignment, today), "Letzte Abgabe Donnerstag, 10.12. um 12:00 Uhr")
        assignment.extensionDate = "2026-12-14T08:00+01:00"
        XCTAssertEqual(dueValue(assignment, today), "Mo 14.12. um 08:00 Uhr")
        XCTAssertEqual(dueNote(assignment, today), "verlängert")
        XCTAssertEqual(dueValue(MoodleAssignment(), today), "ohne Frist")
        XCTAssertNil(dueNote(MoodleAssignment(), today))
        XCTAssertEqual(statusLabel("draft"), "Entwurf, noch nicht abgegeben")
        XCTAssertEqual(statusLabel("odd"), "odd")
        XCTAssertEqual(statusNote(assignment, today), "")
        assignment.grade = "12 Punkte"
        XCTAssertEqual(statusNote(assignment, today), " · Bewertung: 12 Punkte")
        assignment.grade = nil
        assignment.modified = "2026-12-07T09:30+01:00"
        XCTAssertEqual(statusNote(assignment, today), "zuletzt Heute, 07.12. um 09:30 Uhr")
    }

    func testLimitsAndAccept() {
        let info = MoodleAssignInfo(maxFiles: 1, maxBytes: 20 * 1024 * 1024, types: ".pdf,.docx")
        XCTAssertEqual(limitsLine(info), "höchstens 1 Datei · je 20 MB · Erlaubt: .pdf, .docx")
        XCTAssertEqual(limitsLine(MoodleAssignInfo(maxFiles: 3)), "höchstens 3 Dateien")
        XCTAssertEqual(limitsLine(MoodleAssignInfo()), "")
        XCTAssertEqual(acceptExtensions(".pdf, .DOCX"), ["pdf", "docx"])
        XCTAssertNil(acceptExtensions(".pdf,document"))
        XCTAssertNil(acceptExtensions(""))
    }

    func testValidation() {
        let info = MoodleAssignInfo(fileEnabled: true, maxFiles: 2, maxBytes: 1000)
        XCTAssertEqual(validateSubmission(info, [1, 1], 1, nil, false, false, true), "Höchstens 2 Dateien erlaubt.")
        XCTAssertEqual(validateSubmission(MoodleAssignInfo(maxFiles: 1), [1, 1], 0, nil, false, false, true),
                       "Höchstens 1 Datei erlaubt.")
        XCTAssertEqual(validateSubmission(info, [2000], 0, nil, false, false, true), "Eine Datei ist größer als 1 KB.")
        XCTAssertNil(validateSubmission(info, [-1], 0, nil, false, false, true))
        XCTAssertEqual(validateSubmission(info, [], 0, "  ", false, false, true), "Bitte mindestens eine Datei auswählen.")
        XCTAssertEqual(validateSubmission(MoodleAssignInfo(textEnabled: true), [], 0, "", false, false, true),
                       "Bitte einen Text eingeben.")
        XCTAssertEqual(validateSubmission(info, [], 1, nil, true, false, true), "Bitte die Erklärung bestätigen.")
        XCTAssertNil(validateSubmission(info, [], 1, nil, true, false, false))
        XCTAssertNil(validateSubmission(info, [10], 1, nil, true, true, true))
    }

    func testConfirmTexts() {
        XCTAssertEqual(confirmText("Aufsatz", true, ["alt.pdf", "neu.pdf"], ["weg.pdf"]),
                       "Jetzt abgeben: „Aufsatz“?\nDateien:\n• alt.pdf\n• neu.pdf\nWird entfernt:\n• weg.pdf")
        XCTAssertEqual(confirmText("Aufsatz", false, [], []), "Als Entwurf speichern: „Aufsatz“?")
    }

    func testUploadErrors() {
        let message = "Die Datei ist zu groß für die App (höchstens 95 MB)."
        XCTAssertEqual(uploadErrorText(ApiError(413, message: "x", detail: message), "a.pdf"), message)
        XCTAssertEqual(uploadErrorText(ApiError(413), "a.pdf"), "a.pdf ist zu groß zum Hochladen.")
        XCTAssertEqual(uploadErrorText(ApiError(500), "a.pdf"), "Hochladen fehlgeschlagen (500)")
        XCTAssertEqual(uploadErrorText(ApiError.offline(), "a.pdf"), ApiError.noConnection)
    }

    func testIds() {
        XCTAssertEqual(digitsOrNull("12"), 12)
        for id in ["12a", "", nil, "-1", "１２", "9223372036854775808"] { XCTAssertNil(digitsOrNull(id)) }
    }

    func testDecodesOverview() throws {
        let json = #"""
        {"today":"2026-12-07","now":"2026-12-07T10:00+01:00",
         "status":{"available":true,"connected":true,"needs_login":false,"site":"Moodle","user":"Max","username":"max",
                   "last_success":"2026-12-07T09:58:00+01:00","last_error":null,"mirror_bytes":123456789,
                   "mirror_cap":1073741824,"max_selected":10},
         "deadlines":[{"id":"55","name":"Aufsatz","course_id":3,"course":"Deutsch","module":"assign",
                       "due":"2026-12-09T23:59+01:00","date":"2026-12-09","time":"23:59","overdue":false,
                       "action":"Abgabe hinzufügen","url":"https://m.x/mod/assign/view.php?id=7","cmid":7}],
         "courses":[{"id":3,"name":"Deutsch","short":"D-GK","favourite":true,"hidden":false,"selected":true,
                     "checked_at":null,"files":4}]}
        """#
        let result = try JSONDecoder().decode(MoodleOverview.self, from: Data(json.utf8))
        XCTAssertEqual(result.status.mirrorBytes, 123456789)
        XCTAssertEqual(result.deadlines.first?.cmid, 7)
        XCTAssertEqual(result.deadlines.first?.id, "55")
        XCTAssertEqual(result.courses.first?.selected, true)
        XCTAssertNil(result.courses.first?.checkedAt)
    }

    func testDecodesCourseAndAssignment() throws {
        let course = #"""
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
        """#
        let detail = try JSONDecoder().decode(MoodleCourseDetail.self, from: Data(course.utf8))
        let modules = try XCTUnwrap(detail.sections.first?.modules)
        XCTAssertEqual(modules[0].files[0].size, 3_000_000_000)
        XCTAssertNil(modules[0].files[0].skip)
        XCTAssertEqual(moduleKind(modules[1]), .subsection)
        XCTAssertEqual(modules[1].modules[0].id, 10)
        XCTAssertNil(modules[1].modules[0].assign?.due)
        let assignment = #"""
        {"course":{"id":3,"name":"Deutsch","short":"D","favourite":false,"hidden":false,"selected":false},
         "cmid":10,"name":"Aufsatz","text":"Schreibe …","links":[],"files":[],"url":"https://m.x/mod/assign/view.php?id=10",
         "assign":{"id":4,"due":"2026-12-09T23:59+01:00","cutoff":null,"opens":null,"file_enabled":true,"max_files":2,
                   "max_bytes":1048576,"types":".pdf","text_enabled":true,"text_limit":0,"drafts":false,
                   "statement":"Ich versichere …","nosubmissions":false},
         "status":"submitted","modified":"2026-12-06T18:00+01:00",
         "submitted_files":[{"id":"0123456789abcdef01234567","name":"aufsatz.pdf","size":2048,"mime":"application/pdf"}],
         "submitted_text":"","can_edit":true,"can_submit":true,"locked":false,"grading":"notgraded","grade":"",
         "feedback":"","extension":null}
        """#
        let result = try JSONDecoder().decode(MoodleAssignment.self, from: Data(assignment.utf8))
        XCTAssertEqual(result.cmid, 10)
        XCTAssertEqual(result.assign.maxBytes, 1048576)
        XCTAssertEqual(result.submittedFiles.first?.name, "aufsatz.pdf")
        XCTAssertNil(result.extensionDate)
    }
}
