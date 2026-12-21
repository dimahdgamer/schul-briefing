import SwiftUI

struct SchoolCard<Content: View>: View {
    @Environment(\.displayScale) private var displayScale
    private let padded: Bool
    private let content: Content

    init(padded: Bool = true, @ViewBuilder content: () -> Content) {
        self.padded = padded
        self.content = content()
    }

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: SchoolRadius.card, style: .continuous)
        VStack(alignment: .leading, spacing: 0) { content }
            .padding(padded ? SchoolSpacing.cardPad : 0)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(SchoolColor.surface)
            .clipShape(shape)
            .overlay { shape.strokeBorder(SchoolColor.border, lineWidth: 1 / displayScale) }
    }
}

struct SchoolDivider: View {
    @Environment(\.displayScale) private var displayScale

    var body: some View {
        SchoolColor.border.frame(height: 1 / displayScale).accessibilityHidden(true)
    }
}

enum SchoolTone: String {
    case neutral, red, blue, green, yellow, violet

    var foreground: Color {
        switch self {
        case .neutral: return SchoolColor.muted
        case .red: return SchoolColor.red
        case .blue: return SchoolColor.blue
        case .green: return SchoolColor.green
        case .yellow: return SchoolColor.yellow
        case .violet: return SchoolColor.violet
        }
    }

    var background: Color {
        switch self {
        case .neutral: return SchoolColor.sunken
        case .red: return SchoolColor.redBg
        case .blue: return SchoolColor.blueBg
        case .green: return SchoolColor.greenBg
        case .yellow: return SchoolColor.yellowBg
        case .violet: return SchoolColor.violetBg
        }
    }
}

struct SchoolTag: View {
    let text: String
    let tone: SchoolTone
    let symbol: String?

    init(_ text: String, tone: SchoolTone = .neutral, symbol: String? = nil) {
        self.text = text
        self.tone = tone
        self.symbol = symbol
    }

    var body: some View {
        HStack(spacing: 5) {
            if let symbol {
                icon(symbol).resizable().frame(width: 12, height: 12)
            }
            Text(text)
                .font(SchoolFont.tag)
                .tracking(0.115)
                .fixedSize(horizontal: false, vertical: true)
        }
        .padding(.horizontal, 7)
        .padding(.vertical, 2)
        .frame(minHeight: 21)
        .foregroundStyle(tone.foreground)
        .background(tone.background, in: RoundedRectangle(cornerRadius: SchoolRadius.control))
    }
}

struct StateTag: View {
    let state: String

    var body: some View {
        if let entry = STATE_LABEL[state] {
            SchoolTag(entry.label, tone: SchoolTone(rawValue: entry.tone) ?? .neutral)
        }
    }
}

struct SchoolRow: View {
    @Environment(\.dynamicTypeSize) private var dynamicTypeSize
    let title: String
    var subtitle: String? = nil
    var symbol: String? = nil
    var aside: String? = nil
    var tone: SchoolTone = .neutral

    var body: some View {
        HStack(alignment: .top, spacing: SchoolSpacing.rowGap) {
            if let symbol {
                icon(symbol).resizable()
                    .frame(width: 20, height: 20)
                    .foregroundStyle(tone.foreground)
                    .frame(width: 34, height: 34)
                    .background(tone.background, in: RoundedRectangle(cornerRadius: SchoolRadius.control))
            }
            VStack(alignment: .leading, spacing: 2) {
                Text(title).font(SchoolFont.rowTitle).foregroundStyle(SchoolColor.ink)
                if let subtitle {
                    Text(subtitle).font(SchoolFont.rowSub).foregroundStyle(SchoolColor.muted)
                }
                if dynamicTypeSize.isAccessibilitySize { asideLabel }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            if !dynamicTypeSize.isAccessibilitySize { asideLabel }
        }
        .fixedSize(horizontal: false, vertical: true)
        .padding(.vertical, SchoolSpacing.rowPadV)
        .padding(.horizontal, SchoolSpacing.rowPadH)
        .contentShape(Rectangle())
        .hoverEffect(.highlight)
        .accessibilityElement(children: .combine)
    }

    @ViewBuilder private var asideLabel: some View {
        if let aside {
            Text(aside).font(SchoolFont.rowAside).foregroundStyle(SchoolColor.faint)
        }
    }
}
