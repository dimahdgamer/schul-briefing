import SwiftUI

// The inbox and the timeline use the same row geometry.
struct FeedHeading: View {
    @Environment(\.dynamicTypeSize) private var typeSize
    let title: String
    let aside: String?

    var body: some View {
        let layout = typeSize.isAccessibilitySize
            ? AnyLayout(VStackLayout(alignment: .leading, spacing: 4))
            : AnyLayout(HStackLayout(alignment: .center, spacing: 12))
        layout {
            Text(title)
                .font(SchoolFont.pageTitle)
                .foregroundStyle(SchoolColor.ink)
                .accessibilityAddTraits(.isHeader)
                .frame(maxWidth: .infinity, alignment: .leading)
            if let aside {
                Text(aside).font(SchoolFont.eyebrow).foregroundStyle(SchoolColor.muted)
            }
        }
        .fixedSize(horizontal: false, vertical: true)
        .padding(.vertical, 4)
    }
}

struct FeedRow<Trailing: View>: View {
    @Environment(\.dynamicTypeSize) private var typeSize
    let title: String
    let symbol: String
    let tone: SchoolTone
    var unread = false
    var unseen = false
    var subtitle: String = ""
    var detail: String = ""
    var deadline: String?
    @ViewBuilder let trailing: () -> Trailing

    var body: some View {
        HStack(alignment: .top, spacing: SchoolSpacing.rowGap) {
            icon(symbol).resizable()
                .frame(width: 20, height: 20)
                .foregroundStyle(tone.foreground)
                .frame(width: 34, height: 34)
                .background(tone.background, in: RoundedRectangle(cornerRadius: SchoolRadius.control))
            VStack(alignment: .leading, spacing: 3) {
                HStack(alignment: .firstTextBaseline, spacing: 8) {
                    if unread {
                        Circle().fill(SchoolColor.blue).frame(width: 8, height: 8)
                            .accessibilityHidden(true)
                    }
                    Text(title).font(SchoolFont.rowTitle).foregroundStyle(SchoolColor.ink)
                    if unseen {
                        Circle().fill(SchoolColor.red).frame(width: 7, height: 7)
                            .accessibilityHidden(true)
                    }
                }
                if !subtitle.isEmpty {
                    Text(subtitle).font(SchoolFont.rowSub).foregroundStyle(SchoolColor.muted)
                }
                if let deadline { SchoolTag(deadline, tone: .yellow) }
                if !detail.isEmpty {
                    Text(detail).font(SchoolFont.rowText).foregroundStyle(SchoolColor.text)
                        .padding(.top, 2)
                }
                if typeSize.isAccessibilitySize { trailing() }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            if !typeSize.isAccessibilitySize { trailing().fixedSize(horizontal: true, vertical: false) }
        }
        .fixedSize(horizontal: false, vertical: true)
        .padding(.horizontal, SchoolSpacing.rowPadH)
        .padding(.vertical, SchoolSpacing.rowPadV)
        .contentShape(Rectangle())
        .accessibilityElement(children: .combine)
        .accessibilityValue(unread ? "ungelesen" : (unseen ? "neu" : ""))
    }
}
