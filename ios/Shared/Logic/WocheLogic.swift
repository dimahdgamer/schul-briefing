import Foundation

func weekChanges(_ days: [WeekDayDto]) -> Int {
    days.reduce(0) { count, day in
        count + day.lessons.filter { $0.state != "regular" && $0.state != "leave" && !$0.ownCancelled }.count
    }
}

func ddmm(_ iso: String) -> String {
    guard iso.count >= 10 else { return iso }
    return "\(iso.dropFirst(8).prefix(2)).\(iso.dropFirst(5).prefix(2))."
}

func weekRange(_ monday: String) -> String {
    "KW \(isoWeek(monday)) · \(ddmm(monday))–\(ddmm(addDays(monday, 4)))"
}

func changesPart(_ count: Int) -> String? { count == 0 ? nil : "· " + plural(count, "Änderung", "Änderungen") }

func weekHeading(_ monday: String, _ thisMonday: String) -> String {
    if monday == thisMonday { return "Diese Woche" }
    return monday > thisMonday ? "Kommende Woche" : "Vergangene Woche"
}

func dayNumber(_ short: String) -> String {
    let parts = short.components(separatedBy: " ")
    return parts.count > 1 ? parts[1] : ""
}

enum MiniRow: Equatable, Sendable {
    case leave(String)
    case lesson(LessonDto, String)
    case exam(String, String, String)
    case event(String, String)
}

enum DayBody: Equatable, Sendable {
    case note(String)
    case timeline(rows: [MiniRow], events: [MiniRow])
}

func lessonRight(_ lesson: LessonDto) -> String {
    switch lesson.state {
    case "cancelled": return "Entfall"
    case "eva": return "EVA"
    case "leave": return "Beurlaubt"
    case "substitution": return "Vertr. " + lesson.teacher
    case "external": return lesson.room.isEmpty ? "Extern" : lesson.room
    default: return lesson.room
    }
}

func examRow(_ exam: ExamDto) -> MiniRow {
    let hours = exam.span.isEmpty ? exam.hour.replacingOccurrences(of: "/", with: "–") : exam.span
    let time = exam.start.isEmpty || exam.end.isEmpty ? exam.start : "\(exam.start)–\(exam.end)"
    let right = [exam.type, hours.isEmpty ? time : ""].filter { !$0.isEmpty }.joined(separator: " · ")
    let subject = isNoLessonPlaceholder(exam.subject) && !hours.isEmpty ? exam.type : exam.subject
    return .exam(hours, subject, right)
}

func timelineRows(_ day: WeekDayDto) -> [MiniRow] {
    var rows: [MiniRow] = []
    if !day.lessons.contains(where: { $0.state == "leave" }) {
        rows = day.leaves.map { .leave($0.hours.isEmpty ? "ganztägig" : $0.hours) }
    }
    // The sort is stable. Exams at the same time precede lessons.
    var entries: [(String, MiniRow)] = day.exams.map { ($0.start.isEmpty ? "00:00" : $0.start, examRow($0)) }
    entries += day.lessons.map { ($0.start.isEmpty ? "99:99" : $0.start, .lesson($0, lessonRight($0))) }
    return rows + entries.sorted { $0.0 < $1.0 }.map { $0.1 }
}

func dayBody(_ day: WeekDayDto) -> DayBody {
    if let holiday = day.holiday, !holiday.isEmpty, day.lessons.isEmpty { return .note(holiday) }
    if day.lessons.isEmpty, day.exams.isEmpty, day.events.isEmpty, day.leaves.isEmpty {
        return .note("Kein Unterricht eingetragen")
    }
    let events: [MiniRow] = day.events.map { .event($0.title, $0.allDay ? "" : $0.start.slice11to16()) }
    return .timeline(rows: timelineRows(day), events: events)
}

// Each horizontal band includes an empty cell for every day without a matching entry.
enum WeekGridCell: Equatable, Sendable {
    case empty
    case note(String)
    case items([MiniRow])
}

func weekGridRows(_ days: [WeekDayDto]) -> [[WeekGridCell]] {
    // First periods of spans such as 1–2 and 5/7, following bell.py.
    let starts = [475, 520, 585, 630, 695, 740, 810, 855, 900, 945, 990]
    func slot(_ hours: String, _ clock: String, fallback: Int) -> Int {
        let prefix = hours.drop(while: { $0.isWhitespace }).prefix(while: { $0.isNumber })
        if let number = Int(prefix), (1...starts.count).contains(number) { return starts[number - 1] }
        if let minute = minutesOf(clock), (0..<1440).contains(minute) { return minute }
        return fallback
    }

    struct Period {
        var exams: [Int: [MiniRow]] = [:]
        var lessons: [Int: [MiniRow]] = [:]
    }
    var periods: [Int: Period] = [:]
    let empty = Array(repeating: WeekGridCell.empty, count: days.count)
    var notes = empty
    var events = empty
    for (column, day) in days.enumerated() {
        switch dayBody(day) {
        case let .note(message): notes[column] = .note(message)
        case let .timeline(rows, appointments):
            let leaves = rows.filter { if case .leave = $0 { return true }; return false }
            if !leaves.isEmpty { notes[column] = .items(leaves) }
            if !appointments.isEmpty { events[column] = .items(appointments) }
            for exam in day.exams {
                let key = slot(exam.span.isEmpty ? exam.hour : exam.span, exam.start, fallback: -1)
                periods[key, default: Period()].exams[column, default: []].append(examRow(exam))
            }
            for lesson in day.lessons {
                let key = slot(lesson.hour, lesson.start, fallback: 1440)
                periods[key, default: Period()].lessons[column, default: []].append(.lesson(lesson, lessonRight(lesson)))
            }
        }
    }

    var result: [[WeekGridCell]] = []
    if notes != empty { result.append(notes) }
    for key in periods.keys.sorted() {
        guard let period = periods[key] else { continue }
        // Split a clashing exam into its own row so all lessons still start together.
        let overlap = period.exams.keys.contains { period.lessons[$0] != nil }
        var examRow = empty
        var lessonRow = empty
        for (index, exams) in period.exams {
            if overlap { examRow[index] = .items(exams) }
            else { lessonRow[index] = .items(exams) }
        }
        for (index, lessons) in period.lessons { lessonRow[index] = .items(lessons) }
        if overlap { result.append(examRow) }
        result.append(lessonRow)
    }
    if events != empty { result.append(events) }
    return result
}
