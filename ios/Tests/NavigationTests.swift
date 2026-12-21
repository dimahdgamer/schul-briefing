import XCTest
@testable import Schule

final class NavigationTests: XCTestCase {
    func testRoleHidesPostAndGuardsLinks() {
        XCTAssertEqual(AppNavigation.tabs(isOwner: false), [.heute, .woche, .aufgaben, .moodle])
        XCTAssertEqual(AppNavigation.tabs(isOwner: true).last, .post)
        var navigation = AppNavigation()
        navigation.open(.parse("schule://post?thread=501"), isOwner: false)
        XCTAssertEqual(navigation.selected, .heute)
        XCTAssertNil(navigation.paths[.post])
        navigation.open(.parse("schule://post?thread=501"), isOwner: true)
        XCTAssertEqual(navigation.paths[.post]?.last?["thread"], "501")
        navigation.open(.parse("schule://unbekannt"), isOwner: true)
        XCTAssertEqual(navigation.selected, .heute)
    }

    func testIndependentStacksAndNestedLinks() {
        var navigation = AppNavigation()
        navigation.open(.parse("schule://moodle?course=7&assign=99"), isOwner: true)
        XCTAssertEqual(navigation.paths[.moodle]?.map(\.hash), ["#/moodle?course=7", "#/moodle?course=7&assign=99"])
        navigation.select(.woche)
        navigation.open(.parse("schule://einstellungen"), isOwner: true)
        XCTAssertEqual(navigation.paths[.woche]?.last?.route, .einstellungen)
        navigation.select(.moodle)
        XCTAssertEqual(navigation.paths[.moodle]?.count, 2)
        navigation.select(.moodle)
        XCTAssertEqual(navigation.paths[.moodle], [])
        navigation.open(.parse("schule://aufgaben?tab=klausuren"), isOwner: true)
        XCTAssertEqual(navigation.root(.aufgaben)["tab"], "klausuren")
    }

    func testDayLinksAndReselection() {
        var navigation = AppNavigation()
        navigation.open(.parse("schule://heute?date=2026-12-22"), isOwner: true)
        XCTAssertEqual(navigation.overviewPath, "/overview?date=2026-12-22")
        navigation.select(.heute)
        XCTAssertEqual(navigation.overviewPath, "/overview")
        navigation.open(.parse("schule://heute?date=2026-02-31"), isOwner: true)
        XCTAssertEqual(navigation.overviewPath, "/overview")
    }
}
