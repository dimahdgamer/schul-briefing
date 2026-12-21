import Foundation

struct Category: Equatable {
    let icon: String
    let tone: String
    let label: String

    init(_ icon: String, _ tone: String, _ label: String) {
        self.icon = icon
        self.tone = tone
        self.label = label
    }
}

let CATEGORIES = [
    "lessons": Category("calendar-x", "yellow", "Stundenplan"),
    "homework": Category("notebook", "neutral", "Hausaufgaben"),
    "exams": Category("exam", "red", "Klassenarbeit"),
    "letters": Category("envelope-simple", "blue", "Elternbrief"),
    "messages": Category("chat-circle-text", "blue", "Nachricht"),
    "calendar": Category("calendar-dots", "green", "Termin"),
    "briefing": Category("sun-horizon", "neutral", "Briefing"),
    "bus": Category("bell-simple", "yellow", "Bus"),
    "moodle": Category("student", "violet", "Moodle"),
    "reminder": Category("bell-ringing", "red", "Erinnerung"),
    "system": Category("warning-circle", "red", "System")
]

func categoryOf(_ category: String) -> Category {
    CATEGORIES[category] ?? Category("bell-simple", "neutral", category)
}

struct DayGroup: Equatable {
    let day: String
    let heading: String
    var items: [VerlaufEvent]
}

func localDay(_ timestamp: String?) -> String {
    isoDate(parseTimestamp(timestamp))
}

// A repeated day starts a new section if another day appeared in between.
func groupByDay(_ items: [VerlaufEvent], _ todayIso: String) -> [DayGroup] {
    var groups: [DayGroup] = []
    for item in items {
        let day = localDay(item.createdAt)
        if groups.last?.day != day {
            groups.append(DayGroup(day: day, heading: relativeDay(day, todayIso), items: []))
        }
        groups[groups.count - 1].items.append(item)
    }
    return groups
}

func eventLink(_ url: String?) -> String? {
    guard let url, url.hasPrefix("/#/") else { return nil }
    return String(url.dropFirst())
}

extension VerlaufPage {
    mutating func appendOlder(_ page: VerlaufPage) {
        var known = Set(items.map(\.id))
        items += page.items.filter { known.insert($0.id).inserted }
    }

    // Keep red dots in the open timeline. Only subsequent visits see the updated status.
    func markedSeen() -> VerlaufPage {
        var next = self
        next.unseen = 0
        for index in next.items.indices { next.items[index].seen = true }
        return next
    }
}
