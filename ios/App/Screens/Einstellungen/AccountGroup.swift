import SwiftUI

struct AccountGroup: View {
    @Environment(AppModel.self) private var model
    @Environment(SettingsStore.self) private var store
    let status: SettingsStatus

    var body: some View {
        SettingsField {
            SettingsPair {
                VStack(alignment: .leading, spacing: 3) {
                    SettingsFlow(gap: 6) {
                        FieldLabel(status.account?.name.flatMap { $0.isEmpty ? nil : $0 } ?? "Schulmanager-Konto")
                        if status.demo { SchoolTag("Demo", tone: .yellow) }
                    }
                    FieldHelp(accountLine(status.account?.className, timeAgo(status.lastSuccess)))
                }
            } control: {
                SchoolButton("Abrufen", symbol: "arrows-clockwise", small: true) {
                    store.run("sync") {
                        await store.flush()
                        let result: SyncResult = try await model.api.post("/sync")
                        model.toast = result.ok
                            ? SchoolToast("Abruf fertig: \(result.changes) Änderungen")
                            : SchoolToast(result.error ?? "Fehler", error: true)
                        await model.dataChanged()
                    }
                }
                .disabled(store.busy.contains("sync"))
            }
        }
        if let error = status.lastError, !error.isEmpty {
            SettingsField { SchoolNotice(error, tone: .red, symbol: "warning-circle") }
        }
        if !status.disabledModules.isEmpty {
            SettingsField {
                FieldHelp("Bei deiner Schule nicht freigeschaltet: " + status.disabledModules.map(moduleName).joined(separator: ", "))
            }
        }
        if !status.moduleErrors.isEmpty {
            SettingsField { FieldHelp("Nicht verfügbar: " + errors) }
        }
        if !status.syncs.isEmpty {
            SettingsField { SyncTable(syncs: Array(status.syncs.prefix(5))) }
        }
        SettingsDeviceStatus()
        SettingsField {
            let version = Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "–"
            let server = [model.me?.commit, model.me?.build].compactMap { $0 }.first { !$0.isEmpty } ?? "–"
            VStack(alignment: .leading, spacing: 3) {
                FieldLabel("Version " + version)
                SettingsSegments(parts: [Seg("Auf dem Server: "), Seg(server, mono: true),
                                         Seg(" · Auf diesem Gerät: "), Seg(version, mono: true)])
            }
        }
    }

    private var errors: String {
        status.moduleErrors.keys.sorted().map {
            "\(moduleName($0)) (\(status.moduleErrors[$0] ?? ""))"
        }.joined(separator: ", ")
    }
}

struct SettingsDeviceStatus: View {
    @Environment(AppModel.self) private var model

    var body: some View {
        SettingsField {
            VStack(alignment: .leading, spacing: 5) {
                FieldLabel("Status")
                FieldHelp("App Group: " + (model.groupName ?? "–"))
                    .textSelection(.enabled)
                FieldHelp("Widget-Daten: " + widgetStatus)
            }
        }
    }

    private var widgetStatus: String {
        guard let date = model.widgetReadAt else { return "–" }
        let clock = Berlin.calendar.dateComponents([.hour, .minute], from: date)
        return String(format: "Stand %02d:%02d", clock.hour ?? 0, clock.minute ?? 0)
    }
}

private struct SyncTable: View {
    @Environment(\.dynamicTypeSize) private var size
    let syncs: [SyncLog]

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            if !size.isAccessibilitySize {
                HStack(spacing: 8) {
                    Text("ABRUF").frame(maxWidth: .infinity, alignment: .leading)
                    Text("AUSLÖSER").frame(maxWidth: .infinity, alignment: .leading)
                    Text("ERGEBNIS").frame(maxWidth: .infinity, alignment: .trailing)
                }
                .font(SchoolFont.tableHead).foregroundStyle(SchoolColor.faint)
                .padding(.vertical, 6)
                SchoolDivider()
            }
            ForEach(syncs.indices, id: \.self) { index in
                row(syncs[index])
                SchoolDivider()
            }
        }
    }

    private func row(_ sync: SyncLog) -> some View {
        let large = size.isAccessibilitySize
        let layout = large ? AnyLayout(VStackLayout(alignment: .leading, spacing: 5))
                           : AnyLayout(HStackLayout(spacing: 8))
        let trigger = sync.trigger ?? ""
        return layout {
            Text(timeAgo(sync.startedAt)).font(SchoolFont.tableDate).foregroundStyle(SchoolColor.muted)
                .frame(maxWidth: .infinity, alignment: .leading)
            Text(TRIGGER_LABEL[trigger] ?? trigger).frame(maxWidth: .infinity, alignment: .leading)
            Group {
                if sync.ok == 1 { Text("\(sync.changes) Änd.") }
                else { SchoolTag("Fehler", tone: .red) }
            }
            .frame(maxWidth: .infinity, alignment: large ? .leading : .trailing)
        }
        .font(SchoolFont.tableCell)
        .foregroundStyle(SchoolColor.text)
        .fixedSize(horizontal: false, vertical: true)
        .padding(.vertical, 8)
        .accessibilityElement(children: .combine)
    }
}
