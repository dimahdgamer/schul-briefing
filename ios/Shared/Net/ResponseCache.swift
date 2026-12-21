import CryptoKit
import Foundation

struct ResponseCache: Sendable {
    let directory: URL

    func cacheable(_ path: String) -> Bool {
        let raw = String(path.prefix { $0 != "?" && $0 != "#" })
        guard let decoded = raw.removingPercentEncoding,
              decoded.hasPrefix("/"), !decoded.contains("\\"),
              !decoded.contains("%"), !decoded.contains("//") else { return false }
        let parts = decoded.split(separator: "/")
        guard let first = parts.first, !parts.contains("."), !parts.contains("..") else { return false }
        if first.lowercased() == "friends", parts.last?.lowercased() == "page-link" { return false }
        return !["thread", "invite", "friend"].contains(first.lowercased())
    }

    private var moodleDirectory: URL { directory.appendingPathComponent("moodle", isDirectory: true) }

    static func isMoodle(_ path: String) -> Bool {
        path == "/moodle" || path.hasPrefix("/moodle/") || path.hasPrefix("/moodle?")
    }

    func clearMoodle() { try? FileManager.default.removeItem(at: moodleDirectory) }

    private func file(_ path: String) -> URL {
        let hash = SHA256.hash(data: Data(path.utf8)).map { String(format: "%02x", $0) }.joined()
        return (Self.isMoodle(path) ? moodleDirectory : directory).appendingPathComponent(hash + ".json")
    }

    func read(_ path: String) -> Data? {
        guard cacheable(path) else { return nil }
        return try? Data(contentsOf: file(path))
    }

    func storedAt(_ path: String) -> Date? {
        guard cacheable(path) else { return nil }
        return try? file(path).resourceValues(forKeys: [.contentModificationDateKey]).contentModificationDate
    }

    @discardableResult
    func write(_ path: String, body: Data) -> Bool {
        guard cacheable(path) else { return false }
        do {
            try FileManager.default.createDirectory(at: file(path).deletingLastPathComponent(), withIntermediateDirectories: true)
            try body.write(to: file(path), options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication])
            return true
        } catch {
            // A cache miss must not turn a successful request into an error.
            return false
        }
    }

    func remove(_ path: String) {
        if cacheable(path) { try? FileManager.default.removeItem(at: file(path)) }
    }

    func clear() {
        try? FileManager.default.removeItem(at: directory)
    }
}
