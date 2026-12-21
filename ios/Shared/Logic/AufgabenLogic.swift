import Foundation

let TABS = ["hausaufgaben", "klausuren", "beurlaubung", "fehlzeiten", "eva"]
let TAB_LABELS = [
    "hausaufgaben": "Hausaufgaben", "klausuren": "Klausuren",
    "beurlaubung": "Beurlaubung", "fehlzeiten": "Fehlzeiten", "eva": "EVA"
]
let EXAM_TYPES = ["Klausur", "Test", "Klassenarbeit"]
let OLDER = "older"

func tabOf(_ param: String?) -> String {
    guard let param, TABS.contains(param) else { return "hausaufgaben" }
    return param
}

func tabHash(_ tab: String) -> String {
    tab == "hausaufgaben" ? "#/aufgaben" : "#/aufgaben?tab=\(tab)"
}

struct HomeworkGroup: Equatable, Sendable {
    let key: String
    let label: String
    let items: [Homework]
}

func homeworkWindow(_ items: [Homework], _ today: String) -> [Homework] {
    let start = addDays(today, -14)
    return items.filter { $0.due >= start }
}

func homeworkLabel(_ key: String, _ today: String) -> String {
    if key == OLDER { return "Frühere" }
    let label = relativeDay(key, today)
    if label.isEmpty { return key }
    let date = shortDate(key)
    // From one week ahead, the label is already the date.
    return label + (daysBetween(today, key) > 1 && label != date ? " · " + date : "")
}

func homeworkGroups(_ visible: [Homework], _ today: String) -> [HomeworkGroup] {
    let groups = Dictionary(grouping: visible) { $0.due < today ? OLDER : $0.due }
    let keys = groups.keys.sorted { left, right in
        if left == OLDER { return false }
        return right == OLDER || left < right
    }
    return keys.map { HomeworkGroup(key: $0, label: homeworkLabel($0, today), items: groups[$0] ?? []) }
}

func homeworkEmptyText(_ hideDone: Bool, _ windowSize: Int) -> String {
    hideDone && windowSize > 0 ? "Alles erledigt." : "Keine Hausaufgaben eingetragen."
}

func homeworkSub(_ homework: Homework) -> String {
    let day = homework.assigned.isEmpty ? homework.due : homework.assigned
    var line = "aufgegeben " + (parseDate(day) == nil ? day : shortDate(day))
    if !homework.teacher.isEmpty { line += " · " + homework.teacher }
    if homework.dueEstimated { line += " · Fälligkeit geschätzt" }
    return line
}

func examTime(_ exam: Exam) -> String {
    if !exam.hour.isEmpty { return exam.hour + ". Stunde" }
    guard !exam.start.isEmpty else { return "" }
    return exam.start + (exam.end.isEmpty ? "" : "–" + exam.end) + " Uhr"
}

func isExamPlaceholder(_ exam: Exam) -> Bool {
    isNoLessonPlaceholder(exam.subject) && !examTime(exam).isEmpty
}

func examTitle(_ exam: Exam) -> String {
    isExamPlaceholder(exam) ? examTime(exam) : exam.subject
}

func examWhen(_ exam: Exam) -> String {
    let date = parseDate(exam.date) == nil ? exam.date : longDate(exam.date)
    let parts = isExamPlaceholder(exam) ? [date] : [date, examTime(exam)]
    return parts.filter { !$0.isEmpty }.joined(separator: ", ")
}

func upcomingExams(_ items: [Exam], _ today: String) -> [Exam] {
    items.filter { $0.date >= today }
}

func pastExams(_ items: [Exam], _ today: String) -> [Exam] {
    Array(items.filter { $0.date < today }.reversed().prefix(8))
}

func dayUnit(_ days: Int) -> String { days == 1 ? "Tag" : "Tage" }

func addMinutes(_ hhmm: String, _ minutes: Int) -> String {
    let parts = hhmm.components(separatedBy: ":")
    guard let hour = Int32(parts[0].trimmingCharacters(in: .whitespaces)) else { return "" }
    let minute = parts.count > 1 ? Int32(parts[1].trimmingCharacters(in: .whitespaces)) ?? 0 : 0
    let (total, overflow) = (Int(hour) * 60 + Int(minute)).addingReportingOverflow(minutes)
    guard !overflow, total >= 0, total < 1440 else { return "" }
    return String(format: "%02d:%02d", total / 60, total % 60)
}

func hoursText(_ leave: Leave) -> String {
    guard !leave.hourFrom.isEmpty else { return "" }
    let range = !leave.hourTo.isEmpty && leave.hourTo != leave.hourFrom ? ".–" + leave.hourTo : ""
    return leave.hourFrom + range + ". Stunde"
}

func leaveDates(_ leave: Leave) -> String {
    guard parseDate(leave.from) != nil, parseDate(leave.to) != nil else { return leave.from + " bis " + leave.to }
    return leave.from == leave.to ? longDate(leave.from) : shortDate(leave.from) + " bis " + shortDate(leave.to)
}

func leaveSub(_ leave: Leave) -> String {
    let hours = hoursText(leave)
    return [hours.isEmpty ? "ganztägig" : hours, leave.reason].filter { !$0.isEmpty }.joined(separator: " · ")
}

func leaveAside(_ leave: Leave, _ today: String) -> String {
    if leave.to < today { return "" }
    if leave.from > today {
        guard parseDate(leave.from) != nil, parseDate(today) != nil else { return "" }
        return inDays(leave.from, today)
    }
    return "läuft"
}

func upcomingLeaves(_ leaves: [Leave], _ today: String) -> [Leave] {
    leaves.filter { $0.to >= today }.sorted { $0.from < $1.from }
}

func pastLeaves(_ leaves: [Leave], _ today: String) -> [Leave] {
    Array(leaves.filter { $0.to < today }.sorted { $0.from < $1.from }.reversed().prefix(8))
}

func leaveSheetValues(_ leave: Leave) -> [String: String] {
    ["from": leave.from, "to": leave.to == leave.from ? "" : leave.to,
     "hour_from": leave.hourFrom, "hour_to": leave.hourTo, "reason": leave.reason]
}

func singleDay(_ values: [String: String]) -> Bool {
    (values["to"] ?? "").isEmpty || values["to"] == values["from"]
}

func adjustedHourTo(_ hourFrom: String, _ hourTo: String) -> String? {
    guard !hourFrom.isEmpty else { return nil }
    if hourTo.isEmpty { return hourFrom }
    guard let start = Double(hourFrom), let end = Double(hourTo), end < start else { return nil }
    return hourFrom
}

func absenceReasonText(_ reason: String?, _ error: String?) -> String {
    switch reason {
    case "disabled": return "Deine Schule gibt die Fehlzeiten nicht frei."
    case "error": return "Abruf fehlgeschlagen (\(error ?? "null")). Die App versucht es später erneut."
    default: return "Werden beim nächsten Abruf geladen, das dauert wenige Minuten."
    }
}

func jsNum(_ value: Double) -> String {
    if let whole = Int64(exactly: value) { return String(whole) }
    return String(value).replacingOccurrences(of: ".", with: ",")
}

func barPercent(_ value: Double, _ max: Double, hasValue: Bool? = nil) -> Int {
    guard max != 0, !max.isNaN else { return 0 }
    let fraction = 100 * value / max
    let minimum = (hasValue ?? (value != 0)) ? 3 : 0
    guard !fraction.isNaN, fraction > 0 else { return minimum }
    guard fraction < Double(Int.max) else { return Int.max }
    return Swift.max(minimum, jsRound(fraction))
}

let MONTHS_SHORT = ["Jan", "Feb", "Mär", "Apr", "Mai", "Jun", "Jul", "Aug", "Sep", "Okt", "Nov", "Dez"]

func monthName(_ key: String) -> String {
    let parts = key.components(separatedBy: "-")
    guard parts.count > 1, let month = Int(parts[1]), (1...12).contains(month) else { return key }
    return MONTHS_SHORT[month - 1]
}
