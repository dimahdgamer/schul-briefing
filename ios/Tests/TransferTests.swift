import Foundation
import XCTest
@testable import Schule

final class TransferTests: XCTestCase {
    func testNamesDoNotEscapeFolder() {
        let header = "attachment; filename*=UTF-8''Anhang%20f%C3%BCr%20dich.pdf"
        XCTAssertEqual(Attachment.fileName(header, fallback: "abc"), "Anhang für dich.pdf")
        XCTAssertEqual(Attachment.fileName("inline; filename=\"Übung 1.jpg\"", fallback: ""), "Übung 1.jpg")
        let safe = Attachment.fileName("", fallback: "../ordner\\Pfad/Datei\r\n")
        XCTAssertFalse(safe.contains("/"))
        XCTAssertFalse(safe.contains("\\"))
        XCTAssertFalse(safe.contains("\n"))
        XCTAssertEqual(Attachment.fileName("", fallback: ".."), "Datei")
        XCTAssertLessThanOrEqual(Attachment.fileName("", fallback: String(repeating: "🙂", count: 300)).utf8.count, 240)
    }

    func testPreviewRequiresMatchingTypeAndBytes() {
        XCTAssertEqual(Attachment.previewType(mime: "application/pdf", prefix: Data("%PDF-1.6".utf8)), "pdf")
        XCTAssertEqual(Attachment.previewType(mime: "image/png", prefix: Data([137,80,78,71,13,10,26,10])), "png")
        XCTAssertEqual(Attachment.previewType(mime: "image/jpeg", prefix: Data([255,216,255])), "jpg")
        XCTAssertEqual(Attachment.previewType(mime: "image/webp", prefix: Data("RIFF1234WEBP".utf8)), "webp")
        XCTAssertEqual(Attachment.previewType(mime: "image/gif", prefix: Data("GIF89a".utf8)), "gif")
        XCTAssertNil(Attachment.previewType(mime: "image/jpeg", prefix: Data("%PDF".utf8)))
        XCTAssertNil(Attachment.previewType(mime: "application/pdf", prefix: Data("<html>".utf8)))
        XCTAssertNil(Attachment.previewType(mime: "image/svg+xml", prefix: Data("<svg>".utf8)))
    }

    func testMixedSettingsPayloadDoesNotTurnNumbersIntoFlags() throws {
        let value = try jsonBody(["draft": Int64(9_000_000_000), "submit": true, "text": "Text",
                                  "remove": ["id1"], "one": 1, "decimal": 1.5, "absent": NSNull()])
        XCTAssertEqual(value, .object(["draft": .integer(9_000_000_000), "submit": .boolean(true),
                                       "text": .string("Text"), "remove": .array([.string("id1")]),
                                       "one": .integer(1), "decimal": .decimal(1.5), "absent": .null]))
        XCTAssertEqual(try JSONDecoder().decode(JSONBody.self, from: JSONEncoder().encode(value)), value)
    }

    func testMoodleDisconnectLeavesOtherCachesIntact() {
        let root = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        let cache = ResponseCache(directory: root)
        defer { cache.clear() }
        for path in ["/moodle", "/moodle?refresh=1", "/moodle/course/1", "/moodle/assign/1/2", "/overview"] {
            XCTAssertTrue(cache.write(path, body: Data("{}".utf8)))
        }
        cache.clearMoodle()
        XCTAssertNil(cache.read("/moodle"))
        XCTAssertNil(cache.read("/moodle?refresh=1"))
        XCTAssertNil(cache.read("/moodle/course/1"))
        XCTAssertNil(cache.read("/moodle/assign/1/2"))
        XCTAssertNotNil(cache.read("/overview"))
    }
}
