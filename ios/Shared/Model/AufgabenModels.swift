import Foundation

struct HomeworkPage: Codable, Equatable, Sendable {
    var today = ""
    var items: [Homework] = []

    private enum CodingKeys: String, CodingKey {
        case today, items
    }
}

extension HomeworkPage {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        today = try values.decodeIfPresent(String.self, forKey: .today) ?? today
        items = try values.decodeIfPresent([Homework].self, forKey: .items) ?? items
    }
}

struct Homework: Codable, Equatable, Sendable {
    var id = ""
    var subject = ""
    var text = ""
    var due = ""
    var assigned = ""
    var teacher = ""
    var done = false
    var manual = false
    var dueEstimated = false
    var eva = false

    private enum CodingKeys: String, CodingKey {
        case id, subject, text, due, assigned
        case teacher, done, manual, eva
        case dueEstimated = "due_estimated"
    }
}

extension Homework {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        id = try values.decodeIfPresent(String.self, forKey: .id) ?? id
        subject = try values.decodeIfPresent(String.self, forKey: .subject) ?? subject
        text = try values.decodeIfPresent(String.self, forKey: .text) ?? text
        due = try values.decodeIfPresent(String.self, forKey: .due) ?? due
        assigned = try values.decodeIfPresent(String.self, forKey: .assigned) ?? assigned
        teacher = try values.decodeIfPresent(String.self, forKey: .teacher) ?? teacher
        done = try values.decodeIfPresent(Bool.self, forKey: .done) ?? done
        manual = try values.decodeIfPresent(Bool.self, forKey: .manual) ?? manual
        dueEstimated = try values.decodeIfPresent(Bool.self, forKey: .dueEstimated) ?? dueEstimated
        eva = try values.decodeIfPresent(Bool.self, forKey: .eva) ?? eva
    }
}

struct ExamsPage: Codable, Equatable, Sendable {
    var today = ""
    var items: [Exam] = []

    private enum CodingKeys: String, CodingKey {
        case today, items
    }
}

extension ExamsPage {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        today = try values.decodeIfPresent(String.self, forKey: .today) ?? today
        items = try values.decodeIfPresent([Exam].self, forKey: .items) ?? items
    }
}

struct Exam: Codable, Equatable, Sendable {
    var id = ""
    var date = ""
    var subject = ""
    var type = ""
    var hour = ""
    var start = ""
    var end = ""
    var comment = ""
    var manual = false

    private enum CodingKeys: String, CodingKey {
        case id, date, subject, type, hour
        case start, end, comment, manual
    }
}

extension Exam {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        id = try values.decodeIfPresent(String.self, forKey: .id) ?? id
        date = try values.decodeIfPresent(String.self, forKey: .date) ?? date
        subject = try values.decodeIfPresent(String.self, forKey: .subject) ?? subject
        type = try values.decodeIfPresent(String.self, forKey: .type) ?? type
        hour = try values.decodeIfPresent(String.self, forKey: .hour) ?? hour
        start = try values.decodeIfPresent(String.self, forKey: .start) ?? start
        end = try values.decodeIfPresent(String.self, forKey: .end) ?? end
        comment = try values.decodeIfPresent(String.self, forKey: .comment) ?? comment
        manual = try values.decodeIfPresent(Bool.self, forKey: .manual) ?? manual
    }
}

struct OwnData: Codable, Equatable, Sendable {
    var today = ""
    var subjects: [String] = []
    var homework: [OwnHomework] = []
    var leaves: [Leave] = []
    var hours: [ClassHour] = []
    var courses: [CourseDto] = []
    var exams: [Exam] = []

    private enum CodingKeys: String, CodingKey {
        case today, subjects, homework, leaves, hours
        case courses, exams
    }
}

extension OwnData {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        today = try values.decodeIfPresent(String.self, forKey: .today) ?? today
        subjects = try values.decodeIfPresent([String].self, forKey: .subjects) ?? subjects
        homework = try values.decodeIfPresent([OwnHomework].self, forKey: .homework) ?? homework
        leaves = try values.decodeIfPresent([Leave].self, forKey: .leaves) ?? leaves
        hours = try values.decodeIfPresent([ClassHour].self, forKey: .hours) ?? hours
        courses = try values.decodeIfPresent([CourseDto].self, forKey: .courses) ?? courses
        exams = try values.decodeIfPresent([Exam].self, forKey: .exams) ?? exams
    }
}

struct OwnHomework: Codable, Equatable, Sendable {
    var id = ""
    var subject = ""
    var text = ""
    var assigned = ""
    var due = ""

    private enum CodingKeys: String, CodingKey {
        case id, subject, text, assigned, due
    }
}

extension OwnHomework {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        id = try values.decodeIfPresent(String.self, forKey: .id) ?? id
        subject = try values.decodeIfPresent(String.self, forKey: .subject) ?? subject
        text = try values.decodeIfPresent(String.self, forKey: .text) ?? text
        assigned = try values.decodeIfPresent(String.self, forKey: .assigned) ?? assigned
        due = try values.decodeIfPresent(String.self, forKey: .due) ?? due
    }
}

struct Leave: Codable, Equatable, Sendable {
    var id = ""
    var from = ""
    var to = ""
    var hourFrom = ""
    var hourTo = ""
    var reason = ""

    private enum CodingKeys: String, CodingKey {
        case id, from, to, reason
        case hourFrom = "hour_from"
        case hourTo = "hour_to"
    }
}

extension Leave {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        id = try values.decodeIfPresent(String.self, forKey: .id) ?? id
        from = try values.decodeIfPresent(String.self, forKey: .from) ?? from
        to = try values.decodeIfPresent(String.self, forKey: .to) ?? to
        hourFrom = try values.decodeIfPresent(String.self, forKey: .hourFrom) ?? hourFrom
        hourTo = try values.decodeIfPresent(String.self, forKey: .hourTo) ?? hourTo
        reason = try values.decodeIfPresent(String.self, forKey: .reason) ?? reason
    }
}

struct ClassHour: Codable, Equatable, Sendable {
    var hour = ""
    var start = ""
    var end = ""

    private enum CodingKeys: String, CodingKey {
        case hour, start, end
    }
}

extension ClassHour {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        hour = try values.decodeIfPresent(String.self, forKey: .hour) ?? hour
        start = try values.decodeIfPresent(String.self, forKey: .start) ?? start
        end = try values.decodeIfPresent(String.self, forKey: .end) ?? end
    }
}

struct Absences: Codable, Equatable, Sendable {
    var available = false
    var reason: String?
    var error: String?
    var totals = AbsenceTotals()
    var hasList = false
    var unexcusedEntries = 0
    var items: [Absence] = []
    var bySubject: [AbsenceSubject] = []
    var fetchedAt: String?

    private enum CodingKeys: String, CodingKey {
        case available, reason, error, totals, items
        case hasList = "has_list"
        case unexcusedEntries = "unexcused_entries"
        case bySubject = "by_subject"
        case fetchedAt = "fetched_at"
    }
}

extension Absences {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        available = try values.decodeIfPresent(Bool.self, forKey: .available) ?? available
        reason = try values.decodeIfPresent(String.self, forKey: .reason)
        error = try values.decodeIfPresent(String.self, forKey: .error)
        totals = try values.decodeIfPresent(AbsenceTotals.self, forKey: .totals) ?? totals
        hasList = try values.decodeIfPresent(Bool.self, forKey: .hasList) ?? hasList
        unexcusedEntries = try values.decodeIfPresent(Int.self, forKey: .unexcusedEntries) ?? unexcusedEntries
        items = try values.decodeIfPresent([Absence].self, forKey: .items) ?? items
        bySubject = try values.decodeIfPresent([AbsenceSubject].self, forKey: .bySubject) ?? bySubject
        fetchedAt = try values.decodeIfPresent(String.self, forKey: .fetchedAt)
    }
}

struct AbsenceTotals: Codable, Equatable, Sendable {
    var absent = 0
    var total = 0
    var unexcused = 0

    private enum CodingKeys: String, CodingKey {
        case absent, total, unexcused
    }
}

extension AbsenceTotals {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        absent = try values.decodeIfPresent(Int.self, forKey: .absent) ?? absent
        total = try values.decodeIfPresent(Int.self, forKey: .total) ?? total
        unexcused = try values.decodeIfPresent(Int.self, forKey: .unexcused) ?? unexcused
    }
}

struct Absence: Codable, Equatable, Sendable {
    var id = ""
    var date = ""
    var span = ""
    var info: [String] = []
    var marks: [String] = []
    var unexcused = false
    var late = false

    private enum CodingKeys: String, CodingKey {
        case id, date, span, info, marks
        case unexcused, late
    }
}

extension Absence {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        id = try values.decodeIfPresent(String.self, forKey: .id) ?? id
        date = try values.decodeIfPresent(String.self, forKey: .date) ?? date
        span = try values.decodeIfPresent(String.self, forKey: .span) ?? span
        info = try values.decodeIfPresent([String].self, forKey: .info) ?? info
        marks = try values.decodeIfPresent([String].self, forKey: .marks) ?? marks
        unexcused = try values.decodeIfPresent(Bool.self, forKey: .unexcused) ?? unexcused
        late = try values.decodeIfPresent(Bool.self, forKey: .late) ?? late
    }
}

struct AbsenceSubject: Codable, Equatable, Sendable {
    var subject = ""
    var absent = 0
    var total = 0
    var unexcused = 0

    private enum CodingKeys: String, CodingKey {
        case subject, absent, total, unexcused
    }
}

extension AbsenceSubject {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        subject = try values.decodeIfPresent(String.self, forKey: .subject) ?? subject
        absent = try values.decodeIfPresent(Int.self, forKey: .absent) ?? absent
        total = try values.decodeIfPresent(Int.self, forKey: .total) ?? total
        unexcused = try values.decodeIfPresent(Int.self, forKey: .unexcused) ?? unexcused
    }
}

// Only the outer response contains the nested comparison periods.
struct EvaStats: Codable, Equatable, Sendable {
    var since = ""
    var totals = EvaTotals()
    var bySubject: [EvaSubject] = []
    var byWeekday: [EvaWeekday] = []
    var byMonth: [EvaMonth] = []
    var estimatedUntil: String?
    var upcomingEva = 0
    var period = ""
    var periods: [EvaPeriod] = []

    private enum CodingKeys: String, CodingKey {
        case since, totals, period, periods
        case bySubject = "by_subject"
        case byWeekday = "by_weekday"
        case byMonth = "by_month"
        case estimatedUntil = "estimated_until"
        case upcomingEva = "upcoming_eva"
    }
}

extension EvaStats {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        since = try values.decodeIfPresent(String.self, forKey: .since) ?? since
        totals = try values.decodeIfPresent(EvaTotals.self, forKey: .totals) ?? totals
        bySubject = try values.decodeIfPresent([EvaSubject].self, forKey: .bySubject) ?? bySubject
        byWeekday = try values.decodeIfPresent([EvaWeekday].self, forKey: .byWeekday) ?? byWeekday
        byMonth = try values.decodeIfPresent([EvaMonth].self, forKey: .byMonth) ?? byMonth
        estimatedUntil = try values.decodeIfPresent(String.self, forKey: .estimatedUntil)
        upcomingEva = try values.decodeIfPresent(Int.self, forKey: .upcomingEva) ?? upcomingEva
        period = try values.decodeIfPresent(String.self, forKey: .period) ?? period
        periods = try values.decodeIfPresent([EvaPeriod].self, forKey: .periods) ?? periods
    }
}

struct EvaPeriod: Codable, Equatable, Sendable {
    var id = ""
    var label = ""
    var stats = EvaStats()

    private enum CodingKeys: String, CodingKey {
        case id, label, stats
    }
}

extension EvaPeriod {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        id = try values.decodeIfPresent(String.self, forKey: .id) ?? id
        label = try values.decodeIfPresent(String.self, forKey: .label) ?? label
        stats = try values.decodeIfPresent(EvaStats.self, forKey: .stats) ?? stats
    }
}

struct EvaTotals: Codable, Equatable, Sendable {
    var evaHours = 0
    var evaPercent = 0.0
    var plannedHours = 0
    var avgPerWeek = 0.0
    var weeks = 0
    var evaDays = 0
    var schoolDays = 0
    var avgPerEvaDay = 0.0

    private enum CodingKeys: String, CodingKey {
        case weeks
        case evaHours = "eva_hours"
        case evaPercent = "eva_percent"
        case plannedHours = "planned_hours"
        case avgPerWeek = "avg_per_week"
        case evaDays = "eva_days"
        case schoolDays = "school_days"
        case avgPerEvaDay = "avg_per_eva_day"
    }
}

extension EvaTotals {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        evaHours = try values.decodeIfPresent(Int.self, forKey: .evaHours) ?? evaHours
        evaPercent = try values.decodeIfPresent(Double.self, forKey: .evaPercent) ?? evaPercent
        plannedHours = try values.decodeIfPresent(Int.self, forKey: .plannedHours) ?? plannedHours
        avgPerWeek = try values.decodeIfPresent(Double.self, forKey: .avgPerWeek) ?? avgPerWeek
        weeks = try values.decodeIfPresent(Int.self, forKey: .weeks) ?? weeks
        evaDays = try values.decodeIfPresent(Int.self, forKey: .evaDays) ?? evaDays
        schoolDays = try values.decodeIfPresent(Int.self, forKey: .schoolDays) ?? schoolDays
        avgPerEvaDay = try values.decodeIfPresent(Double.self, forKey: .avgPerEvaDay) ?? avgPerEvaDay
    }
}

struct EvaSubject: Codable, Equatable, Sendable {
    var subject = ""
    var eva = 0
    var percentOfSubject = 0.0

    private enum CodingKeys: String, CodingKey {
        case subject, eva
        case percentOfSubject = "percent_of_subject"
    }
}

extension EvaSubject {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        subject = try values.decodeIfPresent(String.self, forKey: .subject) ?? subject
        eva = try values.decodeIfPresent(Int.self, forKey: .eva) ?? eva
        percentOfSubject = try values.decodeIfPresent(Double.self, forKey: .percentOfSubject) ?? percentOfSubject
    }
}

struct EvaWeekday: Codable, Equatable, Sendable {
    var label = ""
    var eva = 0
    var percent = 0.0

    private enum CodingKeys: String, CodingKey {
        case label, eva, percent
    }
}

extension EvaWeekday {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        label = try values.decodeIfPresent(String.self, forKey: .label) ?? label
        eva = try values.decodeIfPresent(Int.self, forKey: .eva) ?? eva
        percent = try values.decodeIfPresent(Double.self, forKey: .percent) ?? percent
    }
}

struct EvaMonth: Codable, Equatable, Sendable {
    var month = ""
    var eva = 0
    var percent = 0.0

    private enum CodingKeys: String, CodingKey {
        case month, eva, percent
    }
}

extension EvaMonth {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        month = try values.decodeIfPresent(String.self, forKey: .month) ?? month
        eva = try values.decodeIfPresent(Int.self, forKey: .eva) ?? eva
        percent = try values.decodeIfPresent(Double.self, forKey: .percent) ?? percent
    }
}

struct EvaCompare: Codable, Equatable, Sendable {
    var enabled = false
    var items: [EvaCompareItem] = []

    private enum CodingKeys: String, CodingKey {
        case enabled, items
    }
}

extension EvaCompare {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        enabled = try values.decodeIfPresent(Bool.self, forKey: .enabled) ?? enabled
        items = try values.decodeIfPresent([EvaCompareItem].self, forKey: .items) ?? items
    }
}

struct EvaCompareItem: Codable, Equatable, Sendable {
    var name = ""
    var me = false
    var evaPercent = 0.0
    var evaHours = 0
    var avgPerWeek = 0.0

    private enum CodingKeys: String, CodingKey {
        case name, me
        case evaPercent = "eva_percent"
        case evaHours = "eva_hours"
        case avgPerWeek = "avg_per_week"
    }
}

extension EvaCompareItem {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        name = try values.decodeIfPresent(String.self, forKey: .name) ?? name
        me = try values.decodeIfPresent(Bool.self, forKey: .me) ?? me
        evaPercent = try values.decodeIfPresent(Double.self, forKey: .evaPercent) ?? evaPercent
        evaHours = try values.decodeIfPresent(Int.self, forKey: .evaHours) ?? evaHours
        avgPerWeek = try values.decodeIfPresent(Double.self, forKey: .avgPerWeek) ?? avgPerWeek
    }
}
