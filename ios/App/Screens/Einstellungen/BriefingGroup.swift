import SwiftUI

struct HourLabel: View {
    let hour: BellHour

    var body: some View {
        Text(formatted).font(SchoolFont.bodySmall).foregroundStyle(SchoolColor.ink)
            .fixedSize(horizontal: false, vertical: true)
    }

    private var formatted: AttributedString {
        var label = AttributedString(hour.hour + ".")
        label.font = SchoolFont.tableValue
        var start = AttributedString(hour.start)
        start.font = SchoolFont.tableValue
        start.foregroundColor = SchoolColor.muted
        label.append(AttributedString(" Stunde "))
        label.append(start)
        return label
    }
}

struct BriefingGroup: View {
    @Environment(SettingsStore.self) private var store
    @Environment(AppModel.self) private var model
    @Environment(\.dynamicTypeSize) private var size
    @State private var preview: BriefingPush?

    var body: some View {
        let settings = store.settings
        let auto = settings.briefingMode == "auto"
        SettingToggle("briefing_enabled", settings.briefingEnabled, "Briefing am Morgen", "Nur an Schultagen")
        SettingRow("Uhrzeit", wrap: true) {
            SettingSegments(labels: [("auto", "Nach erster Stunde"), ("fixed", "Fest")],
                            value: auto ? "auto" : "fixed", title: "Uhrzeit des Briefings") {
                store.save(["briefing_mode": $0])
            }
        }
        if auto { hourGrid }
        SettingRow(auto ? "Feste Uhrzeit (Ersatz)" : "Feste Uhrzeit") {
            SettingTime("briefing_time", settings.briefingTime, "Feste Uhrzeit Morgen-Briefing")
        }
        let next = nextBriefingText(store.next, settings.briefingEnabled)
        if !next.isEmpty { SettingsField { SettingsSegments(parts: next) } }
        SettingToggle("evening_enabled", settings.eveningEnabled, "Abend-Vorschau", "Am Vorabend eines Schultags")
        SettingRow("Uhrzeit") {
            SettingTime("evening_time", settings.eveningTime, "Uhrzeit Abend-Vorschau")
        }
        SettingsField {
            SettingsFlow {
                SchoolButton("Vorschau Morgen", small: true) { loadPreview("morning") }
                SchoolButton("Vorschau Abend", small: true) { loadPreview("evening") }
                SchoolButton("Briefing jetzt senden", kind: .ghost, symbol: "bell-ringing", small: true) {
                    store.run("briefing") {
                        guard await store.flush() else { return }
                        let result: Delivered = try await model.api.post("/briefing/morning/send")
                        let push = (try await model.api.get("/briefing/morning") as BriefingPreview).push
                        let shown = await NoticeCenter.shared.showNow(push.title, push.body, push.url ?? "/#/heute")
                        model.checkNoticesSoon()
                        model.toast = result.delivered > 0 || shown
                            ? SchoolToast("Briefing gesendet")
                            : SchoolToast("Mitteilungen sind auf diesem Gerät aus", error: true)
                    }
                }
            }
            .disabled(store.busy.contains("briefing"))
            if let preview {
                VStack(alignment: .leading, spacing: 4) {
                    Text(preview.title).font(SchoolFont.sectionTitle)
                    Text(preview.body).font(SchoolFont.notice)
                }
                .foregroundStyle(SchoolColor.text)
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(14).background(SchoolColor.sunken, in: RoundedRectangle(cornerRadius: SchoolRadius.small))
            }
        }
    }

    private var hourGrid: some View {
        SettingsField {
            FieldHelp("Je nach erster Stunde laut Plan. Fällt sie aus, gilt trotzdem ihre Uhrzeit. Ohne eingetragenen Unterricht gilt die feste Uhrzeit.")
            let columns: [GridItem] = size.isAccessibilitySize ? [GridItem(.flexible())] : [GridItem(.adaptive(minimum: 232), spacing: 8)]
            LazyVGrid(columns: columns, spacing: 8) {
                ForEach(store.hours, id: \.hour) { hour in
                    SettingsPair {
                        HourLabel(hour: hour)
                    } control: {
                        SettingTime("briefing_by_hour", store.settings.briefingByHour[hour.hour] ?? "",
                                    "Briefing bei Beginn zur \(hour.hour). Stunde", hour: hour.hour)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(8)
                    .background(SchoolColor.surface2, in: RoundedRectangle(cornerRadius: SchoolRadius.small))
                    .overlay(RoundedRectangle(cornerRadius: SchoolRadius.small).strokeBorder(SchoolColor.border))
                }
            }
            .padding(.vertical, 10)
        }
    }

    private func loadPreview(_ kind: String) {
        store.run("briefing") {
            guard await store.flush() else { return }
            let response: BriefingPreview = try await model.api.get("/briefing/" + kind)
            preview = response.push
        }
    }
}
