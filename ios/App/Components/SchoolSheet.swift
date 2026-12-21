import SwiftUI
import UIKit

struct SchoolSheet<Content: View>: View {
    @Environment(\.dismiss) private var dismiss
    @State private var busy = false
    @State private var message = ""
    private let title: String
    private let submitLabel: String
    private let submit: () async throws -> Void
    private let content: Content

    init(
        _ title: String, submitLabel: String = "Speichern",
        submit: @escaping () async throws -> Void,
        @ViewBuilder content: () -> Content
    ) {
        self.title = title
        self.submitLabel = submitLabel
        self.submit = submit
        self.content = content()
    }

    var body: some View {
        ScrollViewReader { reader in
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    ViewThatFits(in: .horizontal) {
                        HStack(spacing: 12) {
                            heading.fixedSize()
                            Spacer(minLength: 0)
                            cancel.fixedSize()
                        }
                        VStack(alignment: .leading, spacing: 6) {
                            heading
                            cancel.frame(maxWidth: .infinity, alignment: .trailing)
                        }
                    }
                    .id("header")
                    if !message.isEmpty {
                        SchoolNotice(message, tone: .red)
                    }
                    content
                    SchoolButton(submitLabel, kind: .primary, action: save)
                        .frame(maxWidth: .infinity, alignment: .trailing)
                }
                .disabled(busy)
                .padding(18)
                .frame(maxWidth: 520, alignment: .leading)
                .frame(maxWidth: .infinity)
            }
            .scrollDismissesKeyboard(.interactively)
            .onChange(of: message) { _, value in
                guard !value.isEmpty else { return }
                reader.scrollTo("header", anchor: .top)
                UIAccessibility.post(notification: .announcement, argument: value)
            }
        }
        .presentationDetents([.medium, .large])
        .presentationBackground(SchoolColor.surface)
        .presentationCornerRadius(SchoolRadius.sheet)
        .schoolForm()
        .interactiveDismissDisabled(busy)
    }

    private var heading: some View {
        Text(title)
            .font(SchoolFont.sheetTitle)
            .foregroundStyle(SchoolColor.ink)
            .fixedSize(horizontal: false, vertical: true)
            .accessibilityAddTraits(.isHeader)
    }

    private var cancel: some View {
        SchoolButton("Abbrechen", kind: .ghost, small: true) { dismiss() }
    }

    private func save() {
        guard !busy else { return }
        busy = true
        message = ""
        Task { @MainActor in
            defer { busy = false }
            do {
                try await submit()
                dismiss()
            } catch is CancellationError {
                return
            } catch {
                message = error.localizedDescription.isEmpty ? "Das hat nicht geklappt." : error.localizedDescription
            }
        }
    }
}
