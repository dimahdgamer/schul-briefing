import SwiftUI

// The iPad navigation. The small version keeps the icons, so the user can always change the page.
struct SchoolSidebar: View {
    @Environment(AppModel.self) private var model
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Binding var collapsed: Bool

    static let wide: CGFloat = 248
    static let narrow: CGFloat = 76

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 5) {
                head.padding(.bottom, 16)
                ForEach(model.tabs, id: \.self) { tab in link(tab) }
                SchoolDivider().padding(.vertical, 12)
                link(.verlauf)
                link(.einstellungen)
            }
            .padding(16)
        }
        .scrollBounceBehavior(.basedOnSize)
        .frame(width: collapsed ? Self.narrow : Self.wide)
        .background(SchoolColor.bg)
        .overlay(alignment: .trailing) {
            SchoolColor.border.frame(width: 0.5).ignoresSafeArea().accessibilityHidden(true)
        }
        .accessibilityElement(children: .contain)
        .accessibilityLabel("Navigation")
    }

    private var head: some View {
        HStack(spacing: 0) {
            if !collapsed {
                Button { model.open(HashRoute("heute")) } label: {
                    SchoolLogo(size: 30).frame(width: 44, height: 44)
                }
                .buttonStyle(.plain)
                .hoverEffect(.highlight)
                .accessibilityLabel("Schule, zur Startseite")
                Spacer(minLength: 0)
            }
            Button {
                withAnimation(reduceMotion ? nil : .smooth(duration: 0.28)) { collapsed.toggle() }
                model.prefs.sidebarCollapsed = collapsed
            } label: {
                icon("sidebar-simple").resizable().frame(width: 20, height: 20)
                    .foregroundStyle(SchoolColor.muted)
                    .frame(width: 44, height: 44)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .hoverEffect(.highlight)
            .accessibilityLabel(collapsed ? "Menü ausklappen" : "Menü einklappen")
            .accessibilityIdentifier("sidebar-toggle")
        }
    }

    private func link(_ route: Route) -> some View {
        let active = model.navigation.visibleRoute == route
        let count = route == .verlauf ? model.badge : 0
        return Button {
            if model.tabs.contains(route) {
                model.navigation.select(route)
            } else {
                model.open(HashRoute(route.key))
            }
        } label: {
            HStack(spacing: 12) {
                icon(route.symbol).resizable().frame(width: 20, height: 20)
                    .overlay(alignment: .topTrailing) {
                        if collapsed && count > 0 {
                            Circle().fill(SchoolColor.amber).frame(width: 8, height: 8).offset(x: 3, y: -3)
                        }
                    }
                if !collapsed {
                    Text(route.title).font(SchoolFont.rowTitle).lineLimit(1).fixedSize()
                    Spacer(minLength: 0)
                    if count > 0 {
                        Text(String(count)).font(SchoolFont.tabCount).foregroundStyle(SchoolColor.amber)
                    }
                }
            }
            .foregroundStyle(active ? SchoolColor.ink : SchoolColor.muted)
            .padding(.horizontal, 12)
            .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
            .background(active ? SchoolColor.surface2 : Color.clear,
                        in: RoundedRectangle(cornerRadius: SchoolRadius.header))
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .hoverEffect(.highlight)
        .accessibilityLabel(route.title)
        .accessibilityValue(count == 0 ? "" : String(count))
        .accessibilityAddTraits(active ? .isSelected : [])
    }
}
