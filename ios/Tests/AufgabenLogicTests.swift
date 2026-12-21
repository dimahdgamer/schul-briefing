import Foundation
import XCTest
@testable import Schule

final class AufgabenLogicTests: XCTestCase {
    private let today = "2026-12-07"

    private func homework(_ id: String, _ due: String) -> Homework {
        Homework(id: id, subject: "Mathe", due: due)
    }

    func testTabs() {
        XCTAssertEqual(tabOf(nil), "hausaufgaben")
        XCTAssertEqual(tabOf("quatsch"), "hausaufgaben")
        XCTAssertEqual(tabOf("eva"), "eva")
        XCTAssertEqual(tabHash("hausaufgaben"), "#/aufgaben")
        XCTAssertEqual(tabHash("klausuren"), "#/aufgaben?tab=klausuren")
    }

    func testHomeworkWindowDropsOldAndEmptyDue() {
        let items = [homework("a", "2026-11-23"), homework("b", "2026-11-22"),
                     homework("c", ""), homework("d", "2026-12-09")]
        XCTAssertEqual(homeworkWindow(items, today).map(\.id), ["a", "d"])
    }

    func testHomeworkGroupsSortAndOlderLast() {
        let items = [homework("1", "2026-12-01"), homework("2", "2026-12-10"),
                     homework("3", today), homework("4", "2026-12-08"), homework("5", "2026-12-10")]
        let groups = homeworkGroups(items, today)
        XCTAssertEqual(groups.map(\.key), [today, "2026-12-08", "2026-12-10", OLDER])
        XCTAssertEqual(groups.map(\.label), ["Heute", "Morgen", "Donnerstag · Do 10.12.", "Frühere"])
        XCTAssertEqual(groups.first(where: { $0.key == "2026-12-10" })?.items.map(\.id), ["2", "5"])
    }

    func testHomeworkLabels() {
        XCTAssertEqual(homeworkLabel("2026-12-09", today), "Übermorgen · Mi 09.12.")
        XCTAssertEqual(homeworkLabel("2026-12-14", today), "Mo 14.12. · Mo 14.12.")
    }

    func testHomeworkTexts() {
        XCTAssertEqual(homeworkEmptyText(true, 2), "Alles erledigt.")
        XCTAssertEqual(homeworkEmptyText(true, 0), "Keine Hausaufgaben eingetragen.")
        XCTAssertEqual(homeworkEmptyText(false, 2), "Keine Hausaufgaben eingetragen.")
        let item = Homework(subject: "Mathe", due: "2026-12-08", assigned: today, teacher: "Mül", dueEstimated: true)
        XCTAssertEqual(homeworkSub(item), "aufgegeben Mo 07.12. · Mül · Fälligkeit geschätzt")
        XCTAssertEqual(homeworkSub(Homework(due: "2026-12-08")), "aufgegeben Di 08.12.")
    }

    func testExamTexts() {
        let school = Exam(date: "2026-12-08", subject: "Mathe", hour: "3/4", start: "09:45", end: "11:15")
        XCTAssertEqual(examTime(school), "3/4. Stunde")
        XCTAssertEqual(examTitle(school), "Mathe")
        XCTAssertEqual(examWhen(school), "Dienstag, 8. Dezember, 3/4. Stunde")
        var own = Exam(date: "2026-12-08", subject: "Bio", start: "08:00", end: "09:30")
        XCTAssertEqual(examTime(own), "08:00–09:30 Uhr")
        own.end = ""
        XCTAssertEqual(examTime(own), "08:00 Uhr")
        own.start = ""
        XCTAssertEqual(examTime(own), "")
        XCTAssertEqual(examWhen(own), "Dienstag, 8. Dezember")
        let placeholder = Exam(date: "2026-12-08", subject: "kein Unterricht", hour: "5/7")
        XCTAssertEqual(examTitle(placeholder), "5/7. Stunde")
        XCTAssertEqual(examWhen(placeholder), "Dienstag, 8. Dezember")
        XCTAssertEqual(dayUnit(1), "Tag")
        XCTAssertEqual(dayUnit(0), "Tage")
    }

    func testExamLists() {
        var items = (1...12).map { Exam(id: String($0), date: String(format: "2026-11-%02d", $0)) }
        items.append(Exam(id: "x", date: today))
        XCTAssertEqual(upcomingExams(items, today).map(\.id), ["x"])
        XCTAssertEqual(pastExams(items, today).map(\.id), (5...12).reversed().map(String.init))
    }

    func testAddMinutesStopsAtMidnight() {
        XCTAssertEqual(addMinutes("08:00", 90), "09:30")
        XCTAssertEqual(addMinutes("22:29", 90), "23:59")
        XCTAssertEqual(addMinutes("22:30", 90), "")
    }

    func testLeaveTexts() {
        var day = Leave(from: "2026-12-09", to: "2026-12-09", hourFrom: "3", hourTo: "6", reason: "Arzt")
        XCTAssertEqual(hoursText(day), "3.–6. Stunde")
        XCTAssertEqual(leaveSub(day), "3.–6. Stunde · Arzt")
        XCTAssertEqual(leaveDates(day), "Mittwoch, 9. Dezember")
        XCTAssertEqual(leaveAside(day, today), "in 2 Tagen")
        day.hourTo = "3"
        XCTAssertEqual(hoursText(day), "3. Stunde")
        day.hourTo = ""
        XCTAssertEqual(hoursText(day), "3. Stunde")
        day.hourFrom = ""
        XCTAssertEqual(hoursText(day), "")
        day.to = "2026-12-11"
        XCTAssertEqual(leaveDates(day), "Mi 09.12. bis Fr 11.12.")
        day.reason = ""
        XCTAssertEqual(leaveSub(day), "ganztägig")
        day.from = "2026-12-01"
        day.to = today
        XCTAssertEqual(leaveAside(day, today), "läuft")
        day.to = "2026-12-06"
        XCTAssertEqual(leaveAside(day, today), "")
    }

    func testLeaveListsAndSheet() {
        let leaves = [
            Leave(id: "b", from: "2026-12-10", to: "2026-12-10"),
            Leave(id: "a", from: "2026-12-01", to: "2026-12-08"),
            Leave(id: "p", from: "2026-11-01", to: "2026-11-02"),
            Leave(id: "q", from: "2026-11-05", to: "2026-11-05")
        ]
        XCTAssertEqual(upcomingLeaves(leaves, today).map(\.id), ["a", "b"])
        XCTAssertEqual(pastLeaves(leaves, today).map(\.id), ["q", "p"])
        XCTAssertEqual(leaveSheetValues(leaves[0])["to"], "")
        XCTAssertEqual(leaveSheetValues(leaves[1])["to"], "2026-12-08")
        XCTAssertTrue(singleDay(["from": "2026-12-10", "to": ""]))
        XCTAssertTrue(singleDay(["from": "2026-12-10", "to": "2026-12-10"]))
        XCTAssertFalse(singleDay(["from": "2026-12-10", "to": "2026-12-11"]))
        XCTAssertEqual(adjustedHourTo("4", "2"), "4")
        XCTAssertEqual(adjustedHourTo("4", ""), "4")
        XCTAssertNil(adjustedHourTo("4", "6"))
        XCTAssertNil(adjustedHourTo("", "6"))
        XCTAssertNil(adjustedHourTo("4", "10"))
    }

    func testAbsenceReasons() {
        XCTAssertEqual(absenceReasonText("disabled", nil), "Deine Schule gibt die Fehlzeiten nicht frei.")
        XCTAssertEqual(absenceReasonText("error", "Timeout"), "Abruf fehlgeschlagen (Timeout). Die App versucht es später erneut.")
        XCTAssertEqual(absenceReasonText("waiting", nil), "Werden beim nächsten Abruf geladen, das dauert wenige Minuten.")
    }

    func testNumbersLikeJs() {
        XCTAssertEqual(jsNum(12), "12")
        XCTAssertEqual(jsNum(0), "0")
        XCTAssertEqual(jsNum(2.5), "2,5")
        XCTAssertEqual(jsNum(33.3), "33,3")
        XCTAssertEqual(jsRound(2.5), 3)
        XCTAssertEqual(jsRound(-2.5), -2)
        XCTAssertEqual(barPercent(0, 0), 0)
        XCTAssertEqual(barPercent(4, 4), 100)
        XCTAssertEqual(barPercent(1, 100), 3)
        XCTAssertEqual(barPercent(0, 10), 0)
        XCTAssertEqual(barPercent(2, 4), 50)
        XCTAssertEqual(barPercent(0, 1, hasValue: true), 3)
    }

    func testMonthNames() {
        XCTAssertEqual(monthName("2026-01"), "Jan")
        XCTAssertEqual(monthName("2026-03"), "Mär")
        XCTAssertEqual(monthName("2026-09"), "Sep")
        XCTAssertEqual(monthName("2026-12"), "Dez")
        XCTAssertEqual(monthName("xx"), "xx")
    }

    func testDtosDecodeServerShapes() throws {
        let own = try JSONDecoder().decode(OwnData.self, from: Data("""
            {"today":"2026-12-07","exams":[],"homework":[{"id":"h1","subject":"Bio","text":"S. 4","assigned":"2026-12-07","due":""}],
             "leaves":[{"id":"l1","from":"2026-12-09","to":"2026-12-09","hour_from":"3","hour_to":"4","reason":""}],
             "courses":[{"id":"c","weekdays":[0,2]}],"subjects":["Bio"],"hours":[{"hour":"1","start":"07:55","end":"08:40"}]}
            """.utf8))
        XCTAssertEqual(own.hours.first?.hour, "1")
        XCTAssertEqual(own.homework.first?.due, "")
        let absences = try JSONDecoder().decode(Absences.self, from: Data("""
            {"today":"2026-12-07","available":false,"reason":"waiting","error":null,"fetched_at":null,"items":[],"by_subject":[],
             "totals":{"absent":0,"unexcused":0,"total":0},"unexcused_entries":0,"late_entries":0,"has_list":false,"has_statistics":false}
            """.utf8))
        XCTAssertEqual(absences.reason, "waiting")
        let eva = try JSONDecoder().decode(EvaStats.self, from: Data("""
            {"today":"2026-12-07","since":"2026-09-01","estimated_until":null,"upcoming_eva":2,
             "totals":{"eva_hours":5,"planned_hours":100,"eva_percent":5.0,"tracked_from":"2026-09-01","eva_days":3,"school_days":50,
             "weeks":10,"avg_per_week":0.5,"avg_per_school_day":0.1,"avg_per_eva_day":1.7},
             "by_subject":[{"subject":"Mathe","eva":3,"eva_tracked":3,"total":20,"percent_of_subject":15.0,"share_of_eva":60.0}],
             "by_weekday":[{"label":"Mo","eva":1,"eva_tracked":1,"total":5,"percent":20.0}],
             "by_month":[{"month":"2026-09","eva":5,"eva_tracked":5,"total":100,"percent":5.0}]}
            """.utf8))
        XCTAssertEqual(jsNum(eva.totals.evaPercent), "5")
        XCTAssertEqual(eva.bySubject.first?.percentOfSubject, 15)
    }
}
