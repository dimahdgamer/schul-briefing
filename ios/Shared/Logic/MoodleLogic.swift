import Foundation

let MODULE_LABEL = [
    "assign": "Aufgabe", "quiz": "Test", "forum": "Forum", "choice": "Abstimmung", "feedback": "Feedback",
    "lesson": "Lektion", "workshop": "Workshop", "h5pactivity": "H5P", "page": "Seite", "url": "Link",
    "data": "Datenbank", "chat": "Chat", "glossary": "Glossar"
]
let STATUS_LABEL = [
    "new": "Noch nicht abgegeben", "draft": "Entwurf, noch nicht abgegeben",
    "submitted": "Abgegeben", "reopened": "Wieder geöffnet"
]
let OVERDUE = "overdue"
let COLLAPSE_CHARS = 280
let moodleUploadCap: Int64 = 95 * 1024 * 1024

func mdlSize(_ bytes: Int64) -> String {
    guard bytes > 0 else { return "" }
    if bytes < 1024 * 1024 { return "\(max(1, Int((Double(bytes) / 1024).rounded()))) KB" }
    return decimal(Double(bytes) / 1024 / 1024, bytes < 10 * 1024 * 1024 ? 1 : 0) + " MB"
}

func dayLabel(_ iso: String, _ today: String) -> String {
    let relative = relativeDay(iso, today)
    let label = relative.isEmpty ? iso : relative
    return !label.isEmpty && label.allSatisfy(\.isLetter) ? "\(label), \(ddmm(iso))" : label
}

private func hhmm(_ iso: String) -> String {
    iso.count >= 16 ? String(iso.dropFirst(11).prefix(5)) : ""
}

func dueText(_ iso: String?, _ today: String) -> String {
    guard let iso, !iso.isEmpty else { return "" }
    return "\(dayLabel(String(iso.prefix(10)), today)) um \(hhmm(iso)) Uhr"
}

func host(_ url: String?) -> String {
    guard let url, let name = URL(string: url)?.host else { return "" }
    return name.hasPrefix("www.") ? String(name.dropFirst(4)) : name
}

// Preserve the server's order within each day.
func groupDeadlines(_ deadlines: [MoodleDeadline], _ today: String) -> [(key: String, items: [MoodleDeadline])] {
    let groups = Dictionary(grouping: deadlines) { $0.overdue || $0.date < today ? OVERDUE : $0.date }
    return groups.keys.sorted { first, second in
        if first == OVERDUE || second == OVERDUE { return first == OVERDUE && second != OVERDUE }
        return first < second
    }.map { ($0, groups[$0] ?? []) }
}

func groupLabel(_ key: String, _ today: String) -> String {
    key == OVERDUE ? "Überfällig" : dayLabel(key, today)
}

enum MoodleTone: String { case red, yellow, neutral }

func deadlineTone(_ key: String, _ deadline: MoodleDeadline, _ today: String) -> MoodleTone {
    if key == OVERDUE { return .red }
    guard parseDate(today) != nil, parseDate(deadline.date) != nil else { return .neutral }
    return daysBetween(today, deadline.date) <= 1 ? .yellow : .neutral
}

func deadlineIcon(_ module: String) -> String { module == "quiz" ? "exam" : "notebook" }

func deadlineSub(_ deadline: MoodleDeadline) -> String {
    "\(deadline.course) · bis \(deadline.time) Uhr" + (MODULE_LABEL[deadline.module].map { " · " + $0 } ?? "")
}

func opensInApp(_ deadline: MoodleDeadline) -> Bool { deadline.module == "assign" && deadline.cmid != 0 }

func assignHash(_ courseId: Int64, _ cmid: Int64) -> String { "#/moodle?course=\(courseId)&assign=\(cmid)" }

func pinLabel(_ selected: Bool) -> String {
    selected ? "Nicht mehr automatisch aktualisieren" : "Automatisch aktualisieren"
}

func courseSub(_ course: MoodleCourse, _ now: Date = Date()) -> String {
    guard course.selected else { return course.short ?? "" }
    return (course.files != 0 ? "\(course.files) Dateien offline · " : "") + "geprüft \(timeAgo(course.checkedAt, now))"
}

func footerLines(_ status: MoodleStatus, _ now: Date = Date()) -> [String] {
    let site = status.site ?? ""
    let error = status.lastError ?? ""
    let size = mdlSize(status.mirrorBytes)
    return [
        (status.user ?? "") + (site.isEmpty ? "" : " · \(site)"),
        "Stand \(timeAgo(status.lastSuccess, now))" + (error.isEmpty ? "" : " · Letzter Fehler: \(error)"),
        "Offline gespeichert: " + (size.isEmpty ? "nichts" : size)
    ]
}

func courseStateLine(_ selected: Bool, _ checkedAt: String?, _ now: Date = Date()) -> String {
    let state = selected
        ? "Wird automatisch aktualisiert, Dateien sind offline gespeichert."
        : "Nicht ausgewählt: Dateien kommen beim Antippen direkt aus Moodle."
    let time = timeAgo(checkedAt, now)
    return state + " Stand " + time + (time.hasSuffix(".") ? "" : ".")
}

func fileMeta(_ file: MoodleFile) -> String {
    [file.folder ?? "", mdlSize(file.size), ddmm(String((file.mtime ?? "").prefix(10)))]
        .filter { !$0.isEmpty }.joined(separator: " · ")
}

func filePath(_ courseId: Int64, _ fileId: String) -> String { "/moodle/files/\(courseId)/\(fileId)" }

enum ModuleKind { case subsection, plain, assign, singleFile, generic }

func moduleKind(_ module: MoodleModule) -> ModuleKind {
    switch module.type {
    case "subsection": return .subsection
    case "label", "files": return .plain
    case "assign": return .assign
    case "resource" where module.files.count == 1 && (module.text ?? "").isEmpty: return .singleFile
    default: return .generic
    }
}

func showHead(_ module: MoodleModule) -> Bool {
    module.type != "resource" || module.files.count > 1 || module.text?.isEmpty == false
}

func openUrl(_ module: MoodleModule) -> String {
    if let link = module.link, !link.isEmpty { return link }
    if (module.text ?? "").isEmpty && module.files.isEmpty && module.links.isEmpty { return module.url ?? "" }
    return ""
}

func headSub(_ module: MoodleModule) -> String? {
    let label = MODULE_LABEL[module.type] ?? ""
    let link = module.link ?? ""
    if label.isEmpty && link.isEmpty { return nil }
    let base = [label, host(link)].filter { !$0.isEmpty }.joined(separator: " · ")
    return base + (link.isEmpty && !openUrl(module).isEmpty ? " · in Moodle" : "")
}

func headIcon(_ type: String) -> String {
    switch type {
    case "url": return "link"
    case "quiz": return "exam"
    case "forum": return "chat-circle-text"
    default: return "notebook"
    }
}

func assignRowSub(_ module: MoodleModule) -> String {
    guard let due = module.assign?.due, !due.isEmpty else { return "Aufgabe" }
    return "Aufgabe · bis \(ddmm(String(due.prefix(10)))) \(hhmm(due)) Uhr"
}

func dueValue(_ assignment: MoodleAssignment, _ today: String) -> String {
    let due = [assignment.extensionDate, assignment.assign.due].compactMap { $0 }.first { !$0.isEmpty }
    return due.map { dueText($0, today) } ?? "ohne Frist"
}

func dueNote(_ assignment: MoodleAssignment, _ today: String) -> String? {
    if assignment.extensionDate?.isEmpty == false { return "verlängert" }
    if let cutoff = assignment.assign.cutoff, !cutoff.isEmpty { return "Letzte Abgabe " + dueText(cutoff, today) }
    return nil
}

func statusLabel(_ status: String) -> String { STATUS_LABEL[status] ?? status }

func statusNote(_ assignment: MoodleAssignment, _ today: String) -> String {
    let modified = assignment.modified ?? ""
    let grade = assignment.grade ?? ""
    return (modified.isEmpty ? "" : "zuletzt \(dueText(modified, today))")
        + (grade.isEmpty ? "" : " · Bewertung: \(grade)")
}

private func filesWord(_ count: Int) -> String { count == 1 ? "Datei" : "Dateien" }

func limitsLine(_ info: MoodleAssignInfo) -> String {
    [
        info.maxFiles != 0 ? "höchstens \(info.maxFiles) \(filesWord(info.maxFiles))" : "",
        info.maxBytes != 0 ? "je \(mdlSize(info.maxBytes))" : "",
        !info.types.isEmpty ? "Erlaubt: " + info.types.replacingOccurrences(of: ",", with: ", ") : ""
    ].filter { !$0.isEmpty }.joined(separator: " · ")
}

func acceptExtensions(_ types: String) -> [String]? {
    let all = types.split { $0.isWhitespace || $0 == "," || $0 == ";" }
    guard !all.isEmpty, all.allSatisfy({ $0.hasPrefix(".") }) else { return nil }
    return all.map { $0.dropFirst().lowercased() }
}

func validateSubmission(
    _ info: MoodleAssignInfo, _ pickedSizes: [Int64], _ keepCount: Int, _ text: String?,
    _ hasStatement: Bool, _ accepted: Bool, _ final: Bool
) -> String? {
    if info.maxFiles != 0 && pickedSizes.count + keepCount > info.maxFiles {
        return "Höchstens \(info.maxFiles) \(filesWord(info.maxFiles)) erlaubt."
    }
    if info.maxBytes != 0 && pickedSizes.contains(where: { $0 > info.maxBytes }) {
        return "Eine Datei ist größer als \(mdlSize(info.maxBytes))."
    }
    if pickedSizes.isEmpty && keepCount == 0 && (text ?? "").trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
        return info.fileEnabled ? "Bitte mindestens eine Datei auswählen." : "Bitte einen Text eingeben."
    }
    if hasStatement && !accepted && final { return "Bitte die Erklärung bestätigen." }
    return nil
}

func confirmText(_ name: String, _ final: Bool, _ names: [String], _ removed: [String]) -> String {
    var result = (final ? "Jetzt abgeben" : "Als Entwurf speichern") + ": „\(name)“?"
    if !names.isEmpty { result += "\nDateien:\n" + names.map { "• " + $0 }.joined(separator: "\n") }
    if !removed.isEmpty { result += "\nWird entfernt:\n" + removed.map { "• " + $0 }.joined(separator: "\n") }
    return result
}

func uploadErrorText(_ error: ApiError, _ fileName: String) -> String {
    if error.status == 0 || error.status == 401 { return error.message }
    if let detail = error.detail, !detail.isEmpty { return detail }
    if error.status == 413 { return "\(fileName) ist zu groß zum Hochladen." }
    return "Hochladen fehlgeschlagen (\(error.status))"
}

func digitsOrNull(_ value: String?) -> Int64? {
    guard let value, !value.isEmpty, value.utf8.allSatisfy({ (48...57).contains($0) }) else { return nil }
    return Int64(value)
}
