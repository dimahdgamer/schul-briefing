import AppIntents
import SwiftUI
import WidgetKit

struct HausaufgabenView: View {
    let entry: SchoolEntry
    @Environment(\.widgetFamily) private var family
    var ink = WidgetInk()

    var body: some View {
        let items = entry.openHomework
        VStack(alignment: .leading, spacing: 3) {
            Text("Hausaufgaben · \(items.count) offen").font(SchoolFont.sectionTitle)
            if items.isEmpty {
                Spacer()
                Text("Alles erledigt").font(SchoolFont.brandName)
            }
            ForEach(Array(items.prefix(family == .systemLarge ? 8 : 3)), id: \.id) { item in
                HStack(spacing: 6) {
                    Button(intent: HausaufgabeErledigtIntent(id: item.id)) {
                        Circle().strokeBorder(ink.muted, lineWidth: 1.4)
                            .frame(width: 19, height: 19).padding(4).contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("Hausaufgabe abhaken, \(item.subject), \(item.text)")
                    Text(shortSubject(item.subject)).font(SchoolFont.miniSubject)
                    if item.eva {
                        Text("EVA").font(SchoolFont.badge).foregroundStyle(ink.blue)
                            .padding(3).background(ink.sunken, in: RoundedRectangle(cornerRadius: 4))
                    }
                    Text(item.text).font(SchoolFont.tileLabel).foregroundStyle(ink.muted)
                        .frame(maxWidth: .infinity, alignment: .leading).layoutPriority(-1)
                    Text(entry.due(item)).font(SchoolFont.lessonClock)
                        .foregroundStyle(item.due == entry.today ? ink.amber : ink.muted)
                        .widgetAccentable(item.due == entry.today)
                }
                .frame(maxHeight: .infinity)
            }
            if items.isEmpty { Spacer() }
        }
        .frame(maxHeight: .infinity)
    }
}

struct KlausurView: View {
    let entry: SchoolEntry
    @Environment(\.widgetFamily) private var family
    var ink = WidgetInk()

    var body: some View {
        if let item = entry.nextExam {
            let days = daysBetween(entry.today, item.date)
            if family == .accessoryCircular {
                VStack(spacing: 0) {
                    if days == 0 {
                        Text("heute").font(SchoolFont.buttonSmall)
                    } else {
                        Text(String(days)).font(SchoolFont.glanceValue).widgetAccentable(days <= 3)
                        Text(days == 1 ? "Tag" : "Tage").font(SchoolFont.badge)
                    }
                }
                .accessibilityLabel("\(item.subject), \(entry.examTiming(item))")
            } else if family == .accessoryRectangular {
                VStack(alignment: .leading, spacing: 0) {
                    Text(shortSubject(item.subject)).font(SchoolFont.sectionTitle).widgetAccentable(days <= 3)
                    Text(item.type.isEmpty ? "Klausur" : item.type).font(SchoolFont.tileLabel)
                    Text(shortDate(item.date)).font(SchoolFont.miniHour)
                }
            } else {
                VStack(alignment: .leading, spacing: 2) {
                    Text("Klausur").font(SchoolFont.tileLabel).foregroundStyle(ink.muted)
                    Spacer(minLength: 0)
                    Text(shortSubject(item.subject)).font(SchoolFont.examSubject)
                    Text(entry.examTiming(item)).font(SchoolFont.button)
                        .foregroundStyle(days <= 3 ? ink.amber : ink.primary).widgetAccentable(days <= 3)
                    Spacer(minLength: 0)
                    Text(shortDate(item.date)).font(SchoolFont.miniHour)
                    let time = [item.start, item.end].filter { !$0.isEmpty }.joined(separator: "–")
                    if !time.isEmpty {
                        Text(time).font(SchoolFont.lessonClock).foregroundStyle(ink.muted)
                    } else if !item.hour.isEmpty {
                        Text(item.hour + ". Std.").font(SchoolFont.lessonClock).foregroundStyle(ink.muted)
                    }
                }
            }
        } else {
            Text("Keine Klausur eingetragen").font(SchoolFont.tileLabel).lineLimit(3)
        }
    }
}

struct BusView: View {
    let entry: SchoolEntry
    @Environment(\.widgetFamily) private var family
    var ink = WidgetInk()

    private func tone(_ state: String?) -> Color {
        switch state {
        case "ontime": return ink.green
        case "late": return ink.yellow
        case "cancelled", "missed": return ink.red
        default: return ink.muted
        }
    }

    var body: some View {
        if let bus = entry.data.bus {
            let heading = bus.enabled ? (bus.stop.isEmpty ? "Bus" : bus.stop) : "Bus-Check aus"
            let message = !bus.enabled ? "In den Einstellungen einschalten" :
                (bus.state == "error" ? "Auskunft nicht erreichbar" : bus.text)
            let stamp = WidgetClock.timestamp(entry.data.savedAt ?? entry.date)
            if family == .accessoryInline {
                Text("\(stamp) · \(heading) · \(message)")
            } else {
                let small = family == .systemSmall
                VStack(alignment: .leading, spacing: small ? 4 : 0) {
                    Text(heading).font(small ? SchoolFont.button : SchoolFont.tileLabel)
                    if small { Spacer(minLength: 0) }
                    Text(message).font(small ? SchoolFont.bodySmall : SchoolFont.tileLabel)
                        .foregroundStyle(tone(bus.state)).lineLimit(small ? 4 : 2)
                    if small { Spacer(minLength: 0) }
                    Text(stamp).font(SchoolFont.lessonClock).foregroundStyle(ink.muted)
                }
            }
        }
    }
}

struct AenderungenView: View {
    let entry: SchoolEntry
    var ink = WidgetInk()

    private var days: [DayDto] {
        var seen = Set<String>()
        return [entry.day, entry.data.following].compactMap { $0 }
            .filter { $0.date >= entry.today && seen.insert($0.date).inserted }
    }

    var body: some View {
        let sections = days.filter { !WidgetLogic.changes($0).isEmpty }
        VStack(alignment: .leading, spacing: 3) {
            if sections.isEmpty {
                Text("Änderungen").font(SchoolFont.sectionTitle)
                Text("Alles wie geplant").font(SchoolFont.brandName)
            }
            ForEach(sections, id: \.date) { day in
                Link(destination: WidgetLinks.day(day.date)) {
                    VStack(alignment: .leading, spacing: 1) {
                        let label = daysBetween(entry.today, day.date) <= 1
                            ? relativeDay(day.date, entry.today) : shortDate(day.date)
                        let lines = WidgetLogic.changes(day)
                        let limit = sections.count == 1 ? 5 : 2
                        HStack {
                            Text(label).font(SchoolFont.buttonSmall)
                            if lines.count > limit {
                                Text("+\(lines.count - limit)").font(SchoolFont.badge).foregroundStyle(ink.muted)
                            }
                        }
                        ForEach(Array(lines.prefix(limit).enumerated()), id: \.offset) { index, text in
                            let offset = index - (lines.count - day.changes.count)
                            let color = offset < 0 ? ink.yellow : ink.tag(day.changes[offset].state)
                            HStack(spacing: 5) {
                                Circle().fill(color).frame(width: 6, height: 6)
                                Text(text).font(SchoolFont.tileNote)
                            }
                        }
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                }
            }
        }
    }
}

struct MoodleFristenView: View {
    let entry: SchoolEntry
    @Environment(\.widgetFamily) private var family
    var ink = WidgetInk()

    var body: some View {
        let items = entry.deadlines
        VStack(alignment: .leading, spacing: 3) {
            Text("Moodle-Fristen").font(SchoolFont.sectionTitle)
            if entry.data.moodle?.status.connected != true {
                Text("Moodle nicht verbunden · In der App anmelden").font(SchoolFont.bodySmall).lineLimit(2)
            } else if items.isEmpty {
                Text("Keine offenen Fristen").font(SchoolFont.brandName)
            } else {
                ForEach(Array(items.prefix(family == .systemLarge ? 8 : 3).enumerated()), id: \.offset) { _, item in
                    Link(destination: WidgetLinks.deadline(item)) {
                        HStack(spacing: 6) {
                            VStack(alignment: .leading, spacing: 0) {
                                Text(item.name).font(SchoolFont.miniSubject)
                                Text(item.course).font(SchoolFont.lessonClock).foregroundStyle(ink.muted)
                            }
                            .frame(maxWidth: .infinity, alignment: .leading)
                            Text(entry.deadline(item)).font(SchoolFont.miniHour).layoutPriority(1)
                        }
                        .foregroundStyle(item.overdue ? ink.red : ink.primary)
                        .frame(maxHeight: .infinity)
                    }
                }
            }
        }
    }
}
