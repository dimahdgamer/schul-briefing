import Foundation
import XCTest
@testable import Schule

final class DecoderTests: XCTestCase {
    // These response shapes are needed only to verify the supplied examples.
    private struct Failure: Codable, Equatable { let detail: String }
    private struct DeviceList: Codable, Equatable { let devices: [String] }
    private struct PublicKey: Codable, Equatable { let key: String }

    private func fixture<Value: Codable & Equatable>(_ type: Value.Type, _ name: String) throws -> Value {
        let bundle = Bundle(for: DecoderTests.self)
        let url = try XCTUnwrap(
            bundle.url(forResource: name, withExtension: "json")
                ?? bundle.url(forResource: name, withExtension: "json", subdirectory: "Fixtures"),
            "Missing resource: \(name).json"
        )
        let value = try JSONDecoder().decode(type, from: Data(contentsOf: url))
        let encoded = try JSONEncoder().encode(value)
        XCTAssertEqual(try JSONDecoder().decode(type, from: encoded), value, name)
        return value
    }

    func testSessionAndErrors() throws {
        let identity = try fixture(Me.self, "GET_me")
        XCTAssertTrue(identity.authenticated)
        XCTAssertEqual(identity.role, "owner")
        XCTAssertTrue(identity.isOwner)
        XCTAssertNil(identity.label)
        XCTAssertTrue(try fixture(Ok.self, "POST_login").ok)
        let failedLogin = try fixture(Failure.self, "POST_login_fehler401")
        XCTAssertEqual(failedLogin.detail, "Falsches Passwort oder falscher Zugangscode")
        let expired = try fixture(Failure.self, "GET_overview_ohne_login_401")
        XCTAssertEqual(expired.detail, "Nicht angemeldet")
        let failedConnection = try fixture(Failure.self, "POST_moodle_connect_fehler400")
        XCTAssertEqual(failedConnection.detail, "Benutzername oder Passwort stimmt nicht.")
    }

    func testFriendAndMissingKeys() throws {
        let data = Data(#"{"authenticated":true,"role":"friend","extra":3,"label":"Demo"}"#.utf8)
        let friend = try JSONDecoder().decode(Me.self, from: data)
        XCTAssertEqual(friend, Me(authenticated: true, role: "friend", label: "Demo"))
        XCTAssertFalse(friend.isOwner)
        let signedOut = try JSONDecoder().decode(Me.self, from: Data(#"{"authenticated":false,"role":null}"#.utf8))
        XCTAssertFalse(signedOut.authenticated)
        XCTAssertNil(signedOut.role)
        let invalid = Data(#"{"authenticated":"true"}"#.utf8)
        XCTAssertThrowsError(try JSONDecoder().decode(Me.self, from: invalid))
    }

    func testOverviewAndDates() throws {
        let overview = try fixture(OverviewDto.self, "GET_overview_heute")
        XCTAssertEqual(overview.today, "2026-12-21")
        XCTAssertEqual(overview.day.date, "2026-12-22")
        XCTAssertEqual(overview.day.start, "07:55")
        XCTAssertEqual(overview.day.end, "14:15")
        XCTAssertEqual(overview.status.className, "9b")
        XCTAssertEqual(overview.day.lessons.first?.lessonCount, 1)
        XCTAssertEqual(overview.day.lessons.first(where: { $0.hour == "5–6" })?.lessonCount, 2)
        XCTAssertEqual(overview.day.changes.first?.originalRoom, "C014")
        XCTAssertEqual(overview.followingSchoolDay, "2027-01-07")
        XCTAssertEqual(overview.unreadMessages, 1)
        XCTAssertEqual(overview.openHomework, 3)
        XCTAssertEqual(try fixture(OverviewDto.self, "GET_overview_2026-12-15").day.date, "2026-12-15")
        XCTAssertEqual(try fixture(OverviewDto.self, "GET_overview_2026-12-17").day.date, "2026-12-17")
        XCTAssertEqual(try fixture(OverviewDto.self, "GET_overview_2027-01-07").day.date, "2027-01-07")
    }

    func testSchoolBreakAndNullDefaults() throws {
        let data = Data(#"{"break":{"name":"Ferien"},"in_window":null,"lessons":null}"#.utf8)
        let day = try JSONDecoder().decode(DayDto.self, from: data)
        XCTAssertEqual(day.brk?.name, "Ferien")
        XCTAssertTrue(day.inWindow)
        XCTAssertTrue(day.lessons.isEmpty)
        let object = try JSONSerialization.jsonObject(with: JSONEncoder().encode(day)) as? [String: Any]
        XCTAssertNotNil(object?["break"])
        XCTAssertNotNil(object?["in_window"])
        XCTAssertNil(object?["brk"])
    }

    func testWeekAndBus() throws {
        let week = try fixture(WeekDto.self, "GET_week_aktuell")
        XCTAssertEqual(week.days.count, 5)
        XCTAssertEqual(week.days.last?.holiday, "Weihnachtsferien")
        XCTAssertEqual(try fixture(WeekDto.self, "GET_week_2026-12-14").monday, "2026-12-14")
        XCTAssertFalse(try fixture(BusDto.self, "GET_bus").enabled)
        XCTAssertEqual(try fixture(BusStops.self, "GET_bus_stops").items.first?.id, "demo-1")
    }

    func testTasks() throws {
        XCTAssertEqual(try fixture(HomeworkPage.self, "GET_homework").items.count, 9)
        XCTAssertEqual(try fixture(ExamsPage.self, "GET_exams").items.first?.date, "2026-12-24")
        XCTAssertEqual(try fixture(OwnData.self, "GET_own").hours.count, 11)
        let absences = try fixture(Absences.self, "GET_absences")
        XCTAssertEqual(absences.unexcusedEntries, 2)
        XCTAssertEqual(absences.bySubject.first?.subject, "Mathematik")
        let eva = try fixture(EvaStats.self, "GET_eva")
        XCTAssertEqual(eva.periods.last?.stats.totals.plannedHours, 38)
        XCTAssertFalse(try fixture(EvaCompare.self, "GET_eva_compare").enabled)
    }

    func testMoodle() throws {
        let overview = try fixture(MoodleOverview.self, "GET_moodle")
        XCTAssertEqual(overview.deadlines.first?.courseId, 7)
        XCTAssertTrue(try fixture(MoodleOverview.self, "POST_moodle_connect").status.connected)
        XCTAssertFalse(try fixture(MoodleOverview.self, "GET_moodle_nicht_verbunden").status.connected)
        let assignment = try fixture(MoodleAssignment.self, "GET_moodle_assign_7_99")
        XCTAssertEqual(assignment.assign.maxFiles, 2)
        XCTAssertTrue(assignment.canEdit)
        XCTAssertEqual(assignment.submittedFiles.first?.name, "alt.pdf")
        let course = try fixture(MoodleCourseDetail.self, "GET_moodle_courses_7")
        XCTAssertEqual(course.sections.first?.modules.last?.modules.first?.id, 122)
        XCTAssertTrue(try fixture(MoodleCourse.self, "PUT_moodle_courses_7").selected)
    }

    func testPostAndHistory() throws {
        let inbox = try fixture(Inbox.self, "GET_inbox")
        XCTAssertEqual(inbox.threads.first?.subscriptionId, "501")
        let thread = try fixture(ThreadPage.self, "GET_thread_501")
        XCTAssertTrue(thread.thread.canAnswer)
        XCTAssertEqual(thread.items.last?.attachments.count, 3)
        let events = try fixture(EventsPage.self, "GET_events")
        XCTAssertEqual(events.unseen, 1)
        XCTAssertEqual(events.items.first?.category, "reminder")
    }

    func testSettingsAndBriefings() throws {
        let settings = try fixture(SettingsDto.self, "GET_settings")
        XCTAssertEqual(settings.briefingByHour["1"], "07:00")
        XCTAssertEqual(settings.reminderDays, [7, 3, 1])
        let status = try fixture(SettingsStatus.self, "GET_status")
        XCTAssertEqual(status.account?.className, "9b")
        XCTAssertEqual(status.nextBriefing?.firstHour, "1")
        XCTAssertEqual(status.syncs.first?.ok, 1)
        XCTAssertEqual(try fixture(BellDto.self, "GET_bell").hours.first?.start, "07:55")
        XCTAssertTrue(try fixture(FriendsDto.self, "GET_friends").friends.isEmpty)
        XCTAssertNotNil(try fixture(IcalLinks.self, "GET_ical").eventsWebcal)
        let morning = try fixture(BriefingPreview.self, "GET_briefing_morning")
        XCTAssertEqual(morning.scheduled?.time, "07:00")
        XCTAssertEqual(morning.summary?.inWindow, true)
        let evening = try fixture(BriefingPreview.self, "GET_briefing_evening")
        XCTAssertEqual(evening.kind, "evening")
        XCTAssertFalse(evening.push.title.isEmpty)
    }

    func testWebOnlyExamples() throws {
        XCTAssertTrue(try fixture(DeviceList.self, "GET_push_devices").devices.isEmpty)
        XCTAssertFalse(try fixture(PublicKey.self, "GET_push_key").key.isEmpty)
    }
}
