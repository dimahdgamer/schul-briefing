import SwiftUI
import UIKit

struct LoginScreen: View {
    private enum Field { case server, password, visiblePassword }

    @Environment(AppModel.self) private var model
    @Environment(\.dynamicTypeSize) private var dynamicTypeSize
    @Environment(\.scenePhase) private var scenePhase
    @FocusState private var focus: Field?
    @State private var hello = greeting(Berlin.hour())
    @State private var password = ""
    @State private var visible = false
    @State private var busy = false
    @State private var message = ""
    #if DEBUG
    @State private var server = ""
    #endif

    var body: some View {
        GeometryReader { frame in
            ScrollView {
                VStack(alignment: .leading, spacing: 0) {
                    SchoolLogo(size: 48)
                    Text(hello)
                        .font(SchoolFont.displayLogin)
                        .tracking(-1.56)
                        .foregroundStyle(SchoolColor.ink)
                        .fixedSize(horizontal: false, vertical: true)
                        .accessibilityAddTraits(.isHeader)
                        .padding(.top, 22)
                        .padding(.bottom, 28)
                    VStack(alignment: .leading, spacing: 12) {
                        #if DEBUG
                        serverField
                        #endif
                        passwordField(width: frame.size.width)
                        Text(message)
                            .font(SchoolFont.formError)
                            .foregroundStyle(SchoolColor.red)
                            .fixedSize(horizontal: false, vertical: true)
                            .frame(minHeight: 20)
                            .accessibilityHidden(message.isEmpty)
                        SchoolButton("Anmelden", kind: .primary, large: true, fullWidth: true, action: submit)
                    }
                    .disabled(busy)
                }
                .frame(maxWidth: 380)
                .padding(.horizontal, SchoolSpacing.pagePad)
                .padding(.vertical, 24)
                .frame(maxWidth: .infinity, minHeight: frame.size.height)
            }
            .scrollDismissesKeyboard(.interactively)
        }
        .background(SchoolColor.bg.ignoresSafeArea())
        .onAppear {
            #if DEBUG
            if server.isEmpty { server = model.serverAddress }
            #endif
        }
        .onChange(of: scenePhase) { _, phase in
            if phase != .active { visible = false }
        }
        .onDisappear {
            password = ""
            visible = false
        }
    }

    #if DEBUG
    private var serverField: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text("Server").font(SchoolFont.fieldLabel).foregroundStyle(SchoolColor.ink)
            TextField("Server", text: $server)
                .focused($focus, equals: .server)
                .keyboardType(.URL)
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()
                .submitLabel(.next)
                .onSubmit { focus = visible ? .visiblePassword : .password }
                .padding(.trailing, 12)
                .schoolInput(focused: focus == .server)
        }
    }
    #endif

    private func passwordField(width: CGFloat) -> some View {
        let prompt = "Passwort oder Zugangscode"
        let separateLabel = dynamicTypeSize > .large || width < 345
        let placeholder = Text(separateLabel ? "" : prompt).foregroundStyle(SchoolColor.muted)
        return VStack(alignment: .leading, spacing: 6) {
            if separateLabel {
                Text(prompt).font(SchoolFont.fieldLabel).foregroundStyle(SchoolColor.ink)
            }
            HStack(spacing: 0) {
                Group {
                    if visible {
                        TextField("Passwort", text: $password, prompt: placeholder)
                            .focused($focus, equals: .visiblePassword)
                    } else {
                        SecureField("Passwort", text: $password, prompt: placeholder)
                            .focused($focus, equals: .password)
                    }
                }
                .textContentType(.password)
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()
                .privacySensitive()
                .submitLabel(.go)
                .onSubmit { submit() }
                .accessibilityLabel(prompt)

                Button {
                    let editing = focus == .password || focus == .visiblePassword
                    visible.toggle()
                    if editing { focus = visible ? .visiblePassword : .password }
                } label: {
                    icon(visible ? "eye-slash" : "eye")
                        .resizable()
                        .frame(width: 20, height: 20)
                        .foregroundStyle(SchoolColor.muted)
                        .frame(width: 44, height: 44)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel(visible ? "Passwort verbergen" : "Passwort anzeigen")
            }
            .schoolInput(focused: focus == .password || focus == .visiblePassword)
        }
    }

    private func submit() {
        guard !busy else { return }
        guard !password.isEmpty else {
            show("Bitte das Passwort eingeben.")
            return
        }
        #if DEBUG
        let address = server
        #else
        let address = model.serverAddress
        #endif
        message = ""
        busy = true
        let entered = password
        Task { @MainActor in
            defer { busy = false }
            do {
                try await model.login(password: entered, server: address)
                password = ""
                focus = nil
            } catch is CancellationError {
                return
            } catch {
                busy = false
                let description = error.localizedDescription
                show(description.isEmpty ? "Anmeldung fehlgeschlagen." : description)
            }
        }
    }

    private func show(_ error: String) {
        message = error
        focus = visible ? .visiblePassword : .password
        UIAccessibility.post(notification: .announcement, argument: error)
    }
}
