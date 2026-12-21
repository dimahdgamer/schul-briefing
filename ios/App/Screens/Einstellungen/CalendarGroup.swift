import SwiftUI
import UIKit

struct CalendarGroup: View {
    @Environment(SettingsStore.self) private var store
    @Environment(AppModel.self) private var model
    @Environment(\.openURL) private var openURL
    @Environment(\.dynamicTypeSize) private var size
    @State private var regenerating = false
    let links: IcalLinks

    var body: some View {
        SettingsField {
            FieldHelp("Stundenplan mit Vertretungen, Entfall, EVA, Klausuren und Beurlaubungen im Handy-Kalender. Der Link ist geheim, wer ihn kennt, sieht den Plan.")
            copyField(links.url, "Kalender-Link")
            SettingsFlow {
                openButton(links.webcal, fallback: links.url)
                SchoolButton("Neuen Link erzeugen", kind: .ghost, small: true) { regenerating = true }
                    .confirmationDialog("Der alte Link funktioniert danach nicht mehr. Fortfahren?",
                                        isPresented: $regenerating, titleVisibility: .visible) {
                        Button("OK", role: .destructive, action: regenerate)
                        Button("Abbrechen", role: .cancel) {}
                    }
            }
        }
        .disabled(store.busy.contains("calendar"))
        if let events = links.eventsUrl, !events.isEmpty {
            SettingsField {
                VStack(alignment: .leading, spacing: 3) {
                    FieldLabel("Schultermine (optional, eigener Kalender)")
                    FieldHelp("Elternsprechtag, Wandertag … getrennt vom Stundenplan. Ein neuer Link oben erneuert auch diesen.")
                }
                copyField(events, "Link Schultermine")
                openButton(links.eventsWebcal ?? "", fallback: events)
            }
            .disabled(store.busy.contains("calendar"))
        }
    }

    private func copyField(_ value: String, _ label: String) -> some View {
        let layout = size.isAccessibilitySize ? AnyLayout(VStackLayout(alignment: .leading, spacing: 8))
                                             : AnyLayout(HStackLayout(spacing: 8))
        return layout {
            ScrollView(.horizontal) {
                Text(verbatim: value).textSelection(.enabled).font(SchoolFont.tableDate)
                    .padding(.horizontal, 12).padding(.vertical, 8)
            }
            .scrollIndicators(.hidden)
            .frame(minHeight: 40)
            .overlay(RoundedRectangle(cornerRadius: SchoolRadius.control).strokeBorder(SchoolColor.borderStrong))
            .accessibilityLabel(label)
            SchoolButton("Kopieren", symbol: "copy", small: true) {
                UIPasteboard.general.string = value
                model.toast = SchoolToast("Link kopiert")
            }
        }
    }

    private func openButton(_ webcal: String, fallback: String) -> some View {
        SchoolButton("Im Kalender öffnen", symbol: "calendar-dots", small: true) {
            guard let url = URL(string: webcal), url.scheme?.lowercased() == "webcal", url.host != nil else {
                copyFallback(fallback)
                return
            }
            openURL(url) { accepted in
                if !accepted { copyFallback(fallback) }
            }
        }
    }

    private func copyFallback(_ url: String) {
        if url.isEmpty {
            model.toast = SchoolToast("Keine Kalender-App gefunden.", error: true)
        } else {
            UIPasteboard.general.string = url
            model.toast = SchoolToast("Keine Kalender-App gefunden. Der Link ist kopiert.", error: true)
        }
    }

    private func regenerate() {
        store.run("calendar") {
            let links: IcalLinks = try await model.api.post("/ical/regenerate")
            await store.updateCalendar(links)
            model.toast = SchoolToast("Neuer Link erzeugt")
        }
    }
}

struct CoursesGroup: View {
    @Environment(SettingsStore.self) private var store
    @Environment(AppModel.self) private var model
    @State private var editor: Editor?
    let courses: [CourseDto]

    private struct Editor: Identifiable {
        let id = UUID()
        let course: CourseDto?
    }

    var body: some View {
        SettingsField {
            FieldHelp("Unterricht, den der Schulmanager nicht kennt, z. B. ein Kurs an einer anderen Schule. Er steht jede Woche im Plan und zählt für den Schluss. In Ferien und an Feiertagen fällt er aus, eine Beurlaubung gilt auch für ihn.")
        }
        ForEach(courses, id: \.id) { course in
            SettingsField {
                SettingsPair {
                    VStack(alignment: .leading, spacing: 4) {
                        SettingsFlow(gap: 6) {
                            FieldLabel(course.subject)
                            SchoolTag("Extern")
                        }
                        FieldHelp(courseSub(course))
                        if let next = course.next, !next.isEmpty {
                            SettingsSegments(parts: [Seg("Nächster Termin: "), Seg(shortDate(next), bold: true)])
                        } else {
                            FieldHelp("Kein Termin in den nächsten vier Monaten. Bitte Wochentag, Gültigkeit und Ferien prüfen.")
                        }
                    }
                } control: {
                    SchoolButton("Bearbeiten", small: true) { editor = Editor(course: course) }
                }
            }
        }
        SettingsField {
            SchoolButton("+ Eigenen Unterricht eintragen", small: true) { editor = Editor(course: nil) }
                .keyboardShortcut("n", modifiers: .command)
        }
        .sheet(item: $editor) { item in
            EditCourse(course: item.course) {
                await store.flush()
                await model.dataChanged()
            }
        }
    }
}
