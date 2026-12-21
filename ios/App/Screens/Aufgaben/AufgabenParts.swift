import SwiftUI

struct AufgabenBlock<Content: View>: View {
    private let title: String
    private let count: Int?
    private let content: Content

    init(_ title: String, count: Int? = nil, @ViewBuilder content: () -> Content) {
        self.title = title
        self.count = count
        self.content = content()
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(spacing: 10) {
                Text(title).font(SchoolFont.sectionTitle).foregroundStyle(SchoolColor.ink)
                Spacer(minLength: 0)
                if let count {
                    Text(String(count)).font(SchoolFont.sectionAside).foregroundStyle(SchoolColor.muted)
                }
            }
            .accessibilityElement(children: .combine)
            .accessibilityAddTraits(.isHeader)
            content
        }
    }
}

struct AufgabenRows<Item, Content: View>: View {
    let items: [Item]
    let row: (Item) -> Content

    init(_ items: [Item], @ViewBuilder row: @escaping (Item) -> Content) {
        self.items = items
        self.row = row
    }

    var body: some View {
        SchoolCard(padded: false) {
            ForEach(items.indices, id: \.self) { index in
                if index > 0 { SchoolDivider() }
                row(items[index])
            }
        }
    }
}

struct AufgabenEmpty: View {
    let title: String
    let text: String

    var body: some View {
        VStack(spacing: 5) {
            Text(title).font(SchoolFont.emptyTitle).foregroundStyle(SchoolColor.ink)
            Text(text).font(SchoolFont.empty).foregroundStyle(SchoolColor.muted)
        }
        .multilineTextAlignment(.center)
        .fixedSize(horizontal: false, vertical: true)
        .padding(.horizontal, 20).padding(.vertical, 28)
        .frame(maxWidth: .infinity)
        .overlay {
            RoundedRectangle(cornerRadius: SchoolRadius.card)
                .strokeBorder(SchoolColor.borderStrong, style: StrokeStyle(lineWidth: 1, dash: [3, 3]))
        }
        .accessibilityElement(children: .combine)
    }
}

struct AufgabenDisclosure<Content: View>: View {
    let title: String
    let count: Int?
    @Binding var open: Bool
    let content: Content

    init(_ title: String, count: Int? = nil, open: Binding<Bool>, @ViewBuilder content: () -> Content) {
        self.title = title
        self.count = count
        _open = open
        self.content = content()
    }

    var body: some View {
        SchoolCard(padded: false) {
            Button {
                open.toggle()
            } label: {
                HStack(spacing: 8) {
                    if count == nil { arrow }
                    Text(title).font(SchoolFont.groupSummary).foregroundStyle(SchoolColor.ink)
                        .multilineTextAlignment(.leading)
                    Spacer(minLength: 0)
                    if let count {
                        Text(String(count)).font(SchoolFont.groupMeta).foregroundStyle(SchoolColor.muted)
                        arrow
                    }
                }
                .padding(16).contentShape(Rectangle())
            }
            .buttonStyle(.pagerRow)
            .hoverEffect(.highlight)
            .accessibilityValue(open ? "ausgeklappt" : "eingeklappt")
            if open { content }
        }
    }

    private var arrow: some View {
        icon("caret-right").resizable().frame(width: 14, height: 14)
            .foregroundStyle(SchoolColor.muted).rotationEffect(.degrees(open ? 90 : 0))
    }
}

struct AufgabenSymbol: View {
    let name: String
    let tone: SchoolTone

    var body: some View {
        icon(name).resizable().frame(width: 18, height: 18)
            .foregroundStyle(tone.foreground)
            .frame(width: 34, height: 34)
            .background(tone.background, in: RoundedRectangle(cornerRadius: SchoolRadius.control))
    }
}

struct AufgabenTiles: View {
    @Environment(\.dynamicTypeSize) private var typeSize
    @Environment(\.schoolWidth) private var width
    var items: [(String, String, String)]

    var body: some View {
        let single = typeSize.isAccessibilitySize || width < 328 || (width < 400 && typeSize >= .xxLarge)
        let columns = Array(repeating: GridItem(.flexible(), spacing: 10, alignment: .top), count: single ? 1 : 2)
        LazyVGrid(columns: columns, spacing: 10) {
            ForEach(items.indices, id: \.self) { index in
                let item = items[index]
                SchoolCard(padded: false) {
                    VStack(alignment: .leading, spacing: 10) {
                        Text(item.0).font(SchoolFont.tileLabel)
                        Text(item.1).font(SchoolFont.tileValue).tracking(-1).foregroundStyle(SchoolColor.ink)
                        Text(item.2).font(SchoolFont.tileNote)
                    }
                    .foregroundStyle(SchoolColor.muted)
                    .padding(.vertical, 16).padding(.horizontal, 18)
                    .frame(maxWidth: .infinity, minHeight: SchoolSpacing.tileMinHeight, alignment: .leading)
                }
                .accessibilityElement(children: .combine)
            }
        }
    }
}

struct AufgabenEditButton: View {
    let perform: () -> Void
    var body: some View {
        SchoolButton("Bearbeiten", kind: .ghost, small: true, action: perform)
            .hoverEffect(.highlight)
    }
}

struct AufgabenHint: View {
    let text: String
    init(_ text: String) { self.text = text }
    var body: some View {
        Text(text).font(SchoolFont.body).foregroundStyle(SchoolColor.muted)
            .fixedSize(horizontal: false, vertical: true).lineSpacing(3)
    }
}
