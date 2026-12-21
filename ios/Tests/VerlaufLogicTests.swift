import XCTest
@testable import Schule

final class VerlaufLogicTests: XCTestCase {
    private func ev(_ id: Int64, _ time: String?) -> VerlaufEvent {
        VerlaufEvent(id: id, createdAt: time)
    }

    func testGroupsByLocalDay() {
        let items = [
            ev(6, "2026-12-07T20:00:00+01:00"),
            ev(5, "2026-12-06T23:30:00Z"),
            ev(4, "2026-12-06T10:00:00+01:00"),
            ev(3, "2026-12-03T10:00:00+01:00"),
            ev(2, "2026-11-20T10:00:00+01:00"),
            ev(1, "2026-11-20 08:00:00")
        ]
        let groups = groupByDay(items, "2026-12-07")
        XCTAssertEqual(groups.map(\.heading), ["Heute", "Gestern", "Do 03.12.", "Fr 20.11."])
        XCTAssertEqual(groups.map { $0.items.map(\.id) }, [[6, 5], [4], [3], [2, 1]])
        XCTAssertEqual(groups[0].day, "2026-12-07")
    }

    func testRunsOnly() {
        let items = [ev(3, "2026-12-07T10:00:00+01:00"), ev(2, "2026-12-06T10:00:00+01:00"), ev(1, "2026-12-07T09:00:00+01:00")]
        XCTAssertEqual(groupByDay(items, "2026-12-07").map(\.heading), ["Heute", "Gestern", "Heute"])
    }

    func testBrokenAndEmpty() {
        XCTAssertEqual(groupByDay([], "2026-12-07"), [])
        let groups = groupByDay([ev(1, nil), ev(2, "kaputt")], "2026-12-07")
        XCTAssertEqual(groups.count, 1)
        XCTAssertEqual(groups.first?.heading, "")
    }

    func testCategories() {
        XCTAssertEqual(categoryOf("lessons"), Category("calendar-x", "yellow", "Stundenplan"))
        XCTAssertEqual(categoryOf("moodle"), Category("student", "violet", "Moodle"))
        XCTAssertEqual(categoryOf("neu"), Category("bell-simple", "neutral", "neu"))
        XCTAssertEqual(CATEGORIES.count, 11)
    }

    func testLinks() {
        XCTAssertEqual(eventLink("/#/post?thread=12"), "#/post?thread=12")
        XCTAssertEqual(eventLink("/#/aufgaben?tab=klausuren"), "#/aufgaben?tab=klausuren")
        XCTAssertNil(eventLink("/"))
        XCTAssertNil(eventLink("https://example.org"))
        XCTAssertNil(eventLink(nil))
    }

    func testMoreAndSeenCopy() {
        var page = VerlaufPage(items: [ev(2, nil)], unseen: 1)
        page.appendOlder(VerlaufPage(items: [ev(2, nil), ev(1, nil), ev(1, nil)]))
        XCTAssertEqual(page.items.map(\.id), [2, 1])
        let seen = page.markedSeen()
        XCTAssertEqual(seen.unseen, 0)
        XCTAssertTrue(seen.items.allSatisfy(\.seen))
        XCTAssertFalse(page.items[0].seen)
        XCTAssertEqual(page.unseen, 1)
    }
}
