import SwiftUI

struct SchoolButton: View {
    enum Kind { case standard, primary, ghost }

    @Environment(\.schoolPager) private var pager
    private let title: String
    private let kind: Kind
    private let symbol: String?
    private let small: Bool
    private let large: Bool
    private let fullWidth: Bool
    private let action: () -> Void

    init(
        _ title: String, kind: Kind = .standard, symbol: String? = nil,
        small: Bool = false, large: Bool = false, fullWidth: Bool = false,
        action: @escaping () -> Void
    ) {
        self.title = title
        self.kind = kind
        self.symbol = symbol
        self.small = small
        self.large = large
        self.fullWidth = fullWidth
        self.action = action
    }

    var body: some View {
        Button {
            if pager?.blocksTaps != true { action() }
        } label: {
            HStack(spacing: 8) {
                if let symbol {
                    icon(symbol).resizable().frame(width: 16, height: 16)
                }
                Text(title)
                    .font(small ? SchoolFont.buttonSmall : SchoolFont.button)
                    .multilineTextAlignment(.center)
                    .fixedSize(horizontal: false, vertical: true)
            }
            .padding(.horizontal, small ? 12 : 16)
            .padding(.vertical, 6)
            .frame(maxWidth: fullWidth ? .infinity : nil, minHeight: large ? 46 : (small ? 34 : 42))
        }
        .buttonStyle(SchoolButtonStyle(kind: kind))
        .hoverEffect(.highlight)
    }
}

private struct SchoolButtonStyle: ButtonStyle {
    @Environment(\.isEnabled) private var enabled
    @Environment(\.displayScale) private var displayScale
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    let kind: SchoolButton.Kind

    func makeBody(configuration: Configuration) -> some View {
        let shape = RoundedRectangle(cornerRadius: SchoolRadius.control)
        let pressed = configuration.isPressed
        let fill: Color = kind == .primary
            ? (pressed ? SchoolColor.primaryHover : SchoolColor.primary)
            : (kind == .standard ? SchoolColor.surface : .clear)
        return configuration.label
            .foregroundStyle(kind == .primary ? SchoolColor.onPrimary : SchoolColor.ink)
            .background(fill, in: shape)
            .overlay {
                if kind == .standard {
                    shape.strokeBorder(SchoolColor.borderStrong, lineWidth: 1 / displayScale)
                }
            }
            .contentShape(shape)
            .scaleEffect(pressed && !reduceMotion ? 0.98 : 1)
            .opacity(enabled ? (pressed && reduceMotion ? 0.8 : 1) : 0.5)
            .animation(reduceMotion ? .easeOut(duration: 0.12) : SchoolMotion.press, value: pressed)
    }
}

private struct SchoolInputStyle: ViewModifier {
    @Environment(\.displayScale) private var displayScale
    let focused: Bool
    let invalid: Bool

    func body(content: Content) -> some View {
        let shape = RoundedRectangle(cornerRadius: SchoolRadius.control)
        content
            .font(SchoolFont.inputLarge)
            .foregroundStyle(SchoolColor.ink)
            .tint(SchoolColor.ink)
            .padding(.leading, 12)
            .frame(minHeight: 46)
            .background(SchoolColor.surface, in: shape)
            .overlay { shape.strokeBorder(SchoolColor.borderStrong, lineWidth: 1 / displayScale) }
            .overlay {
                if focused || invalid {
                    shape.inset(by: invalid ? -3 : -2)
                        .stroke(invalid ? SchoolColor.red : SchoolColor.blue, lineWidth: 2)
                        .allowsHitTesting(false)
                }
            }
    }
}

extension View {
    func schoolInput(focused: Bool, invalid: Bool = false) -> some View {
        modifier(SchoolInputStyle(focused: focused, invalid: invalid))
    }
}
