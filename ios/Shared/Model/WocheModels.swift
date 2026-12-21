import Foundation

struct WeekDto: Codable, Equatable, Sendable {
    var monday = ""
    var today = ""
    var hasCourses = false
    var source: String?
    var days: [WeekDayDto] = []

    private enum CodingKeys: String, CodingKey {
        case monday, today, source, days
        case hasCourses = "has_courses"
    }
}

extension WeekDto {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        monday = try values.decodeIfPresent(String.self, forKey: .monday) ?? monday
        today = try values.decodeIfPresent(String.self, forKey: .today) ?? today
        hasCourses = try values.decodeIfPresent(Bool.self, forKey: .hasCourses) ?? hasCourses
        source = try values.decodeIfPresent(String.self, forKey: .source)
        days = try values.decodeIfPresent([WeekDayDto].self, forKey: .days) ?? days
    }
}

struct WeekDayDto: Codable, Equatable, Sendable {
    var date = ""
    var label = ""
    var short = ""
    var holiday: String?
    var lessons: [LessonDto] = []
    var exams: [ExamDto] = []
    var events: [EventDto] = []
    var leaves: [LeaveDto] = []

    private enum CodingKeys: String, CodingKey {
        case date, label, short, holiday, lessons
        case exams, events, leaves
    }
}

extension WeekDayDto {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        date = try values.decodeIfPresent(String.self, forKey: .date) ?? date
        label = try values.decodeIfPresent(String.self, forKey: .label) ?? label
        short = try values.decodeIfPresent(String.self, forKey: .short) ?? short
        holiday = try values.decodeIfPresent(String.self, forKey: .holiday)
        lessons = try values.decodeIfPresent([LessonDto].self, forKey: .lessons) ?? lessons
        exams = try values.decodeIfPresent([ExamDto].self, forKey: .exams) ?? exams
        events = try values.decodeIfPresent([EventDto].self, forKey: .events) ?? events
        leaves = try values.decodeIfPresent([LeaveDto].self, forKey: .leaves) ?? leaves
    }
}
