import Foundation

enum AufgabenKind: String {
    case homework = "hausaufgaben"
    case exams = "klausuren"
    case leaves = "beurlaubung"

    var title: String {
        switch self {
        case .homework: return "Hausaufgabe"
        case .exams: return "Klausur"
        case .leaves: return "Beurlaubung"
        }
    }

    var path: String {
        switch self {
        case .homework: return "/own/homework"
        case .exams: return "/own/exams"
        case .leaves: return "/own/leaves"
        }
    }
}

struct AufgabenDraft: Identifiable {
    struct Invalid: LocalizedError {
        let field: String
        let message: String
        var errorDescription: String? { message }
    }

    let id = UUID()
    let kind: AufgabenKind
    let existingID: String?
    let own: OwnData
    var values: [String: String]
    private var endTouched: Bool

    init(kind: AufgabenKind, existingID: String?, own: OwnData) throws {
        self.kind = kind
        self.existingID = existingID
        self.own = own
        endTouched = existingID != nil
        let missing = Invalid(field: "", message: "Eintrag nicht gefunden")
        switch kind {
        case .homework:
            let entry = own.homework.first { $0.id == existingID }
            if existingID != nil && entry == nil { throw missing }
            let assigned = entry?.assigned ?? ""
            values = ["subject": entry?.subject ?? "", "text": entry?.text ?? "", "due": entry?.due ?? "",
                      "assigned": assigned.isEmpty ? own.today : assigned]
        case .exams:
            let entry = own.exams.first { $0.id == existingID }
            if existingID != nil && entry == nil { throw missing }
            values = ["subject": entry?.subject ?? "", "date": entry?.date ?? own.today, "start": entry?.start ?? "",
                      "end": entry?.end ?? "", "type": entry?.type ?? "Klausur", "comment": entry?.comment ?? ""]
        case .leaves:
            let entry = own.leaves.first { $0.id == existingID }
            if existingID != nil && entry == nil { throw missing }
            values = entry.map(leaveSheetValues) ?? [
                "from": own.today, "to": "", "hour_from": "", "hour_to": "1", "reason": ""
            ]
            if !own.hours.contains(where: { $0.hour == values["hour_to"] }) {
                values["hour_to"] = own.hours.first?.hour ?? ""
            }
        }
    }

    var title: String { kind.title + (existingID == nil ? " eintragen" : " bearbeiten") }

    mutating func set(_ field: String, _ value: String) {
        values[field] = value
        if field == "end" { endTouched = true }
        if field == "start", !endTouched, !value.isEmpty { values["end"] = addMinutes(value, 90) }
        if field == "hour_from", let adjusted = adjustedHourTo(value, values["hour_to"] ?? "") {
            values["hour_to"] = adjusted
        }
    }

    func payload() throws -> [String: String] {
        var result = values.mapValues { $0.trimmingCharacters(in: .whitespacesAndNewlines) }
        let required: [(String, String)]
        switch kind {
        case .homework: required = [("subject", "Fach"), ("text", "Aufgabe")]
        case .exams: required = [("subject", "Fach"), ("date", "Datum"), ("start", "Von"), ("end", "Bis")]
        case .leaves:
            required = [("from", "Von")]
            if !singleDay(result) { result["hour_from"] = "" }
            if (result["hour_from"] ?? "").isEmpty { result["hour_to"] = "" }
        }
        for (name, label) in required where (result[name] ?? "").isEmpty {
            throw Invalid(field: name, message: label + " fehlt.")
        }
        return result
    }

    func apply(delete: Bool, api: Api) async throws -> String {
        let prefix = kind.path
        if let existingID {
            let path = prefix + "/" + (try taskPathComponent(existingID))
            if delete {
                let _: Ok = try await api.delete(path)
                return kind.title + " gelöscht"
            }
            let _: StoredEntry = try await api.put(path, body: payload())
            return kind.title + " gespeichert"
        }
        let _: StoredEntry = try await api.post(prefix, body: payload())
        return kind.title + " eingetragen"
    }

    private struct StoredEntry: Decodable { let id: String }
}
