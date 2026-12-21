import SwiftUI

struct AppShell: View {
    @Environment(AppModel.self) private var model
    @Environment(\.horizontalSizeClass) private var sizeClass
    @Environment(\.scenePhase) private var phase
    @State private var collapsed = SharedStore.shared.prefs.sidebarCollapsed
    @State private var visited: Set<Route> = []

    var body: some View {
        @Bindable var state = model
        let regular = sizeClass == .regular
        Group {
            if regular { wideLayout } else { phoneLayout }
        }
        .background(SchoolColor.bg)
        .background { shortcuts }
        .schoolToast($state.toast, bottom: regular ? 16 : SchoolSpacing.navHeight + 16)
        .sheet(item: $state.presentation) { value in
            SchoolDocumentViewer(content: value).schoolForm()
        }
        .task(id: model.navigation.overviewPath) { await model.loadOverview() }
        .onChange(of: model.navigation.reload) { _, _ in
            Task { await model.refresh() }
        }
        .task(id: phase) {
            guard phase == .active else { return }
            while !Task.isCancelled {
                let now = Date()
                let nextMinute = 60 - now.timeIntervalSince1970.truncatingRemainder(dividingBy: 60)
                do { try await Task.sleep(for: .seconds(nextMinute + 0.1)) }
                catch { return }
                if isoDate(now) != todayIso() {
                    await model.refresh()
                } else {
                    await LessonActivityManager.shared.refreshFromCache(allowStart: true)
                }
            }
        }
    }

    // The system tab bar has the Liquid Glass design on iOS 26 and later.
    private var phoneLayout: some View {
        TabView(selection: Binding(
            get: { model.navigation.selected },
            set: { model.navigation.select($0) }
        )) {
            ForEach(model.tabs, id: \.self) { tab in
                SchoolStack(tab: tab, regular: false)
                    .tint(SchoolColor.ink)
                    .tabItem {
                        Label { Text(tab.title) } icon: { TabSymbol.image(tab.symbol) }
                    }
                    .tag(tab)
            }
        }
        .tint(SchoolColor.tab)
    }

    // Each page stays in memory after the first visit. A change of the page is then immediate.
    private var wideLayout: some View {
        let selected = model.navigation.selected
        return HStack(spacing: 0) {
            SchoolSidebar(collapsed: $collapsed)
            ZStack {
                ForEach(model.tabs.filter { $0 == selected || visited.contains($0) }, id: \.self) { tab in
                    SchoolStack(tab: tab, regular: true)
                        .opacity(tab == selected ? 1 : 0)
                        .allowsHitTesting(tab == selected)
                        .accessibilityHidden(tab != selected)
                        .zIndex(tab == selected ? 1 : 0)
                }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
        }
        .onChange(of: selected, initial: true) { _, tab in visited.insert(tab) }
    }

    private var shortcuts: some View {
        ZStack {
            ForEach(Array(model.tabs.enumerated()), id: \.offset) { index, tab in
                Button(tab.title) { model.navigation.select(tab) }
                    .keyboardShortcut(KeyEquivalent(Character(String(index + 1))), modifiers: .command)
            }
            Button("Neu laden") { Task { await model.refresh() } }.keyboardShortcut("r")
            Button("Einstellungen") { model.open(HashRoute("einstellungen")) }.keyboardShortcut(",")
        }
        .frame(width: 0, height: 0)
        .opacity(0)
        .allowsHitTesting(false)
        .accessibilityHidden(true)
    }
}

// A tab item ignores a frame on its image. Draw the vector icon at the correct size.
@MainActor
private enum TabSymbol {
    private static var images: [String: UIImage] = [:]

    static func image(_ name: String) -> Image {
        if let ready = images[name] { return Image(uiImage: ready) }
        let size = CGSize(width: 25, height: 25)
        let drawn = UIGraphicsImageRenderer(size: size).image { _ in
            UIImage(named: name)?.draw(in: CGRect(origin: .zero, size: size))
        }.withRenderingMode(.alwaysTemplate)
        images[name] = drawn
        return Image(uiImage: drawn)
    }
}

private struct SchoolStack: View {
    @Environment(AppModel.self) private var model
    let tab: Route
    let regular: Bool

    var body: some View {
        NavigationStack(path: Binding(
            get: { model.navigation.paths[tab] ?? [] },
            set: { model.navigation.paths[tab] = $0 }
        )) {
            VStack(spacing: 0) {
                if regular { StatusCover() } else { TopBar() }
                SchoolPage(route: model.navigation.root(tab))
            }
            .background(SchoolColor.bg)
            .background { SwipeBack() }
            .toolbar(.hidden, for: .navigationBar)
            .navigationDestination(for: HashRoute.self) { target in
                VStack(spacing: 0) {
                    TopBar(current: target.route, back: true, actions: !regular)
                    SchoolPage(route: target)
                }
                .background(SchoolColor.bg)
                .background { SwipeBack() }
                .toolbar(.hidden, for: .navigationBar)
            }
        }
    }
}

// Keep the scrolled content away from the status bar on the iPad.
private struct StatusCover: View {
    var body: some View {
        Color.clear.frame(height: 12).background(SchoolColor.bg).accessibilityHidden(true)
    }
}

private struct SchoolPage: View {
    @Environment(AppModel.self) private var model
    let route: HashRoute

    var body: some View {
        GeometryReader { frame in
            Group {
                if route.route == .post {
                    VStack(alignment: .leading, spacing: 0) {
                        if model.offline { SchoolTag("Offline", tone: .yellow).padding(.horizontal) }
                        PostScreen(route: route)
                    }
                } else {
                    ScrollViewReader { reader in
                        ScrollView {
                            VStack(alignment: .leading, spacing: SchoolSpacing.sectionGap) {
                                if model.offline { SchoolTag("Offline", tone: .yellow) }
                                content
                            }
                            .frame(maxWidth: contentWidth(frame.size.width), alignment: .leading)
                            .padding(.horizontal, SchoolSpacing.pagePad)
                            .padding(.top, SchoolSpacing.pageTop)
                            .padding(.bottom, SchoolSpacing.pageBottomExtra)
                            .frame(maxWidth: .infinity)
                            .environment(\.schoolScroll, reader)
                        }
                        .refreshable { await model.refresh() }
                    }
                }
            }
            .environment(\.schoolWidth, frame.size.width)
        }
        .background(SchoolColor.bg)
    }

    private func contentWidth(_ available: CGFloat) -> CGFloat {
        switch route.route {
        case .moodle where available >= 1100: return .infinity
        case .woche: return SchoolSpacing.maxWeekWidth
        default: return SchoolSpacing.maxContentWidth
        }
    }

    @ViewBuilder private var content: some View {
        switch route.route ?? .heute {
        case .heute: HeuteScreen(route: route)
        case .woche: WocheScreen(route: route)
        case .aufgaben: AufgabenScreen(route: route)
        case .moodle: MoodleScreen(route: route)
        case .verlauf: VerlaufScreen()
        case .einstellungen: EinstellungenScreen()
        case .login, .post: EmptyView()
        }
    }
}

private struct TopBar: View {
    @Environment(AppModel.self) private var model
    @Environment(\.dismiss) private var dismiss
    var current: Route? = nil
    var back = false
    var actions = true

    var body: some View {
        HStack(spacing: 8) {
            if back {
                Button { dismiss() } label: {
                    icon("arrow-left").resizable()
                        .frame(width: 21, height: 21)
                        .foregroundStyle(SchoolColor.ink)
                        .frame(width: 44, height: 44, alignment: .leading)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .hoverEffect(.highlight)
                .keyboardShortcut("[", modifiers: .command)
                .accessibilityLabel("Zurück")
                .accessibilityIdentifier("back")
            } else {
                Button {
                    model.open(HashRoute("heute"))
                } label: {
                    SchoolLogo(size: 30)
                        .frame(width: 44, height: 44, alignment: .leading)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .hoverEffect(.highlight)
                .accessibilityLabel("Schule, zur Startseite")
            }
            Spacer()
            if actions { HeaderActions(current: current) }
        }
        .padding(.leading, SchoolSpacing.pagePad)
        .padding(.trailing, 10)
        .frame(minHeight: SchoolSpacing.topBarHeight)
        .background(SchoolColor.bg)
    }
}

private struct HeaderActions: View {
    @Environment(AppModel.self) private var model
    let current: Route?

    var body: some View {
        HStack(spacing: 4) {
            headerButton(.verlauf, count: model.badge)
            headerButton(.einstellungen)
        }
    }

    private func headerButton(_ target: Route, count: Int = 0) -> some View {
        Button {
            model.open(HashRoute(target.key))
        } label: {
            icon(target.symbol).resizable()
                .frame(width: 21, height: 21)
                .foregroundStyle(SchoolColor.ink)
                .frame(width: 44, height: 44)
                .background(current == target ? SchoolColor.sunken : Color.clear,
                            in: RoundedRectangle(cornerRadius: SchoolRadius.header))
                .overlay(alignment: .topTrailing) {
                    if count > 0 {
                        Circle().fill(SchoolColor.amber).frame(width: 8, height: 8)
                            .padding(7)
                    }
                }
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .hoverEffect(.highlight)
        .accessibilityLabel(target.title)
        .accessibilityValue(count == 0 ? "" : String(count))
    }
}
