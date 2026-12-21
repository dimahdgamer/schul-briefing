import XCTest
@testable import Schule

final class DatesTests: XCTestCase {
    func testParseAndIso() {
        XCTAssertEqual(isoDate(parseDate("2026-12-07T08:15:00")), "2026-12-07")
        XCTAssertEqual(addDays("2026-12-07", 1), "2026-12-08")
        XCTAssertEqual(addDays("2026-12-31", 1), "2027-01-01")
        XCTAssertEqual(addDays("2026-12-01", -1), "2026-11-30")
        XCTAssertEqual(daysBetween("2026-12-07", "2026-12-14"), 7)
        XCTAssertEqual(daysBetween("2026-12-07", "2026-12-06"), -1)
        XCTAssertEqual(daysBetween("2027-03-27", "2027-03-28"), 1)
        XCTAssertEqual(daysBetween("2027-03-28", "2027-03-29"), 1)
        XCTAssertEqual(addDays("2027-10-31", 1), "2027-11-01")
        XCTAssertNil(parseDate("2026-02-29"))
        XCTAssertNil(parseDate("not-a-date"))
    }

    func testLongAndShortDate() {
        XCTAssertEqual(longDate("2026-12-07"), "Montag, 7. Dezember")
        XCTAssertEqual(shortDate("2026-12-07"), "Mo 07.12.")
        XCTAssertEqual(shortDate("2027-01-03"), "So 03.01.")
        XCTAssertEqual(longDate("2026-03-04"), "Mittwoch, 4. März")
    }

    func testRelativeDays() {
        let today = "2026-12-07"
        XCTAssertEqual(relativeDay("2026-12-07", today), "Heute")
        XCTAssertEqual(relativeDay("2026-12-08", today), "Morgen")
        XCTAssertEqual(relativeDay("2026-12-06", today), "Gestern")
        XCTAssertEqual(relativeDay("2026-12-09", today), "Übermorgen")
        XCTAssertEqual(relativeDay("2026-12-10", today), "Donnerstag")
        XCTAssertEqual(relativeDay("2026-12-13", today), "Sonntag")
        XCTAssertEqual(relativeDay("2026-12-14", today), "Mo 14.12.")
        XCTAssertEqual(relativeDay("2026-12-04", today), "Fr 04.12.")
    }

    func testInDaysTexts() {
        let today = "2026-12-07"
        XCTAssertEqual(inDays("2026-12-07", today), "heute")
        XCTAssertEqual(inDays("2026-12-08", today), "morgen")
        XCTAssertEqual(inDays("2026-12-04", today), "vor 3 Tagen")
        XCTAssertEqual(inDays("2026-12-06", today), "vor 1 Tagen")
        XCTAssertEqual(inDays("2026-12-12", today), "in 5 Tagen")
    }

    func testWeeks() {
        XCTAssertEqual(isoWeek("2026-12-07"), 50)
        XCTAssertEqual(isoWeek("2027-01-01"), 53)
        XCTAssertEqual(isoWeek("2027-01-04"), 1)
        XCTAssertEqual(isoWeek("2025-12-29"), 1)
        XCTAssertEqual(mondayOf("2026-12-07"), "2026-12-07")
        XCTAssertEqual(mondayOf("2026-12-13"), "2026-12-07")
        XCTAssertEqual(mondayOf("2026-12-06"), "2026-11-30")
    }

    func testTimes() {
        XCTAssertEqual(timeOf(nil), "")
        XCTAssertEqual(timeOf(""), "")
        XCTAssertEqual(timeOf("2026-12-07T08:15:00+00:00"), "09:15")
        XCTAssertEqual(timeOf("2026-12-07T08:15:00Z"), "09:15")
        XCTAssertEqual(timeOf("2026-12-07T08:15:00"), "08:15")
        XCTAssertEqual(timeOf("2026-12-07 08:15:00.123456"), "08:15")
        XCTAssertEqual(timeOf("2026-06-07T08:15:00Z"), "10:15")
        XCTAssertEqual(timeOf("2026-06-07"), "02:00")
        XCTAssertEqual(timeOf("0"), "01:00")
        XCTAssertEqual(timeOf("2026-06-07T08:15:00-03:30"), "13:45")
        XCTAssertEqual(minutesOf("08:15"), 8 * 60 + 15)
        XCTAssertEqual(minutesOf("08:15:30"), 8 * 60 + 15)
        XCTAssertNil(minutesOf(""))
        XCTAssertNil(minutesOf(nil))
    }

    func testTimeAgoTexts() throws {
        let now = try XCTUnwrap(parseTimestamp("2026-12-07T12:00:00Z"))
        XCTAssertEqual(timeAgo(nil, now), "noch nie")
        XCTAssertEqual(timeAgo("2026-12-07T11:59:30Z", now), "gerade eben")
        XCTAssertEqual(timeAgo("2026-12-07T12:05:00Z", now), "gerade eben")
        XCTAssertEqual(timeAgo("2026-12-07T11:59:00Z", now), "vor 1 Min.")
        XCTAssertEqual(timeAgo("2026-12-07T11:15:00Z", now), "vor 45 Min.")
        XCTAssertEqual(timeAgo("2026-12-07T10:00:00Z", now), "vor 2 Std.")
        XCTAssertEqual(timeAgo("2026-12-07T11:00:00Z", now), "vor 1 Std.")
        XCTAssertEqual(timeAgo("2026-12-07T11:00:30Z", now), "vor 1 Std.")
        XCTAssertEqual(timeAgo("2026-12-05T12:00:00Z", now), "05.12. 13:00")
    }
}
