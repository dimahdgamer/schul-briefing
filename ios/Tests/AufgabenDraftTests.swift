import Foundation
import XCTest
@testable import Schule

final class AufgabenDraftTests: XCTestCase {
    private let own = OwnData(
        today: "2026-12-21",
        subjects: ["Mathe"],
        homework: [OwnHomework(id: "h", subject: "Mathe", text: "S. 1", assigned: "2026-12-18", due: "")],
        leaves: [Leave(id: "l", from: "2026-12-22", to: "2026-12-22", hourFrom: "1", hourTo: "2")],
        hours: (1...11).map { ClassHour(hour: String($0)) },
        exams: [Exam(id: "e", date: "2026-12-22", subject: "Mathe", start: "08:00", end: "08:45")]
    )

    func testManualHomeworkKeepsOriginalAssignmentAndEmptyDueDate() throws {
        var draft = try AufgabenDraft(kind: .homework, existingID: "h", own: own)
        draft.set("text", " S. 2 ")
        let payload = try draft.payload()
        XCTAssertEqual(payload, ["assigned": "2026-12-18", "due": "", "text": "S. 2", "subject": "Mathe"])
        XCTAssertThrowsError(try AufgabenDraft(kind: .homework, existingID: "missing", own: own))
    }

    func testNewHomeworkValidatesRequiredValues() throws {
        var draft = try AufgabenDraft(kind: .homework, existingID: nil, own: own)
        XCTAssertThrowsError(try draft.payload()) { XCTAssertEqual($0.localizedDescription, "Fach fehlt.") }
        draft.set("subject", "Mathe")
        draft.set("text", " ")
        XCTAssertThrowsError(try draft.payload()) { XCTAssertEqual($0.localizedDescription, "Aufgabe fehlt.") }
        draft.set("text", "S. 2")
        XCTAssertEqual(try draft.payload()["assigned"], own.today)
    }

    func testExamSuggestionStopsAfterFirstExplicitEnd() throws {
        var draft = try AufgabenDraft(kind: .exams, existingID: nil, own: own)
        draft.set("subject", "Mathe")
        draft.set("start", "22:30")
        XCTAssertThrowsError(try draft.payload()) { XCTAssertEqual($0.localizedDescription, "Bis fehlt.") }
        draft.set("start", "08:00")
        XCTAssertEqual(try draft.payload()["end"], "09:30")
        draft.set("end", "09:15")
        draft.set("start", "08:15")
        XCTAssertEqual(try draft.payload()["end"], "09:15")
        var existing = try AufgabenDraft(kind: .exams, existingID: "e", own: own)
        existing.set("start", "08:10")
        XCTAssertEqual(try existing.payload()["end"], "08:45")
    }

    func testHiddenLeaveHoursAreEmptyOnSubmit() throws {
        var draft = try AufgabenDraft(kind: .leaves, existingID: "l", own: own)
        XCTAssertEqual(try draft.payload()["to"], "")
        draft.set("hour_from", "10")
        XCTAssertEqual(try draft.payload()["hour_to"], "10")
        draft.set("to", "2026-12-23")
        XCTAssertEqual(try draft.payload()["hour_from"], "")
        XCTAssertEqual(try draft.payload()["hour_to"], "")
        draft.set("to", "")
        XCTAssertEqual(try draft.payload()["hour_to"], "10")
        draft.set("hour_from", "")
        XCTAssertEqual(try draft.payload()["hour_to"], "")
    }

    func testIdentifiersStayInOnePathSegment() throws {
        XCTAssertEqual(try taskPathComponent("h?1#2/a"), "h%3F1%232%2Fa")
        XCTAssertThrowsError(try taskPathComponent(".."))
        XCTAssertThrowsError(try taskPathComponent(""))
    }
}
