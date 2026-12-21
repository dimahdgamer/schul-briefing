import ActivityKit
import SwiftUI
import WidgetKit

struct LessonActivityWidget: Widget {
    var body: some WidgetConfiguration {
        ActivityConfiguration(for: LessonAttributes.self) { context in
            LessonBanner(state: context.state, stale: context.isStale)
                .padding(.horizontal, 18)
                .padding(.vertical, 12)
                .foregroundStyle(SchoolColor.ink)
                .activityBackgroundTint(SchoolColor.surface)
                .activitySystemActionForegroundColor(SchoolColor.ink)
                .widgetURL(WidgetLinks.today)
        } dynamicIsland: { context in
            DynamicIsland {
                DynamicIslandExpandedRegion(.bottom) {
                    LessonBanner(state: context.state, stale: context.isStale)
                        .padding(.horizontal, 6)
                }
            } compactLeading: {
                Text(context.isStale ? "Stundenplan" : context.state.title)
                    .font(SchoolFont.miniSubject).lineLimit(1).minimumScaleFactor(0.8)
            } compactTrailing: {
                LessonClock(state: context.state, stale: context.isStale)
            } minimal: {
                LessonClock(state: context.state, stale: context.isStale)
            }
            .widgetURL(WidgetLinks.today)
            .keylineTint(SchoolColor.amber)
        }
    }
}

private struct LessonClock: View {
    let state: LiveLessonState
    let stale: Bool

    var body: some View {
        Group {
            if stale {
                Image(systemName: "clock").accessibilityLabel("Nicht aktuell")
            } else {
                Text(timerInterval: state.interval, countsDown: true)
                    .monospacedDigit().multilineTextAlignment(.trailing)
                    .frame(maxWidth: state.countdownTo.timeIntervalSince(state.intervalStart) >= 3600 ? 66 : 46)
            }
        }
        .font(SchoolFont.miniHour).lineLimit(1).minimumScaleFactor(0.8)
    }
}

private struct LessonBanner: View {
    let state: LiveLessonState
    let stale: Bool

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            HStack(spacing: 6) {
                if state.changed && !stale {
                    Circle().fill(SchoolColor.amber).frame(width: 7, height: 7)
                }
                Text(stale ? "Stundenplan" : state.eyebrow).font(SchoolFont.eyebrow)
                Spacer(minLength: 2)
                LessonClock(state: state, stale: stale)
            }
            HStack {
                Text(stale ? "Nicht aktuell" : state.title).font(SchoolFont.lessonSubject)
                Text(stale ? "App öffnen zum Laden" : state.detail).font(SchoolFont.lessonMeta)
            }
            if !stale {
                if let next = state.next { Text(next).font(SchoolFont.mini) }
                ProgressView(timerInterval: state.interval, countsDown: false)
                    .labelsHidden().tint(SchoolColor.amber)
            }
        }
        .lineLimit(1).minimumScaleFactor(0.8)
        .privacySensitive()
    }
}
