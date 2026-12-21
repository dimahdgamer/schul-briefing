import SwiftUI

struct DayControls: View {
    @Environment(AppModel.self) private var model
    @Environment(\.dynamicTypeSize) private var size
    @Environment(\.displayScale) private var scale

    let tab: Route
    let eyebrow: String
    var demo = false
    var reset: String? = nil
    let previous: String
    let next: String
    let onStep: (Int) -> Void

    private var active: Bool {
        model.navigation.selected == tab && (model.navigation.paths[tab] ?? []).isEmpty
    }

    var body: some View {
        let layout = size.isAccessibilitySize
            ? AnyLayout(VStackLayout(alignment: .leading, spacing: 6))
            : AnyLayout(HStackLayout(spacing: 8))
        layout {
            ViewThatFits(in: .horizontal) {
                HStack(spacing: 8) { label; extras }.fixedSize()
                VStack(alignment: .leading, spacing: 4) {
                    label
                    ViewThatFits(in: .horizontal) {
                        HStack(spacing: 8) { extras }.fixedSize()
                        VStack(alignment: .leading, spacing: 6) { extras }
                    }
                }
            }
            .font(SchoolFont.eyebrow)
            .foregroundStyle(SchoolColor.muted)
            .frame(maxWidth: .infinity, alignment: .leading)
            HStack(spacing: 2) {
                arrow(false).keyboardShortcut(active ? KeyboardShortcut(.leftArrow, modifiers: []) : nil)
                arrow(true).keyboardShortcut(active ? KeyboardShortcut(.rightArrow, modifiers: []) : nil)
            }
        }
        .padding(.bottom, 4)
    }

    private var label: some View {
        Text(eyebrow).fixedSize(horizontal: false, vertical: true)
    }

    @ViewBuilder private var extras: some View {
        if demo { SchoolTag("Demo", tone: .yellow) }
        if let reset {
            Button { model.open(HashRoute(tab.key)) } label: {
                Text(reset).underline().foregroundStyle(SchoolColor.ink)
            }
            .buttonStyle(.plain)
            .hoverEffect()
        }
    }

    private func arrow(_ forward: Bool) -> some View {
        Button { onStep(forward ? 1 : -1) } label: {
            icon(forward ? "arrow-right" : "arrow-left")
                .resizable().frame(width: 20, height: 20)
                .foregroundStyle(SchoolColor.text)
                .frame(width: 40, height: 40)
                .background(SchoolColor.surface, in: RoundedRectangle(cornerRadius: SchoolRadius.header))
                .overlay {
                    RoundedRectangle(cornerRadius: SchoolRadius.header)
                        .strokeBorder(SchoolColor.borderStrong, lineWidth: 1 / scale)
                }
                .frame(width: 44, height: 44)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .hoverEffect()
        .accessibilityLabel(forward ? next : previous)
    }
}

struct CourseLink: View {
    @Environment(AppModel.self) private var model
    let tab: Route
    let action: () -> Void

    var body: some View {
        let active = model.navigation.selected == tab && (model.navigation.paths[tab] ?? []).isEmpty
        Button(action: action) {
            Text("+ Eigenen Unterricht eintragen").underline()
                .font(SchoolFont.linkButton).foregroundStyle(SchoolColor.muted)
                .frame(minHeight: 44)
        }
        .buttonStyle(.plain)
        .hoverEffect()
        .keyboardShortcut(active ? KeyboardShortcut("n", modifiers: .command) : nil)
    }
}

struct TimetableSwipe: ViewModifier {
    @Environment(\.accessibilityReduceMotion) private var reduced
    @GestureState private var offset: CGFloat = 0
    let step: (Int) -> Void

    func body(content: Content) -> some View {
        content
            .contentShape(Rectangle())
            .offset(x: reduced ? 0 : offset)
            .simultaneousGesture(
                DragGesture(minimumDistance: 24)
                    .updating($offset) { drag, state, _ in
                        guard abs(drag.translation.width) > 1.5 * abs(drag.translation.height) else { return }
                        state = min(max(drag.translation.width * 0.3, -54), 54)
                    }
                    .onEnded { drag in
                        let distance = drag.translation.width
                        guard abs(distance) > 1.5 * abs(drag.translation.height),
                              abs(distance) > 55 || abs(drag.predictedEndTranslation.width) > 120 else { return }
                        step(distance < 0 ? 1 : -1)
                    }
            )
    }
}

func timetablePathPart(_ value: String) throws -> String {
    let allowed = CharacterSet(charactersIn: "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_.~")
    guard !value.isEmpty, value != ".", value != "..",
          let encoded = value.addingPercentEncoding(withAllowedCharacters: allowed)
    else { throw URLError(.badURL) }
    return encoded
}
