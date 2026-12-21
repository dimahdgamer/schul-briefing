import XCTest
@testable import Schule

final class PostTextTests: XCTestCase {
    private func render(_ text: String) -> String {
        linkParts(text).map { part in part.url.map { "[\($0)]" } ?? part.text }.joined()
    }

    func testLinks() {
        XCTAssertEqual(render("Siehe https://example.org/a?b=1&c=2."), "Siehe [https://example.org/a?b=1&c=2].")
        XCTAssertEqual(render("(http://x.de/test)!"), "([http://x.de/test])!")
        XCTAssertEqual(render("\"https://q.de/x\" und <https://y.de>"), "\"[https://q.de/x]\" und <[https://y.de]>")
        XCTAssertEqual(render("kein link http:// hier"), "kein link http:// hier")
        XCTAssertEqual(render("https://a.de/(b)"), "[https://a.de/(b])")
        XCTAssertEqual(render("Zeile 1\nhttps://a.de\nZeile 3"), "Zeile 1\n[https://a.de]\nZeile 3")
        XCTAssertEqual(render("https://a.de\u{00a0}https://b.de"), "[https://a.de]\u{00a0}[https://b.de]")
        XCTAssertEqual(render("javascript:alert(1) schule://post"), "javascript:alert(1) schule://post")
        XCTAssertEqual(linkParts("ohne Link"), [TextPart("ohne Link")])
        XCTAssertEqual(linkParts(""), [])
    }

    func testTimes() throws {
        let now = try XCTUnwrap(parseTimestamp("2025-12-08T10:00:00Z"))
        let later = try XCTUnwrap(parseTimestamp("2026-01-02T10:00:00Z"))
        XCTAssertEqual(messageTime("2025-12-03T14:05:00+01:00", now), "Mi., 03.12. · 14:05")
        XCTAssertEqual(messageTime("2025-12-03T14:05:00+01:00", later), "Mi., 03.12.25 · 14:05")
        XCTAssertEqual(messageTime("2025-12-07T08:00:00Z", now), "So., 07.12. · 09:00")
        XCTAssertEqual(messageTime("", now), "")
        XCTAssertEqual(messageTime(nil, now), "")
        XCTAssertEqual(messageTime("kaputt", now), "")
    }

    func testSizes() {
        XCTAssertEqual(fileSize(0), "")
        XCTAssertEqual(fileSize(512), "512 B")
        XCTAssertEqual(fileSize(1023), "1023 B")
        XCTAssertEqual(fileSize(1024), "1 KB")
        XCTAssertEqual(fileSize(1536), "2 KB")
        XCTAssertEqual(fileSize(2096728), "2 MB")
        XCTAssertEqual(fileSize(1048576), "1 MB")
        XCTAssertEqual(fileSize(1310720), "1,3 MB")
        XCTAssertEqual(fileSize(1294467072), "1.234,5 MB")
    }

    func testCounter() {
        XCTAssertNil(countLabel(0))
        XCTAssertNil(countLabel(2499))
        XCTAssertEqual(countLabel(2500), "2.500 / 3.000")
        XCTAssertEqual(countLabel(3000), "3.000 / 3.000")
    }

    func testThreadTexts() {
        XCTAssertEqual(threadMeta(ThreadInfo(sender: "Frau A", recipients: "Klasse 9b")), "Von Frau A an Klasse 9b")
        XCTAssertEqual(threadMeta(ThreadInfo(recipients: "Klasse 9b")), "an Klasse 9b")
        XCTAssertEqual(threadMeta(ThreadInfo()), "")
        XCTAssertEqual(sendTo(ThreadInfo(sender: "Frau A", recipients: "Klasse 9b")), "Klasse 9b")
        XCTAssertEqual(sendTo(ThreadInfo(sender: "Frau A")), "Frau A")
        XCTAssertEqual(threadSub(InboxThread(sender: "Frau A", preview: "Hallo")), "Frau A · Hallo")
        XCTAssertEqual(threadSub(InboxThread(sender: "Frau A")), "Frau A")
        XCTAssertEqual(filePath("12 a", "34", "x_y-1"), "/thread/12%20a/file/34/x_y-1")
        XCTAssertEqual(filePath("1/2", "34", "A+B"), "/thread/1%2F2/file/34/A%2BB")
    }

    func testLetterTexts() {
        var letter = InboxLetter(sender: "Schulleitung", sentAt: "2026-12-07T09:30:00+01:00", deadline: "2026-12-14")
        XCTAssertEqual(letterMeta(letter), "Schulleitung · Mo 07.12.")
        XCTAssertEqual(letterDeadline(letter), "Antwort bis Mo 14.12.")
        letter.deadline = ""
        XCTAssertNil(letterDeadline(letter))
        letter.deadline = nil
        XCTAssertNil(letterDeadline(letter))
        letter.sentAt = ""
        XCTAssertEqual(letterMeta(letter), "Schulleitung")
        XCTAssertEqual(unreadTotal(
            [InboxThread(unread: 2), InboxThread(unread: 1), InboxThread()],
            [InboxLetter(unread: true), InboxLetter(unread: true), InboxLetter()]
        ), 5)
    }

    func testReplyConfirmationIsBoundToThreadTextAndRecipients() throws {
        let draft = ReplyDraft()
        var thread = ThreadInfo(subscriptionId: "7", subject: "Kunst", sender: "Frau A", recipients: "9b", canAnswer: true)
        draft.update("   \n")
        XCTAssertNil(draft.preview(thread))
        draft.update("  Hallo\r\nWelt!  ")
        let preview = try XCTUnwrap(draft.preview(thread))
        XCTAssertEqual(preview.body, ["text": "Hallo\nWelt!", "request_id": preview.id])
        XCTAssertNotNil(UUID(uuidString: preview.id))
        thread.canAnswer = false
        XCTAssertNil(draft.preview(thread))
        XCTAssertFalse(draft.begin(preview, thread: thread))
        thread.canAnswer = true
        thread.recipients = "9a"
        XCTAssertFalse(draft.begin(preview, thread: thread))
        thread.recipients = "9b"
        thread.subscriptionId = "8"
        XCTAssertFalse(draft.begin(preview, thread: thread))
        thread.subscriptionId = "7"
        draft.update("Andere Antwort")
        XCTAssertFalse(draft.begin(preview, thread: thread))
        XCTAssertNotEqual(draft.preview(thread)?.id, preview.id)
    }

    func testReplyLockAndIdempotentRetry() throws {
        let thread = ThreadInfo(subscriptionId: "7", sender: "Frau A", canAnswer: true)
        let draft = ReplyDraft()
        draft.update("Danke!")
        let first = try XCTUnwrap(draft.preview(thread))
        XCTAssertEqual(first.recipients, "Frau A")
        XCTAssertTrue(draft.begin(first, thread: thread))
        XCTAssertFalse(draft.begin(first, thread: thread))
        draft.update("Doppeltipp")
        XCTAssertEqual(draft.text, "Danke!")
        draft.finish(first, success: false)
        XCTAssertEqual(draft.text, "Danke!")
        let retry = try XCTUnwrap(draft.preview(thread))
        XCTAssertEqual(first.id, retry.id)
        XCTAssertTrue(draft.begin(retry, thread: thread))
        draft.finish(retry, success: true)
        XCTAssertEqual(draft.text, "")
        XCTAssertFalse(draft.begin(first, thread: thread))
        draft.update("Danke!")
        XCTAssertNotEqual(draft.preview(thread)?.id, first.id)
    }

    func testReplyLimitAndAmbiguousSend() {
        let draft = ReplyDraft()
        draft.update(String(repeating: "a", count: 3001))
        XCTAssertEqual(draft.text.utf16.count, 3000)
        draft.update(String(repeating: "a", count: 2999) + "📨")
        XCTAssertEqual(draft.text.utf16.count, 2999)
        XCTAssertTrue(sendErrorText(ApiError.offline()).contains("unklar"))
        XCTAssertTrue(sendErrorText(URLError(.timedOut)).contains("unklar"))
        XCTAssertTrue(sendErrorText(ApiError(502, detail: "quiet_hours_active")).contains("Ruhezeit"))
        XCTAssertEqual(sendErrorText(ApiError(403, detail: "Keine Antwort erlaubt.")), "Keine Antwort erlaubt.")
    }

    func testReadNewestOncePerPageAndPrependOlder() throws {
        var page = ThreadPage(
            thread: ThreadInfo(unread: 2),
            items: [ThreadMessage(id: "3"), ThreadMessage(id: "3"), ThreadMessage(id: "4")],
            more: true
        )
        try page.normalize(for: "501")
        XCTAssertEqual(page.thread.subscriptionId, "501")
        XCTAssertEqual(page.items.map(\.id), ["3", "4"])
        XCTAssertEqual(page.readThrough, "4")
        let older = ThreadPage(
            thread: page.thread,
            items: [ThreadMessage(id: "1"), ThreadMessage(id: "2"), ThreadMessage(id: "3")],
            more: true
        )
        page.prepend(older)
        XCTAssertEqual(page.items.map(\.id), ["1", "2", "3", "4"])
        XCTAssertEqual(page.readThrough, "4")
        XCTAssertTrue(page.more)
        page.prepend(older)
        XCTAssertFalse(page.more)
        page.thread.unread = 0
        XCTAssertNil(page.readThrough)
        XCTAssertNil(ThreadPage(thread: ThreadInfo(unread: 1)).readThrough)
        XCTAssertThrowsError(try page.normalize(for: "502"))
    }

    func testServerAcknowledgement() throws {
        let decoder = JSONDecoder()
        let read = try decoder.decode(ThreadReadResult.self, from: Data(#"{"unread":0,"changed":true}"#.utf8))
        XCTAssertTrue(read.changed)
        XCTAssertEqual(read.unread, 0)
        let received = try decoder.decode(SendResult.self, from: Data(#"{"message":null,"duplicate":false}"#.utf8))
        XCTAssertNil(received.message)
        XCTAssertFalse(received.duplicate)
        let duplicate = try decoder.decode(SendResult.self, from: Data(#"{"message":{"id":"54"},"duplicate":true}"#.utf8))
        XCTAssertEqual(duplicate.message?.id, "54")
        XCTAssertTrue(duplicate.duplicate)
        XCTAssertThrowsError(try decoder.decode(SendResult.self, from: Data(#"{}"#.utf8)))
        XCTAssertThrowsError(try decoder.decode(SendResult.self, from: Data(#"{"duplicate":false}"#.utf8)))
    }
}
