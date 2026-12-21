import Foundation

enum Route: String, Hashable, CaseIterable {
    case heute, woche, aufgaben, moodle, post, verlauf, einstellungen, login

    var key: String { rawValue }

    var title: String {
        switch self {
        case .heute: return "Heute"
        case .woche: return "Woche"
        case .aufgaben: return "Aufgaben"
        case .moodle: return "Moodle"
        case .post: return "Post"
        case .verlauf: return "Verlauf"
        case .einstellungen: return "Einstellungen"
        case .login: return "Anmelden"
        }
    }

    static func of(_ key: String) -> Route? { Route(rawValue: key) }
}

struct HashRoute: Hashable, CustomStringConvertible {
    let name: String
    private(set) var params: [String: String]
    private var order: [String]

    init(_ name: String, _ params: KeyValuePairs<String, String> = [:]) {
        self.name = name
        self.params = [:]
        self.order = []
        for (key, value) in params { set(key, value) }
    }

    init(_ name: String, params: [String: String]) {
        self.name = name
        self.params = params
        self.order = params.keys.sorted()
    }

    var route: Route? { Route.of(name) }
    subscript(_ key: String) -> String? { params[key] }
    var queryString: String { formQuery(order.map { ($0, params[$0]) }) }
    var hash: String { "#/" + name + queryString }
    var description: String { hash }

    // Parameter order affects serialization, not route identity.
    static func == (left: HashRoute, right: HashRoute) -> Bool {
        left.name == right.name && left.params == right.params
    }

    func hash(into hasher: inout Hasher) {
        hasher.combine(name)
        hasher.combine(params)
    }

    private mutating func set(_ key: String, _ value: String) {
        if params[key] == nil { order.append(key) }
        params[key] = value
    }

    func with(_ changes: (String, String?)...) -> HashRoute {
        var result = self
        for (key, value) in changes {
            if let value, !value.isEmpty {
                result.set(key, value)
            } else {
                result.params.removeValue(forKey: key)
                result.order.removeAll { $0 == key }
            }
        }
        return result
    }

    static func parse(_ input: String?) -> HashRoute {
        var text = input?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        if let hash = text.firstIndex(of: "#") {
            text = String(text[text.index(after: hash)...])
        } else if text.lowercased().hasPrefix("schule://") {
            text = String(text.dropFirst("schule://".count))
        } else if text.hasPrefix("/") {
            text.removeFirst()
        }
        if text.hasPrefix("/") { text.removeFirst() }
        let parts = text.split(separator: "?", maxSplits: 1, omittingEmptySubsequences: false)
        let path = String(parts[0])
        var result = HashRoute(path.isEmpty ? Route.heute.key : path)
        if parts.count == 2 { result.readQuery(String(parts[1])) }
        return result
    }

    static func parseQuery(_ query: String) -> [String: String] {
        var result = HashRoute(Route.heute.key)
        result.readQuery(query)
        return result.params
    }

    private mutating func readQuery(_ query: String) {
        for part in query.split(separator: "&") {
            let pair = part.split(separator: "=", maxSplits: 1, omittingEmptySubsequences: false)
            let key = Self.decode(String(pair[0]))
            let value = pair.count == 2 ? Self.decode(String(pair[1])) : ""
            set(key, value)
        }
    }

    private static func decode(_ value: String) -> String {
        value.replacingOccurrences(of: "+", with: " ").removingPercentEncoding ?? value
    }
}
