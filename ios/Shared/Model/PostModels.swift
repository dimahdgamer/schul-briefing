import Foundation

struct Inbox: Codable, Equatable, Sendable {
    var threads: [InboxThread] = []
    var letters: [InboxLetter] = []

    private enum CodingKeys: String, CodingKey {
        case threads, letters
    }
}

extension Inbox {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        threads = try values.decodeIfPresent([InboxThread].self, forKey: .threads) ?? threads
        letters = try values.decodeIfPresent([InboxLetter].self, forKey: .letters) ?? letters
    }
}

struct InboxThread: Codable, Equatable, Sendable {
    var id: String?
    var subscriptionId: String?
    var subject = ""
    var sender = ""
    var recipients = ""
    var canAnswer = false
    var lastAt: String?
    var unread = 0
    var preview = ""
    var url = ""

    private enum CodingKeys: String, CodingKey {
        case id, subject, sender, recipients, unread
        case preview, url
        case subscriptionId = "subscription_id"
        case canAnswer = "can_answer"
        case lastAt = "last_at"
    }
}

extension InboxThread {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        id = try values.decodeIfPresent(String.self, forKey: .id)
        subscriptionId = try values.decodeIfPresent(String.self, forKey: .subscriptionId)
        subject = try values.decodeIfPresent(String.self, forKey: .subject) ?? subject
        sender = try values.decodeIfPresent(String.self, forKey: .sender) ?? sender
        recipients = try values.decodeIfPresent(String.self, forKey: .recipients) ?? recipients
        canAnswer = try values.decodeIfPresent(Bool.self, forKey: .canAnswer) ?? canAnswer
        lastAt = try values.decodeIfPresent(String.self, forKey: .lastAt)
        unread = try values.decodeIfPresent(Int.self, forKey: .unread) ?? unread
        preview = try values.decodeIfPresent(String.self, forKey: .preview) ?? preview
        url = try values.decodeIfPresent(String.self, forKey: .url) ?? url
    }
}

struct InboxLetter: Codable, Equatable, Sendable {
    var id: String?
    var title = ""
    var sender = ""
    var sentAt: String?
    var unread = false
    var deadline: String?
    var url = ""

    private enum CodingKeys: String, CodingKey {
        case id, title, sender, unread, deadline
        case url
        case sentAt = "sent_at"
    }
}

extension InboxLetter {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        id = try values.decodeIfPresent(String.self, forKey: .id)
        title = try values.decodeIfPresent(String.self, forKey: .title) ?? title
        sender = try values.decodeIfPresent(String.self, forKey: .sender) ?? sender
        sentAt = try values.decodeIfPresent(String.self, forKey: .sentAt)
        unread = try values.decodeIfPresent(Bool.self, forKey: .unread) ?? unread
        deadline = try values.decodeIfPresent(String.self, forKey: .deadline)
        url = try values.decodeIfPresent(String.self, forKey: .url) ?? url
    }
}

// Conversation pages must never be written to disk.
struct ThreadPage: Codable, Equatable, Sendable {
    var thread = ThreadInfo()
    var items: [ThreadMessage] = []
    var more = false

    private enum CodingKeys: String, CodingKey {
        case thread, items, more
    }
}

extension ThreadPage {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        thread = try values.decodeIfPresent(ThreadInfo.self, forKey: .thread) ?? thread
        items = try values.decodeIfPresent([ThreadMessage].self, forKey: .items) ?? items
        more = try values.decodeIfPresent(Bool.self, forKey: .more) ?? more
    }
}

struct ThreadInfo: Codable, Equatable, Sendable {
    var subscriptionId = ""
    var subject = ""
    var sender = ""
    var recipients = ""
    var url = ""
    var unread = 0
    var canAnswer = false

    private enum CodingKeys: String, CodingKey {
        case subject, sender, recipients, url, unread
        case subscriptionId = "subscription_id"
        case canAnswer = "can_answer"
    }
}

extension ThreadInfo {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        subscriptionId = try values.decodeIfPresent(String.self, forKey: .subscriptionId) ?? subscriptionId
        subject = try values.decodeIfPresent(String.self, forKey: .subject) ?? subject
        sender = try values.decodeIfPresent(String.self, forKey: .sender) ?? sender
        recipients = try values.decodeIfPresent(String.self, forKey: .recipients) ?? recipients
        url = try values.decodeIfPresent(String.self, forKey: .url) ?? url
        unread = try values.decodeIfPresent(Int.self, forKey: .unread) ?? unread
        canAnswer = try values.decodeIfPresent(Bool.self, forKey: .canAnswer) ?? canAnswer
    }
}

struct ThreadMessage: Codable, Equatable, Sendable {
    var id = ""
    var text = ""
    var at: String?
    var sender = ""
    var mine = false
    var attachments: [ThreadAttachment] = []

    private enum CodingKeys: String, CodingKey {
        case id, text, at, sender, mine
        case attachments
    }
}

extension ThreadMessage {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        id = try values.decodeIfPresent(String.self, forKey: .id) ?? id
        text = try values.decodeIfPresent(String.self, forKey: .text) ?? text
        at = try values.decodeIfPresent(String.self, forKey: .at)
        sender = try values.decodeIfPresent(String.self, forKey: .sender) ?? sender
        mine = try values.decodeIfPresent(Bool.self, forKey: .mine) ?? mine
        attachments = try values.decodeIfPresent([ThreadAttachment].self, forKey: .attachments) ?? attachments
    }
}

struct ThreadAttachment: Codable, Equatable, Sendable {
    var id = ""
    var name = ""
    var type = ""
    var size: Int64 = 0

    private enum CodingKeys: String, CodingKey {
        case id, name, type, size
    }
}

extension ThreadAttachment {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        id = try values.decodeIfPresent(String.self, forKey: .id) ?? id
        name = try values.decodeIfPresent(String.self, forKey: .name) ?? name
        type = try values.decodeIfPresent(String.self, forKey: .type) ?? type
        size = try values.decodeIfPresent(Int64.self, forKey: .size) ?? size
    }
}

struct SendResult: Codable, Equatable, Sendable {
    var message: ThreadMessage?
    var duplicate = false

    private enum CodingKeys: String, CodingKey {
        case message, duplicate
    }
}

extension SendResult {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        // A null message is a valid acknowledgement. A missing key is an ambiguous result.
        message = try values.decode(ThreadMessage?.self, forKey: .message)
        duplicate = try values.decode(Bool.self, forKey: .duplicate)
    }
}

struct ThreadReadResult: Decodable, Sendable {
    let unread: Int
    let changed: Bool
}
