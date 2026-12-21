import Foundation

struct Seg: Equatable, Sendable {
    let text: String
    let mono: Bool
    let faint: Bool
    let bold: Bool

    init(_ text: String, mono: Bool = false, faint: Bool = false, bold: Bool = false) {
        self.text = text
        self.mono = mono
        self.faint = faint
        self.bold = bold
    }
}

extension Array where Element == Seg {
    func plain() -> String { map(\.text).joined() }
}

struct NotifyRow: Identifiable {
    let id: String
    let title: String
    let help: String
    let keyPath: KeyPath<SettingsDto, Bool>

    init(_ key: String, _ title: String, _ help: String, _ keyPath: KeyPath<SettingsDto, Bool>) {
        self.id = key
        self.title = title
        self.help = help
        self.keyPath = keyPath
    }
}

func notifyRows() -> [NotifyRow] {
    [
        NotifyRow("notify_lessons", "Stundenplan", "Entfall, EVA, Vertretung, Raumänderung", \.notifyLessons),
        NotifyRow("notify_exams", "Klassenarbeiten", "Neu eingetragen, verschoben, entfernt", \.notifyExams),
        NotifyRow("notify_homework", "Hausaufgaben", "Neu eingetragene Aufgaben", \.notifyHomework),
        NotifyRow("notify_letters", "Elternbriefe", "Neue Briefe der Schule", \.notifyLetters),
        NotifyRow("notify_messages", "Nachrichten", "Neue Nachrichten im Messenger", \.notifyMessages),
        NotifyRow("notify_calendar", "Termine", "Neue Einträge im Schulkalender", \.notifyCalendar),
        NotifyRow("notify_absences", "Fehlzeiten", "Neue Fehlzeiten im Klassenbuch, auch unentschuldigte", \.notifyAbsences),
        NotifyRow("notify_moodle", "Moodle", "Neue Abgaben und neue Dateien in automatisch aktualisierten Kursen", \.notifyMoodle)
    ]
}

let REMINDER_DAYS = [1, 2, 3, 5, 7, 14]

private let MODULE_NAMES = [
    "lessons": "Stundenplan", "homework": "Hausaufgaben", "exams": "Klassenarbeiten",
    "letters": "Elternbriefe", "threads": "Nachrichten", "calendar": "Kalender", "absences": "Fehlzeiten"
]

let TRIGGER_LABEL = [
    "schedule": "Zeitplan", "manual": "Von Hand", "setup": "Einrichtung",
    "startup": "Serverstart", "briefing": "Morgen-Briefing", "evening": "Abend"
]

func moduleName(_ key: String) -> String { MODULE_NAMES[key] ?? key }

func devicesText(_ n: Int) -> String { "\(n) \(n == 1 ? "Gerät" : "Geräte") registriert" }

func deliveredText(_ n: Int) -> String? { n > 0 ? "An \(n) \(n == 1 ? "Gerät" : "Geräte") gesendet" : nil }

func nextBriefingText(_ next: NextBriefing?, _ enabled: Bool) -> [Seg] {
    guard enabled else { return [Seg("Das Morgen-Briefing ist ausgeschaltet.")] }
    guard let next, let date = next.date, !date.isEmpty else { return [] }
    let why: String
    switch next.mode {
    case "auto": why = " (erste Stunde: \(next.firstHour ?? "").)"
    case "auto-fallback": why = " (kein Unterricht eingetragen, deshalb die feste Uhrzeit)"
    default: why = ""
    }
    return [Seg("Nächstes Briefing: \(longDate(date)) um "), Seg(next.time ?? "", mono: true), Seg(why)]
}

func busConnectionText(_ entry: BusEntry?) -> [Seg] {
    guard let entry else { return [Seg("keine Verbindung", faint: true)] }
    if !entry.legs.isEmpty { return busJourneyText(entry.legs, entry.destName) }
    let line = entry.line.isEmpty ? "" : entry.line + " "
    let direction = entry.direction.isEmpty ? "" : " → " + entry.direction
    let stop = entry.stopName.isEmpty ? "Haltestelle" : entry.stopName
    return [Seg(entry.time, mono: true), Seg(" \(line)ab \(stop)\(direction)")]
}

func busJourneyText(_ legs: [BusLeg], _ destName: String?) -> [Seg] {
    guard let last = legs.last else { return [] }
    var out: [Seg] = []
    for leg in legs {
        if !out.isEmpty { out.append(Seg(" · ")) }
        out += [Seg(leg.dep, mono: true), Seg(" \(leg.line) ab \(leg.fromName)")]
    }
    let end = destName.flatMap { $0.isEmpty ? nil : $0 } ?? last.toName
    return out + [Seg(" · an "), Seg(last.arr, mono: true), Seg(" " + end)]
}

func busChoiceText(_ item: BusChoice, _ journeys: Bool) -> [Seg] {
    if !journeys { return [Seg(item.time, mono: true), Seg("\u{a0}\(item.line) → \(item.direction)")] }
    let lines = item.legs.map(\.line).joined(separator: " › ")
    let stops = item.legs.dropFirst().map(\.fromName).joined(separator: ", ")
    let change = item.changes > 0 ? " · \(item.changes)× umsteigen in \(stops)" : " · direkt"
    return [Seg("\(item.time) → \(item.arrival)", mono: true), Seg("\u{a0}\(lines)\(change)")]
}

func busChoicesIntro(_ journeys: Bool, _ stop: String, _ dest: String, _ date: String) -> String {
    journeys ? "Verbindungen \(stop) → \(dest) am \(shortDate(date)):" : "Abfahrten ab \(stop) am \(shortDate(date)):"
}

func busChoicesEmpty(_ journeys: Bool, _ stop: String, _ dest: String, _ start: String) -> String {
    journeys ? "Keine Verbindung ab \(stop) nach \(dest) vor \(start) gefunden."
        : "Keine Abfahrten ab \(stop) vor \(start) gefunden."
}

func busTestToast(_ sent: Bool, _ delivered: Int, _ text: String?) -> (String, Bool) {
    let message = sent ? (delivered > 0 ? "Bus-Meldung gesendet" : "Kein Gerät registriert")
        : (text.flatMap { $0.isEmpty ? nil : $0 } ?? "Nichts zu melden")
    return (message, delivered == 0)
}

func courseValidity(_ from: String?, _ to: String?) -> String {
    if let from, !from.isEmpty {
        if let to, !to.isEmpty { return "\(shortDate(from)) bis \(shortDate(to))" }
        return "ab \(shortDate(from))"
    }
    if let to, !to.isEmpty { return "bis \(shortDate(to))" }
    return ""
}

func courseSub(_ course: CourseDto) -> String {
    [course.label, course.place, courseValidity(course.from, course.to)].filter { !$0.isEmpty }.joined(separator: " · ")
}

func subjectChoices(_ subjects: [String], _ written: [String]) -> [String] {
    let locale = Locale(identifier: "de_DE")
    return Set(subjects + written).sorted { $0.compare($1, locale: locale) == .orderedAscending }
}

func pollLabel(_ minutes: Int) -> String { "alle \(minutes) Min." }
func weekendPollLabel(_ minutes: Int) -> String {
    minutes >= 60 ? "alle \(minutes / 60) Std." : pollLabel(minutes)
}

func friendStatusLine(_ friend: FriendDto, _ timeAgo: (String?) -> String) -> String {
    if friend.state == "needs_login" { return "Das Login stimmt nicht mehr, dein Freund muss es auf seiner Seite erneuern." }
    let error = friend.lastError.flatMap { $0.isEmpty ? nil : " · " + $0 } ?? ""
    return "zuletzt aktualisiert \(timeAgo(friend.lastSuccess))\(error)"
}

func friendUiLine(_ friend: FriendDto) -> String {
    switch friend.ui {
    case "offered": return "Angeboten. Wird aktiv, sobald dein Freund zustimmt."
    case "on":
        return "Nutzt die eigene App mit eigenem Zugangscode." + (friend.hasPassword
            ? " Eigenes Passwort gesetzt." : " Noch kein eigenes Passwort, der Zugangscode gilt.")
    default: return "Nur der Kalender-Link."
    }
}

func friendWithdrawText(_ label: String) -> String {
    "Die Oberfläche von \(label) abschalten? Der Zugangscode wird sofort ungültig, die zusätzlich abgerufenen Daten "
        + "(Hausaufgaben, Fehlzeiten) und die Geräte für Benachrichtigungen werden gelöscht. Der Kalender-Link bleibt."
}

func friendResetText(_ label: String) -> String {
    "Zugang von \(label) zurücksetzen? Das Passwort wird gelöscht, alle offenen Sitzungen enden. "
        + "\(label) sieht auf seiner Seite einen neuen Zugangscode und kann ein neues Passwort wählen."
}

func friendRemoveText(_ label: String) -> String {
    "\(label) entfernen? Gespeichertes Login und alle Daten werden gelöscht, der Kalender-Link hört auf zu funktionieren."
}

func accountLine(_ className: String?, _ lastSuccess: String) -> String {
    let prefix = className.flatMap { $0.isEmpty ? nil : "Klasse \($0) · " } ?? ""
    return prefix + "zuletzt erfolgreich \(lastSuccess)"
}
