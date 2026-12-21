import SwiftUI

struct BusGroup: View {
    @Environment(SettingsStore.self) private var store
    @Environment(AppModel.self) private var model

    private var settings: SettingsDto { store.settings }
    private var stop: BusStop { BusStop(id: settings.busStopId, name: settings.busStopName) }
    private var destination: BusStop { BusStop(id: settings.busDestId, name: settings.busDestName) }

    var body: some View {
        SettingToggle("bus_enabled", settings.busEnabled, "Bus-Check",
                      "Zeigt in Heute, ob dein Bus pünktlich ist, und meldet sich vor der Abfahrt")
        SettingsField {
            FieldLabel("Haltestelle: " + (stop.name.isEmpty ? "keine gewählt" : stop.name))
            StopSearch(placeholder: "Haltestelle suchen", label: "Haltestelle suchen") { item in
                store.save(["bus_stop_id": item.id, "bus_stop_name": item.name])
            }
        }
        SettingsField {
            SettingsFlow {
                FieldLabel("Ziel: " + (destination.name.isEmpty ? "keins" : destination.name))
                if !destination.id.isEmpty {
                    SchoolButton("Ziel entfernen", kind: .ghost, small: true) {
                        store.save(["bus_dest_id": "", "bus_dest_name": ""])
                    }
                }
            }
            FieldHelp("Optional. Mit Ziel wählst du bei „je nach erster Stunde“ ganze Verbindungen, auch mit Umstieg.")
            StopSearch(placeholder: "Ziel suchen, z. B. Klemensplatz", label: "Ziel suchen") { item in
                store.save(["bus_dest_id": item.id, "bus_dest_name": item.name])
            }
        }
        SettingRow("Abfahrt") {
            SettingSelect("bus_mode", settings.busMode, ["by_hour", "fixed", "auto"], "Abfahrt bestimmen") {
                switch $0 {
                case "by_hour": return "je nach erster Stunde"
                case "auto": return "vor der 1. Stunde"
                default: return "feste Uhrzeit"
                }
            }
        }
        if settings.busMode == "by_hour" { byHour } else { departure }
        watch
    }

    private var byHour: some View {
        Group {
            SettingsField {
                FieldHelp("Für jede Stunde, mit der dein Tag beginnen kann, eine Abfahrt wählen. Die Liste zeigt die Abfahrten der Haltestelle oben vor Beginn der Stunde, mit Ziel die Verbindungen dorthin (auch mit Umstieg). Es gilt die erste Stunde, die wirklich stattfindet.")
            }
            ForEach(store.hours, id: \.hour) { hour in
                HourConnection(hour: hour, stop: stop, destination: destination)
                    .id(query(("stop", stop.id), ("dest", destination.id), ("hour", hour.hour)))
            }
        }
    }

    private var departure: some View {
        Group {
            SettingRow("Linie", "z. B. 7 oder SB 15. Leer: jede Linie") {
                BusLine(value: settings.busLine)
            }
            SettingRow("Uhrzeit der Abfahrt") {
                SettingTime("bus_time", settings.busTime, "Uhrzeit der Abfahrt")
            }
            SettingRow("Abfahrt vor Schulbeginn", "Nur bei „vor der 1. Stunde“") {
                SettingSelect("bus_offset", settings.busOffset, [20, 30, 40, 50, 60, 75, 90],
                              "Minuten vor Schulbeginn") { "\($0) Min." }
            }
        }
    }

    private var watch: some View {
        Group {
            SettingRow("Überwachen ab", "Ab dann prüft die App alle 2 Minuten. Verspätung, Ausfall oder verpasster Anschluss kommen sofort.") {
                SettingSelect("bus_watch", settings.busWatch, [30, 45, 60, 90, 120, 180],
                              "Überwachen ab Minuten vor der Abfahrt") { "\($0) Min. vorher" }
            }
            SettingRow("„Pünktlich“ melden", "Nur bei Meldung „immer“") {
                SettingSelect("bus_lead", settings.busLead, [5, 10, 15, 20, 30, 45, 60],
                              "Minuten vor der Abfahrt") { "\($0) Min. vorher" }
            }
            SettingRow("Meldung") {
                SettingSelect("bus_push", settings.busPush, ["problems", "always", "off"], "Wann melden") {
                    switch $0 {
                    case "always": return "immer"
                    case "off": return "keine"
                    default: return "nur bei Verspätung oder Ausfall"
                    }
                }
            }
            SettingsField {
                SettingsPair {
                    FieldHelp("Die Fahrplandaten kommen von einer öffentlichen Auskunft und können fehlen.")
                } control: {
                    SchoolButton("Jetzt testen", kind: .ghost, small: true) {
                        store.run("busTest") {
                            guard await store.flush() else { return }
                            let result: BusTestResult = try await model.api.post("/bus/test")
                            let shown = result.sent
                                ? await NoticeCenter.shared.showNow("Bus-Check", result.text ?? "", "/#/heute") : false
                            model.checkNoticesSoon()
                            let (text, error) = busTestToast(result.sent, result.delivered + (shown ? 1 : 0), result.text)
                            model.toast = SchoolToast(text, error: error)
                        }
                    }
                    .disabled(store.busy.contains("busTest"))
                }
            }
        }
    }
}

private struct BusLine: View {
    @Environment(SettingsStore.self) private var store
    let value: String
    @State private var draft: String?
    @FocusState private var focused: Bool

    var body: some View {
        TextField("", text: Binding(get: { draft ?? value }, set: { draft = String($0.prefix(40)) }))
            .accessibilityLabel("Linie")
            .focused($focused)
            .autocorrectionDisabled()
            .schoolInput(focused: focused)
            .frame(width: 150)
            .submitLabel(.done)
            .onSubmit { focused = false; commit() }
            .onChange(of: focused) { _, active in if !active { commit() } }
            .onDisappear { commit() }
    }

    private func commit() {
        if let draft, draft != value { store.save(["bus_line": draft]) }
        draft = nil
    }
}

private struct StopSearch: View {
    @Environment(AppModel.self) private var model
    @Environment(SettingsStore.self) private var store
    @Environment(\.dynamicTypeSize) private var size
    let placeholder: String
    let label: String
    let select: (BusStop) -> Void
    @State private var text = ""
    @State private var results: [BusStop]?
    @FocusState private var focused: Bool

    var body: some View {
        let layout = size.isAccessibilitySize ? AnyLayout(VStackLayout(alignment: .leading, spacing: 8))
                                             : AnyLayout(HStackLayout(spacing: 8))
        layout {
            TextField(placeholder, text: Binding(get: { text }, set: { text = String($0.prefix(60)); results = nil }))
                .focused($focused)
                .submitLabel(.search)
                .schoolInput(focused: focused)
                .accessibilityLabel(label)
                .onSubmit(search)
            SchoolButton("Suchen", small: true, action: search)
                .disabled(store.busy.contains(label))
        }
        if let results {
            if results.isEmpty { FieldHelp("Nichts gefunden.") }
            SettingsFlow {
                ForEach(results, id: \.id) { item in
                    SchoolButton(item.name, kind: .ghost, small: true) {
                        self.results = nil
                        select(item)
                    }
                }
            }
        }
    }

    private func search() {
        focused = false
        let term = text
        store.run(label) {
            let response: BusStops = try await model.api.get("/bus/stops" + query(("q", term)))
            if text == term { results = response.items }
        }
    }
}

private struct HourConnection: View {
    @Environment(AppModel.self) private var model
    @Environment(SettingsStore.self) private var store
    let hour: BellHour
    let stop: BusStop
    let destination: BusStop
    @State private var choices: BusChoices?
    private var entry: BusEntry? { store.settings.busByHour[hour.hour] }
    private var key: String { "bus." + hour.hour }

    var body: some View {
        SettingsField {
            SettingsPair {
                HourLabel(hour: hour)
            } control: {
                SettingsFlow {
                    SchoolButton("Wählen", small: true, action: load)
                    if entry != nil {
                        SchoolButton("Entfernen", kind: .ghost, small: true) { saveConnection(nil) }
                            .accessibilityLabel("Verbindung zur \(hour.hour). Stunde entfernen")
                    }
                }
            }
            SettingsSegments(parts: busConnectionText(entry))
            if store.busy.contains(key + ".load") {
                FieldHelp("Abfahrten werden geladen …")
            } else if let choices {
                if choices.items.isEmpty {
                    FieldHelp(busChoicesEmpty(choices.journeys, stop.name, destination.name, choices.start))
                } else {
                    FieldHelp(busChoicesIntro(choices.journeys, stop.name, destination.name, choices.date))
                    ForEach(choices.items.indices, id: \.self) { index in
                        let item = choices.items[index]
                        Button {
                            saveConnection(busEntry(item, choices.journeys, stop, destination))
                        } label: {
                            SettingsSegments(parts: busChoiceText(item, choices.journeys))
                                .multilineTextAlignment(.leading)
                                .frame(maxWidth: .infinity, minHeight: 34, alignment: .leading)
                                .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                        .hoverEffect(.highlight)
                    }
                }
            }
        }
        .disabled(store.busy.contains(key + ".save") || store.busy.contains(key + ".load"))
    }

    private func load() {
        guard !stop.id.isEmpty else {
            model.toast = SchoolToast("Bitte zuerst oben eine Haltestelle suchen und wählen", error: true)
            return
        }
        choices = nil
        store.run(key + ".load") {
            let suffix = query(("stop", stop.id), ("hour", hour.hour), ("dest", destination.id))
            choices = try await model.api.get("/bus/choices" + suffix)
        }
    }

    private func saveConnection(_ value: SettingsPatch?) {
        store.run(key + ".save") {
            let change: Any = value.map { $0 as Any } ?? NSNull()
            store.save(["bus_by_hour": [hour.hour: change]])
            let message = value == nil ? "Verbindung entfernt" : "Verbindung für die \(hour.hour). Stunde gespeichert"
            if await store.flush(message: message) { choices = nil }
        }
    }
}
