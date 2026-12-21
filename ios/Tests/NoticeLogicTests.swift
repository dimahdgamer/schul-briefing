import XCTest
@testable import Schule

final class NoticeLogicTests: XCTestCase {
    private let now = parseTimestamp("2026-12-07T12:00")!

    private func event(_ id: Int64, _ category: String, seen: Bool = false, at: String = "2026-12-07T11:30:00") -> VerlaufEvent {
        VerlaufEvent(id: id, category: category, title: "T\(id)", body: "B", createdAt: at, seen: seen)
    }

    func testOnlyNewAndWantedEventsBecomeNotices() {
        var settings = SettingsDto()
        settings.notifyLetters = false
        let events = [
            event(9, "lessons"), event(8, "letters"), event(7, "briefing"), event(6, "reminder"),
            event(5, "homework", seen: true), event(4, "exams"), event(3, "lessons")
        ]
        XCTAssertEqual(NoticeLogic.fresh(events, after: 3, settings, now: now).map(\.id), ["event-4", "event-9"])
        XCTAssertEqual(NoticeLogic.fresh(events, after: 9, settings, now: now), [])
    }

    func testOldEventsAreNotNews() {
        let events = [
            event(1, "lessons", at: "2026-12-04T08:00:00"), event(2, "bus", at: "2026-12-07T07:00:00"),
            event(3, "bus", at: "2026-12-07T11:40:00")
        ]
        XCTAssertEqual(NoticeLogic.fresh(events, after: 0, SettingsDto(), now: now).map(\.id), ["event-3"])
    }

    func testManyEventsBecomeOneNotice() {
        let notices = NoticeLogic.fresh((1...6).map { event($0, "lessons") }, after: 0, SettingsDto(), now: now)
        XCTAssertEqual(notices.count, 1)
        XCTAssertEqual(notices.first?.title, "6 Neuigkeiten in der Schule")
        XCTAssertEqual(notices.first?.url, "/#/verlauf")
    }

    func testRemindersComeAtTheirTime() {
        var settings = SettingsDto()
        settings.reminderDays = [1, 3, 7]
        settings.reminderTime = "17:00"
        let exam = Exam(id: "e1", date: "2026-12-10", subject: "Mathematik", type: "Klausur", hour: "3–5")
        let plan = NoticeLogic.reminders([exam], settings, now: now)
        XCTAssertEqual(plan.map(\.id), ["plan-exam-e1-3", "plan-exam-e1-1"])
        XCTAssertEqual(plan.first?.title, "Mathematik: Klausur in 3 Tagen")
        XCTAssertEqual(plan.last?.title, "Mathematik: Klausur morgen")
        XCTAssertEqual(plan.first?.body, "Do 10.12., 3–5. Stunde")
        XCTAssertEqual(plan.first?.date, parseTimestamp("2026-12-07T17:00"))
        settings.reminderEnabled = false
        XCTAssertEqual(NoticeLogic.reminders([exam], settings, now: now), [])
    }

    func testBriefingUsesTheDayOnWhichItComes() {
        let push = BriefingPush(title: "Morgen 07:55–13:05 Uhr", body: "Klausur morgen: Deutsch (08:00–09:30 Uhr)\nAlles nach Plan.")
        let preview = BriefingPreview(push: push, kind: "morning", target: "2026-12-08",
                                      scheduled: NextBriefing(date: nil, time: "06:30"))
        let plan = NoticeLogic.plan(settings: SettingsDto(), exams: [], morning: preview, evening: nil, now: now)
        XCTAssertEqual(plan.map(\.id), ["plan-briefing-morning"])
        XCTAssertEqual(plan.first?.title, "Heute 07:55–13:05 Uhr")
        XCTAssertEqual(plan.first?.body, "Klausur heute: Deutsch (08:00–09:30 Uhr)\nAlles nach Plan.")
        XCTAssertEqual(plan.first?.date, parseTimestamp("2026-12-08T06:30"))
    }

    func testEveningPreviewComesOnTheDayBefore() {
        var settings = SettingsDto()
        settings.briefingEnabled = false
        settings.eveningEnabled = true
        let preview = BriefingPreview(push: BriefingPush(title: "Morgen frei", body: ""), kind: "evening", target: "2026-12-08")
        let plan = NoticeLogic.plan(settings: settings, exams: [], morning: nil, evening: preview, now: now)
        XCTAssertEqual(plan.first?.date, parseTimestamp("2026-12-07T19:00"))
        XCTAssertEqual(plan.first?.title, "Morgen frei")
        let late = parseTimestamp("2026-12-07T19:30")!
        XCTAssertEqual(NoticeLogic.plan(settings: settings, exams: [], morning: nil, evening: preview, now: late), [])
    }
}
