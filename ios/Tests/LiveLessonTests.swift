import XCTest
@testable import Schule

final class LiveLessonTests: XCTestCase {
    private let today = "2026-12-08"
    private var day: DayDto {
        DayDto(date: today, schoolDay: true, lessons: [
            LessonDto(start: "07:55", end: "08:40", subject: "Englisch", room: "A115"),
            LessonDto(start: "08:40", end: "09:25", subject: "Politik", state: "cancelled"),
            LessonDto(start: "09:45", end: "10:30", subject: "Physik", room: "B3",
                      state: "room-change", originalRoom: "B2")
        ])
    }

    private func at(_ text: String) -> Date { WidgetClock.date(today, minutesOf(text)!)! }

    func testLeadAndEndAreHalfOpen() throws {
        XCTAssertNil(LiveLessonState.make(day: day, now: at("07:39")))
        let first = try XCTUnwrap(LiveLessonState.make(day: day, now: at("07:40")))
        XCTAssertEqual(first.intervalStart, at("07:40"))
        XCTAssertEqual(first.countdownTo, at("07:55"))
        XCTAssertEqual(first.lastEnd, at("10:30"))
        XCTAssertEqual(first.remaining.map(\.subject), ["Englisch", "Physik"])
        XCTAssertNil(LiveLessonState.make(day: day, now: at("10:30")))
    }

    func testDuringLessonUsesRealNextSlot() throws {
        let lesson = try XCTUnwrap(LiveLessonState.make(day: day, now: at("08:00")))
        XCTAssertEqual(lesson.interval, at("07:55")...at("08:40"))
        XCTAssertEqual(lesson.room, "A115")
        XCTAssertEqual(lesson.next, "Danach: Physik · B3 · 09:45")
        XCTAssertFalse(lesson.changed)
    }

    func testGapAndChangedRoom() throws {
        let gap = try XCTUnwrap(LiveLessonState.make(day: day, now: at("08:40")))
        XCTAssertEqual(gap.interval, at("08:40")...at("09:45"))
        XCTAssertEqual(gap.remaining.count, 1)
        XCTAssertEqual(gap.detail, "B3 statt B2")
        let current = try XCTUnwrap(LiveLessonState.make(day: day, now: at("09:45")))
        XCTAssertTrue(current.changed)
        XCTAssertEqual(current.interval, at("09:45")...at("10:30"))
        XCTAssertNil(current.next)
    }

    func testRejectsWrongDayOrEmptySchedule() {
        var changed = day
        changed.date = addDays(today, 1)
        XCTAssertNil(LiveLessonState.make(day: changed, now: at("08:00")))
        XCTAssertNil(LiveLessonState.make(day: DayDto(date: today), now: at("08:00")))
    }

    func testPayloadLeavesRoomForFixedAttributes() throws {
        var busy = day
        busy.lessons += Array(repeating: LessonDto(start: "11:00", end: "11:45",
            subject: String(repeating: "Ä", count: 60), room: String(repeating: "R", count: 60)), count: 40)
        let state = try XCTUnwrap(LiveLessonState.make(day: busy, now: at("08:00")))
        let data = try JSONEncoder().encode(state)
        XCTAssertLessThanOrEqual(data.count, 3600)
        XCTAssertEqual(try JSONDecoder().decode(LiveLessonState.self, from: data), state)
    }
}
