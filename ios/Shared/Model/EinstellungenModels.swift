import Foundation

// Defaults mirror the server. Keep time and hour keys as strings.
struct SettingsDto: Codable, Equatable, Sendable {
    var briefingEnabled = true
    var briefingMode = "auto"
    var briefingTime = "06:30"
    var briefingByHour: [String: String] = [:]
    var eveningEnabled = false
    var eveningTime = "19:00"
    var reminderEnabled = true
    var reminderTime = "17:00"
    var reminderDays: [Int] = []
    var notifyLessons = true
    var notifyHomework = true
    var notifyExams = true
    var notifyLetters = true
    var notifyMessages = true
    var notifyCalendar = true
    var notifyAbsences = true
    var notifyMoodle = true
    var writtenSubjects: [String] = []
    var busEnabled = false
    var busStopId = ""
    var busStopName = ""
    var busLine = ""
    var busDestId = ""
    var busDestName = ""
    var busMode = "fixed"
    var busTime = "07:10"
    var busOffset = 40
    var busByHour: [String: BusEntry] = [:]
    var busLead = 20
    var busWatch = 90
    var busPush = "problems"
    var pollInterval = 15
    var pollStart = "06:00"
    var pollEnd = "21:30"
    var weekendPollInterval = 60
    var evaCompare = false

    private enum CodingKeys: String, CodingKey {
        case briefingEnabled = "briefing_enabled"
        case briefingMode = "briefing_mode"
        case briefingTime = "briefing_time"
        case briefingByHour = "briefing_by_hour"
        case eveningEnabled = "evening_enabled"
        case eveningTime = "evening_time"
        case reminderEnabled = "reminder_enabled"
        case reminderTime = "reminder_time"
        case reminderDays = "reminder_days"
        case notifyLessons = "notify_lessons"
        case notifyHomework = "notify_homework"
        case notifyExams = "notify_exams"
        case notifyLetters = "notify_letters"
        case notifyMessages = "notify_messages"
        case notifyCalendar = "notify_calendar"
        case notifyAbsences = "notify_absences"
        case notifyMoodle = "notify_moodle"
        case writtenSubjects = "written_subjects"
        case busEnabled = "bus_enabled"
        case busStopId = "bus_stop_id"
        case busStopName = "bus_stop_name"
        case busLine = "bus_line"
        case busDestId = "bus_dest_id"
        case busDestName = "bus_dest_name"
        case busMode = "bus_mode"
        case busTime = "bus_time"
        case busOffset = "bus_offset"
        case busByHour = "bus_by_hour"
        case busLead = "bus_lead"
        case busWatch = "bus_watch"
        case busPush = "bus_push"
        case pollInterval = "poll_interval"
        case pollStart = "poll_start"
        case pollEnd = "poll_end"
        case weekendPollInterval = "weekend_poll_interval"
        case evaCompare = "eva_compare"
    }
}

extension SettingsDto {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        briefingEnabled = try values.decodeIfPresent(Bool.self, forKey: .briefingEnabled) ?? briefingEnabled
        briefingMode = try values.decodeIfPresent(String.self, forKey: .briefingMode) ?? briefingMode
        briefingTime = try values.decodeIfPresent(String.self, forKey: .briefingTime) ?? briefingTime
        briefingByHour = try values.decodeIfPresent([String: String].self, forKey: .briefingByHour) ?? briefingByHour
        eveningEnabled = try values.decodeIfPresent(Bool.self, forKey: .eveningEnabled) ?? eveningEnabled
        eveningTime = try values.decodeIfPresent(String.self, forKey: .eveningTime) ?? eveningTime
        reminderEnabled = try values.decodeIfPresent(Bool.self, forKey: .reminderEnabled) ?? reminderEnabled
        reminderTime = try values.decodeIfPresent(String.self, forKey: .reminderTime) ?? reminderTime
        reminderDays = try values.decodeIfPresent([Int].self, forKey: .reminderDays) ?? reminderDays
        notifyLessons = try values.decodeIfPresent(Bool.self, forKey: .notifyLessons) ?? notifyLessons
        notifyHomework = try values.decodeIfPresent(Bool.self, forKey: .notifyHomework) ?? notifyHomework
        notifyExams = try values.decodeIfPresent(Bool.self, forKey: .notifyExams) ?? notifyExams
        notifyLetters = try values.decodeIfPresent(Bool.self, forKey: .notifyLetters) ?? notifyLetters
        notifyMessages = try values.decodeIfPresent(Bool.self, forKey: .notifyMessages) ?? notifyMessages
        notifyCalendar = try values.decodeIfPresent(Bool.self, forKey: .notifyCalendar) ?? notifyCalendar
        notifyAbsences = try values.decodeIfPresent(Bool.self, forKey: .notifyAbsences) ?? notifyAbsences
        notifyMoodle = try values.decodeIfPresent(Bool.self, forKey: .notifyMoodle) ?? notifyMoodle
        writtenSubjects = try values.decodeIfPresent([String].self, forKey: .writtenSubjects) ?? writtenSubjects
        busEnabled = try values.decodeIfPresent(Bool.self, forKey: .busEnabled) ?? busEnabled
        busStopId = try values.decodeIfPresent(String.self, forKey: .busStopId) ?? busStopId
        busStopName = try values.decodeIfPresent(String.self, forKey: .busStopName) ?? busStopName
        busLine = try values.decodeIfPresent(String.self, forKey: .busLine) ?? busLine
        busDestId = try values.decodeIfPresent(String.self, forKey: .busDestId) ?? busDestId
        busDestName = try values.decodeIfPresent(String.self, forKey: .busDestName) ?? busDestName
        busMode = try values.decodeIfPresent(String.self, forKey: .busMode) ?? busMode
        busTime = try values.decodeIfPresent(String.self, forKey: .busTime) ?? busTime
        busOffset = try values.decodeIfPresent(Int.self, forKey: .busOffset) ?? busOffset
        busByHour = try values.decodeIfPresent([String: BusEntry].self, forKey: .busByHour) ?? busByHour
        busLead = try values.decodeIfPresent(Int.self, forKey: .busLead) ?? busLead
        busWatch = try values.decodeIfPresent(Int.self, forKey: .busWatch) ?? busWatch
        busPush = try values.decodeIfPresent(String.self, forKey: .busPush) ?? busPush
        pollInterval = try values.decodeIfPresent(Int.self, forKey: .pollInterval) ?? pollInterval
        pollStart = try values.decodeIfPresent(String.self, forKey: .pollStart) ?? pollStart
        pollEnd = try values.decodeIfPresent(String.self, forKey: .pollEnd) ?? pollEnd
        weekendPollInterval = try values.decodeIfPresent(Int.self, forKey: .weekendPollInterval) ?? weekendPollInterval
        evaCompare = try values.decodeIfPresent(Bool.self, forKey: .evaCompare) ?? evaCompare
    }
}

struct BusEntry: Codable, Equatable, Sendable {
    var stopId = ""
    var stopName = ""
    var line = ""
    var direction = ""
    var time = ""
    var legs: [BusLeg] = []
    var destName = ""

    private enum CodingKeys: String, CodingKey {
        case line, direction, time, legs
        case stopId = "stop_id"
        case stopName = "stop_name"
        case destName = "dest_name"
    }
}

extension BusEntry {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        stopId = try values.decodeIfPresent(String.self, forKey: .stopId) ?? stopId
        stopName = try values.decodeIfPresent(String.self, forKey: .stopName) ?? stopName
        line = try values.decodeIfPresent(String.self, forKey: .line) ?? line
        direction = try values.decodeIfPresent(String.self, forKey: .direction) ?? direction
        time = try values.decodeIfPresent(String.self, forKey: .time) ?? time
        legs = try values.decodeIfPresent([BusLeg].self, forKey: .legs) ?? legs
        destName = try values.decodeIfPresent(String.self, forKey: .destName) ?? destName
    }
}

struct BusLeg: Codable, Equatable, Sendable {
    var line = ""
    var direction = ""
    var fromId = ""
    var fromName = ""
    var toName = ""
    var dep = ""
    var arr = ""

    private enum CodingKeys: String, CodingKey {
        case line, direction, dep, arr
        case fromId = "from_id"
        case fromName = "from_name"
        case toName = "to_name"
    }
}

extension BusLeg {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        line = try values.decodeIfPresent(String.self, forKey: .line) ?? line
        direction = try values.decodeIfPresent(String.self, forKey: .direction) ?? direction
        fromId = try values.decodeIfPresent(String.self, forKey: .fromId) ?? fromId
        fromName = try values.decodeIfPresent(String.self, forKey: .fromName) ?? fromName
        toName = try values.decodeIfPresent(String.self, forKey: .toName) ?? toName
        dep = try values.decodeIfPresent(String.self, forKey: .dep) ?? dep
        arr = try values.decodeIfPresent(String.self, forKey: .arr) ?? arr
    }
}

typealias SettingsStatus = Status

typealias StatusAccount = Account

struct NextBriefing: Codable, Equatable, Sendable {
    var date: String?
    var time: String?
    var firstHour: String?
    var mode: String?

    private enum CodingKeys: String, CodingKey {
        case date, time, mode
        case firstHour = "first_hour"
    }
}

struct SyncLog: Codable, Equatable, Sendable {
    var startedAt: String?
    var trigger: String?
    var ok: Int?
    var changes = 0

    private enum CodingKeys: String, CodingKey {
        case trigger, ok, changes
        case startedAt = "started_at"
    }
}

extension SyncLog {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        startedAt = try values.decodeIfPresent(String.self, forKey: .startedAt)
        trigger = try values.decodeIfPresent(String.self, forKey: .trigger)
        ok = try values.decodeIfPresent(Int.self, forKey: .ok)
        changes = try values.decodeIfPresent(Int.self, forKey: .changes) ?? changes
    }
}

struct IcalLinks: Codable, Equatable, Sendable {
    var url = ""
    var webcal = ""
    var eventsUrl: String?
    var eventsWebcal: String?

    private enum CodingKeys: String, CodingKey {
        case url, webcal
        case eventsUrl = "events_url"
        case eventsWebcal = "events_webcal"
    }
}

extension IcalLinks {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        url = try values.decodeIfPresent(String.self, forKey: .url) ?? url
        webcal = try values.decodeIfPresent(String.self, forKey: .webcal) ?? webcal
        eventsUrl = try values.decodeIfPresent(String.self, forKey: .eventsUrl)
        eventsWebcal = try values.decodeIfPresent(String.self, forKey: .eventsWebcal)
    }
}

struct BellDto: Codable, Equatable, Sendable {
    var hours: [BellHour] = []

    private enum CodingKeys: String, CodingKey {
        case hours
    }
}

extension BellDto {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        hours = try values.decodeIfPresent([BellHour].self, forKey: .hours) ?? hours
    }
}

typealias BellHour = ClassHour

typealias OwnSettingsDto = OwnData

struct FriendsDto: Codable, Equatable, Sendable {
    var friends: [FriendDto] = []
    var invites: [InviteDto] = []

    private enum CodingKeys: String, CodingKey {
        case friends, invites
    }
}

extension FriendsDto {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        friends = try values.decodeIfPresent([FriendDto].self, forKey: .friends) ?? friends
        invites = try values.decodeIfPresent([InviteDto].self, forKey: .invites) ?? invites
    }
}

struct FriendDto: Codable, Equatable, Sendable {
    var id = ""
    var label = ""
    var state = ""
    var ui = "off"
    var hasPassword = false
    var lastSuccess: String?
    var lastError: String?

    private enum CodingKeys: String, CodingKey {
        case id, label, state, ui
        case hasPassword = "has_password"
        case lastSuccess = "last_success"
        case lastError = "last_error"
    }
}

extension FriendDto {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        id = try values.decodeIfPresent(String.self, forKey: .id) ?? id
        label = try values.decodeIfPresent(String.self, forKey: .label) ?? label
        state = try values.decodeIfPresent(String.self, forKey: .state) ?? state
        ui = try values.decodeIfPresent(String.self, forKey: .ui) ?? ui
        hasPassword = try values.decodeIfPresent(Bool.self, forKey: .hasPassword) ?? hasPassword
        lastSuccess = try values.decodeIfPresent(String.self, forKey: .lastSuccess)
        lastError = try values.decodeIfPresent(String.self, forKey: .lastError)
    }
}

struct InviteDto: Codable, Equatable, Sendable {
    var token = ""
    var label = ""
    var expires = ""
    var url = ""

    private enum CodingKeys: String, CodingKey {
        case token, label, expires, url
    }
}

extension InviteDto {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        token = try values.decodeIfPresent(String.self, forKey: .token) ?? token
        label = try values.decodeIfPresent(String.self, forKey: .label) ?? label
        expires = try values.decodeIfPresent(String.self, forKey: .expires) ?? expires
        url = try values.decodeIfPresent(String.self, forKey: .url) ?? url
    }
}

struct BusStops: Codable, Equatable, Sendable {
    var items: [BusStop] = []

    private enum CodingKeys: String, CodingKey {
        case items
    }
}

extension BusStops {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        items = try values.decodeIfPresent([BusStop].self, forKey: .items) ?? items
    }
}

struct BusStop: Codable, Equatable, Sendable {
    var id = ""
    var name = ""

    private enum CodingKeys: String, CodingKey {
        case id, name
    }
}

extension BusStop {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        id = try values.decodeIfPresent(String.self, forKey: .id) ?? id
        name = try values.decodeIfPresent(String.self, forKey: .name) ?? name
    }
}

struct BusChoices: Codable, Equatable, Sendable {
    var date = ""
    var start = ""
    var journeys = false
    var items: [BusChoice] = []

    private enum CodingKeys: String, CodingKey {
        case date, start, journeys, items
    }
}

extension BusChoices {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        date = try values.decodeIfPresent(String.self, forKey: .date) ?? date
        start = try values.decodeIfPresent(String.self, forKey: .start) ?? start
        journeys = try values.decodeIfPresent(Bool.self, forKey: .journeys) ?? journeys
        items = try values.decodeIfPresent([BusChoice].self, forKey: .items) ?? items
    }
}

struct BusChoice: Codable, Equatable, Sendable {
    var time = ""
    var line = ""
    var direction = ""
    var arrival = ""
    var changes = 0
    var legs: [BusLeg] = []

    private enum CodingKeys: String, CodingKey {
        case time, line, direction, arrival, changes
        case legs
    }
}

extension BusChoice {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        time = try values.decodeIfPresent(String.self, forKey: .time) ?? time
        line = try values.decodeIfPresent(String.self, forKey: .line) ?? line
        direction = try values.decodeIfPresent(String.self, forKey: .direction) ?? direction
        arrival = try values.decodeIfPresent(String.self, forKey: .arrival) ?? arrival
        changes = try values.decodeIfPresent(Int.self, forKey: .changes) ?? changes
        legs = try values.decodeIfPresent([BusLeg].self, forKey: .legs) ?? legs
    }
}

struct BusTestResult: Codable, Equatable, Sendable {
    var sent = false
    var delivered = 0
    var text: String?

    private enum CodingKeys: String, CodingKey {
        case sent, delivered, text
    }
}

extension BusTestResult {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        sent = try values.decodeIfPresent(Bool.self, forKey: .sent) ?? sent
        delivered = try values.decodeIfPresent(Int.self, forKey: .delivered) ?? delivered
        text = try values.decodeIfPresent(String.self, forKey: .text)
    }
}

struct Delivered: Codable, Equatable, Sendable {
    var delivered = 0

    private enum CodingKeys: String, CodingKey {
        case delivered
    }
}

extension Delivered {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        delivered = try values.decodeIfPresent(Int.self, forKey: .delivered) ?? delivered
    }
}

struct BriefingPreview: Codable, Equatable, Sendable {
    var push = BriefingPush()
    var kind = ""
    var target = ""
    var summary: DayDto?
    var scheduled: NextBriefing?

    private enum CodingKeys: String, CodingKey {
        case push, kind, target, summary, scheduled
    }
}

extension BriefingPreview {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        push = try values.decodeIfPresent(BriefingPush.self, forKey: .push) ?? push
        kind = try values.decodeIfPresent(String.self, forKey: .kind) ?? kind
        target = try values.decodeIfPresent(String.self, forKey: .target) ?? target
        summary = try values.decodeIfPresent(DayDto.self, forKey: .summary)
        scheduled = try values.decodeIfPresent(NextBriefing.self, forKey: .scheduled)
    }
}

struct BriefingPush: Codable, Equatable, Sendable {
    var title = ""
    var body = ""
    var url: String?

    private enum CodingKeys: String, CodingKey {
        case title, body, url
    }
}

extension BriefingPush {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        title = try values.decodeIfPresent(String.self, forKey: .title) ?? title
        body = try values.decodeIfPresent(String.self, forKey: .body) ?? body
        url = try values.decodeIfPresent(String.self, forKey: .url)
    }
}

typealias SyncResult = SyncResultDto

struct PageLink: Codable, Equatable, Sendable {
    var url = ""

    private enum CodingKeys: String, CodingKey {
        case url
    }
}

extension PageLink {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        url = try values.decodeIfPresent(String.self, forKey: .url) ?? url
    }
}
