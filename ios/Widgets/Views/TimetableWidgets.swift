import SwiftUI
import WidgetKit

struct StundenplanView: View {
    let entry: SchoolEntry
    @Environment(\.widgetFamily) private var family
    var ink = WidgetInk()
    private var item: NowNext { entry.lesson }
    private var compact: Bool { family == .accessoryRectangular }

    var body: some View {
        if family == .accessoryInline {
            Text([entry.inline, entry.oldStamp].compactMap { $0 }.joined(separator: " · "))
        } else {
            VStack(alignment: .leading, spacing: compact ? 1 : 5) {
                HStack(spacing: 4) {
                    if item.now { WidgetDot() }
                    Text(item.eyebrow)
                        .font(compact ? SchoolFont.tag : SchoolFont.tileLabel)
                        .foregroundStyle(ink.muted)
                        .lineLimit(compact ? 1 : 2)
                }
                HStack(spacing: 3) {
                    Text(item.title)
                        .font(compact ? SchoolFont.lessonSubject : SchoolFont.glanceValue)
                        .lineLimit(compact ? 1 : 2)
                        .frame(maxWidth: .infinity, alignment: .leading)
                    if compact, let range = entry.countdown {
                        WidgetCountdown(range: range).font(SchoolFont.lessonClock)
                    }
                }
                HStack(spacing: 3) {
                    Text(item.detail)
                        .font(compact ? SchoolFont.tab : SchoolFont.rowSub)
                        .lineLimit(compact ? 1 : 2)
                        .foregroundStyle(item.alert ? ink.yellow : ink.muted)
                    if !compact && item.live {
                        Spacer(minLength: 0)
                        LiveLessonButton()
                    }
                }
            }
        }
    }
}

struct StundenplanBreitView: View {
    let entry: SchoolEntry
    var ink = WidgetInk()

    var body: some View {
        let item = entry.lesson
        HStack(spacing: 7) {
            if item.now {
                Capsule().fill(ink.amber).frame(width: 3).widgetAccentable()
            }
            block(item.eyebrow, item.title, item.detail, item.alert, current: item.now)
            if let next = item.after {
                Rectangle().fill(ink.border).frame(width: 1)
                block(next.eyebrow, next.title, next.detail, next.alert)
            }
            if let end = item.end {
                Rectangle().fill(ink.border).frame(width: 1)
                let changes = plural(item.changes, "Änderung", "Änderungen")
                let left = item.left > 0 ? "noch \(item.left) Std." : ""
                block("Schluss", end, item.changes > 0 ? changes : left, item.changes > 0)
            }
        }
        .frame(maxHeight: 94)
    }

    private func block(_ eyebrow: String, _ title: String, _ detail: String, _ alert: Bool,
                       current: Bool = false) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(compactEyebrow(eyebrow)).font(SchoolFont.tab)
                .foregroundStyle(current ? ink.amber : ink.muted).lineLimit(2)
            Text(title).font(SchoolFont.lessonSubject).lineLimit(2)
            if !detail.isEmpty {
                Text(detail).font(SchoolFont.tileLabel)
                    .foregroundStyle(alert ? ink.yellow : ink.muted).lineLimit(2)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .accessibilityElement(children: .combine)
    }
}

struct BeginnSchlussView: View {
    let entry: SchoolEntry
    @Environment(\.widgetFamily) private var family
    var ink = WidgetInk()

    var body: some View {
        let changes = entry.day?.changes.count ?? 0
        let count = plural(changes, "Änderung", "Änderungen")
        let time = [entry.daysName, entry.timeSpan].filter { !$0.isEmpty }.joined(separator: " ")
        switch family {
        case .accessoryInline:
            Text([time, entry.hourNotes, entry.oldStamp ?? ""].filter { !$0.isEmpty }.joined(separator: " · "))
        case .accessoryRectangular:
            VStack(alignment: .leading, spacing: 1) {
                Text(time).font(SchoolFont.sectionTitle)
                if !entry.hourNotes.isEmpty {
                    Text(entry.hourNotes).font(SchoolFont.tileLabel).foregroundStyle(ink.yellow)
                }
                Text(count).font(SchoolFont.tab).foregroundStyle(changes > 0 ? ink.yellow : ink.muted)
            }
        default:
            VStack(alignment: .leading, spacing: 5) {
                Text(entry.daysName).font(SchoolFont.eyebrow).foregroundStyle(ink.muted)
                if !entry.timeSpan.isEmpty {
                    Text(entry.timeSpan).font(SchoolFont.lessonSubject).monospacedDigit()
                }
                if !entry.hourNotes.isEmpty {
                    Text(entry.hourNotes).font(SchoolFont.rowTitle).foregroundStyle(ink.yellow).lineLimit(2)
                }
                Text(count).font(SchoolFont.tileLabel).foregroundStyle(changes > 0 ? ink.yellow : ink.muted)
            }
        }
    }
}
