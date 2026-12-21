import Foundation

let LIVE_LEAD = 15
private let SOON = 60
let MIDNIGHT = 24 * 60

struct NowNext: Equatable, Sendable {
    let eyebrow: String
    let title: String
    var detail = ""
    var next: String?
    var now = false
    var alert = false
    var changes = 0
    var countdownTo: Int?
    var live = false
    var after: Slot?
    var end: String?
    var left = 0
}

struct Slot: Equatable, Sendable {
    let eyebrow: String
    let title: String
    let detail: String
    let alert: Bool
}

private func slot(_ lesson: LessonDto?) -> Slot? {
    guard let lesson else { return nil }
    return Slot(eyebrow: "Danach · \(lesson.start)", title: shortSubject(lesson.subject),
                detail: lessonDetail(lesson), alert: hasChange(lesson))
}

func shortSubject(_ subject: String) -> String {
    switch subject {
    case "Sozialwissenschaften": return "Sowi"
    case "Sozialwissenschaften/Wirtschaft": return "Sowi/Wirtschaft"
    case "Erziehungswissenschaft": return "Pädagogik"
    default: break
    }
    var name = subject.trimmingCharacters(in: .whitespacesAndNewlines)
    guard name.count > 12 else { return name }
    let words = name.components(separatedBy: " ")
    if words.count == 2, words[0].hasSuffix("e") { name = words[1] }
    if name.hasSuffix("lehre"), name.count > "slehre".count {
        name.removeLast("lehre".count)
        if name.hasSuffix("s") { name.removeLast() }
    }
    return name
}

func compactEyebrow(_ eyebrow: String) -> String {
    eyebrow.replacingOccurrences(of: " · bis ", with: " bis ")
        .replacingOccurrences(of: " · Beginn ", with: " ab ")
        .replacingOccurrences(of: "Freistunde", with: "Frei")
        .replacingOccurrences(of: " · ", with: " ")
}

func realLessons(_ day: DayDto) -> [LessonDto] {
    day.lessons.filter { lesson in
        guard !["event", "cancelled", "eva", "leave"].contains(lesson.state),
              let start = minutesOf(lesson.start), let end = minutesOf(lesson.end) else { return false }
        return (0...MIDNIGHT).contains(start) && (0...MIDNIGHT).contains(end)
    }.sorted { minutesOf($0.start)! < minutesOf($1.start)! }
}

func lessonDetail(_ lesson: LessonDto) -> String {
    var parts: [String] = []
    if !lesson.room.isEmpty {
        parts.append(lesson.state == "room-change" && !lesson.originalRoom.isEmpty
            ? "\(lesson.room) statt \(lesson.originalRoom)" : lesson.room)
    }
    if lesson.state == "substitution", !lesson.originalSubject.isEmpty, lesson.originalSubject != lesson.subject {
        parts.append("statt \(shortSubject(lesson.originalSubject))")
    } else if lesson.state != "room-change", let label = STATE_LABEL[lesson.state]?.label {
        parts.append(label)
    }
    return parts.joined(separator: " · ")
}

func hasChange(_ lesson: LessonDto) -> Bool {
    ["substitution", "room-change", "extra", "exam"].contains(lesson.state)
}

private func nextLine(_ lesson: LessonDto?) -> String? {
    guard let lesson else { return nil }
    return ["Danach: \(shortSubject(lesson.subject))", lesson.room, lesson.start]
        .filter { !$0.isEmpty }.joined(separator: " · ")
}

// Same texts as Heute, including the empty weekend fallback.
private func noLessonDetail(_ day: DayDto) -> String {
    let leave = "Du bist beurlaubt und musst nicht in die Schule."
    if day.fullLeave && day.schoolDay { return leave }
    if day.lessons.isEmpty {
        if day.brk != nil { return "Kein Unterricht eingetragen." }
        if !day.inWindow { return "Für diesen Tag liegen noch keine Stundenplandaten vor." }
        return "Für diesen Tag ist kein Unterricht eingetragen."
    }
    if day.allCancelled {
        if day.lessons.contains(where: { $0.state == "leave" }) { return leave }
        return day.hasEva ? "Nur EVA oder Entfall, du musst nicht in die Schule." : "Der gesamte Unterricht fällt aus."
    }
    return "Kein Unterricht eingetragen."
}

func nowNext(_ day: DayDto?, _ today: String, _ minutes: Int) -> NowNext {
    guard let day, !day.date.isEmpty else {
        return NowNext(eyebrow: "Stundenplan", title: "Keine Daten", detail: "App öffnen zum Laden")
    }
    let difference = daysBetween(today, day.date)
    guard difference >= 0 else {
        return NowNext(eyebrow: "Stundenplan", title: "Nicht aktuell", detail: "App öffnen zum Laden")
    }
    let changes = day.changes.count
    let lessons = realLessons(day)
    guard let first = lessons.first else {
        let eyebrow = relativeDay(day.date, today)
        if let holiday = day.brk, !holiday.name.isEmpty, holiday.kind != "weekend" {
            let back = holiday.back.isEmpty ? "" : "Wieder ab \(shortDate(holiday.back))"
            return NowNext(eyebrow: eyebrow, title: holiday.name, detail: back)
        }
        return NowNext(eyebrow: eyebrow, title: "Kein Unterricht", detail: noLessonDetail(day), changes: changes)
    }
    // realLessons validated both clocks for every lesson.
    let last = lessons.max { minutesOf($0.end)! < minutesOf($1.end)! }!
    if difference > 0 {
        let following = lessons.dropFirst().first
        return NowNext(eyebrow: "\(relativeDay(day.date, today)) · Beginn \(first.start)",
                       title: shortSubject(first.subject), detail: lessonDetail(first),
                       next: nextLine(following), alert: hasChange(first), changes: changes,
                       after: slot(following), end: last.end, left: lessons.count)
    }

    let live = minutes >= minutesOf(first.start)! - LIVE_LEAD && minutes < minutesOf(last.end)!
    let left = lessons.filter { minutesOf($0.end)! > minutes }.count
    let current = lessons.last { minutesOf($0.start)! <= minutes && minutes < minutesOf($0.end)! }
    guard let lesson = current ?? lessons.first(where: { minutesOf($0.start)! > minutes }) else {
        return NowNext(eyebrow: "Heute · Schluss \(last.end)", title: "Unterricht vorbei",
                       changes: changes, end: last.end)
    }
    let start = minutesOf(lesson.start)!
    let end = minutesOf(lesson.end)!
    let following = lessons.first { minutesOf($0.start)! >= end }
    let eyebrow: String
    if current != nil {
        eyebrow = "Jetzt · bis \(lesson.end)"
    } else if let previous = lessons.compactMap({ minutesOf($0.end) }).filter({ $0 <= minutes }).max() {
        eyebrow = start - previous > 30 ? "Freistunde · bis \(lesson.start)" : "Pause · bis \(lesson.start)"
    } else {
        eyebrow = start - minutes > SOON ? "Heute · Beginn \(lesson.start)" : "Gleich · \(lesson.start)"
    }
    return NowNext(eyebrow: eyebrow, title: shortSubject(lesson.subject), detail: lessonDetail(lesson),
                   next: nextLine(following), now: current != nil, alert: hasChange(lesson), changes: changes,
                   countdownTo: current == nil ? start : end, live: live, after: slot(following),
                   end: last.end, left: left)
}

func dayIsOver(_ day: DayDto?, _ today: String, _ minutes: Int) -> Bool {
    guard let day, day.date == today, let last = realLessons(day).compactMap({ minutesOf($0.end) }).max() else {
        return false
    }
    return minutes >= last
}

func nextBoundary(_ day: DayDto?, _ today: String, _ minutes: Int) -> Int {
    guard let day, day.date == today else { return MIDNIGHT }
    var result = MIDNIGHT
    for lesson in realLessons(day) {
        let start = minutesOf(lesson.start)!
        for point in [start - SOON, start - LIVE_LEAD, start, minutesOf(lesson.end)!] where point > minutes {
            result = min(result, point)
        }
    }
    return result
}
