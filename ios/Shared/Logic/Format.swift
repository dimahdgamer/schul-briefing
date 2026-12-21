import Foundation

func decimal(_ value: Double?, _ digits: Int = 2) -> String {
    guard let value else { return "–" }
    if value.isNaN { return "NaN" }
    // A binary value is exactly halfway at this precision iff its scaled fraction is 1/2.
    let magnitude = value.magnitude
    let scaled = magnitude * pow(2.0, Double(digits))
    let halfway = scaled.truncatingRemainder(dividingBy: 1) == 0.5
    let number = String(format: "%.*f", digits, halfway ? magnitude.nextUp : magnitude)
    let sign = value < 0 && number.contains(where: { $0 != "0" && $0 != "." }) ? "-" : ""
    return sign + number.replacingOccurrences(of: ".", with: ",")
}

func plural(_ count: Int, _ one: String, _ many: String) -> String {
    "\(count) \(count == 1 ? one : many)"
}

func isNoLessonPlaceholder(_ subject: String?) -> Bool {
    subject?.range(of: #"^\s*kein\s+unterricht\b"#, options: [.regularExpression, .caseInsensitive]) != nil
}

private func formEncode(_ value: String) -> String {
    let allowed = CharacterSet(charactersIn: "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789*-._")
    return (value.addingPercentEncoding(withAllowedCharacters: allowed) ?? "")
        .replacingOccurrences(of: "%20", with: "+")
}

func query(_ params: (String, Any?)...) -> String {
    formQuery(params)
}

func query(_ params: [String: Any?]) -> String {
    formQuery(params.map { ($0.key, $0.value) })
}

func formQuery(_ params: [(String, Any?)]) -> String {
    var values: [String: String] = [:]
    var order: [String] = []
    for (key, value) in params {
        if values[key] == nil { order.append(key) }
        values[key] = value.map { String(describing: $0) } ?? ""
    }
    let parts = order.compactMap { key -> String? in
        guard let value = values[key], !value.isEmpty else { return nil }
        return formEncode(key) + "=" + formEncode(value)
    }
    return parts.isEmpty ? "" : "?" + parts.joined(separator: "&")
}

let STATE_LABEL: [String: (label: String, tone: String)] = [
    "cancelled": ("Entfall", "red"),
    "eva": ("EVA", "violet"),
    "exam": ("Klausur", "red"),
    "leave": ("Beurlaubt", "blue"),
    "external": ("Extern", ""),
    "substitution": ("Vertretung", "yellow"),
    "room-change": ("Raum", "blue"),
    "extra": ("Zusätzlich", "blue"),
    "event": ("Termin", "green")
]

func greeting(_ hour: Int) -> String {
    if hour < 11 { return "Guten Morgen." }
    if hour < 18 { return "Hallo." }
    return "Guten Abend."
}
