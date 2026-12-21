import Foundation

func lede(_ day: DayDto) -> String {
    let absent = "Du bist beurlaubt und musst nicht in die Schule."
    if day.fullLeave && day.schoolDay { return absent }
    if day.lessons.isEmpty {
        if day.brk != nil { return "" }
        return day.inWindow ? "Für diesen Tag ist kein Unterricht eingetragen."
            : "Für diesen Tag liegen noch keine Stundenplandaten vor."
    }
    if day.allCancelled {
        if day.lessons.contains(where: { $0.state == "leave" }) { return absent }
        return day.hasEva ? "Nur EVA oder Entfall, du musst nicht in die Schule." : "Der gesamte Unterricht fällt aus."
    }
    return ""
}

func splitLabel(_ label: String) -> (String, String?) {
    let parts = label.components(separatedBy: ", ")
    return (parts[0], parts.count > 1 ? parts[1] : nil)
}

func isFree(_ lesson: LessonDto) -> Bool {
    ["cancelled", "eva", "leave"].contains(lesson.state)
}

struct MetaItem: Equatable, Sendable {
    let text: String
    let mono: Bool
    let faint: Bool
    let was: String?

    init(_ text: String, mono: Bool = false, faint: Bool = false, was: String? = nil) {
        self.text = text
        self.mono = mono
        self.faint = faint
        self.was = was
    }
}

func lessonMeta(_ lesson: LessonDto) -> [MetaItem] {
    var meta: [MetaItem] = []
    if lesson.state == "exam" || lesson.state == "external" || !lesson.courseId.isEmpty || lesson.lessonCount > 1 {
        meta.append(MetaItem("\(lesson.start)–\(lesson.end) Uhr", mono: true))
    }
    if lesson.state == "substitution", !lesson.originalSubject.isEmpty, lesson.originalSubject != lesson.subject {
        meta.append(MetaItem("statt \(lesson.originalSubject)", faint: true))
    }
    if !lesson.teacher.isEmpty { meta.append(MetaItem(lesson.teacher)) }
    if !lesson.course.isEmpty, lesson.course != lesson.subject { meta.append(MetaItem(lesson.course, mono: true)) }
    if !lesson.room.isEmpty {
        let was = lesson.state == "room-change" && !lesson.originalRoom.isEmpty
            ? "statt \(lesson.originalRoom)" : nil
        meta.append(MetaItem(lesson.room, mono: true, was: was))
    }
    return meta
}

func lessonHour(_ lesson: LessonDto) -> String {
    if lesson.state == "exam" { return lesson.examType.first?.uppercased() ?? "K" }
    return lesson.hour.isEmpty ? "–" : lesson.hour
}

enum LessonItem: Equatable, Sendable {
    case gap(String)
    case lesson(LessonDto, Int)
}

func lessonItems(_ lessons: [LessonDto]) -> [LessonItem] {
    var rows: [LessonItem] = []
    var previousEnd: Int?
    for (index, lesson) in lessons.enumerated() {
        let free = isFree(lesson)
        if let end = previousEnd, let start = minutesOf(lesson.start), !free {
            let (gap, overflow) = start.subtractingReportingOverflow(end)
            if !overflow, gap >= 15 {
                rows.append(.gap((gap > 30 ? "Freistunde" : "Pause") + " · \(gap) Min."))
            }
        }
        rows.append(.lesson(lesson, index))
        if !free, !lesson.end.isEmpty { previousEnd = minutesOf(lesson.end) }
    }
    return rows
}

struct GlanceItem: Equatable, Sendable {
    let value: String
    let key: String
    var note: String?
    var alert = false
}

func glanceItems(_ day: DayDto) -> [GlanceItem] {
    let count = day.changes.filter { !$0.ownCancelled }.count
    return [
        GlanceItem(value: day.start.flatMap { $0.isEmpty ? nil : $0 } ?? "–", key: "Beginn",
                   note: day.lateStart ? "statt " + (day.plannedStart ?? "") : nil),
        GlanceItem(value: day.end.flatMap { $0.isEmpty ? nil : $0 } ?? "–", key: "Schluss",
                   note: day.earlyEnd ? "statt " + (day.plannedEnd ?? "") : nil),
        GlanceItem(value: String(count), key: count == 1 ? "Änderung" : "Änderungen", alert: count > 0)
    ]
}

struct NowState: Equatable, Sendable {
    let progress: Float
    let left: Int
}

func nowState(_ lesson: LessonDto, _ dayIso: String, _ deviceToday: String, _ minutes: Int) -> NowState? {
    guard dayIso == deviceToday, !isFree(lesson),
          let start = minutesOf(lesson.start), let end = minutesOf(lesson.end),
          start >= 0, end <= 1440, minutes >= start, minutes < end else { return nil }
    return NowState(progress: Float(minutes - start) / Float(end - start), left: end - minutes)
}

struct LessonCountdown: Equatable, Sendable {
    let progress: Double
    let text: String
}

// Match updateNow() including the final fifteen minutes.
func lessonCountdown(_ lesson: LessonDto, on day: String, at date: Date) -> LessonCountdown? {
    let clock = Berlin.calendar.dateComponents([.hour, .minute, .second], from: date)
    let minutes = (clock.hour ?? 0) * 60 + (clock.minute ?? 0)
    guard let now = nowState(lesson, day, isoDate(date), minutes),
          let start = minutesOf(lesson.start), let end = minutesOf(lesson.end) else { return nil }
    let left = now.left * 60 - (clock.second ?? 0)
    let text = left <= 900 ? String(format: "noch %d:%02d", left / 60, left % 60) : "noch \(now.left) Min."
    return LessonCountdown(progress: 1 - Double(left) / Double((end - start) * 60), text: text)
}

func evaTag(_ hour: String) -> String { hour.isEmpty ? "EVA" : "\(hour). Std" }

func homeworkDue(_ day: DayDto) -> [HomeworkDto] {
    let evaIds = Set(day.eva.flatMap { $0.tasks.map(\.id) })
    return day.homeworkDue.filter { !evaIds.contains($0.id) }
}

func examsToShow(_ day: DayDto, _ nextExam: ExamDto?) -> (today: [ExamDto], upcoming: [ExamDto]) {
    var upcoming = Array(day.examsUpcoming.filter { $0.date != day.date }.prefix(3))
    if day.examsToday.isEmpty, upcoming.isEmpty, let nextExam, nextExam.date > day.date { upcoming = [nextExam] }
    return (day.examsToday, upcoming)
}

func examTitle(_ exam: ExamDto) -> String {
    isNoLessonPlaceholder(exam.subject) && !exam.hour.isEmpty ? "\(exam.hour). Stunde" : exam.subject
}

func examSub(_ exam: ExamDto) -> String {
    var value = shortDate(exam.date)
    if !exam.hour.isEmpty { value += ", \(exam.hour). Stunde" }
    else if exam.manual, !exam.start.isEmpty { value += ", \(exam.start)–\(exam.end) Uhr" }
    if !exam.comment.isEmpty { value += " · " + exam.comment }
    return value
}

func examAside(_ exam: ExamDto, _ dayIso: String) -> String { inDays(exam.date, dayIso) }

extension String {
    func slice11to16() -> String { String(dropFirst(11).prefix(5)) }
}

func eventSub(_ event: EventDto) -> String {
    let time = event.allDay ? "ganztägig" : event.start.slice11to16() + " Uhr"
    return time + (event.location.isEmpty ? "" : " · " + event.location)
}

func inboxText(_ letters: Int, _ messages: Int) -> String? {
    var parts: [String] = []
    if letters != 0 { parts.append(plural(letters, "ungelesener Elternbrief", "ungelesene Elternbriefe")) }
    if messages != 0 { parts.append(plural(messages, "neue Nachricht", "neue Nachrichten")) }
    return parts.isEmpty ? nil : parts.joined(separator: " und ")
}

func showLeaves(_ day: DayDto) -> Bool { !day.leaves.isEmpty && (day.schoolDay || !day.lessons.isEmpty) }

func leaveSpan(_ leave: LeaveDto) -> String {
    if !leave.hours.isEmpty { return leave.hours }
    return leave.from == leave.to ? "ganztägig" : "bis " + shortDate(leave.to)
}

enum BusTone: String, Sendable { case green, yellow, red, blue }

func busTone(_ state: String?) -> BusTone {
    switch state {
    case "ontime": return .green
    case "late": return .yellow
    case "cancelled", "missed": return .red
    default: return .blue
    }
}

func busHead(_ state: String?) -> String {
    switch state {
    case "ontime": return "Bus pünktlich"
    case "late": return "Bus verspätet"
    case "cancelled": return "Bus fällt aus"
    case "missed": return "Anschluss verpasst"
    default: return "Bus"
    }
}

func busVisible(_ bus: BusDto?) -> Bool { bus?.enabled == true && bus?.state != "none" }

func syncToast(_ result: SyncResultDto) -> (text: String, error: Bool) {
    if !result.ok { return (result.error.flatMap { $0.isEmpty ? nil : $0 } ?? "Abruf fehlgeschlagen", true) }
    return (result.changes == 0 ? "Keine Änderungen" : plural(result.changes, "Änderung gefunden", "Änderungen gefunden"), false)
}

func holidayLine(_ holidays: [HolidayDto], _ today: String) -> String? {
    guard let holiday = holidays.first(where: { $0.kind == "school" && $0.start > today }) else { return nil }
    return "\(holiday.name) \(inDays(holiday.start, today))"
}

func stepLabel(_ what: String, _ iso: String) -> String { iso.count >= 10 ? "\(what), \(shortDate(iso))" : what }

func classPart(_ data: OverviewDto) -> String? { data.status.className.map { "· Klasse " + $0 } }

func courseValues(_ existing: CourseDto?) -> [String: String] {
    guard let existing else { return [:] }
    return [
        "subject": existing.subject, "weekdays": existing.weekdays.map(String.init).joined(separator: ","),
        "start": existing.start, "end": existing.end, "place": existing.place, "from": existing.from, "to": existing.to
    ]
}

func parseWeekdays(_ value: String?) -> [Int] {
    (value ?? "").split(separator: ",").compactMap { Int($0.trimmingCharacters(in: .whitespacesAndNewlines)) }
}
