import SwiftUI

struct EinstellungenScreen: View {
    @Environment(AppModel.self) private var model
    @Environment(\.scenePhase) private var scenePhase
    @State private var store = SettingsStore()
    @State private var confirmLogout = false
    @State private var signingOut = false

    var body: some View {
        VStack(alignment: .leading, spacing: SchoolSpacing.sectionGap) {
            Text("Einstellungen")
                .font(SchoolFont.pageTitle)
                .foregroundStyle(SchoolColor.ink)
                .accessibilityAddTraits(.isHeader)
            if let data = store.data {
                groups(data)
            } else if let message = store.loadError {
                SchoolError(message: message) { Task { await store.reload(model) } }
                SettingsSection("konto", "Konto und App") { SettingsDeviceStatus() }
            } else {
                SkeletonPage(rows: 6)
            }
            SchoolButton("Abmelden", kind: .ghost, symbol: "sign-out") { confirmLogout = true }
                .frame(maxWidth: .infinity)
                .confirmationDialog("Abmelden?", isPresented: $confirmLogout, titleVisibility: .visible) {
                    Button("Abmelden", role: .destructive) {
                        guard !signingOut else { return }
                        signingOut = true
                        Task {
                            await store.flush()
                            await model.logout()
                        }
                    }
                    Button("Abbrechen", role: .cancel) {}
                }
        }
        .disabled(signingOut)
        .environment(store)
        .task(id: model.refreshRevision) { await store.reload(model) }
        .onDisappear { Task { await store.flush() } }
        .onChange(of: scenePhase) { _, phase in
            if phase == .background { Task { await store.flush() } }
        }
    }

    private func groups(_ data: SettingsLoaded) -> some View {
        VStack(alignment: .leading, spacing: SchoolSpacing.gap) {
            SettingsSection("benachrichtigungen", "Benachrichtigungen") { NotificationsGroup() }
            SettingsSection("briefing", "Morgen-Briefing") { BriefingGroup() }
            SettingsSection("bus", "Bus-Check") { BusGroup() }
            SettingsSection("schriftlich", "Schriftliche Fächer") { WrittenGroup(subjects: data.own.subjects) }
            SettingsSection("erinnerungen", "Klausur-Erinnerungen") { RemindersGroup() }
            SettingsSection("abruf", "Abruf") { PollGroup() }
            SettingsSection("kalender", "Kalender-Abo") { CalendarGroup(links: data.calendar) }
            SettingsSection("unterricht", "Eigener Unterricht") { CoursesGroup(courses: data.own.courses) }
            if model.isOwner, let friends = data.friends {
                SettingsSection("freunde", "Freunde") { FriendsGroup(data: friends) }
            }
            SettingsSection("darstellung", "Darstellung") { ThemeGroup() }
            SettingsSection("konto", "Konto und App") { AccountGroup(status: data.status) }
        }
    }
}

private struct SettingsSection<Content: View>: View {
    @Environment(AppModel.self) private var model
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var expanded: Bool?
    let key: String
    let title: String
    let content: () -> Content

    init(_ key: String, _ title: String, @ViewBuilder content: @escaping () -> Content) {
        self.key = key
        self.title = title
        self.content = content
    }

    private var open: Bool {
        if let expanded { return expanded }
        if model.prefs.defaults.object(forKey: "open." + key) == nil { return key == "benachrichtigungen" }
        return model.prefs.isOpen(key)
    }

    var body: some View {
        SchoolCard(padded: false) {
            Button {
                let show = !open
                withAnimation(reduceMotion ? nil : SchoolMotion.press) { expanded = show }
                model.prefs.setOpen(key, show)
            } label: {
                HStack(spacing: 10) {
                    Text(title).font(SchoolFont.groupSummary)
                        .foregroundStyle(SchoolColor.ink)
                        .fixedSize(horizontal: false, vertical: true)
                    Spacer(minLength: 0)
                    icon("caret-right").resizable().frame(width: 16, height: 16)
                        .foregroundStyle(SchoolColor.faint)
                        .rotationEffect(.degrees(open ? 90 : 0))
                }
                .padding(.horizontal, 18)
                .padding(.vertical, 12)
                .frame(minHeight: 56)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .hoverEffect(.highlight)
            .accessibilityAddTraits(.isHeader)
            .accessibilityValue(open ? "Ausgeklappt" : "Eingeklappt")
            if open { content().transition(.opacity) }
        }
    }
}
