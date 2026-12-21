import SwiftUI
import UIKit

struct SchoolNotice: View {
    private let message: String
    private let tone: SchoolTone
    private let symbol: String?

    init(_ message: String, tone: SchoolTone = .neutral, symbol: String? = nil) {
        self.message = message
        self.tone = tone
        self.symbol = symbol
    }

    var body: some View {
        HStack(alignment: .top, spacing: 12) {
            if let symbol {
                icon(symbol).resizable().frame(width: 20, height: 20)
            }
            Text(message).font(SchoolFont.notice).fixedSize(horizontal: false, vertical: true)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.horizontal, SchoolSpacing.rowPadH)
        .padding(.vertical, SchoolSpacing.rowPadV)
        .foregroundStyle(tone == .neutral ? SchoolColor.text : tone.foreground)
        .background(tone.background, in: RoundedRectangle(cornerRadius: SchoolRadius.small))
    }
}

struct SchoolError: View {
    let message: String
    let retry: () -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            SchoolNotice(message, tone: .red, symbol: "warning-circle")
            SchoolButton("Erneut versuchen", symbol: "arrows-clockwise", action: retry)
        }
        .padding(.vertical, 40)
        .onAppear { UIAccessibility.post(notification: .announcement, argument: message) }
    }
}

struct SkeletonPage: View {
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var shining = false
    var rows: Int = 4

    var body: some View {
        VStack(alignment: .leading, spacing: SchoolSpacing.gap) {
            block(radius: SchoolRadius.small)
                .containerRelativeFrame(.horizontal) { width, _ in width * 0.6 }
                .frame(height: 44)
                .padding(.top, 4)
                .padding(.bottom, 8)
            ForEach(0..<rows, id: \.self) { _ in
                block(radius: SchoolRadius.card).frame(height: 64)
            }
        }
        .accessibilityHidden(true)
        .onAppear { shining = true }
        .animation(reduceMotion ? nil : .easeInOut(duration: 1.4).repeatForever(autoreverses: false),
                   value: shining)
    }

    private func block(radius: CGFloat) -> some View {
        SchoolColor.sunken
            .overlay {
                if !reduceMotion {
                    GeometryReader { frame in
                        LinearGradient(
                            colors: [SchoolColor.sunken, SchoolColor.surface2, SchoolColor.sunken],
                            startPoint: .leading, endPoint: .trailing
                        )
                        .offset(x: (shining ? 1 : -1) * frame.size.width)
                    }
                }
            }
            .clipShape(RoundedRectangle(cornerRadius: radius))
    }
}

struct SchoolToast: Identifiable {
    let id = UUID()
    let message: String
    let error: Bool

    init(_ message: String, error: Bool = false) {
        self.message = message
        self.error = error
    }
}

private struct SchoolToastModifier: ViewModifier {
    @Binding var toast: SchoolToast?
    let bottom: CGFloat
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    func body(content: Content) -> some View {
        content.overlay(alignment: .bottom) {
            ZStack {
                if let toast {
                    Text(toast.message)
                        .font(SchoolFont.toast)
                        .foregroundStyle(toast.error ? Color.white : SchoolColor.bg)
                        .fixedSize(horizontal: false, vertical: true)
                        .padding(.horizontal, 16)
                        .padding(.vertical, 12)
                        .frame(maxWidth: 420, alignment: .leading)
                        .background(toast.error ? SchoolColor.red : SchoolColor.ink,
                                    in: RoundedRectangle(cornerRadius: SchoolRadius.header))
                        .shadow(color: .black.opacity(0.14), radius: 14, y: 4)
                        .id(toast.id)
                        .transition(reduceMotion ? .opacity : .offset(y: 10).combined(with: .opacity))
                }
            }
            .allowsHitTesting(false)
            .padding(.horizontal, 16)
            .padding(.bottom, bottom)
            .animation(toast == nil ? SchoolMotion.toastOut : SchoolMotion.toastIn, value: toast?.id)
        }
        .task(id: toast?.id) {
            guard let item = toast else { return }
            UIAccessibility.post(notification: .announcement, argument: item.message)
            do { try await Task.sleep(for: .seconds(3)) } catch { return }
            if item.id == toast?.id { toast = nil }
        }
    }
}

extension View {
    func schoolToast(_ toast: Binding<SchoolToast?>, bottom: CGFloat = SchoolSpacing.navHeight + 16) -> some View {
        modifier(SchoolToastModifier(toast: toast, bottom: bottom))
    }
}
