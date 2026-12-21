import Foundation

enum WidgetPlanRow: Equatable, Sendable {
    case gap
    case lesson(LessonDto)

    static func rows(_ day: DayDto) -> [WidgetPlanRow] {
        var lessons = day.lessons
        for exam in day.examsToday {
            let displayed = lessons.contains {
                $0.state == "exam" && ($0.id == "exam:" + exam.id ||
                    ($0.subject == exam.subject && $0.start == exam.start))
            }
            if !displayed {
                lessons.append(LessonDto(id: "exam:" + exam.id, date: exam.date, hour: exam.hour, start: exam.start,
                                         end: exam.end, subject: exam.subject, state: "exam", examType: exam.type))
            }
        }
        var result: [WidgetPlanRow] = []
        var previous: Int?
        for lesson in lessons.sorted(by: { $0.start < $1.start }) {
            if !["cancelled", "eva", "leave"].contains(lesson.state) {
                if let start = minutesOf(lesson.start), let previous, start > previous + 30 {
                    result.append(.gap)
                }
                if let end = minutesOf(lesson.end), (0...MIDNIGHT).contains(end) { previous = max(previous ?? 0, end) }
            }
            result.append(.lesson(lesson))
        }
        return result
    }
}

struct WidgetWeek: Sendable {
    struct Column: Sendable {
        let day: WeekDayDto
        let cells: [String: LessonDto]
    }

    let columns: [Column]
    let hours: [String]

    private static func positions(_ hour: String, _ start: String, _ count: Int) -> [String] {
        let numbers = hour.split(whereSeparator: { !$0.isNumber }).compactMap { Int($0) }
        guard let first = numbers.first, (1...99).contains(first) else {
            return [start.isEmpty ? "–" : start]
        }
        let last = max(first, min(99, numbers.last ?? first), first + min(11, max(1, count)) - 1)
        return (first...last).map { String($0) }
    }

    init(_ week: WeekDto) {
        var columns: [Column] = []
        var times: [String: String] = [:]
        for offset in 0..<5 {
            let date = addDays(week.monday, offset)
            let day = week.days.first { $0.date == date } ?? WeekDayDto(date: date)
            var cells = [String: LessonDto]()
            for lesson in day.lessons {
                for key in Self.positions(lesson.hour, lesson.start, lesson.lessonCount) {
                    if cells[key]?.state != "exam" { cells[key] = lesson }
                    if !lesson.start.isEmpty { times[key] = min(times[key] ?? "99:99", lesson.start) }
                }
            }
            for exam in day.exams {
                let hours = exam.span.isEmpty ? exam.hour : exam.span
                for key in Self.positions(hours, exam.start, 1) {
                    let room = cells[key]?.room ?? ""
                    cells[key] = LessonDto(hour: key, start: exam.start, end: exam.end, subject: exam.subject,
                                           room: room, state: "exam", examType: exam.type)
                    if !exam.start.isEmpty { times[key] = min(times[key] ?? "99:99", exam.start) }
                }
            }
            columns.append(Column(day: day, cells: cells))
        }
        let keys = Set(columns.flatMap { $0.cells.keys })
        hours = keys.sorted {
            let left = times[$0] ?? "99:99"
            let right = times[$1] ?? "99:99"
            if left != right { return left < right }
            if let a = Int($0), let b = Int($1) { return a < b }
            return $0 < $1
        }
        self.columns = columns
    }
}

struct WidgetHoliday: Equatable, Sendable {
    let name: String
    let count: Int
    let ongoing: Bool
    let fraction: Double

    init?(_ overview: OverviewDto, today: String) {
        if let holiday = overview.day.brk, holiday.kind != "weekend", overview.day.date == today,
           !holiday.back.isEmpty, holiday.back > today {
            name = holiday.name
            ongoing = true
            count = daysBetween(today, holiday.back)
            let start = overview.holidays.first { $0.name == holiday.name && $0.start <= today }?.start ?? today
            fraction = min(1, Double(count) / Double(max(1, daysBetween(start, holiday.back))))
            return
        }
        let holidays = overview.holidays
        if let current = holidays.first(where: { $0.kind == "school" && $0.start <= today && $0.end >= today }) {
            // The server's default day may already be after the break.
            let back = overview.nextSchoolDay > current.end ? overview.nextSchoolDay : addDays(current.end, 1)
            name = current.name
            ongoing = true
            count = daysBetween(today, back)
            fraction = min(1, Double(count) / Double(max(1, daysBetween(current.start, back))))
            return
        }
        guard let next = holidays.filter({ $0.kind != "public" && $0.start > today })
            .min(by: { $0.start < $1.start }) else { return nil }
        name = next.name
        ongoing = false
        let distance = daysBetween(today, next.start)
        // Bad calendar input must not create an unbounded loop in a provider.
        guard (1...3660).contains(distance), let start = parseDate(today) else { return nil }
        var days = 0
        for index in 1..<distance {
            guard let date = Berlin.calendar.date(byAdding: .day, value: index, to: start),
                  !Berlin.calendar.isDateInWeekend(date) else { continue }
            let iso = isoDate(date)
            if !holidays.contains(where: { $0.start <= iso && $0.end >= iso }) { days += 1 }
        }
        count = days
        fraction = Double(days) / Double(max(1, distance - 1))
    }
}
