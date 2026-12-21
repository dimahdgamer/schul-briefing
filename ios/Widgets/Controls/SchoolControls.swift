import AppIntents
import SwiftUI
import WidgetKit

@available(iOS 18.0, *)
private struct LessonProvider: ControlValueProvider {
    var previewValue: Bool { false }
    func currentValue() async throws -> Bool { LessonControlStatus.running }
}

@available(iOS 18.0, *)
struct LessonControl: ControlWidget {
    var body: some ControlWidgetConfiguration {
        StaticControlConfiguration(kind: LessonControlStatus.kind, provider: LessonProvider()) { running in
            ControlWidgetToggle("Laufende Stunde", isOn: running, action: ToggleLessonIntent()) { active in
                Label("Laufende Stunde", systemImage: active ? "timer.circle.fill" : "timer")
            }
        }
        .displayName("Laufende Stunde")
    }
}

@available(iOS 18.0, *)
struct HeuteControl: ControlWidget {
    var body: some ControlWidgetConfiguration {
        StaticControlConfiguration(kind: "schule-heute") {
            ControlWidgetButton(action: OpenTodayIntent()) {
                Label("Heute", systemImage: "house")
            }
        }
        .displayName("Heute")
    }
}
