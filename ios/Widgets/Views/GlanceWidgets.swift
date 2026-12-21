import SwiftUI
import WidgetKit

struct FerienView: View {
    let entry: SchoolEntry
    @Environment(\.widgetFamily) private var family
    var ink = WidgetInk()

    var body: some View {
        if let overview = entry.data.overview, let holiday = WidgetHoliday(overview, today: entry.today) {
            if family == .accessoryCircular {
                ZStack {
                    Circle().stroke(ink.muted.opacity(0.25), lineWidth: 3)
                    Circle().trim(from: 0, to: CGFloat(holiday.fraction))
                        .stroke(ink.amber, style: StrokeStyle(lineWidth: 3, lineCap: .round))
                        .rotationEffect(.degrees(-90)).widgetAccentable()
                    Text("\(holiday.count)").font(SchoolFont.glanceValue).padding(5)
                }
                .padding(3)
                .accessibilityElement(children: .ignore)
                .accessibilityLabel(holiday.name)
                .accessibilityValue(holiday.ongoing ? "Noch \(holiday.count) Tage frei" : "\(holiday.count) Schultage")
            } else {
                VStack(alignment: .leading, spacing: 3) {
                    Text(holiday.name).font(SchoolFont.rowTitle).lineLimit(2)
                    if holiday.ongoing { Text("Noch").font(SchoolFont.tileLabel).foregroundStyle(ink.muted) }
                    Text("\(holiday.count)").font(SchoolFont.tileValue)
                    Text(holiday.ongoing ? (holiday.count == 1 ? "Tag frei" : "Tage frei")
                                         : (holiday.count == 1 ? "Schultag" : "Schultage"))
                        .font(SchoolFont.tileLabel).foregroundStyle(ink.muted)
                }
                .accessibilityElement(children: .combine)
            }
        } else {
            Text("Keine Daten · App öffnen zum Laden").font(SchoolFont.tileLabel).lineLimit(3)
        }
    }
}

struct PostWidgetView: View {
    let entry: SchoolEntry
    var ink = WidgetInk()

    var body: some View {
        if entry.data.owner != true {
            Text("Nur für den Besitzer").font(SchoolFont.rowTitle).lineLimit(2)
        } else {
            let inbox = entry.data.inbox
            let messages = entry.data.overview?.unreadMessages ?? inbox?.threads.reduce(0) { $0 + $1.unread } ?? 0
            let letters = entry.data.overview?.unreadLetters ?? inbox?.letters.filter(\.unread).count ?? 0
            VStack(alignment: .leading, spacing: 6) {
                HStack(spacing: 5) {
                    if messages + letters > 0 { WidgetDot() }
                    Text("Post").font(SchoolFont.eyebrow).foregroundStyle(ink.muted)
                }
                if messages + letters == 0 {
                    Text("Keine neue Post").font(SchoolFont.lessonSubject).lineLimit(2)
                } else {
                    Text(plural(messages, "Nachricht", "Nachrichten")).font(SchoolFont.rowTitle)
                    Text(plural(letters, "Brief", "Briefe")).font(SchoolFont.rowTitle)
                    if let thread = entry.data.latestThread, messages > 0 {
                        Text([thread.sender, thread.subject].filter { !$0.isEmpty }.joined(separator: " · "))
                            .font(SchoolFont.tileLabel).foregroundStyle(ink.muted)
                    }
                }
            }
        }
    }
}

struct SchulblickView: View {
    let entry: SchoolEntry
    @Environment(\.widgetFamily) private var family
    var ink = WidgetInk()

    var body: some View {
        if let overview = entry.data.overview {
            VStack(alignment: .leading, spacing: 7) {
                if family == .systemLarge {
                    HStack(spacing: 7) {
                        nextLesson
                        homework(overview)
                    }
                    HStack(spacing: 7) {
                        exam
                        postOrEnd(overview)
                    }
                    if !entry.remainingLessons.isEmpty {
                        VStack(spacing: 3) {
                            ForEach(Array(entry.remainingLessons.enumerated()), id: \.offset) { _, lesson in
                                HStack(spacing: 7) {
                                    Text(lesson.start).font(SchoolFont.lessonClock)
                                    Text(shortSubject(lesson.subject)).font(SchoolFont.miniSubject)
                                    Spacer(minLength: 0)
                                    Text(lessonDetail(lesson)).font(SchoolFont.tab)
                                        .foregroundStyle(hasChange(lesson) ? ink.yellow : ink.muted)
                                }
                                .accessibilityElement(children: .combine)
                            }
                        }
                    }
                } else {
                    HStack(spacing: 4) {
                        nextLesson
                        homework(overview)
                        exam
                        postOrEnd(overview)
                    }
                }
            }
        }
    }

    private var nextLesson: some View {
        let lesson = entry.lesson
        return tile(compactEyebrow(lesson.eyebrow), lesson.title, target: WidgetLinks.today,
                    alert: lesson.alert || lesson.changes > 0, countdown: entry.countdown)
    }

    private func homework(_ overview: OverviewDto) -> some View {
        tile("Hausaufgaben", String(overview.openHomework), target: WidgetLinks.homework, number: true)
    }

    @ViewBuilder private var exam: some View {
        if let exam = entry.nextExam {
            let days = daysBetween(entry.today, exam.date)
            let when = days > 1 ? "in \(days) T." : inDays(exam.date, entry.today)
            tile("Klausur", shortSubject(exam.subject), caption: when, target: WidgetLinks.exam, alert: days <= 3)
        } else {
            tile("Klausur", "–", target: WidgetLinks.exam)
        }
    }

    @ViewBuilder private func postOrEnd(_ overview: OverviewDto) -> some View {
        if entry.data.owner == true {
            let unread = overview.unreadMessages + overview.unreadLetters
            tile("Post", String(unread), target: WidgetLinks.post, alert: unread > 0, number: true)
        } else {
            tile("Schluss", entry.lesson.end ?? "–", target: WidgetLinks.today)
        }
    }

    private func tile(_ title: String, _ value: String, caption: String? = nil, target: URL,
                      alert: Bool = false, number: Bool = false, countdown: ClosedRange<Date>? = nil) -> some View {
        Link(destination: target) {
            VStack(alignment: .leading, spacing: 4) {
                if alert { WidgetDot() }
                Text(title).font(SchoolFont.tab).lineLimit(2).foregroundStyle(ink.muted)
                Text(value).font(number ? SchoolFont.glanceValue : SchoolFont.miniSubject)
                    .lineLimit(2).foregroundStyle(ink.primary)
                if let caption {
                    Text(caption).font(SchoolFont.tab).foregroundStyle(ink.muted)
                }
                if let countdown {
                    WidgetCountdown(range: countdown).font(SchoolFont.lessonClock)
                        .foregroundStyle(ink.muted)
                }
            }
            .padding(family == .systemLarge ? 10 : 4)
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .leading)
            .background(ink.sunken, in: RoundedRectangle(cornerRadius: 8))
            .accessibilityElement(children: .combine)
        }
    }
}
