import SwiftUI

struct AppShell: View {
    @Environment(AppModel.self) private var model
    @Environment(\.horizontalSizeClass) private var sizeClass
    @Environment(\.scenePhase) private var phase
    @State private var visibility = NavigationSplitViewVisibility.all

    var body: some View {
        @Bindable var state = model
        let regular = sizeClass == .regular
        Group {
            if regular {
                NavigationSplitView(columnVisibility: $visibility) {
                    SchoolSidebar()
                        .navigationSplitViewColumnWidth(248)
                } detail: {
                    SchoolStack(tab: model.navigation.selected, regular: true)
                        .id(model.navigation.selected)
                }
                .navigationSplitViewStyle(.balanced)
            } else {
                VStack(spacing: 0) {
                    TabView(selection: Binding(
                        get: { model.navigation.selected },
                        set: { model.navigation.selected = $0 }
                    )) {
                        ForEach(model.tabs, id: \.self) { tab in
                            SchoolStack(tab: tab, regular: false)
                                .toolbar(.hidden, for: .tabBar)
                                .tag(tab)
                        }
                    }
                    SchoolTabBar()
                }
            }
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

private struct SchoolSidebar: View {
    @Environment(AppModel.self) private var model

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 5) {
                Button { model.open(HashRoute("heute")) } label: {
                    SchoolLogo(size: 30).frame(width: 46, height: 44)
                }
                .buttonStyle(.plain)
                .hoverEffect(.highlight)
                .accessibilityLabel("Schule, zur Startseite")
                .padding(.bottom, 16)
                ForEach(model.tabs, id: \.self) { tab in link(tab) }
                SchoolDivider().padding(12)
                link(.verlauf)
                link(.einstellungen)
            }
            .padding(16)
        }
        .background(SchoolColor.bg)
        .accessibilityLabel("Navigation")
    }

    private func link(_ route: Route) -> some View {
        let active = model.navigation.visibleRoute == route
        return Button {
            if model.tabs.contains(route) {
                model.navigation.select(route)
            } else {
                model.open(HashRoute(route.key))
            }
        } label: {
            HStack(spacing: 12) {
                icon(route.symbol).resizable().frame(width: 20, height: 20)
                Text(route.title).font(SchoolFont.rowTitle)
                Spacer(minLength: 0)
                if route == .verlauf, model.badge > 0 {
                    Text(String(model.badge)).font(SchoolFont.tabCount).foregroundStyle(SchoolColor.amber)
                }
            }
            .foregroundStyle(active ? SchoolColor.ink : SchoolColor.muted)
            .padding(.horizontal, 12).padding(.vertical, 6)
            .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
            .background(active ? SchoolColor.surface : Color.clear,
                        in: RoundedRectangle(cornerRadius: SchoolRadius.header))
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .hoverEffect(.highlight)
        .accessibilityAddTraits(active ? .isSelected : [])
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
                if !regular { TopBar() }
                SchoolPage(route: model.navigation.root(tab))
            }
            .background(SchoolColor.bg)
            .toolbar(regular ? .automatic : .hidden, for: .navigationBar)
            .navigationBarTitleDisplayMode(.inline)
            .navigationDestination(for: HashRoute.self) { target in
                SchoolPage(route: target)
                    .toolbar(.visible, for: .navigationBar)
                    .navigationBarTitleDisplayMode(.inline)
                    .toolbar {
                        if !regular {
                            ToolbarItem(placement: .topBarTrailing) { HeaderActions(current: target.route) }
                        }
                    }
            }
        }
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
                            .frame(maxWidth: route.route == .moodle && frame.size.width >= 1100
                                   ? .infinity : SchoolSpacing.maxContentWidth, alignment: .leading)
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
            .environment(\.schoolWidth, route.route == .woche ? frame.frame(in: .global).maxX : frame.size.width)
        }
        .background(SchoolColor.bg)
        .toolbar(.hidden, for: .tabBar)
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

    var body: some View {
        HStack(spacing: 8) {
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
            Spacer()
            HeaderActions(current: nil)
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
