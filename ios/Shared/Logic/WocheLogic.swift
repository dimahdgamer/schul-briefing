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

// One rectangle in the timetable of the week. A double period covers two rows.
struct WeekBlock: Equatable, Sendable {
    let column: Int
    var from: Int
    var to: Int
    var rows: [MiniRow]
}

struct WeekGrid: Equatable, Sendable {
    var rowCount = 0
    var blocks: [WeekBlock] = []
    var notes: [Int: String] = [:]
    var leaves: [Int: [MiniRow]] = [:]
    var events: [Int: [MiniRow]] = [:]
}

func weekGrid(_ days: [WeekDayDto]) -> WeekGrid {
    // Start of each period, from bell.py.
    let starts = [475, 520, 585, 630, 695, 740, 810, 855, 900, 945, 990]
    func period(_ clock: String) -> Int? {
        guard let minute = minutesOf(clock), (0..<1440).contains(minute) else { return nil }
        return (starts.lastIndex { $0 <= minute } ?? 0) + 1
    }
    // An unknown time goes to the end of the day, below the known periods.
    func span(_ hours: String, _ start: String, _ end: String) -> ClosedRange<Int> {
        let numbers = hours.split { !$0.isNumber }.compactMap { Int($0) }.filter { (1...starts.count).contains($0) }
        if let first = numbers.min(), let last = numbers.max() { return first...last }
        guard let first = period(start) else { return (starts.count + 1)...(starts.count + 1) }
        // A lesson that ends at the start of a period does not use that period.
        let last = minutesOf(end).flatMap { minute in starts.lastIndex { $0 < minute } }.map { $0 + 1 } ?? first
        return first...max(first, last)
    }

    var grid = WeekGrid()
    for (column, day) in days.enumerated() {
        guard case let .timeline(rows, appointments) = dayBody(day) else {
            if case let .note(message) = dayBody(day) { grid.notes[column] = message }
            continue
        }
        let leaves = rows.filter { if case .leave = $0 { return true }; return false }
        if !leaves.isEmpty { grid.leaves[column] = leaves }
        if !appointments.isEmpty { grid.events[column] = appointments }

        // Exams come before lessons in the same period.
        var entries: [(ClosedRange<Int>, MiniRow)] = day.exams.map {
            (span($0.span.isEmpty ? $0.hour : $0.span, $0.start, $0.end), examRow($0))
        }
        entries += day.lessons.map { (span($0.hour, $0.start, $0.end), .lesson($0, lessonRight($0))) }
        let sorted = entries.enumerated().sorted {
            ($0.element.0.lowerBound, $0.offset) < ($1.element.0.lowerBound, $1.offset)
        }.map { $0.element }
        var blocks: [WeekBlock] = []
        for (hours, row) in sorted {
            if let last = blocks.indices.last, hours.lowerBound <= blocks[last].to {
                blocks[last].to = max(blocks[last].to, hours.upperBound)
                blocks[last].rows.append(row)
            } else {
                blocks.append(WeekBlock(column: column, from: hours.lowerBound, to: hours.upperBound, rows: [row]))
            }
        }
        grid.blocks += blocks
    }

    // Remove periods that no day uses, for example a free lunch period.
    let used = Set(grid.blocks.flatMap { Array($0.from...$0.to) }).sorted()
    let position = Dictionary(uniqueKeysWithValues: used.enumerated().map { ($0.element, $0.offset) })
    for index in grid.blocks.indices {
        grid.blocks[index].from = position[grid.blocks[index].from] ?? 0
        grid.blocks[index].to = position[grid.blocks[index].to] ?? 0
    }
    grid.rowCount = used.count
    return grid
}
