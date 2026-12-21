import Foundation

struct Attachment: Identifiable, Sendable {
    let id: UUID
    let url: URL
    let preview: Bool

    static var folder: URL {
        FileManager.default.temporaryDirectory.appendingPathComponent("SchuleFiles", isDirectory: true)
    }

    static func clear() { try? FileManager.default.removeItem(at: folder) }

    func remove() {
        try? FileManager.default.removeItem(at: url.deletingLastPathComponent())
    }

    static func fileName(_ disposition: String, fallback: String) -> String {
        var name = fallback
        if let match = disposition.range(of: "filename*=UTF-8''", options: .caseInsensitive) {
            let encoded = disposition[match.upperBound...].prefix { $0 != ";" }
            name = String(encoded).removingPercentEncoding ?? fallback
        } else if let match = disposition.range(of: "filename=", options: .caseInsensitive) {
            let field = disposition[match.upperBound...].prefix { $0 != ";" }
            name = String(field).trimmingCharacters(in: CharacterSet(charactersIn: "\" "))
        }
        let invalid = CharacterSet(charactersIn: "/\\:*?\"<>|").union(.controlCharacters)
        let safe = name.components(separatedBy: invalid).joined(separator: "_")
            .trimmingCharacters(in: CharacterSet.whitespacesAndNewlines.union(CharacterSet(charactersIn: ".")))
        guard !safe.isEmpty else { return "Datei" }
        var result = String(safe.prefix(120))
        while result.utf8.count > 240 { result.removeLast() }
        return result.isEmpty ? "Datei" : result
    }

    static func previewType(mime: String, prefix: Data) -> String? {
        switch mime.lowercased() {
        case "application/pdf" where prefix.starts(with: "%PDF".utf8): return "pdf"
        case "image/jpeg" where prefix.starts(with: [0xff, 0xd8, 0xff]): return "jpg"
        case "image/png" where prefix.starts(with: [137, 80, 78, 71, 13, 10, 26, 10]): return "png"
        case "image/gif" where prefix.starts(with: "GIF87a".utf8) || prefix.starts(with: "GIF89a".utf8):
            return "gif"
        case "image/webp" where prefix.starts(with: "RIFF".utf8) && prefix.dropFirst(8).starts(with: "WEBP".utf8):
            return "webp"
        default: return nil
        }
    }

    static func move(_ location: URL, response: HTTPURLResponse, fallback: String) throws -> Attachment {
        let disposition = response.value(forHTTPHeaderField: "Content-Disposition") ?? ""
        let handle = try FileHandle(forReadingFrom: location)
        defer { try? handle.close() }
        let prefix = try handle.read(upToCount: 16) ?? Data()
        let ext = disposition.lowercased().hasPrefix("attachment") ? nil :
            previewType(mime: response.mimeType ?? "", prefix: prefix)
        var name = fileName(disposition, fallback: fallback)
        if let ext, !(name.lowercased().hasSuffix("." + ext) || (ext == "jpg" && name.lowercased().hasSuffix(".jpeg"))) {
            name += "." + ext
        }
        let id = UUID()
        let subfolder = folder.appendingPathComponent(id.uuidString, isDirectory: true)
        let file = subfolder.appendingPathComponent(name)
        try FileManager.default.createDirectory(at: subfolder, withIntermediateDirectories: true)
        do {
            try FileManager.default.moveItem(at: location, to: file)
            try FileManager.default.setAttributes([.protectionKey: FileProtectionType.complete], ofItemAtPath: file.path)
        } catch {
            try? FileManager.default.removeItem(at: subfolder)
            throw error
        }
        return Attachment(id: id, url: file, preview: ext != nil)
    }
}
