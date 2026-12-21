import AppIntents
import SwiftUI
import WidgetKit

struct WidgetInk: DynamicProperty {
    @Environment(\.widgetRenderingMode) private var mode
    @Environment(\.showsWidgetContainerBackground) private var showsBackground

    var fullColor: Bool { mode == .fullColor && showsBackground }
    var primary: Color { fullColor ? SchoolColor.ink : .primary }
    var muted: Color { fullColor ? SchoolColor.muted : .secondary }
    var amber: Color { fullColor ? SchoolColor.amber : .primary }
    var red: Color { fullColor ? SchoolColor.red : .primary }
    var yellow: Color { fullColor ? SchoolColor.yellow : .primary }
    var green: Color { fullColor ? SchoolColor.green : .primary }
    var blue: Color { fullColor ? SchoolColor.blue : .primary }
    var violet: Color { fullColor ? SchoolColor.violet : .primary }
    var border: Color { fullColor ? SchoolColor.border : .secondary.opacity(0.25) }
    var nowFill: Color { fullColor ? SchoolColor.nowFill : .primary.opacity(0.12) }
    var sunken: Color { fullColor ? SchoolColor.sunken : .secondary.opacity(0.10) }
    var yellowBg: Color { fullColor ? SchoolColor.yellowBg : .primary.opacity(0.16) }
    var violetBg: Color { fullColor ? SchoolColor.violetBg : .primary.opacity(0.22) }
    var surface: Color { fullColor ? SchoolColor.surface : .clear }

    func tag(_ state: String) -> Color {
        switch STATE_LABEL[state]?.tone {
        case "red": return red
        case "yellow": return yellow
        case "blue": return blue
        case "violet": return violet
        case "green": return green
        default: return muted
        }
    }
}

struct WidgetSurface<Content: View>: View {
    let entry: SchoolEntry
    let kind: SchoolWidgetKind
    @ViewBuilder let content: () -> Content
    @Environment(\.widgetFamily) private var family
    var ink = WidgetInk()

    private var available: Bool {
        switch kind {
        case .homework: return entry.data.homework != nil
        case .exam: return entry.data.exams != nil || entry.data.overview != nil
        case .bus: return entry.data.bus != nil
        case .changes: return entry.day != nil || entry.data.following != nil
        case .moodle: return entry.data.moodle != nil
        case .week: return entry.data.week != nil
        case .post: return entry.data.owner == false || entry.data.overview != nil || entry.data.inbox != nil
        default: return entry.day?.date.isEmpty == false
        }
    }

    var body: some View {
        Group {
            if !available {
                Text("Keine Daten · App öffnen zum Laden")
                    .font(SchoolFont.tileLabel)
                    .lineLimit(family == .accessoryInline ? 1 : 3)
            } else if family == .accessoryInline || family == .accessoryCircular || kind == .bus {
                content()
            } else {
                VStack(alignment: .leading, spacing: 2) {
                    content()
                    if let stamp = entry.oldStamp {
                        Text(stamp).font(SchoolFont.lessonClock).foregroundStyle(ink.muted)
                    }
                }
            }
        }
        .lineLimit(1)
        .minimumScaleFactor(0.8)
        .foregroundStyle(ink.primary)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: family == .accessoryCircular ? .center : .leading)
        .containerBackground(for: .widget) { ink.surface }
        .widgetURL(entry.data.target(kind))
        .privacySensitive()
    }
}

struct WidgetDot: View {
    var ink = WidgetInk()
    var body: some View {
        Circle().fill(ink.amber).frame(width: 7, height: 7).widgetAccentable().accessibilityHidden(true)
    }
}

struct WidgetCountdown: View {
    let range: ClosedRange<Date>

    var body: some View {
        Text(timerInterval: range, countsDown: true)
            .monospacedDigit()
            .multilineTextAlignment(.trailing)
            .frame(width: range.upperBound.timeIntervalSince(range.lowerBound) >= 3600 ? 72 : 48)
            .minimumScaleFactor(0.8)
    }
}

struct LiveLessonButton: View {
    var ink = WidgetInk()

    var body: some View {
        Button(intent: StartLessonIntent()) {
            icon("clock-counter-clockwise")
                .resizable().scaledToFit()
                .frame(width: 15, height: 15)
                .foregroundStyle(ink.primary)
                .frame(width: 29, height: 29)
                .background(ink.nowFill, in: Circle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel("Laufende Stunde starten")
    }
}
