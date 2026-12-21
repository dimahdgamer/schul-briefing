import SwiftUI
import UIKit

struct ReplyComposer: View {
    @Environment(AppModel.self) private var model
    @Environment(\.dynamicTypeSize) private var typeSize
    @FocusState private var focused: Bool
    @State private var preview: ReplyAttempt?
    @State private var failure: String?
    @ScaledMetric(relativeTo: .body) private var minimumHeight: CGFloat = 92
    @Binding var page: ThreadPage?
    let draft: ReplyDraft
    let sent: (SendResult) -> Void

    private let help = "Enter macht eine neue Zeile. Gesendet wird erst nach deiner Bestätigung."

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("Antworten").font(SchoolFont.fieldLabel).foregroundStyle(SchoolColor.ink)
                .accessibilityAddTraits(.isHeader)
            editor
            let layout = typeSize.isAccessibilitySize
                ? AnyLayout(VStackLayout(alignment: .leading, spacing: 8))
                : AnyLayout(HStackLayout(alignment: .top, spacing: 12))
            layout {
                VStack(alignment: .leading, spacing: 5) {
                    Text(help).font(SchoolFont.fieldHelp).foregroundStyle(SchoolColor.muted)
                    if let count = countLabel(draft.text.utf16.count) {
                        Text(count).font(SchoolFont.mono).foregroundStyle(SchoolColor.muted)
                    }
                }
                .fixedSize(horizontal: false, vertical: true)
                .frame(maxWidth: .infinity, alignment: .leading)
                SchoolButton("Senden …", kind: .primary, small: true, action: review)
                    .keyboardShortcut(.return, modifiers: .command)
                    .disabled(draft.sending || draft.trimmed.isEmpty || preview != nil)
                    .hoverEffect(.highlight)
            }
        }
        .sheet(item: $preview) { attempt in
            SendDialog(
                attempt: attempt, sending: draft.sending, failure: failure,
                cancel: { if !draft.sending { preview = nil } },
                confirm: { confirm(attempt) }
            )
            .schoolForm()
        }
    }

    private var editor: some View {
        // A multiline TextEditor retains Return even on a hardware keyboard.
        Text(verbatim: draft.text + " ")
            .font(SchoolFont.inputLarge)
            .padding(.horizontal, 12)
            .padding(.vertical, 12)
            .fixedSize(horizontal: false, vertical: true)
            .frame(maxWidth: .infinity, minHeight: min(minimumHeight, 260), maxHeight: 260)
            .hidden()
            .accessibilityHidden(true)
            .overlay(alignment: .topLeading) {
                if draft.text.isEmpty {
                    Text("Antwort schreiben …").font(SchoolFont.inputLarge)
                        .foregroundStyle(SchoolColor.muted)
                        .padding(.horizontal, 12)
                        .padding(.vertical, 12)
                        .allowsHitTesting(false)
                }
                TextEditor(text: Binding(get: { draft.text }, set: draft.update))
                    .font(SchoolFont.inputLarge)
                    .scrollContentBackground(.hidden)
                    .foregroundStyle(SchoolColor.ink)
                    .tint(SchoolColor.ink)
                    .textInputAutocapitalization(.sentences)
                    .padding(.horizontal, 7)
                    .padding(.vertical, 4)
                    .disabled(draft.sending)
                    .focused($focused)
                    .accessibilityLabel("Antwort schreiben …")
                    .accessibilityHint(help)
            }
            .background(SchoolColor.surface, in: RoundedRectangle(cornerRadius: SchoolRadius.control))
            .overlay {
                RoundedRectangle(cornerRadius: SchoolRadius.control)
                    .strokeBorder(focused ? SchoolColor.blue : SchoolColor.borderStrong, lineWidth: focused ? 2 : 1)
                    .allowsHitTesting(false)
            }
    }

    private func review() {
        guard preview == nil, let thread = page?.thread, let attempt = draft.preview(thread) else { return }
        focused = false
        failure = nil
        preview = attempt
    }

    private func confirm(_ attempt: ReplyAttempt) {
        guard !draft.sending, preview == attempt else { return }
        let id = attempt.subscriptionId
        guard model.isOwner, model.navigation.selected == .post,
              model.navigation.paths[.post]?.last?["thread"] == id,
              model.postDrafts[id] === draft, let thread = page?.thread,
              draft.begin(attempt, thread: thread) else {
            preview = nil
            model.toast = SchoolToast("Das hat nicht geklappt.", error: true)
            return
        }
        failure = nil
        Task { @MainActor in
            guard model.isOwner, model.postDrafts[id] === draft else {
                draft.finish(attempt, success: false)
                return
            }
            do {
                let result: SendResult = try await model.api.post("/thread/\(enc(id))/send", body: attempt.body)
                draft.finish(attempt, success: true)
                guard model.postDrafts[id] === draft else { return }
                preview = nil
                sent(result)
            } catch {
                draft.finish(attempt, success: false)
                guard model.postDrafts[id] === draft else { return }
                failure = sendErrorText(error)
            }
        }
    }
}

private struct SendDialog: View {
    @Environment(\.dynamicTypeSize) private var typeSize
    @State private var previewHeight: CGFloat = 240
    let attempt: ReplyAttempt
    let sending: Bool
    let failure: String?
    let cancel: () -> Void
    let confirm: () -> Void

    var body: some View {
        ScrollViewReader { reader in
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    ViewThatFits(in: .horizontal) {
                        HStack(spacing: 10) {
                            heading.fixedSize()
                            Spacer(minLength: 0)
                            cancelButton.fixedSize()
                        }
                        VStack(alignment: .leading, spacing: 8) {
                            heading
                            cancelButton.frame(maxWidth: .infinity, alignment: .trailing)
                        }
                    }
                    if let failure {
                        SchoolNotice(failure, tone: .red, symbol: "warning-circle").id("failure")
                    }
                    fact("Unterhaltung", attempt.subject)
                    if !attempt.recipients.isEmpty { fact("Empfänger", attempt.recipients) }
                    ViewThatFits(in: .vertical) {
                        messageText
                        ScrollView { messageText }
                    }
                    .frame(maxHeight: previewHeight)
                    .background(SchoolColor.sunken, in: RoundedRectangle(cornerRadius: SchoolRadius.small))
                    .overlay { RoundedRectangle(cornerRadius: SchoolRadius.small).strokeBorder(SchoolColor.border) }
                    Text("Eine gesendete Nachricht lässt sich nicht zurückholen.")
                        .font(SchoolFont.fieldHelp)
                        .foregroundStyle(SchoolColor.muted)
                    // No default keyboard action. Sending requires a deliberate confirmation.
                    SchoolButton(
                        sending ? "Sende …" : (failure == nil ? "Jetzt senden" : "Erneut senden"),
                        kind: .primary, action: confirm
                    )
                    .disabled(sending)
                    .hoverEffect(.highlight)
                    .frame(maxWidth: .infinity, alignment: .trailing)
                }
                .padding(.horizontal, 18)
                .padding(.top, 26)
                .padding(.bottom, 18)
                .frame(maxWidth: 520, alignment: .leading)
                .frame(maxWidth: .infinity)
            }
            .onGeometryChange(for: CGFloat.self) { $0.size.height } action: { height in
                previewHeight = max(120, height * 0.4)
            }
            .onChange(of: failure) { _, value in
                guard let value else { return }
                reader.scrollTo("failure", anchor: .center)
                UIAccessibility.post(notification: .announcement, argument: value)
            }
        }
        .privacySensitive()
        .interactiveDismissDisabled(sending)
        .presentationDetents([.medium, .large])
        .presentationBackground(SchoolColor.surface)
        .presentationCornerRadius(SchoolRadius.sheet)
    }

    private var heading: some View {
        Text("Nachricht senden?").font(SchoolFont.sheetTitle)
            .foregroundStyle(SchoolColor.ink)
            .accessibilityAddTraits(.isHeader)
    }

    private var messageText: some View {
        Text(verbatim: attempt.text)
            .font(SchoolFont.msgText)
            .foregroundStyle(SchoolColor.text)
            .fixedSize(horizontal: false, vertical: true)
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.horizontal, 14)
            .padding(.vertical, 12)
            .textSelection(.enabled)
    }

    private var cancelButton: some View {
        SchoolButton("Abbrechen", kind: .ghost, small: true, action: cancel)
            .disabled(sending)
            .hoverEffect(.highlight)
    }

    private func fact(_ label: String, _ value: String) -> some View {
        let stacked = typeSize >= .xxLarge
        let layout = stacked
            ? AnyLayout(VStackLayout(alignment: .leading, spacing: 4))
            : AnyLayout(HStackLayout(alignment: .firstTextBaseline, spacing: 8))
        return layout {
            Text(label).font(SchoolFont.fieldHelp).foregroundStyle(SchoolColor.muted)
                .frame(width: stacked ? nil : 104, alignment: .leading)
            Text(verbatim: value).font(SchoolFont.fieldLabel).foregroundStyle(SchoolColor.ink)
        }
        .accessibilityElement(children: .combine)
    }
}
