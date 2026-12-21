import XCTest
@testable import Schule

final class HashRouteTests: XCTestCase {
    func testParsesWebForms() {
        XCTAssertEqual(HashRoute.parse("/#/heute?date=2026-12-07"), HashRoute("heute", ["date": "2026-12-07"]))
        XCTAssertEqual(HashRoute.parse("#/post?thread=abc"), HashRoute("post", ["thread": "abc"]))
        XCTAssertEqual(HashRoute.parse("/#/moodle?course=1&assign=2"), HashRoute("moodle", ["course": "1", "assign": "2"]))
        XCTAssertEqual(HashRoute.parse("/#/aufgaben?tab=klausuren"), HashRoute("aufgaben", ["tab": "klausuren"]))
        XCTAssertEqual(HashRoute.parse("#verlauf"), HashRoute("verlauf"))
        XCTAssertEqual(HashRoute.parse("woche"), HashRoute("woche"))
        XCTAssertEqual(HashRoute.parse("/"), HashRoute("heute"))
        XCTAssertEqual(HashRoute.parse(""), HashRoute("heute"))
        XCTAssertEqual(HashRoute.parse(nil), HashRoute("heute"))
        XCTAssertEqual(HashRoute.parse("https://schule.gayjetlag.de/#/post?thread=x"), HashRoute("post", ["thread": "x"]))
    }

    func testDecodesAndEncodes() {
        let route = HashRoute.parse("#/heute?q=a+b%26c")
        XCTAssertEqual(route["q"], "a b&c")
        XCTAssertEqual(route.hash, "#/heute?q=a+b%26c")
        XCTAssertEqual(HashRoute.parse("/#/moodle?course=1&assign=2").hash, "#/moodle?course=1&assign=2")
        XCTAssertEqual(HashRoute("moodle", ["course": "1", "assign": "2"]).hash, "#/moodle?course=1&assign=2")
        XCTAssertEqual(HashRoute("moodle", params: ["assign": "2", "course": "1"]), HashRoute.parse("schule://moodle?course=1&assign=2"))
        XCTAssertEqual(HashRoute("heute", ["date": ""]).hash, "#/heute")
        XCTAssertEqual(HashRoute.parseQuery("q=first&q=%2B&none"), ["q": "+", "none": ""])
    }

    func testRoutes() {
        XCTAssertEqual(HashRoute.parse("#/moodle").route, .moodle)
        XCTAssertNil(HashRoute.parse("#/unbekannt").route)
        XCTAssertEqual(HashRoute("heute").with(("date", "2026-12-08")), HashRoute("heute", ["date": "2026-12-08"]))
        XCTAssertEqual(HashRoute("heute", ["date": "x"]).with(("date", nil)), HashRoute("heute"))
    }

    func testWidgetLinks() {
        for route in Route.allCases {
            XCTAssertEqual(HashRoute.parse("schule://" + route.key).route, route)
        }
        XCTAssertEqual(HashRoute.parse("schule://heute?date=2026-12-22")["date"], "2026-12-22")
        XCTAssertEqual(HashRoute.parse("schule://moodle?course=7&assign=99").hash, "#/moodle?course=7&assign=99")
        XCTAssertEqual(HashRoute.parse("schule://post?thread=501")["thread"], "501")
        XCTAssertEqual(HashRoute.parse("schule://aufgaben?tab=klausuren")["tab"], "klausuren")
        XCTAssertNil(HashRoute.parse("schule://unbekannt").route)
    }
}
