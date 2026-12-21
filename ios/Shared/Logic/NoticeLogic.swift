import Foundation

// A notification that iOS shows at a known time, also without a connection.
struct PlannedNotice: Equatable, Sendable {
    let id: String
    let date: Date
    let title: String
    let body: String
    let url: String
}

struct EventNotice: Equatable, Sendable {
    let id: String
    let title: String
    let body: String
    let url: String
}

enum NoticeLogic {
    static let planPrefix = "plan-"
    static let maxSingle = 4

    // iOS keeps at most 64 planned notifications for one app.
    static let maxPlanned = 40

    static func wanted(_ category: String, _ settings: SettingsDto) -> Bool {
        switch category {
        case "lessons": return settings.notifyLessons
        case "homework": return settings.notifyHomework
        case "exams": return settings.notifyExams
        case "letters": return settings.notifyLetters
        case "messages": return settings.notifyMessages
        case "calendar": return settings.notifyCalendar
        case "absences": return settings.notifyAbsences
        case "moodle": return settings.notifyMoodle
        // The app plans these two itself, so they come at the correct time.
        case "briefing", "reminder": return false
        default: return true
        }
    }

    // The new entries of the history since the last check, oldest first.
    static func fresh(_ events: [VerlaufEvent], after last: Int64, _ settings: SettingsDto, now: Date) -> [EventNotice] {
        let items = events.filter { event in
            guard event.id > last, !event.seen, wanted(event.category, settings) else { return false }
            guard let created = parseTimestamp(event.createdAt) else { return true }
            // Old bus news has no use. iOS can also wait many hours between two checks.
            let limit: TimeInterval = event.category == "bus" ? 45 * 60 : 36 * 3600
            return now.timeIntervalSince(created) < limit
        }.sorted { $0.id < $1.id }
        if items.count > maxSingle, let newest = items.last {
            let lines = items.suffix(6).reversed().map(\.title).joined(separator: "\n")
            return [EventNotice(id: "events-\(newest.id)", title: "\(items.count) Neuigkeiten in der Schule",
                                body: lines, url: "/#/verlauf")]
        }
        return items.map {
            EventNotice(id: "event-\($0.id)", title: $0.title, body: $0.body, url: $0.url ?? "/#/verlauf")
        }
    }

    static func reminders(_ exams: [Exam], _ settings: SettingsDto, now: Date) -> [PlannedNotice] {
        guard settings.reminderEnabled else { return [] }
        var result: [PlannedNotice] = []
        for exam in exams where parseDate(exam.date) != nil {
            for days in Set(settings.reminderDays) where days >= 0 {
                let day = addDays(exam.date, -days)
                guard let date = parseTimestamp(day + "T" + settings.reminderTime), date > now else { continue }
                let type = exam.type.isEmpty ? "Klausur" : exam.type
                var details = [shortDate(exam.date)]
                if !exam.hour.isEmpty { details.append(exam.hour + ". Stunde") }
                else if !exam.start.isEmpty {
                    details.append(exam.start + (exam.end.isEmpty ? "" : "–" + exam.end) + " Uhr")
                }
                let comment = exam.comment.isEmpty ? "" : "\n" + exam.comment
                result.append(PlannedNotice(
                    id: planPrefix + "exam-\(exam.id)-\(days)", date: date,
                    title: "\(exam.subject): \(type) \(inDays(exam.date, day))",
                    body: details.joined(separator: ", ") + comment, url: "/#/aufgaben?tab=klausuren"
                ))
            }
        }
        return Array(result.sorted { ($0.date, $0.id) < ($1.date, $1.id) }.prefix(maxPlanned))
    }

    // `day` is the day on which the notification comes. The text is the last known state.
    static func briefing(_ kind: String, _ value: BriefingPreview?, day: String, time: String, now: Date) -> PlannedNotice? {
        guard let value, !value.push.title.isEmpty,
              let date = parseTimestamp(day + "T" + time), date > now else { return nil }
        let (title, body) = moved(value.push, target: value.target, from: isoDate(now), to: day)
        return PlannedNotice(id: planPrefix + "briefing-" + kind, date: date, title: title, body: body,
                             url: value.push.url ?? "/#/heute?date=" + value.target)
    }

    // The server writes "Morgen" when it makes the text today. On the day itself the text must be "Heute".
    static func moved(_ push: BriefingPush, target: String, from: String, to: String) -> (String, String) {
        let old = relativeDay(target, from)
        let new = relativeDay(target, to)
        guard from != to, !old.isEmpty, old != new else { return (push.title, push.body) }
        let title = push.title.hasPrefix(old) ? new + push.title.dropFirst(old.count) : push.title
        let lines = push.body.components(separatedBy: "\n")
            .filter { !($0.hasPrefix("Moodle: ") && $0.contains(" bis heute ")) }
            .map { line in
                line.replacingOccurrences(of: " \(old.lowercased()): ", with: " \(new.lowercased()): ")
                    .replacingOccurrences(of: " bis \(old.lowercased()) ", with: " bis \(new.lowercased()) ")
            }
        return (title, lines.joined(separator: "\n"))
    }

    static func plan(settings: SettingsDto, exams: [Exam], morning: BriefingPreview?,
                     evening: BriefingPreview?, now: Date) -> [PlannedNotice] {
        var result = reminders(exams, settings, now: now)
        if settings.briefingEnabled, let morning, let time = morning.scheduled?.time,
           let notice = briefing("morning", morning, day: morning.target, time: time, now: now) {
            result.append(notice)
        }
        // The preview comes on the evening before a school day, not before a weekend.
        if settings.eveningEnabled, let evening, parseDate(evening.target) != nil,
           let notice = briefing("evening", evening, day: addDays(evening.target, -1), time: settings.eveningTime, now: now) {
            result.append(notice)
        }
        return result
    }
}
