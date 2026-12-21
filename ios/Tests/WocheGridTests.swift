import XCTest
@testable import Schule

final class WocheGridTests: XCTestCase {
    func testMissingFirstPeriodAndClashingExamKeepLessonsAligned() {
        let second = LessonDto(hour: "2", start: "08:40", subject: "Mathematik und Naturwissenschaften")
        let first = LessonDto(hour: "1", subject: "Bio")
        let days = [
            WeekDayDto(lessons: [second]),
            WeekDayDto(lessons: [first, second], exams: [ExamDto(subject: "Test", start: "08:40")]),
            WeekDayDto(lessons: [first])
        ]
        XCTAssertEqual(weekGridRows(days), [
            [.empty, .items([.lesson(first, "")]), .items([.lesson(first, "")])],
            [.empty, .items([.exam("", "Test", "08:40")]), .empty],
            [.items([.lesson(second, "")]), .items([.lesson(second, "")]), .empty]
        ])
    }

    func testSpansHolidaysLeavesAndEventsStayInTheirOwnColumns() {
        let pair = LessonDto(hour: "1–2", subject: "Sport")
        let exam = ExamDto(subject: "Deutsch", type: "Klausur", span: "1–3")
        let days = [
            WeekDayDto(lessons: [pair], events: [EventDto(title: "Fest", allDay: true)]),
            WeekDayDto(exams: [exam], leaves: [LeaveDto(hours: "4. Std")]),
            WeekDayDto(holiday: "Ferien")
        ]
        XCTAssertEqual(weekGridRows(days), [
            [.empty, .items([.leave("4. Std")]), .note("Ferien")],
            [.items([.lesson(pair, "")]), .items([examRow(exam)]), .empty],
            [.items([.event("Fest", "")]), .empty, .empty]
        ])
    }
}
