import Foundation

struct RemainingLesson: Codable, Hashable, Sendable {
    let start: Int
    let end: Int
    let subject: String
    let room: String
    let changed: Bool

    enum CodingKeys: String, CodingKey {
        case start = "s", end = "e", subject = "t", room = "r", changed = "c"
    }
}

struct LiveLessonState: Codable, Hashable, Sendable {
    let eyebrow: String
    let title: String
    let detail: String
    let room: String
    let next: String?
    let changed: Bool
    let intervalStart: Date
    let countdownTo: Date
    let lastEnd: Date
    var remaining: [RemainingLesson]

    static func make(day: DayDto, now: Date) -> Self? {
        let today = isoDate(now)
        let minutes = WidgetClock.minutes(now)
        let status = nowNext(day, today, minutes)
        guard day.date == today, status.live, let target = status.countdownTo,
              let countdown = WidgetClock.date(today, target), countdown > now,
              let finish = minutesOf(status.end), let lastEnd = WidgetClock.date(today, finish) else { return nil }

        let lessons = realLessons(day)
        let intervals = lessons.compactMap { lesson -> RemainingLesson? in
            guard let start = minutesOf(lesson.start), let end = minutesOf(lesson.end), end > start else { return nil }
            return RemainingLesson(start: start, end: end, subject: String(shortSubject(lesson.subject).prefix(48)),
                                   room: String(lesson.room.prefix(24)), changed: hasChange(lesson))
        }
        let current = intervals.last { $0.start <= minutes && $0.end > minutes }
        let coming = intervals.first { $0.start > minutes }
        let previous = intervals.filter { $0.end <= minutes }.map(\.end).max()
        let from = current?.start ?? previous ?? max(0, target - LIVE_LEAD)
        guard let startDate = WidgetClock.date(today, from), startDate < countdown else { return nil }

        var state = Self(eyebrow: status.eyebrow, title: String(status.title.prefix(64)),
                         detail: String(status.detail.prefix(120)), room: current?.room ?? coming?.room ?? "",
                         next: status.next.map { String($0.prefix(120)) }, changed: status.alert,
                         intervalStart: startDate, countdownTo: countdown, lastEnd: lastEnd,
                         remaining: intervals.filter { $0.end > minutes })
        // Leave headroom for the attributes and ActivityKit's encoding.
        let encoder = JSONEncoder()
        while (try? encoder.encode(state).count) ?? Int.max > 3600 {
            guard !state.remaining.isEmpty else { return nil }
            state.remaining.removeLast()
        }
        return state
    }

    var interval: ClosedRange<Date> { intervalStart...countdownTo }
}
