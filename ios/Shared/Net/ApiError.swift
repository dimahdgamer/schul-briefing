import Foundation

struct ApiError: LocalizedError, Equatable, Sendable {
    static let noConnection = "Keine Verbindung. Angezeigt wird der zuletzt geladene Stand, falls vorhanden."
    static let notLoggedIn = "Nicht angemeldet"

    let status: Int
    let message: String
    let detail: String?
    var errorDescription: String? { message }

    init(_ status: Int, message: String? = nil, detail: String? = nil) {
        self.status = status
        self.detail = detail
        self.message = message ?? Self.messageFor(status, detail: detail)
    }

    static func offline() -> Self { Self(0, message: noConnection) }

    static func messageFor(_ status: Int, detail: String?) -> String {
        if let detail, !detail.isEmpty { return detail }
        if [502, 503, 504].contains(status) {
            return "Der Server antwortet gerade nicht (\(status)). Bitte gleich noch einmal versuchen."
        }
        return "Fehler \(status)"
    }

    static func detailOf(_ data: Data) -> String? {
        guard let object = try? JSONSerialization.jsonObject(with: data) as? [String: Any] else { return nil }
        let text = (object["detail"] as? String)
            ?? (object["detail"] as? [[String: Any]])?.first?["msg"] as? String
        return text?.isEmpty == false ? text : nil
    }
}
