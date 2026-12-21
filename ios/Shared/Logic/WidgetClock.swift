import Foundation

enum WidgetClock {
    static func minutes(_ date: Date) -> Int {
        let parts = Berlin.calendar.dateComponents([.hour, .minute], from: date)
        return (parts.hour ?? 0) * 60 + (parts.minute ?? 0)
    }

    static func date(_ day: String, _ minutes: Int) -> Date? {
        guard let midnight = parseDate(day), (0...MIDNIGHT).contains(minutes) else { return nil }
        if minutes == MIDNIGHT { return Berlin.calendar.date(byAdding: .day, value: 1, to: midnight) }
        return Berlin.calendar.date(bySettingHour: minutes / 60, minute: minutes % 60, second: 0, of: midnight)
    }

    static func timestamp(_ date: Date) -> String {
        let value = minutes(date)
        return String(format: "Stand %02d:%02d", value / 60, value % 60)
    }

    // Hourly insurance entries use elapsed time, school boundaries use Berlin wall time.
    static func timeline(_ day: DayDto?, from now: Date) -> [Date] {
        let today = isoDate(now)
        guard let midnight = date(today, MIDNIGHT) else { return [now] }
        var boundaries: Set<Date> = [midnight]
        var point = nextBoundary(day, today, minutes(now))
        while point < MIDNIGHT {
            if let time = date(today, point), time > now, time < midnight { boundaries.insert(time) }
            point = nextBoundary(day, today, point)
        }
        var entries = [now]
        var cursor = now
        for boundary in boundaries.sorted() {
            while boundary.timeIntervalSince(cursor) > 3600 {
                cursor = cursor.addingTimeInterval(3600)
                entries.append(cursor)
            }
            if boundary < midnight { entries.append(boundary) }
            cursor = boundary
        }
        return entries
    }

    static func reload(_ day: DayDto?, from now: Date, interval: TimeInterval = 1800) -> Date {
        let today = isoDate(now)
        var target = now.addingTimeInterval(interval)
        if let midnight = date(today, MIDNIGHT) { target = min(target, midnight) }
        if let day, day.date == today, let last = realLessons(day).compactMap({ minutesOf($0.end) }).max(),
           let end = date(today, last), end > now {
            target = min(target, end)
        }
        return target
    }
}
