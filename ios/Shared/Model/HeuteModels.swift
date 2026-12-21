import Foundation

struct OverviewDto: Codable, Equatable, Sendable {
    var today = ""
    var now: String?
    var day = DayDto()
    var prevSchoolDay = ""
    var followingSchoolDay = ""
    var nextExam: ExamDto?
    var holidays: [HolidayDto] = []
    var status = OverviewStatusDto()
    var hasCourses = false
    var unexcusedAbsences = 0
    var unreadLetters = 0
    var unreadMessages = 0
    var nextSchoolDay = ""
    var openHomework = 0
    var unseenEvents = 0

    private enum CodingKeys: String, CodingKey {
        case today, now, day, holidays, status
        case prevSchoolDay = "prev_school_day"
        case followingSchoolDay = "following_school_day"
        case nextExam = "next_exam"
        case hasCourses = "has_courses"
        case unexcusedAbsences = "unexcused_absences"
        case unreadLetters = "unread_letters"
        case unreadMessages = "unread_messages"
        case nextSchoolDay = "next_school_day"
        case openHomework = "open_homework"
        case unseenEvents = "unseen_events"
    }
}

extension OverviewDto {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        today = try values.decodeIfPresent(String.self, forKey: .today) ?? today
        now = try values.decodeIfPresent(String.self, forKey: .now)
        day = try values.decodeIfPresent(DayDto.self, forKey: .day) ?? day
        prevSchoolDay = try values.decodeIfPresent(String.self, forKey: .prevSchoolDay) ?? prevSchoolDay
        followingSchoolDay = try values.decodeIfPresent(String.self, forKey: .followingSchoolDay) ?? followingSchoolDay
        nextExam = try values.decodeIfPresent(ExamDto.self, forKey: .nextExam)
        holidays = try values.decodeIfPresent([HolidayDto].self, forKey: .holidays) ?? holidays
        status = try values.decodeIfPresent(OverviewStatusDto.self, forKey: .status) ?? status
        hasCourses = try values.decodeIfPresent(Bool.self, forKey: .hasCourses) ?? hasCourses
        unexcusedAbsences = try values.decodeIfPresent(Int.self, forKey: .unexcusedAbsences) ?? unexcusedAbsences
        unreadLetters = try values.decodeIfPresent(Int.self, forKey: .unreadLetters) ?? unreadLetters
        unreadMessages = try values.decodeIfPresent(Int.self, forKey: .unreadMessages) ?? unreadMessages
        nextSchoolDay = try values.decodeIfPresent(String.self, forKey: .nextSchoolDay) ?? nextSchoolDay
        openHomework = try values.decodeIfPresent(Int.self, forKey: .openHomework) ?? openHomework
        unseenEvents = try values.decodeIfPresent(Int.self, forKey: .unseenEvents) ?? unseenEvents
    }
}

struct OverviewStatusDto: Codable, Equatable, Sendable {
    var lastSuccess: String?
    var lastError: String?
    var demo = false
    var account: Account?

    var className: String? {
        guard let value = account?.className, !value.isEmpty else { return nil }
        return value
    }

    private enum CodingKeys: String, CodingKey {
        case demo, account
        case lastSuccess = "last_success"
        case lastError = "last_error"
    }
}

extension OverviewStatusDto {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        lastSuccess = try values.decodeIfPresent(String.self, forKey: .lastSuccess)
        lastError = try values.decodeIfPresent(String.self, forKey: .lastError)
        demo = try values.decodeIfPresent(Bool.self, forKey: .demo) ?? demo
        account = try values.decodeIfPresent(Account.self, forKey: .account)
    }
}

// Briefing summaries may omit in_window.
struct DayDto: Codable, Equatable, Sendable {
    var date = ""
    var label = ""
    var schoolDay = false
    var inWindow = true
    var brk: BreakDto?
    var lessons: [LessonDto] = []
    var start: String?
    var end: String?
    var plannedStart: String?
    var plannedEnd: String?
    var lateStart = false
    var earlyEnd = false
    var allCancelled = false
    var hasEva = false
    var fullLeave = false
    var changes: [LessonDto] = []
    var eva: [EvaEntryDto] = []
    var leaves: [LeaveDto] = []
    var homeworkDue: [HomeworkDto] = []
    var examsToday: [ExamDto] = []
    var examsUpcoming: [ExamDto] = []
    var events: [EventDto] = []
    var firstLesson: LessonDto?

    private enum CodingKeys: String, CodingKey {
        case date, label, lessons, start, end
        case changes, eva, leaves, events
        case schoolDay = "school_day"
        case inWindow = "in_window"
        case brk = "break"
        case plannedStart = "planned_start"
        case plannedEnd = "planned_end"
        case lateStart = "late_start"
        case earlyEnd = "early_end"
        case allCancelled = "all_cancelled"
        case hasEva = "has_eva"
        case fullLeave = "full_leave"
        case homeworkDue = "homework_due"
        case examsToday = "exams_today"
        case examsUpcoming = "exams_upcoming"
        case firstLesson = "first_lesson"
    }
}

extension DayDto {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        date = try values.decodeIfPresent(String.self, forKey: .date) ?? date
        label = try values.decodeIfPresent(String.self, forKey: .label) ?? label
        schoolDay = try values.decodeIfPresent(Bool.self, forKey: .schoolDay) ?? schoolDay
        inWindow = try values.decodeIfPresent(Bool.self, forKey: .inWindow) ?? inWindow
        brk = try values.decodeIfPresent(BreakDto.self, forKey: .brk)
        lessons = try values.decodeIfPresent([LessonDto].self, forKey: .lessons) ?? lessons
        start = try values.decodeIfPresent(String.self, forKey: .start)
        end = try values.decodeIfPresent(String.self, forKey: .end)
        plannedStart = try values.decodeIfPresent(String.self, forKey: .plannedStart)
        plannedEnd = try values.decodeIfPresent(String.self, forKey: .plannedEnd)
        lateStart = try values.decodeIfPresent(Bool.self, forKey: .lateStart) ?? lateStart
        earlyEnd = try values.decodeIfPresent(Bool.self, forKey: .earlyEnd) ?? earlyEnd
        allCancelled = try values.decodeIfPresent(Bool.self, forKey: .allCancelled) ?? allCancelled
        hasEva = try values.decodeIfPresent(Bool.self, forKey: .hasEva) ?? hasEva
        fullLeave = try values.decodeIfPresent(Bool.self, forKey: .fullLeave) ?? fullLeave
        changes = try values.decodeIfPresent([LessonDto].self, forKey: .changes) ?? changes
        eva = try values.decodeIfPresent([EvaEntryDto].self, forKey: .eva) ?? eva
        leaves = try values.decodeIfPresent([LeaveDto].self, forKey: .leaves) ?? leaves
        homeworkDue = try values.decodeIfPresent([HomeworkDto].self, forKey: .homeworkDue) ?? homeworkDue
        examsToday = try values.decodeIfPresent([ExamDto].self, forKey: .examsToday) ?? examsToday
        examsUpcoming = try values.decodeIfPresent([ExamDto].self, forKey: .examsUpcoming) ?? examsUpcoming
        events = try values.decodeIfPresent([EventDto].self, forKey: .events) ?? events
        firstLesson = try values.decodeIfPresent(LessonDto.self, forKey: .firstLesson)
    }
}

struct BreakDto: Codable, Equatable, Sendable {
    var name = ""
    var until = ""
    var back = ""
    var kind = ""

    private enum CodingKeys: String, CodingKey {
        case name, until, back, kind
    }
}

extension BreakDto {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        name = try values.decodeIfPresent(String.self, forKey: .name) ?? name
        until = try values.decodeIfPresent(String.self, forKey: .until) ?? until
        back = try values.decodeIfPresent(String.self, forKey: .back) ?? back
        kind = try values.decodeIfPresent(String.self, forKey: .kind) ?? kind
    }
}

// Hour can be empty, a single number or a span such as 5–6.
struct LessonDto: Codable, Equatable, Sendable {
    var id = ""
    var date = ""
    var hour = ""
    var start = ""
    var end = ""
    var subject = ""
    var teacher = ""
    var room = ""
    var course = ""
    var state = "regular"
    var originalSubject = ""
    var originalRoom = ""
    var comment = ""
    var examType = ""
    var lessonCount = 1
    var courseId = ""
    var ownCancelled = false

    private enum CodingKeys: String, CodingKey {
        case id, date, hour, start, end
        case subject, teacher, room, course, state
        case comment
        case originalSubject = "original_subject"
        case originalRoom = "original_room"
        case examType = "exam_type"
        case lessonCount = "lesson_count"
        case courseId = "course_id"
        case ownCancelled = "own_cancelled"
    }
}

extension LessonDto {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        id = try values.decodeIfPresent(String.self, forKey: .id) ?? id
        date = try values.decodeIfPresent(String.self, forKey: .date) ?? date
        hour = try values.decodeIfPresent(String.self, forKey: .hour) ?? hour
        start = try values.decodeIfPresent(String.self, forKey: .start) ?? start
        end = try values.decodeIfPresent(String.self, forKey: .end) ?? end
        subject = try values.decodeIfPresent(String.self, forKey: .subject) ?? subject
        teacher = try values.decodeIfPresent(String.self, forKey: .teacher) ?? teacher
        room = try values.decodeIfPresent(String.self, forKey: .room) ?? room
        course = try values.decodeIfPresent(String.self, forKey: .course) ?? course
        state = try values.decodeIfPresent(String.self, forKey: .state) ?? state
        originalSubject = try values.decodeIfPresent(String.self, forKey: .originalSubject) ?? originalSubject
        originalRoom = try values.decodeIfPresent(String.self, forKey: .originalRoom) ?? originalRoom
        comment = try values.decodeIfPresent(String.self, forKey: .comment) ?? comment
        examType = try values.decodeIfPresent(String.self, forKey: .examType) ?? examType
        lessonCount = try values.decodeIfPresent(Int.self, forKey: .lessonCount) ?? lessonCount
        courseId = try values.decodeIfPresent(String.self, forKey: .courseId) ?? courseId
        ownCancelled = try values.decodeIfPresent(Bool.self, forKey: .ownCancelled) ?? ownCancelled
    }
}

struct EvaEntryDto: Codable, Equatable, Sendable {
    var subject = ""
    var hour = ""
    var tasks: [HomeworkDto] = []

    private enum CodingKeys: String, CodingKey {
        case subject, hour, tasks
    }
}

extension EvaEntryDto {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        subject = try values.decodeIfPresent(String.self, forKey: .subject) ?? subject
        hour = try values.decodeIfPresent(String.self, forKey: .hour) ?? hour
        tasks = try values.decodeIfPresent([HomeworkDto].self, forKey: .tasks) ?? tasks
    }
}

struct HomeworkDto: Codable, Equatable, Sendable {
    var id = ""
    var subject = ""
    var text = ""
    var due = ""
    var done = false

    private enum CodingKeys: String, CodingKey {
        case id, subject, text, due, done
    }
}

extension HomeworkDto {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        id = try values.decodeIfPresent(String.self, forKey: .id) ?? id
        subject = try values.decodeIfPresent(String.self, forKey: .subject) ?? subject
        text = try values.decodeIfPresent(String.self, forKey: .text) ?? text
        due = try values.decodeIfPresent(String.self, forKey: .due) ?? due
        done = try values.decodeIfPresent(Bool.self, forKey: .done) ?? done
    }
}

struct ExamDto: Codable, Equatable, Sendable {
    var id = ""
    var subject = ""
    var date = ""
    var start = ""
    var end = ""
    var hour = ""
    var type = ""
    var comment = ""
    var manual = false
    var span = ""

    private enum CodingKeys: String, CodingKey {
        case id, subject, date, start, end
        case hour, type, comment, manual, span
    }
}

extension ExamDto {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        id = try values.decodeIfPresent(String.self, forKey: .id) ?? id
        subject = try values.decodeIfPresent(String.self, forKey: .subject) ?? subject
        date = try values.decodeIfPresent(String.self, forKey: .date) ?? date
        start = try values.decodeIfPresent(String.self, forKey: .start) ?? start
        end = try values.decodeIfPresent(String.self, forKey: .end) ?? end
        hour = try values.decodeIfPresent(String.self, forKey: .hour) ?? hour
        type = try values.decodeIfPresent(String.self, forKey: .type) ?? type
        comment = try values.decodeIfPresent(String.self, forKey: .comment) ?? comment
        manual = try values.decodeIfPresent(Bool.self, forKey: .manual) ?? manual
        span = try values.decodeIfPresent(String.self, forKey: .span) ?? span
    }
}

struct EventDto: Codable, Equatable, Sendable {
    var title = ""
    var start = ""
    var end: String?
    var allDay = false
    var location = ""

    private enum CodingKeys: String, CodingKey {
        case title, start, end, location
        case allDay = "all_day"
    }
}

extension EventDto {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        title = try values.decodeIfPresent(String.self, forKey: .title) ?? title
        start = try values.decodeIfPresent(String.self, forKey: .start) ?? start
        end = try values.decodeIfPresent(String.self, forKey: .end)
        allDay = try values.decodeIfPresent(Bool.self, forKey: .allDay) ?? allDay
        location = try values.decodeIfPresent(String.self, forKey: .location) ?? location
    }
}

struct LeaveDto: Codable, Equatable, Sendable {
    var from = ""
    var to = ""
    var hours = ""
    var reason = ""
    var label = ""

    private enum CodingKeys: String, CodingKey {
        case from, to, hours, reason, label
    }
}

extension LeaveDto {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        from = try values.decodeIfPresent(String.self, forKey: .from) ?? from
        to = try values.decodeIfPresent(String.self, forKey: .to) ?? to
        hours = try values.decodeIfPresent(String.self, forKey: .hours) ?? hours
        reason = try values.decodeIfPresent(String.self, forKey: .reason) ?? reason
        label = try values.decodeIfPresent(String.self, forKey: .label) ?? label
    }
}

struct HolidayDto: Codable, Equatable, Sendable {
    var name = ""
    var start = ""
    var end = ""
    var kind = ""

    private enum CodingKeys: String, CodingKey {
        case name, start, end, kind
    }
}

extension HolidayDto {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        name = try values.decodeIfPresent(String.self, forKey: .name) ?? name
        start = try values.decodeIfPresent(String.self, forKey: .start) ?? start
        end = try values.decodeIfPresent(String.self, forKey: .end) ?? end
        kind = try values.decodeIfPresent(String.self, forKey: .kind) ?? kind
    }
}

// When disabled, the server only returns the enabled flag.
struct BusDto: Codable, Equatable, Sendable {
    var enabled = false
    var state: String?
    var text = ""
    var stop = ""

    private enum CodingKeys: String, CodingKey {
        case enabled, state, text, stop
    }
}

extension BusDto {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        enabled = try values.decodeIfPresent(Bool.self, forKey: .enabled) ?? enabled
        state = try values.decodeIfPresent(String.self, forKey: .state)
        text = try values.decodeIfPresent(String.self, forKey: .text) ?? text
        stop = try values.decodeIfPresent(String.self, forKey: .stop) ?? stop
    }
}

struct SyncResultDto: Codable, Equatable, Sendable {
    var ok = false
    var changes = 0
    var error: String?

    private enum CodingKeys: String, CodingKey {
        case ok, changes, error
    }
}

extension SyncResultDto {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        ok = try values.decodeIfPresent(Bool.self, forKey: .ok) ?? ok
        changes = try values.decodeIfPresent(Int.self, forKey: .changes) ?? changes
        error = try values.decodeIfPresent(String.self, forKey: .error)
    }
}

// Weekdays start at 0 for Monday.
struct CourseDto: Codable, Equatable, Sendable {
    var id = ""
    var subject = ""
    var weekdays: [Int] = []
    var start = ""
    var end = ""
    var place = ""
    var from = ""
    var to = ""
    var label = ""
    var next: String?

    private enum CodingKeys: String, CodingKey {
        case id, subject, weekdays, start, end
        case place, from, to, label, next
    }
}

extension CourseDto {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        id = try values.decodeIfPresent(String.self, forKey: .id) ?? id
        subject = try values.decodeIfPresent(String.self, forKey: .subject) ?? subject
        weekdays = try values.decodeIfPresent([Int].self, forKey: .weekdays) ?? weekdays
        start = try values.decodeIfPresent(String.self, forKey: .start) ?? start
        end = try values.decodeIfPresent(String.self, forKey: .end) ?? end
        place = try values.decodeIfPresent(String.self, forKey: .place) ?? place
        from = try values.decodeIfPresent(String.self, forKey: .from) ?? from
        to = try values.decodeIfPresent(String.self, forKey: .to) ?? to
        label = try values.decodeIfPresent(String.self, forKey: .label) ?? label
        next = try values.decodeIfPresent(String.self, forKey: .next)
    }
}
