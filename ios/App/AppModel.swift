import Foundation
import Observation
import WidgetKit

@MainActor
@Observable
final class AppModel {
    static let shared = AppModel()

    enum Phase: Equatable {
        case booting, signedOut, signedIn, failed(String)
    }

    private(set) var phase: Phase = .booting
    private(set) var me: Me?
    private(set) var badge = 0
    private(set) var offline = false
    private(set) var overview: OverviewDto?
    private(set) var overviewError: String?
    private(set) var widgetReadAt: Date?
    private(set) var refreshRevision = 0
    var navigation = AppNavigation() {
        didSet { showRemembered() }
    }
    var theme: ThemeMode {
        didSet { store.prefs.theme = theme }
    }
    var toast: SchoolToast?
    var presentation: SchoolPresentation?
    @ObservationIgnored var postDrafts: [String: ReplyDraft] = [:]
    @ObservationIgnored var moodleForms: [String: MoodleAssignForm] = [:]
    private let store: SharedStore
    private var pending: HashRoute?
    private var lastBackground: Date?
    private var requestID = UUID()
    private var restoring = false
    private var shownPath = ""
    private var activeRevision = ""
    private var badgeRevision = 0
    // The days that this session loaded. A change of the day is then immediate.
    @ObservationIgnored private var days: [String: OverviewDto] = [:]
    @ObservationIgnored private var widgetReload: Task<Void, Never>?
    @ObservationIgnored private var noticeCheck: Task<Void, Never>?
    @ObservationIgnored private(set) lazy var api = Api(store: store) { [weak self] event in
        self?.handle(event)
    }

    init(store: SharedStore = .shared) {
        self.store = store
        widgetReadAt = store.widgetReadAt
        theme = store.prefs.theme
        Attachment.clear()
    }

    var serverAddress: String { store.server }
    var groupName: String? { store.group?.identifier }
    var prefs: LocalPrefs { store.prefs }
    var isOwner: Bool { me?.isOwner == true }
    var tabs: [Route] { AppNavigation.tabs(isOwner: isOwner) }

    func start() async {
        guard !restoring, phase != .signedIn else { return }
        restoring = true
        defer { restoring = false }
        phase = .booting
        do {
            let identity = try await api.restore()
            if identity.authenticated { authenticate(identity) }
            else { signedOut() }
        } catch is CancellationError {
            if phase == .booting { signedOut() }
        } catch {
            if phase == .booting { phase = .failed(error.localizedDescription) }
        }
    }

    func login(password: String, server: String) async throws {
        guard phase == .signedOut else { throw CancellationError() }
        offline = false
        let identity = try await api.login(password: password, server: server)
        authenticate(identity)
    }

    func logout() async {
        pending = nil
        await api.logout()
    }

    private func authenticate(_ identity: Me) {
        me = identity
        activeRevision = store.accountRevision
        navigation = AppNavigation()
        phase = .signedIn
        Shortcuts.update(isOwner: identity.isOwner)
        if let pending {
            self.pending = nil
            open(pending)
        }
        WidgetCenter.shared.reloadAllTimelines()
        Task {
            #if DEBUG
            guard !DemoStart.active else { return }
            #endif
            if prefs.notices, await NoticeCenter.shared.permission() == .unknown {
                _ = await NoticeCenter.shared.requestPermission()
            }
            checkNoticesSoon()
        }
    }

    private func handle(_ event: ApiEvent) {
        switch event {
        case .offline(let value): offline = value
        case .unauthorized: signedOut()
        case .overviewStored: reloadWidgetsSoon()
        }
    }

    // Swipes and prefetches store many days in a short time. Reload the widgets one time after that.
    private func reloadWidgetsSoon() {
        guard widgetReload == nil else { return }
        widgetReload = Task { [weak self] in
            try? await Task.sleep(for: .seconds(3))
            guard !Task.isCancelled else { return }
            self?.widgetReload = nil
            WidgetCenter.shared.reloadAllTimelines()
            await LessonActivityManager.shared.refreshFromCache(allowStart: false)
        }
    }

    private func remember(_ path: String, _ value: OverviewDto) {
        if days.count > 40 { days.removeAll() }
        days[path] = value
    }

    private func remembered(_ path: String) -> OverviewDto? {
        guard let value = days[path], value.today == todayIso() else { return nil }
        return value
    }

    // Replace the day together with the route. The loading view does not appear between two days.
    private func showRemembered() {
        let path = navigation.overviewPath
        guard phase == .signedIn, path != shownPath, let value = remembered(path) else { return }
        shownPath = path
        requestID = UUID()
        overviewError = nil
        overview = value
    }

    // Get the adjacent days from the disk first, then from the server when they are old.
    func prefetchDays(_ dates: [String]) async {
        let paths = dates.filter { parseDate($0) != nil }.map { "/overview?date=" + $0 }
        for path in paths where remembered(path) == nil {
            if let stored: OverviewDto = await api.cached(path), stored.today == todayIso() { remember(path, stored) }
        }
        do { try await Task.sleep(for: .milliseconds(700)) } catch { return }
        for path in paths {
            guard !Task.isCancelled, !offline, phase == .signedIn else { return }
            if let stored = await api.cachedAt(path), Date().timeIntervalSince(stored) < 120, remembered(path) != nil { continue }
            let revision = activeRevision
            if let fresh: OverviewDto = try? await api.get(path), revision == activeRevision { remember(path, fresh) }
        }
    }

    private func signedOut() {
        requestID = UUID()
        phase = .signedOut
        me = nil
        activeRevision = ""
        clearBadge()
        offline = false
        widgetReadAt = nil
        overview = nil
        overviewError = nil
        shownPath = ""
        days.removeAll()
        widgetReload?.cancel()
        widgetReload = nil
        navigation = AppNavigation()
        toast = nil
        presentation = nil
        postDrafts.removeAll()
        moodleForms.removeAll()
        Attachment.clear()
        Shortcuts.clear()
        BackgroundRefresh.cancel()
        WidgetCenter.shared.reloadAllTimelines()
        noticeCheck?.cancel()
        noticeCheck = nil
        Task {
            await LessonActivityManager.shared.stop()
            await NoticeCenter.shared.clearAll()
        }
    }

    // Plan the reminders again after a change. The delay joins many changes into one check.
    func checkNoticesSoon() {
        noticeCheck?.cancel()
        noticeCheck = Task { [api] in
            do { try await Task.sleep(for: .seconds(3)) } catch { return }
            await NoticeCenter.shared.check(api, show: false)
        }
    }

    func open(_ route: HashRoute) {
        guard phase == .signedIn else { pending = route; return }
        navigation.open(route, isOwner: isOwner)
    }

    func clearBadge() {
        badgeRevision &+= 1
        badge = 0
    }

    func refreshBadge() async {
        guard phase == .signedIn else { return }
        let version = badgeRevision
        if let count = try? await api.unseenEvents(), version == badgeRevision, phase == .signedIn {
            badge = count
        }
    }

    func refresh() async {
        guard phase == .signedIn else { return }
        refreshRevision &+= 1
        await loadOverview()
    }

    func dataChanged() async {
        guard phase == .signedIn else { return }
        days.removeAll()
        refreshRevision &+= 1
        await loadOverview(complete: true)
        WidgetCenter.shared.reloadAllTimelines()
        checkNoticesSoon()
    }

    func loadOverview(complete: Bool = false) async {
        guard phase == .signedIn else { return }
        guard activeRevision == store.accountRevision else { signedOut(); return }
        let id = UUID()
        requestID = id
        let path = navigation.overviewPath
        let badgeAtStart = badgeRevision
        let changed = shownPath != path
        shownPath = path
        if changed { overview = remembered(path) }
        overviewError = nil
        widgetReadAt = store.widgetReadAt
        if overview == nil, changed, let cached: OverviewDto = await api.cached(path), cached.today == todayIso() {
            guard requestID == id, !Task.isCancelled else { return }
            overview = cached
        }
        do {
            let value: OverviewDto = try await api.get(path)
            guard requestID == id, !Task.isCancelled else { return }
            remember(path, value)
            if overview != value { overview = value }
            if badgeAtStart == badgeRevision { badge = value.unseenEvents }
            // The widgets and the live activity use the undated overview.
            if path != "/overview", await overviewIsOld(complete) {
                let _: OverviewDto? = try? await api.get("/overview")
            }
            guard requestID == id, !Task.isCancelled else { return }
            await LessonActivityManager.shared.refreshFromCache(allowStart: true)
        } catch is CancellationError {
            return
        } catch {
            guard requestID == id else { return }
            if overview == nil { overviewError = error.localizedDescription }
            else if (error as? ApiError)?.status != 0 { toast = SchoolToast(error.localizedDescription, error: true) }
        }
    }

    private func overviewIsOld(_ complete: Bool) async -> Bool {
        guard !complete, let saved = await api.cachedAt("/overview") else { return true }
        return Date().timeIntervalSince(saved) > 300
    }

    func setLiveLesson(_ value: Bool) async {
        prefs.liveLesson = value
        if value {
            store.defaults.removeObject(forKey: "lessonStoppedOn")
            await LessonActivityManager.shared.refreshFromCache(allowStart: true)
        } else {
            await LessonActivityManager.shared.stop()
        }
    }

    func enteredBackground() {
        lastBackground = Date()
        if widgetReload != nil {
            widgetReload?.cancel()
            widgetReload = nil
            WidgetCenter.shared.reloadAllTimelines()
        }
        if phase == .signedIn { BackgroundRefresh.schedule() }
    }

    func becameActive() async {
        widgetReadAt = store.widgetReadAt
        guard phase == .signedIn else { return }
        guard activeRevision == store.accountRevision, store.role != nil else { signedOut(); return }
        await LessonActivityManager.shared.refreshFromCache(allowStart: true)
        let widgetChanged = store.consumeWidgetChange()
        guard let previous = lastBackground else {
            if widgetChanged { await refresh() }
            return
        }
        lastBackground = nil
        WidgetCenter.shared.reloadAllTimelines()
        checkNoticesSoon()
        if Date().timeIntervalSince(previous) > 60 || widgetChanged { await refresh() }
    }

    func backgroundRefresh() async {
        guard store.role != nil, store.defaults.string(forKey: "server") == store.server else { return }
        BackgroundRefresh.schedule()
        await NoticeCenter.shared.check(Api(store: store, timeout: 10), show: true)
        do {
            let value: OverviewDto = try await api.get("/overview")
            try Task.checkCancellation()
            await LessonActivityManager.shared.refreshFromCache(allowStart: false)
            if value.day.schoolDay && value.day.date == value.today {
                let _: BusDto = try await api.get("/bus")
            }
        } catch {
            // Foreground refresh is independent of the background budget.
        }
    }
}
