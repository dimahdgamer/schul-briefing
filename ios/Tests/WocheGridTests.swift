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
        let grid = weekGrid(days)
        XCTAssertEqual(grid.rowCount, 2)
        XCTAssertEqual(grid.blocks, [
            WeekBlock(column: 0, from: 1, to: 1, rows: [.lesson(second, "")]),
            WeekBlock(column: 1, from: 0, to: 0, rows: [.lesson(first, "")]),
            WeekBlock(column: 1, from: 1, to: 1, rows: [.exam("", "Test", "08:40"), .lesson(second, "")]),
            WeekBlock(column: 2, from: 0, to: 0, rows: [.lesson(first, "")])
        ])
    }

    func testDoublePeriodCoversTwoRowsAndFreePeriodsDisappear() {
        let double = LessonDto(hour: "3–4", subject: "Mathematik")
        let single = LessonDto(hour: "4", subject: "Geschichte", state: "cancelled")
        let extra = LessonDto(hour: "4", subject: "Unterricht", state: "extra")
        let late = LessonDto(hour: "8/9", subject: "Sport")
        let grid = weekGrid([
            WeekDayDto(lessons: [double, late]),
            WeekDayDto(lessons: [single, extra])
        ])
        // Periods 3, 4, 8 and 9 stay. Period 7 is free on each day.
        XCTAssertEqual(grid.rowCount, 4)
        XCTAssertEqual(grid.blocks.map { [$0.column, $0.from, $0.to, $0.rows.count] },
                       [[0, 0, 1, 1], [0, 2, 3, 1], [1, 1, 1, 2]])
    }

    func testOverlappingSpansBecomeOneBlock() {
        let exam = ExamDto(subject: "Deutsch", type: "Klausur", span: "3–5")
        let grid = weekGrid([WeekDayDto(
            lessons: [LessonDto(hour: "3–4", subject: "Bio"), LessonDto(hour: "5–6", subject: "Kunst")], exams: [exam]
        )])
        XCTAssertEqual(grid.blocks.map { [$0.from, $0.to, $0.rows.count] }, [[0, 3, 3]])
    }

    func testClockTimesWithoutPeriodsFindTheirRows() {
        // 15:00 to 17:15 are the periods 9 to 11.
        let own = LessonDto(start: "15:00", end: "17:15", subject: "Russisch")
        let reference = LessonDto(hour: "9", subject: "AG")
        let grid = weekGrid([WeekDayDto(lessons: [own]), WeekDayDto(lessons: [reference])])
        XCTAssertEqual(grid.blocks.map { [$0.from, $0.to] }, [[0, 2], [0, 0]])
    }

    func testHolidaysLeavesAndEventsStayInTheirOwnColumns() {
        let pair = LessonDto(hour: "1–2", subject: "Sport")
        let exam = ExamDto(subject: "Deutsch", type: "Klausur", span: "1–3")
        let grid = weekGrid([
            WeekDayDto(lessons: [pair], events: [EventDto(title: "Fest", allDay: true)]),
            WeekDayDto(exams: [exam], leaves: [LeaveDto(hours: "4. Std")]),
            WeekDayDto(holiday: "Ferien")
        ])
        XCTAssertEqual(grid.notes, [2: "Ferien"])
        XCTAssertEqual(grid.leaves, [1: [.leave("4. Std")]])
        XCTAssertEqual(grid.events, [0: [.event("Fest", "")]])
        XCTAssertEqual(grid.rowCount, 3)
        XCTAssertEqual(weekGrid([WeekDayDto(holiday: "Ferien")]).rowCount, 0)
    }
}
