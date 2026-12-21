import Foundation

enum Berlin {
    static let timeZone = TimeZone(identifier: "Europe/Berlin")!
    static let calendar: Calendar = {
        var calendar = Calendar(identifier: .iso8601)
        calendar.locale = Locale(identifier: "de_DE")
        calendar.timeZone = timeZone
        calendar.firstWeekday = 2
        calendar.minimumDaysInFirstWeek = 4
        return calendar
    }()

    static func hour(_ date: Date = Date()) -> Int {
        calendar.component(.hour, from: date)
    }
}

let WEEKDAYS = ["Sonntag", "Montag", "Dienstag", "Mittwoch", "Donnerstag", "Freitag", "Samstag"]
let WEEKDAYS_SHORT = ["So", "Mo", "Di", "Mi", "Do", "Fr", "Sa"]
let MONTHS = [
    "Januar", "Februar", "März", "April", "Mai", "Juni",
    "Juli", "August", "September", "Oktober", "November", "Dezember"
]

private func jsDay(_ date: Date) -> Int {
    Berlin.calendar.component(.weekday, from: date) - 1
}

func todayIso() -> String { isoDate(Date()) }

func parseDate(_ iso: String) -> Date? {
    let prefix = String(iso.prefix(10))
    let parts = prefix.split(separator: "-", omittingEmptySubsequences: false)
    guard parts.count == 3, let year = Int(parts[0]), let month = Int(parts[1]), let day = Int(parts[2]),
          let date = Berlin.calendar.date(from: DateComponents(year: year, month: month, day: day)),
          isoDate(date) == prefix else { return nil }
    return date
}

func isoDate(_ date: Date?) -> String {
    guard let date else { return "" }
    let parts = Berlin.calendar.dateComponents([.year, .month, .day], from: date)
    return String(format: "%04d-%02d-%02d", parts.year!, parts.month!, parts.day!)
}

func addDays(_ iso: String, _ days: Int) -> String {
    guard let date = parseDate(iso) else { return "" }
    return isoDate(Berlin.calendar.date(byAdding: .day, value: days, to: date))
}

func daysBetween(_ fromIso: String, _ toIso: String) -> Int {
    guard let start = parseDate(fromIso), let end = parseDate(toIso) else { return 0 }
    return Berlin.calendar.dateComponents([.day], from: start, to: end).day ?? 0
}

func longDate(_ iso: String) -> String {
    guard let date = parseDate(iso) else { return "" }
    let day = Berlin.calendar.component(.day, from: date)
    let month = Berlin.calendar.component(.month, from: date)
    return "\(WEEKDAYS[jsDay(date)]), \(day). \(MONTHS[month - 1])"
}

private func dayMonth(_ date: Date) -> String {
    let parts = Berlin.calendar.dateComponents([.day, .month], from: date)
    return String(format: "%02d.%02d.", parts.day!, parts.month!)
}

func shortDate(_ iso: String) -> String {
    guard let date = parseDate(iso) else { return "" }
    return "\(WEEKDAYS_SHORT[jsDay(date)]) \(dayMonth(date))"
}

func relativeDay(_ iso: String, _ todayIso: String) -> String {
    guard let date = parseDate(iso), let today = parseDate(todayIso) else { return "" }
    switch Berlin.calendar.dateComponents([.day], from: today, to: date).day ?? 0 {
    case 0: return "Heute"
    case 1: return "Morgen"
    case -1: return "Gestern"
    case 2: return "Übermorgen"
    case 3...6: return WEEKDAYS[jsDay(date)]
    default: return shortDate(iso)
    }
}

func inDays(_ iso: String, _ todayIso: String) -> String {
    let difference = daysBetween(todayIso, iso)
    switch difference {
    case 0: return "heute"
    case 1: return "morgen"
    case ..<0: return "vor \(-difference) Tagen"
    default: return "in \(difference) Tagen"
    }
}

func isoWeek(_ iso: String) -> Int {
    guard let date = parseDate(iso) else { return 0 }
    return Berlin.calendar.component(.weekOfYear, from: date)
}

func mondayOf(_ iso: String) -> String {
    guard let date = parseDate(iso) else { return "" }
    return isoDate(Berlin.calendar.dateInterval(of: .weekOfYear, for: date)?.start)
}

// A bare date is UTC midnight. An unzoned clock uses Berlin wall time.
func parseTimestamp(_ value: String?) -> Date? {
    guard let input = value?.trimmingCharacters(in: .whitespacesAndNewlines), !input.isEmpty else { return nil }
    if let milliseconds = Int64(input) { return Date(timeIntervalSince1970: Double(milliseconds) / 1000) }
    guard let date = parseDate(input) else { return nil }
    var calendar = Berlin.calendar
    var parts = calendar.dateComponents([.year, .month, .day], from: date)
    if input.count == 10 {
        calendar.timeZone = TimeZone(secondsFromGMT: 0)!
        return calendar.date(from: parts)
    }

    let clock = input.dropFirst(10)
    let pattern = #/[Tt ]([0-9]{2}):([0-9]{2})(?::([0-9]{2})(?:\.([0-9]{1,9}))?)?([Zz]|[+-][0-9]{2}:[0-9]{2})?(?:\[[^\]]+\])?/#
    guard let match = clock.wholeMatch(of: pattern),
          let hour = Int(match.1), hour < 24, let minute = Int(match.2), minute < 60 else { return nil }
    let second = match.3.flatMap { Int($0) } ?? 0
    guard second < 60 else { return nil }
    parts.hour = hour
    parts.minute = minute
    parts.second = second
    if let fraction = match.4 {
        parts.nanosecond = Int((String(fraction) + "000000000").prefix(9))
    }
    if let offset = match.5 {
        var seconds = 0
        if offset.count > 1 {
            guard let hours = Int(offset.dropFirst().prefix(2)), let minutes = Int(offset.suffix(2)),
                  hours <= 18, minutes < 60 else { return nil }
            seconds = (offset.first == "-" ? -1 : 1) * (hours * 3600 + minutes * 60)
        }
        guard let timeZone = TimeZone(secondsFromGMT: seconds) else { return nil }
        calendar.timeZone = timeZone
    }
    return calendar.date(from: parts)
}

private func clockTime(_ date: Date) -> String {
    let parts = Berlin.calendar.dateComponents([.hour, .minute], from: date)
    return String(format: "%02d:%02d", parts.hour!, parts.minute!)
}

func timeOf(_ timestamp: String?) -> String {
    parseTimestamp(timestamp).map(clockTime) ?? ""
}

func jsRound(_ value: Double) -> Int { Int(floor(value + 0.5)) }

func timeAgo(_ timestamp: String?, _ now: Date = Date()) -> String {
    guard let instant = parseTimestamp(timestamp) else { return "noch nie" }
    let seconds = jsRound(now.timeIntervalSince(instant))
    if seconds < 60 { return "gerade eben" }
    let minutes = jsRound(Double(seconds) / 60)
    if minutes < 60 { return "vor \(minutes) Min." }
    let hours = jsRound(Double(minutes) / 60)
    if hours < 24 { return "vor \(hours) Std." }
    return "\(dayMonth(instant)) \(clockTime(instant))"
}

func minutesOf(_ hhmm: String?) -> Int? {
    guard let hhmm, !hhmm.isEmpty else { return nil }
    let parts = hhmm.components(separatedBy: ":")
    guard let hour = Int(parts[0].trimmingCharacters(in: .whitespacesAndNewlines)) else { return nil }
    let minute = parts.count > 1 ? Int(parts[1].trimmingCharacters(in: .whitespacesAndNewlines).prefix(2)) ?? 0 : 0
    let (minutes, overflow) = hour.multipliedReportingOverflow(by: 60)
    let (total, totalOverflow) = minutes.addingReportingOverflow(minute)
    return overflow || totalOverflow ? nil : total
}
