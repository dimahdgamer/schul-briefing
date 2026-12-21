import SwiftUI
import WidgetKit

struct NotificationsGroup: View {
    @Environment(SettingsStore.self) private var store
    @Environment(AppModel.self) private var model
    @State private var liveLesson: Bool?

    var body: some View {
        SettingsField {
            SchoolNotice("Mitteilungen gibt es in der iOS-App noch nicht. Für Meldungen die Web-App nutzen.")
        }
        heading("Sofort melden bei")
        ForEach(notifyRows()) { row in
            SettingToggle(row.id, store.settings[keyPath: row.keyPath], row.title, row.help)
        }
        heading("Auf diesem Gerät")
        SettingsField {
            Toggle("Laufende Stunde", isOn: Binding(
                get: { liveLesson ?? model.prefs.liveLesson },
                set: { value in
                    liveLesson = value
                    store.run("liveLesson") {
                        await model.setLiveLesson(value)
                        liveLesson = model.prefs.liveLesson
                    }
                }
            ))
            .font(SchoolFont.fieldLabel).tint(SchoolColor.primary)
            .disabled(store.busy.contains("liveLesson"))
        }
        SettingsField {
            SchoolButton("Widgets neu laden", symbol: "arrows-clockwise", small: true) {
                WidgetCenter.shared.reloadAllTimelines()
            }
        }
    }

    @ViewBuilder
    private func heading(_ title: String) -> some View {
        SchoolDivider()
        Text(title).font(SchoolFont.groupLabel).foregroundStyle(SchoolColor.muted)
            .padding(.horizontal, 18).padding(.top, 14).padding(.bottom, 6)
            .accessibilityAddTraits(.isHeader)
    }
}

struct WrittenGroup: View {
    @Environment(SettingsStore.self) private var store
    let subjects: [String]

    var body: some View {
        let written = store.settings.writtenSubjects
        let choices = subjectChoices(subjects, written)
        SettingsField {
            FieldHelp("Wähle die Fächer, in denen du Klausuren schreibst. Klassenarbeiten aus Schulmanager in allen anderen Fächern werden dann ausgeblendet, auch bei Erinnerungen und Meldungen. Nichts gewählt: alle werden gezeigt. Eigene Klausuren bleiben immer sichtbar.")
            if choices.isEmpty {
                FieldHelp("Noch keine Fächer bekannt, sie erscheinen nach dem ersten Abruf.")
            } else {
                SettingsChips(choices: choices, selected: written, title: "Schriftliche Fächer") {
                    store.save(["written_subjects": $0])
                }
            }
        }
    }
}

struct RemindersGroup: View {
    @Environment(SettingsStore.self) private var store

    var body: some View {
        let settings = store.settings
        SettingToggle("reminder_enabled", settings.reminderEnabled, "Erinnern", accessibility: "Klausur-Erinnerungen")
        SettingRow("Uhrzeit") {
            SettingTime("reminder_time", settings.reminderTime, "Uhrzeit Klausur-Erinnerung")
        }
        SettingsField {
            FieldLabel("Tage vorher")
            SettingsChips(choices: REMINDER_DAYS, selected: settings.reminderDays, title: "Tage vorher") {
                store.save(["reminder_days": $0])
            }
        }
    }
}

private struct SettingsChips<Value: Hashable>: View {
    let choices: [Value]
    let selected: [Value]
    let title: String
    let update: ([Value]) -> Void

    var body: some View {
        SettingsFlow(gap: 6) {
            ForEach(choices, id: \.self) { item in
                let checked = selected.contains(item)
                Button {
                    update(choices.filter { $0 == item ? !checked : selected.contains($0) })
                } label: {
                    Text(String(describing: item)).font(SchoolFont.chip)
                        .foregroundStyle(checked ? SchoolColor.onPrimary : SchoolColor.muted)
                        .padding(.horizontal, 12).padding(.vertical, 6)
                        .frame(minWidth: 44, minHeight: 34)
                        .fixedSize(horizontal: false, vertical: true)
                        .background(checked ? SchoolColor.primary : SchoolColor.surface,
                                    in: RoundedRectangle(cornerRadius: SchoolRadius.control))
                        .overlay {
                            if !checked {
                                RoundedRectangle(cornerRadius: SchoolRadius.control).strokeBorder(SchoolColor.borderStrong)
                            }
                        }
                }
                .buttonStyle(.plain)
                .accessibilityAddTraits(checked ? .isSelected : [])
            }
        }
        .accessibilityElement(children: .contain)
        .accessibilityLabel(title)
    }
}

struct PollGroup: View {
    @Environment(SettingsStore.self) private var store

    var body: some View {
        let settings = store.settings
        SettingRow("Intervall an Schultagen", "Wie oft Schulmanager abgefragt wird") {
            SettingSelect("poll_interval", settings.pollInterval, [10, 15, 20, 30, 60], "Intervall an Schultagen", pollLabel)
        }
        SettingRow("Intervall Wochenende & Ferien") {
            SettingSelect("weekend_poll_interval", settings.weekendPollInterval,
                          [30, 60, 120, 240], "Intervall Wochenende & Ferien", weekendPollLabel)
        }
        SettingRow("Abrufen ab", "Nachts wird nicht abgefragt") {
            SettingTime("poll_start", settings.pollStart, "Abrufen ab")
        }
        SettingRow("Abrufen bis") {
            SettingTime("poll_end", settings.pollEnd, "Abrufen bis")
        }
    }
}

struct ThemeGroup: View {
    @Environment(AppModel.self) private var model

    var body: some View {
        SettingRow("Farbschema", wrap: true) {
            SettingSegments(labels: ThemeMode.allCases.map { ($0.rawValue, $0.title) },
                            value: model.theme.rawValue, title: "Farbschema") { key in
                model.theme = ThemeMode(rawValue: key) ?? .system
            }
        }
    }
}
