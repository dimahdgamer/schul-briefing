import Foundation
import XCTest
@testable import Schule

final class WocheLogicTests: XCTestCase {
    func testDecodesDemoWeek() throws {
        let week = try JSONDecoder().decode(WeekDto.self, from: Data(weekJSON.utf8))
        XCTAssertEqual(week.monday, "2026-12-07")
        XCTAssertEqual(week.days.count, 5)
        XCTAssertEqual(dayNumber(week.days[0].short), "07.12.")
        XCTAssertEqual(week.days[0].lessons.first?.hour, "1–2")
        XCTAssertEqual(week.days[3].exams.first?.span, "3")
        XCTAssertEqual(weekRange(week.monday), "KW 50 · 07.12.–11.12.")
        XCTAssertEqual(weekChanges(week.days), 0)
        let exam = timelineRows(week.days[3]).first { if case .exam = $0 { return true }; return false }
        XCTAssertEqual(exam, .exam("3", "Mathematik", "Klassenarbeit"))
    }

    func testHeadings() {
        XCTAssertEqual(weekHeading("2026-12-07", "2026-12-07"), "Diese Woche")
        XCTAssertEqual(weekHeading("2026-12-14", "2026-12-07"), "Kommende Woche")
        XCTAssertEqual(weekHeading("2026-11-30", "2026-12-07"), "Vergangene Woche")
        XCTAssertNil(changesPart(0))
        XCTAssertEqual(changesPart(1), "· 1 Änderung")
        XCTAssertEqual(changesPart(3), "· 3 Änderungen")
        XCTAssertEqual(weekChanges([
            WeekDayDto(lessons: [LessonDto(state: "cancelled"), LessonDto(state: "leave"), LessonDto()]),
            WeekDayDto(lessons: [LessonDto(state: "substitution")])
        ]), 2)
    }

    func testTimelineSortAndLabels() {
        var day = WeekDayDto(
            lessons: [
                LessonDto(hour: "3", start: "09:45", subject: "Deutsch", room: "A1"),
                LessonDto(subject: "Ohne Zeit", state: "external"),
                LessonDto(hour: "1", start: "07:55", subject: "Bio", teacher: "Meyer", state: "substitution")
            ],
            exams: [
                ExamDto(subject: "Mathe", start: "09:45", end: "10:30", type: "Klausur"),
                ExamDto(subject: "Englisch", type: "Test")
            ],
            leaves: [LeaveDto()]
        )
        XCTAssertEqual(timelineRows(day), [
            .leave("ganztägig"), .exam("", "Englisch", "Test"), .lesson(day.lessons[2], "Vertr. Meyer"),
            .exam("", "Mathe", "Klausur · 09:45–10:30"), .lesson(day.lessons[0], "A1"), .lesson(day.lessons[1], "Extern")
        ])
        day.lessons = [LessonDto(start: "08:00", state: "leave")]
        day.exams = []
        XCTAssertEqual(timelineRows(day), [.lesson(day.lessons[0], "Beurlaubt")])
    }

    func testExamRows() {
        XCTAssertEqual(examRow(ExamDto(subject: "kein Unterricht", hour: "5/7", type: "Klausur")), .exam("5–7", "Klausur", "Klausur"))
        let exam = ExamDto(subject: "Mathe", start: "09:45", end: "11:15", hour: "3", type: "Klausur", span: "3–5")
        XCTAssertEqual(examRow(exam), .exam("3–5", "Mathe", "Klausur"))
        XCTAssertEqual(examRow(ExamDto(subject: "Mathe", start: "08:00")), .exam("", "Mathe", "08:00"))
    }

    func testDayBodies() {
        XCTAssertEqual(dayBody(WeekDayDto(holiday: "Weihnachtsferien")), .note("Weihnachtsferien"))
        XCTAssertEqual(dayBody(WeekDayDto()), .note("Kein Unterricht eingetragen"))
        let day = WeekDayDto(events: [EventDto(title: "Fest", allDay: true), EventDto(title: "Elternabend", start: "2026-12-08T19:00:00+01:00")])
        XCTAssertEqual(dayBody(day), .timeline(rows: [], events: [.event("Fest", ""), .event("Elternabend", "19:00")]))
    }
}
