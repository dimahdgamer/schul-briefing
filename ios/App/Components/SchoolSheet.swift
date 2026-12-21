import SwiftUI
import UIKit

struct SchoolSheet<Content: View>: View {
    @Environment(\.dismiss) private var dismiss
    @State private var busy = false
    @State private var message = ""
    @State private var height: CGFloat = 0
    private let title: String
    private let submitLabel: String
    private let compact: Bool
    private let submit: () async throws -> Void
    private let content: Content

    init(
        _ title: String, submitLabel: String = "Speichern", compact: Bool = false,
        submit: @escaping () async throws -> Void,
        @ViewBuilder content: () -> Content
    ) {
        self.title = title
        self.submitLabel = submitLabel
        self.compact = compact
        self.submit = submit
        self.content = content()
    }

    var body: some View {
        if compact { compactBody } else { form }
    }

    // A question with one answer. The sheet is only as high as its content.
    private var compactBody: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                heading
                content
                if !message.isEmpty { SchoolNotice(message, tone: .red) }
                VStack(spacing: 8) {
                    SchoolButton(submitLabel, kind: .primary, large: true, fullWidth: true, action: save)
                    SchoolButton("Abbrechen", large: true, fullWidth: true) { dismiss() }
                }
                .padding(.top, 6)
            }
            .disabled(busy)
            .padding(.horizontal, 22)
            .padding(.top, 28)
            .padding(.bottom, 14)
            .frame(maxWidth: 460, alignment: .leading)
            .frame(maxWidth: .infinity)
            .onGeometryChange(for: CGFloat.self) { $0.size.height } action: { height = $0 }
        }
        .scrollBounceBehavior(.basedOnSize)
        .onChange(of: message) { _, value in
            if !value.isEmpty { UIAccessibility.post(notification: .announcement, argument: value) }
        }
        .frame(idealWidth: 460, idealHeight: max(height, 240))
        .presentationDetents([.height(max(height, 240))])
        .presentationDragIndicator(.visible)
        .presentationBackground(SchoolColor.surface)
        .schoolFitted()
        .interactiveDismissDisabled(busy)
    }

    private var form: some View {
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
                    SchoolButton(submitLabel, kind: .primary, large: true, fullWidth: true, action: save)
                }
                .disabled(busy)
                .padding(.horizontal, 18)
                .padding(.top, 24)
                .padding(.bottom, 18)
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
