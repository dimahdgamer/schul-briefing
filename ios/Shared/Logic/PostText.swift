import Foundation
import Observation

let MESSAGE_LIMIT = 3000
let COUNT_FROM = 2500
let PREVIEW_IMAGES: Set<String> = ["image/jpeg", "image/png", "image/gif", "image/webp"]

func enc(_ value: String) -> String {
    let allowed = CharacterSet(charactersIn: "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789*-._")
    return value.addingPercentEncoding(withAllowedCharacters: allowed) ?? ""
}

func filePath(_ subscriptionId: String, _ messageId: String, _ fileId: String) -> String {
    "/thread/\(enc(subscriptionId))/file/\(enc(messageId))/\(enc(fileId))"
}

struct TextPart: Equatable {
    let text: String
    let url: String?

    init(_ text: String, _ url: String? = nil) {
        self.text = text
        self.url = url
    }
}

// Treat the message as plain text, including quotes, markup and Markdown delimiters.
func linkParts(_ text: String) -> [TextPart] {
    var parts: [TextPart] = []
    var position = text.startIndex
    for match in text.matches(of: #/https?://[^\s\u{feff}"'<>]+/#) {
        if position < match.range.lowerBound {
            parts.append(TextPart(String(text[position..<match.range.lowerBound])))
        }
        var link = text[match.range]
        while let last = link.last, ".,;:!?)]".contains(last) { link.removeLast() }
        parts.append(TextPart(String(link), String(link)))
        position = match.range.upperBound
        if link.endIndex < position { parts.append(TextPart(String(text[link.endIndex..<position]))) }
    }
    if position < text.endIndex { parts.append(TextPart(String(text[position...]))) }
    return parts
}

func messageTime(_ timestamp: String?, _ now: Date = Date()) -> String {
    guard let date = parseTimestamp(timestamp) else { return "" }
    let parts = Berlin.calendar.dateComponents([.weekday, .year, .month, .day, .hour, .minute], from: date)
    let sameYear = parts.year == Berlin.calendar.component(.year, from: now)
    let year = sameYear ? "" : String(format: "%02d", parts.year! % 100)
    let day = String(format: "%02d.%02d.", parts.day!, parts.month!)
    let time = String(format: "%02d:%02d", parts.hour!, parts.minute!)
    return "\(WEEKDAYS_SHORT[parts.weekday! - 1])., \(day)\(year) · \(time)"
}

func germanInt(_ value: Int) -> String {
    value.formatted(.number.locale(Locale(identifier: "de_DE")))
}

func fileSize(_ bytes: Int64) -> String {
    guard bytes > 0 else { return "" }
    if bytes < 1024 { return "\(bytes) B" }
    if bytes < 1_048_576 { return "\((bytes + 512) / 1024) KB" }
    let tenths = Int((Double(bytes) * 10 / 1_048_576).rounded())
    let decimal = tenths % 10 == 0 ? "" : ",\(tenths % 10)"
    return "\(germanInt(tenths / 10))\(decimal) MB"
}

func countLabel(_ length: Int) -> String? {
    length < COUNT_FROM ? nil : "\(germanInt(length)) / \(germanInt(MESSAGE_LIMIT))"
}

func threadMeta(_ thread: ThreadInfo) -> String {
    [
        thread.sender.isEmpty ? nil : "Von \(thread.sender)",
        thread.recipients.isEmpty ? nil : "an \(thread.recipients)"
    ].compactMap { $0 }.joined(separator: " ")
}

func sendTo(_ thread: ThreadInfo) -> String {
    thread.recipients.isEmpty ? thread.sender : thread.recipients
}

func threadSub(_ thread: InboxThread) -> String {
    thread.sender + (thread.preview.isEmpty ? "" : " · \(thread.preview)")
}

func letterMeta(_ letter: InboxLetter) -> String {
    [letter.sender, shortDate(letter.sentAt ?? "")].filter { !$0.isEmpty }.joined(separator: " · ")
}

func letterDeadline(_ letter: InboxLetter) -> String? {
    let day = shortDate(letter.deadline ?? "")
    return day.isEmpty ? nil : "Antwort bis \(day)"
}

func unreadTotal(_ threads: [InboxThread], _ letters: [InboxLetter]) -> Int {
    threads.reduce(letters.filter(\.unread).count) { $0 + $1.unread }
}

// The confirmation is an immutable snapshot, including the recipient visible at the time.
struct ReplyAttempt: Identifiable, Equatable {
    let id: String
    let subscriptionId: String
    let subject: String
    let recipients: String
    let text: String

    var body: [String: String] { ["text": text, "request_id": id] }

    func matches(_ thread: ThreadInfo) -> Bool {
        thread.canAnswer && thread.subscriptionId == subscriptionId &&
        thread.subject == subject && sendTo(thread) == recipients
    }
}

// Session-only. The same object survives a reload, a navigation change and a failed send.
@Observable final class ReplyDraft {
    private(set) var text = ""
    private(set) var sending = false
    private var attempt: ReplyAttempt?

    var trimmed: String { text.trimmingCharacters(in: .whitespacesAndNewlines) }

    func update(_ input: String) {
        guard !sending else { return }
        let normalized = input.replacingOccurrences(of: "\r\n", with: "\n")
            .replacingOccurrences(of: "\r", with: "\n")
        // HTML maxlength and Kotlin String.length count UTF-16. Never split a grapheme.
        var length = 0
        text = String(normalized.prefix { character in
            length += character.utf16.count
            return length <= MESSAGE_LIMIT
        })
    }

    func preview(_ thread: ThreadInfo) -> ReplyAttempt? {
        guard !sending, thread.canAnswer, !thread.subscriptionId.isEmpty, !trimmed.isEmpty else { return nil }
        if let attempt, attempt.matches(thread), attempt.text == trimmed { return attempt }
        let next = ReplyAttempt(
            id: UUID().uuidString, subscriptionId: thread.subscriptionId, subject: thread.subject,
            recipients: sendTo(thread), text: trimmed
        )
        attempt = next
        return next
    }

    // Acquire the lock synchronously on the main actor, before starting the upload task.
    func begin(_ preview: ReplyAttempt, thread: ThreadInfo) -> Bool {
        guard !sending, attempt == preview, preview.matches(thread), preview.text == trimmed else { return false }
        sending = true
        return true
    }

    func finish(_ preview: ReplyAttempt, success: Bool) {
        guard sending, attempt == preview else { return }
        sending = false
        if success {
            text = ""
            attempt = nil
        }
    }
}

func sendErrorText(_ error: Error) -> String {
    if let api = error as? ApiError, api.status != 0 {
        if api.detail == "quiet_hours_active" {
            return "Die Ruhezeit der Schule hat begonnen. Die Nachricht wurde nicht gesendet."
        }
        if api.status < 500 || api.detail != nil { return api.message }
    }
    return "Die Verbindung brach ab. Ob die Nachricht angekommen ist, ist unklar. " +
        "Bitte die Unterhaltung neu laden und nachsehen, bevor du erneut sendest."
}

extension ThreadPage {
    mutating func normalize(for subscriptionID: String) throws {
        if thread.subscriptionId.isEmpty { thread.subscriptionId = subscriptionID }
        guard thread.subscriptionId == subscriptionID else { throw URLError(.badServerResponse) }
        var known = Set<String>()
        items = items.filter { known.insert($0.id).inserted }
    }

    mutating func prepend(_ older: ThreadPage) {
        var known = Set(items.map(\.id))
        let extra = older.items.filter { known.insert($0.id).inserted }
        items = extra + items
        more = older.more && !extra.isEmpty
    }

    var readThrough: String? {
        guard thread.unread > 0, let lastID = items.last?.id, !lastID.isEmpty else { return nil }
        return lastID
    }
}
