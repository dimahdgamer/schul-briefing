import Foundation
#if canImport(FoundationNetworking)
import FoundationNetworking
#endif
import XCTest
@testable import Schule

final class WidgetDataTests: XCTestCase {
    private func withStore(_ body: (SharedStore) async throws -> Void) async throws {
        let suite = "test." + UUID().uuidString
        let root = FileManager.default.temporaryDirectory.appendingPathComponent(suite)
        let defaults = try XCTUnwrap(UserDefaults(suiteName: suite))
        let group = AppGroup(identifier: suite, container: root)
        let cookies = try XCTUnwrap(URLSessionConfiguration.ephemeral.httpCookieStorage)
        let store = SharedStore(group: group, defaults: defaults, cacheRoot: root, cookies: cookies)
        defer {
            defaults.removePersistentDomain(forName: suite)
            try? FileManager.default.removeItem(at: root)
        }
        store.defaults.set(store.server, forKey: "server")
        store.setRole("owner")
        try await body(store)
    }

    func testWidgetReadsAfterSchoolAndWritesTimestamp() async throws {
        try await withStore { store in
            let now = try XCTUnwrap(parseTimestamp("2026-12-21T14:16:00"))
            let lesson = LessonDto(start: "13:30", end: "14:15")
            let day = DayDto(date: "2026-12-21", lessons: [lesson])
            let current = OverviewDto(day: day, followingSchoolDay: "2026-12-22")
            let next = OverviewDto(day: DayDto(date: "2026-12-22", lessons: [lesson]))
            let encoder = JSONEncoder()
            XCTAssertTrue(store.cache.write("/overview", body: try encoder.encode(current)))
            XCTAssertTrue(store.cache.write("/overview?date=2026-12-22", body: try encoder.encode(next)))
            XCTAssertNil(store.widgetReadAt)
            let result = await WidgetData(now: now, refresh: false, store: store).load(.hours)
            XCTAssertEqual(result.overview?.day.date, "2026-12-22")
            XCTAssertNotNil(store.widgetReadAt)
            XCTAssertNotNil(result.savedAt)
        }
    }

    func testTomorrowAndChangesReadDistinctDates() async throws {
        try await withStore { store in
            let now = try XCTUnwrap(parseTimestamp("2026-12-18T07:15:00"))
            let current = OverviewDto(day: DayDto(date: "2026-12-18"), followingSchoolDay: "2026-12-21")
            let encoder = JSONEncoder()
            XCTAssertTrue(store.cache.write("/overview", body: try encoder.encode(current)))
            for date in ["2026-12-19", "2026-12-21"] {
                let next = OverviewDto(day: DayDto(date: date))
                XCTAssertTrue(store.cache.write("/overview?date=" + date, body: try encoder.encode(next)))
            }
            let tomorrow = await WidgetData(now: now, refresh: false, store: store).load(.day, tomorrow: true)
            XCTAssertEqual(tomorrow.overview?.day.date, "2026-12-19")
            let changes = await WidgetData(now: now, refresh: false, store: store).load(.changes)
            XCTAssertEqual(changes.overview?.day.date, "2026-12-18")
            XCTAssertEqual(changes.following?.date, "2026-12-21")
        }
    }

    func testFriendCannotReadOwnerInboxOrAChangedAccount() async throws {
        try await withStore { store in
            let inbox = Inbox(threads: [InboxThread(subscriptionId: "501", unread: 2)])
            XCTAssertTrue(store.cache.write("/inbox", body: try JSONEncoder().encode(inbox)))
            let owner = await WidgetData(refresh: false, store: store).load(.post)
            XCTAssertEqual(owner.latestThread?.subscriptionId, "501")
            store.setRole("friend")
            let guest = await WidgetData(refresh: false, store: store).load(.post)
            XCTAssertEqual(guest.owner, false)
            XCTAssertNil(guest.inbox)
            let previous = WidgetData(refresh: false, store: store)
            store.clearAccount()
            store.setRole("owner")
            XCTAssertTrue(store.cache.write("/inbox", body: try JSONEncoder().encode(inbox)))
            let outdated = await previous.load(.post)
            XCTAssertFalse(outdated.hasValues)
            XCTAssertNil(store.widgetReadAt)
        }
    }

    func testOfflineDataKeepsTheOriginalStamp() async throws {
        try await withStore { store in
            let homework = HomeworkPage(items: [Homework(id: "hw", subject: "Mathe", due: "2026-12-23")])
            XCTAssertTrue(store.cache.write("/homework", body: try JSONEncoder().encode(homework)))
            let saved = try XCTUnwrap(store.cache.storedAt("/homework"))
            let later = saved.addingTimeInterval(3600)
            let payload = await WidgetData(now: later, refresh: false, store: store).load(.homework, subject: "Mathe")
            XCTAssertEqual(payload.homework, homework)
            XCTAssertEqual(payload.subject, "Mathe")
            XCTAssertTrue(payload.stale)
            XCTAssertEqual(SchoolEntry(date: later, data: payload).oldStamp, WidgetClock.timestamp(saved))
        }
    }
}
