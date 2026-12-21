import Foundation

struct VerlaufEvent: Codable, Equatable, Sendable {
    var id: Int64 = 0
    var category = ""
    var title = ""
    var body = ""
    var createdAt: String?
    var seen = false
    var pushed = false
    var url: String?

    private enum CodingKeys: String, CodingKey {
        case id, category, title, body, seen
        case pushed, url
        case createdAt = "created_at"
    }
}

extension VerlaufEvent {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        id = try values.decodeIfPresent(Int64.self, forKey: .id) ?? id
        category = try values.decodeIfPresent(String.self, forKey: .category) ?? category
        title = try values.decodeIfPresent(String.self, forKey: .title) ?? title
        body = try values.decodeIfPresent(String.self, forKey: .body) ?? body
        createdAt = try values.decodeIfPresent(String.self, forKey: .createdAt)
        seen = try values.decodeIfPresent(Bool.self, forKey: .seen) ?? seen
        pushed = try values.decodeIfPresent(Bool.self, forKey: .pushed) ?? pushed
        url = try values.decodeIfPresent(String.self, forKey: .url)
    }
}

struct VerlaufPage: Codable, Equatable, Sendable {
    var items: [VerlaufEvent] = []
    var unseen = 0

    private enum CodingKeys: String, CodingKey {
        case items, unseen
    }
}

extension VerlaufPage {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        items = try values.decodeIfPresent([VerlaufEvent].self, forKey: .items) ?? items
        unseen = try values.decodeIfPresent(Int.self, forKey: .unseen) ?? unseen
    }
}
