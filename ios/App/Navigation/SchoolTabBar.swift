import SwiftUI

struct SchoolTabBar: View {
    @Environment(AppModel.self) private var model
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.dynamicTypeSize) private var textSize

    var body: some View {
        VStack(spacing: 0) {
            SchoolDivider()
            if textSize.isAccessibilitySize {
                ScrollViewReader { reader in
                    ScrollView(.horizontal, showsIndicators: false) {
                        tabs
                    }
                    .onChange(of: model.navigation.selected, initial: true) { _, selected in
                        reader.scrollTo(selected, anchor: .center)
                    }
                }
                .fixedSize(horizontal: false, vertical: true)
            } else {
                tabs
            }
        }
        .background(SchoolColor.surface)
        .accessibilityElement(children: .contain)
        .accessibilityLabel("Navigation")
    }

    private var tabs: some View {
        HStack(spacing: 0) {
            ForEach(model.tabs, id: \.self) { tab in
                item(tab)
                    .id(tab)
            }
        }
        .frame(maxWidth: SchoolSpacing.maxContentWidth)
        .frame(maxWidth: .infinity)
    }

    private func item(_ tab: Route) -> some View {
        let active = model.navigation.selected == tab
        return Button {
            model.navigation.select(tab)
        } label: {
            VStack(spacing: 3) {
                icon(tab.symbol).resizable()
                    .frame(width: 23, height: 23)
                Text(tab.title)
                    .font(SchoolFont.tab)
                    .lineLimit(1)
                    .minimumScaleFactor(0.7)
            }
            .padding(.horizontal, textSize.isAccessibilitySize ? 16 : 2)
            .padding(.vertical, 9)
            .frame(maxWidth: .infinity, minHeight: SchoolSpacing.navHeight)
            .foregroundStyle(active ? SchoolColor.ink : SchoolColor.faint)
            .overlay(alignment: .top) {
                Capsule().fill(SchoolColor.amber)
                    .frame(width: 28, height: 3)
                    .scaleEffect(x: active || reduceMotion ? 1 : 0, y: 1)
                    .opacity(active ? 1 : 0)
                    .animation(reduceMotion ? .easeOut(duration: 0.15) : SchoolMotion.tabIndicator, value: active)
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .hoverEffect(.highlight)
        .accessibilityLabel(tab.title)
        .accessibilityAddTraits(active ? .isSelected : [])
    }
}
