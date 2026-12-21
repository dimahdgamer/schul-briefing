import SwiftUI
import UIKit

private func friendPathPart(_ value: String) throws -> String {
    let allowed = CharacterSet(charactersIn: "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789*-._")
    guard !value.isEmpty, value != ".", value != "..", !value.contains("/"), !value.contains("\\"),
          let encoded = value.addingPercentEncoding(withAllowedCharacters: allowed) else {
        throw URLError(.badURL)
    }
    return encoded
}

struct FriendsGroup: View {
    @Environment(SettingsStore.self) private var store
    @Environment(AppModel.self) private var model
    @State private var inviting = false
    let data: FriendsDto

    var body: some View {
        SettingsField {
            FieldHelp("Freunde bekommen ihren Stundenplan als Kalender-Link. Über deinen Einladungslink geben sie ihr Schulmanager-Login selbst ein, du siehst es nie. Abgerufen werden Stundenplan, Klassenarbeiten und Schultermine, etwa stündlich. Eine eigene App-Oberfläche kannst du anbieten, sie wird erst aktiv, wenn dein Freund zustimmt, und ruft dann auch Hausaufgaben und Fehlzeiten ab.")
        }
        ForEach(data.friends, id: \.id) { friend in FriendRow(friend: friend) }
        ForEach(data.invites, id: \.token) { invite in InviteRow(invite: invite) }
        if data.friends.isEmpty && data.invites.isEmpty {
            SettingsField { FieldHelp("Noch niemand eingeladen.") }
        }
        SettingsField {
            SchoolButton("+ Freund einladen", small: true) { inviting = true }
        }
        .sheet(isPresented: $inviting) {
            InviteSheet {
                await store.flush()
                await model.dataChanged()
                model.toast = SchoolToast("Einladung erzeugt, jetzt teilen")
            }
        }
    }
}

private struct InviteSheet: View {
    @Environment(AppModel.self) private var model
    @State private var label = ""
    @FocusState private var focused: Bool
    let onCreated: () async -> Void

    var body: some View {
        SchoolSheet("Freund einladen", submitLabel: "Einladung erzeugen", compact: true, submit: invite) {
            VStack(alignment: .leading, spacing: 6) {
                FieldLabel("Name (nur für dich sichtbar)")
                TextField("z. B. Max", text: $label)
                    .focused($focused)
                    .accessibilityLabel("Name (nur für dich sichtbar)")
                    .onChange(of: label) { _, value in
                        if value.count > 40 { label = String(value.prefix(40)) }
                    }
                    .schoolInput(focused: focused)
            }
        }
        .schoolForm()
    }

    private func invite() async throws {
        let name = label.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !name.isEmpty else { throw ApiError(400, message: "Name (nur für dich sichtbar) fehlt.") }
        let _: InviteDto = try await model.api.post("/friends/invite", body: ["label": name])
        await onCreated()
    }
}

private struct InviteRow: View {
    @Environment(SettingsStore.self) private var store
    @Environment(AppModel.self) private var model
    @State private var confirming = false
    let invite: InviteDto

    var body: some View {
        SettingsField {
            SettingsPair {
                VStack(alignment: .leading, spacing: 3) {
                    SettingsFlow(gap: 6) {
                        FieldLabel(invite.label)
                        SchoolTag("Einladung offen")
                    }
                    FieldHelp("gültig bis \(longDate(String(invite.expires.prefix(10))))")
                }
            } control: {
                SettingsFlow {
                    ShareLink(item: "Hier kannst du deinen Stundenplan als Kalender einrichten: " + invite.url,
                              subject: Text("Schulkalender")) {
                        Text("Teilen").font(SchoolFont.buttonSmall)
                            .padding(.horizontal, 12).padding(.vertical, 6)
                            .frame(minHeight: 34)
                            .overlay(RoundedRectangle(cornerRadius: SchoolRadius.control).strokeBorder(SchoolColor.borderStrong))
                    }
                    .buttonStyle(.plain)
                    SchoolButton("Widerrufen", kind: .ghost, small: true) { confirming = true }
                        .confirmationDialog("Die Einladung widerrufen? Der Link funktioniert dann nicht mehr.",
                                            isPresented: $confirming, titleVisibility: .visible) {
                            Button("OK", role: .destructive, action: revoke)
                            Button("Abbrechen", role: .cancel) {}
                        }
                }
            }
        }
        .disabled(store.busy.contains("invite." + invite.token))
    }

    private func revoke() {
        store.run("invite." + invite.token) {
            let path = "/friends/invite/" + (try friendPathPart(invite.token))
            let _: Ok = try await model.api.delete(path)
            await store.flush()
            await model.dataChanged()
        }
    }
}

private struct FriendRow: View {
    @Environment(SettingsStore.self) private var store
    @Environment(AppModel.self) private var model
    @State private var confirmation: Action?
    let friend: FriendDto

    private enum Action {
        case toggle, reset, remove, copy, sync
    }

    private var key: String { "friend." + friend.id }
    private var message: String {
        switch confirmation {
        case .toggle: return friendWithdrawText(friend.label)
        case .reset: return friendResetText(friend.label)
        case .remove: return friendRemoveText(friend.label)
        default: return ""
        }
    }

    var body: some View {
        SettingsField {
            VStack(alignment: .leading, spacing: 4) {
                SettingsFlow(gap: 6) {
                    FieldLabel(friend.label)
                    switch friend.state {
                    case "ok": SchoolTag("aktiv", tone: .green)
                    case "waiting": SchoolTag("wartet", tone: .yellow)
                    case "needs_login": SchoolTag("Login erneuern", tone: .red)
                    default: EmptyView()
                    }
                    if friend.ui == "offered" { SchoolTag("Oberfläche angeboten", tone: .yellow) }
                    if friend.ui == "on" { SchoolTag("Oberfläche aktiv", tone: .blue) }
                }
                FieldHelp(friendStatusLine(friend) { timeAgo($0) })
                FieldHelp(friendUiLine(friend))
            }
            SettingsFlow {
                SchoolButton(friend.ui == "off" ? "Oberfläche anbieten" : "Oberfläche zurückziehen", small: true) {
                    if friend.ui == "on" { confirmation = .toggle }
                    else { perform(.toggle) }
                }
                if friend.ui == "on" {
                    SchoolButton("Zugang zurücksetzen", small: true) { confirmation = .reset }
                }
                SchoolButton("Seiten-Link kopieren", small: true) { perform(.copy) }
                SchoolButton("Abrufen", small: true) { perform(.sync) }
                    .disabled(friend.state == "needs_login")
                SchoolButton("Entfernen", kind: .ghost, small: true) { confirmation = .remove }
            }
        }
        .disabled(store.busy.contains(key))
        .alert(message, isPresented: Binding(get: { confirmation != nil }, set: {
            if !$0 { confirmation = nil }
        }), presenting: confirmation) { action in
            Button("OK", role: .destructive) { perform(action) }
            Button("Abbrechen", role: .cancel) {}
        }
    }

    private func perform(_ action: Action) {
        store.run(key) {
            let path = "/friends/" + (try friendPathPart(friend.id))
            switch action {
            case .toggle:
                let offered = friend.ui == "off"
                let _: FriendDto = try await model.api.post(path + "/ui", body: ["offered": offered])
                model.toast = SchoolToast(offered ? "Angeboten: dein Freund muss auf seiner Seite zustimmen" : "Zurückgezogen")
            case .reset:
                let _: FriendDto = try await model.api.post(path + "/reset-access")
                model.toast = SchoolToast("Zurückgesetzt: dein Freund holt sich den neuen Code auf seiner Seite")
            case .remove:
                let _: Ok = try await model.api.delete(path)
                model.toast = SchoolToast("Entfernt")
            case .copy:
                let link: PageLink = try await model.api.getFresh(path + "/page-link")
                guard !link.url.isEmpty else { throw ApiError(0, message: "Kopieren hat nicht geklappt") }
                UIPasteboard.general.string = link.url
                model.toast = SchoolToast("Seiten-Link kopiert. Schick ihn deinem Freund, er ist sein Zugang.")
                return
            case .sync:
                let result: SyncResult = try await model.api.post(path + "/sync")
                model.toast = result.ok ? SchoolToast("Abgerufen")
                    : SchoolToast(result.error ?? "Abruf fehlgeschlagen", error: true)
            }
            await store.flush()
            await model.dataChanged()
        }
    }
}
