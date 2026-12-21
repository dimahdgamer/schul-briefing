import Foundation

enum SchoolWidgetKind: String, Sendable, CaseIterable {
    case schedule = "stundenplan"
    case wide = "stundenplan-breit"
    case day = "tagesplan"
    case homework = "hausaufgaben"
    case exam = "klausur"
    case bus = "bus"
    case changes = "aenderungen"
    case moodle = "moodle-fristen"
    case week = "woche"
    case hours = "beginn-schluss"
    case holiday = "ferien"
    case post = "post"
    case glance = "schulblick"

    var timed: Bool {
        [.schedule, .wide, .day, .hours, .glance].contains(self)
    }
}

struct WidgetPayload: Sendable {
    var overview: OverviewDto?
    var following: DayDto?
    var homework: HomeworkPage?
    var exams: ExamsPage?
    var bus: BusDto?
    var moodle: MoodleOverview?
    var week: WeekDto?
    var inbox: Inbox?
    var owner: Bool?
    var subject: String?
    var savedAt: Date?
    var busWindow: ClosedRange<Date>?
    var stale = false

    func refreshDate(_ now: Date, for kind: SchoolWidgetKind) -> Date {
        let inWindow = busWindow?.contains(now) == true
        let interval: TimeInterval = inWindow ? 900 : 1800
        var next = WidgetClock.reload(kind.timed || kind == .week ? overview?.day : nil, from: now,
                                      interval: interval)
        if let window = busWindow, window.lowerBound > now { next = min(next, window.lowerBound) }
        if let savedAt, !stale {
            let expiry = savedAt.addingTimeInterval(interval)
            if expiry > now { next = min(next, expiry) }
        }
        return next
    }

    var latestThread: InboxThread? {
        guard owner == true else { return nil }
        return inbox?.threads.filter { $0.unread > 0 }.max {
            (parseTimestamp($0.lastAt) ?? .distantPast) < (parseTimestamp($1.lastAt) ?? .distantPast)
        }
    }

    func target(_ kind: SchoolWidgetKind) -> URL {
        switch kind {
        case .week, .holiday: return WidgetLinks.week
        case .homework: return WidgetLinks.homework
        case .exam: return WidgetLinks.exam
        case .moodle: return WidgetLinks.moodle
        case .post:
            if let thread = latestThread?.subscriptionId, !thread.isEmpty {
                return WidgetLinks.route("post", query(("thread", thread)))
            }
            return WidgetLinks.post
        default: return WidgetLinks.today
        }
    }

    var hasValues: Bool {
        overview != nil || homework != nil || bus != nil || moodle != nil || week != nil ||
        exams != nil || inbox != nil || following != nil
    }
}

enum WidgetLinks {
    static let today = URL(string: "schule://heute")!
    static let week = URL(string: "schule://woche")!
    static let homework = URL(string: "schule://aufgaben?tab=hausaufgaben")!
    static let exam = URL(string: "schule://aufgaben?tab=klausuren")!
    static let moodle = URL(string: "schule://moodle")!
    static let post = URL(string: "schule://post")!

    static func route(_ route: String, _ query: String) -> URL {
        URL(string: "schule://" + route + query) ?? today
    }

    static func day(_ date: String) -> URL { route("heute", query(("date", date))) }

    static func deadline(_ item: MoodleDeadline) -> URL {
        guard item.courseId > 0, item.cmid > 0 else { return moodle }
        return route("moodle", query(("course", item.courseId), ("assign", item.cmid)))
    }
}

struct SchoolEntry: Sendable {
    let date: Date
    let data: WidgetPayload
    let today: String
    let minutes: Int
    let lesson: NowNext
    let countdown: ClosedRange<Date>?

    init(date: Date, data: WidgetPayload = WidgetPayload()) {
        self.date = date
        self.data = data
        let day = isoDate(date)
        today = day
        minutes = WidgetClock.minutes(date)
        let view = nowNext(data.overview?.day, day, minutes)
        lesson = view
        if let target = view.countdownTo, let end = WidgetClock.date(day, target), end > date {
            countdown = date...end
        } else {
            countdown = nil
        }
    }

    var day: DayDto? { data.overview?.day }

    var oldStamp: String? {
        guard let saved = data.savedAt, data.stale || date.timeIntervalSince(saved) > 1800 else { return nil }
        return WidgetClock.timestamp(saved)
    }

    var inline: String {
        if day == nil { return "Keine Daten · App öffnen zum Laden" }
        let label = lesson.now ? lesson.eyebrow.replacingOccurrences(of: "Jetzt · ", with: "") : lesson.eyebrow
        return [lesson.title, lesson.detail, label].filter { !$0.isEmpty }.joined(separator: " · ")
    }

    var nextExam: ExamDto? {
        if let exam = data.overview?.nextExam, exam.date >= today { return exam }
        guard let item = data.exams?.items.filter({ $0.date >= today }).min(by: {
            ($0.date, $0.start) < ($1.date, $1.start)
        }) else { return nil }
        return ExamDto(id: item.id, subject: item.subject, date: item.date, start: item.start, end: item.end,
                       hour: item.hour, type: item.type, comment: item.comment, manual: item.manual)
    }

    var openHomework: [Homework] {
        (data.homework?.items ?? []).filter {
            !$0.done && $0.due >= today && (data.subject == nil || $0.subject == data.subject)
        }.sorted { $0.due < $1.due }
    }

    var deadlines: [MoodleDeadline] {
        (data.moodle?.deadlines ?? []).sorted {
            if $0.overdue != $1.overdue { return $0.overdue }
            return ($0.date, $0.time) < ($1.date, $1.time)
        }
    }

    func due(_ item: Homework) -> String {
        let distance = daysBetween(today, item.due)
        let label: String
        switch distance {
        case 0: label = "heute"
        case 1: label = "morgen"
        case 2...6: label = String(shortDate(item.due).prefix(2))
        default: label = String(shortDate(item.due).dropFirst(3))
        }
        return (item.dueEstimated ? "ca. " : "") + label
    }

    func deadline(_ item: MoodleDeadline) -> String {
        switch daysBetween(today, item.date) {
        case 0: return item.time.isEmpty ? "heute" : "heute \(item.time)"
        case 1: return "morgen"
        default: return shortDate(item.date)
        }
    }

    func examTiming(_ exam: ExamDto) -> String {
        guard today == exam.date, !exam.hour.isEmpty else { return inDays(exam.date, today) }
        let hours = exam.hour.replacingOccurrences(of: "-", with: "–").replacingOccurrences(of: ".–", with: "–")
        return "heute " + hours.replacingOccurrences(of: "–", with: ".–") + ". Std."
    }

    var daysName: String {
        guard let day else { return "" }
        let diff = daysBetween(today, day.date)
        return (0...1).contains(diff) ? relativeDay(day.date, today) : shortDate(day.date)
    }

    var timeSpan: String {
        guard let day else { return "" }
        let lessons = realLessons(day)
        return [day.start ?? lessons.first?.start, day.end ?? lesson.end].compactMap { $0 }
            .filter { !$0.isEmpty }.joined(separator: "–")
    }

    var hourNotes: String {
        guard let day else { return "" }
        if day.fullLeave { return "beurlaubt" }
        if day.allCancelled { return "alles fällt aus" }
        var notes: [String] = []
        if day.lateStart { notes.append("später los") }
        if day.earlyEnd { notes.append("früher Schluss") }
        if notes.isEmpty && timeSpan.isEmpty { notes.append(day.brk?.name ?? "Kein Unterricht") }
        return notes.joined(separator: " · ")
    }

    var remainingLessons: [LessonDto] {
        guard let day, day.date >= today else { return [] }
        return Array(realLessons(day).filter { day.date != today || (minutesOf($0.end) ?? 0) > minutes }.prefix(3))
    }
}

enum WidgetLogic {
    static func weekMonday(_ today: String, _ minutes: Int, _ day: DayDto?) -> String {
        let monday = mondayOf(today)
        let weekday = daysBetween(monday, today)
        let afterFriday = weekday == 4 && (dayIsOver(day, today, minutes) ||
            (day?.date ?? "") > today || (day?.end == nil && minutes >= 16 * 60))
        return weekday > 4 || afterFriday ? addDays(monday, 7) : monday
    }

    static func changes(_ day: DayDto) -> [String] {
        var labels = [String]()
        if day.lateStart, let start = day.start { labels.append("Später los: Beginn \(start)") }
        if day.earlyEnd { labels.append("Früher Schluss") }
        for item in day.changes {
            let change: String
            if item.state == "room-change", !item.originalRoom.isEmpty {
                change = "Raum \(item.room) statt \(item.originalRoom)"
            } else {
                change = STATE_LABEL[item.state]?.label ?? item.comment
            }
            let subject = (item.hour.isEmpty ? "" : item.hour + ". ") + shortSubject(item.subject)
            labels.append([subject, change].filter { !$0.isEmpty }.joined(separator: " · "))
        }
        return labels
    }

    static func busWindow(_ day: DayDto?, _ today: String, _ wanted: String?, _ hour: String?,
                          _ settings: SettingsDto?) -> ClosedRange<Date>? {
        guard let day, day.date == today, day.schoolDay, let start = minutesOf(wanted) else { return nil }
        let watch = min(1440, max(0, settings?.busWatch ?? 90))
        let dep = hour.flatMap { settings?.busByHour[$0]?.legs.last?.dep }
        let end = max(start, minutesOf(dep) ?? start)
        guard (0..<MIDNIGHT).contains(start), let lower = WidgetClock.date(today, max(0, start - watch)),
              let upper = WidgetClock.date(today, end), lower <= upper else { return nil }
        return lower...upper
    }
}
