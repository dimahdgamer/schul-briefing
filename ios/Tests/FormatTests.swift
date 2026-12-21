import XCTest
@testable import Schule

final class FormatTests: XCTestCase {
    func testDecimals() {
        XCTAssertEqual(decimal(nil), "–")
        XCTAssertEqual(decimal(1.5), "1,50")
        XCTAssertEqual(decimal(2.25, 1), "2,3")
        XCTAssertEqual(decimal(-2.25, 1), "-2,3")
        XCTAssertEqual(decimal(3, 0), "3")
        XCTAssertEqual(decimal(1.005), "1,00")
        XCTAssertEqual(decimal(.nan), "NaN")
    }

    func testPlurals() {
        XCTAssertEqual(plural(1, "Stunde", "Stunden"), "1 Stunde")
        XCTAssertEqual(plural(0, "Stunde", "Stunden"), "0 Stunden")
        XCTAssertEqual(plural(3, "Stunde", "Stunden"), "3 Stunden")
    }

    func testPlaceholder() {
        XCTAssertTrue(isNoLessonPlaceholder("kein Unterricht"))
        XCTAssertTrue(isNoLessonPlaceholder("  Kein   Unterricht (Klausur)"))
        XCTAssertFalse(isNoLessonPlaceholder("keine Unterrichtsstunde"))
        XCTAssertFalse(isNoLessonPlaceholder("Mathe"))
        XCTAssertFalse(isNoLessonPlaceholder(nil))
    }

    func testQueries() {
        XCTAssertEqual(query(("a", nil), ("b", "")), "")
        XCTAssertEqual(query(("name", "a b.pdf"), ("draft", 0)), "?name=a+b.pdf&draft=0")
        XCTAssertEqual(query(("q", "ä&x")), "?q=%C3%A4%26x")
        XCTAssertEqual(query(("q", "old"), ("q", "a+b")), "?q=a%2Bb")
    }

    func testGreetings() {
        XCTAssertEqual(greeting(6), "Guten Morgen.")
        XCTAssertEqual(greeting(11), "Hallo.")
        XCTAssertEqual(greeting(17), "Hallo.")
        XCTAssertEqual(greeting(18), "Guten Abend.")
    }

    func testStateLabels() {
        XCTAssertEqual(STATE_LABEL["cancelled"]?.label, "Entfall")
        XCTAssertEqual(STATE_LABEL["cancelled"]?.tone, "red")
        XCTAssertEqual(STATE_LABEL["extra"]?.label, "Zusätzlich")
        XCTAssertEqual(STATE_LABEL["extra"]?.tone, "blue")
        XCTAssertEqual(STATE_LABEL.count, 9)
    }
}
