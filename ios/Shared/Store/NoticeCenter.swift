import Foundation
import UserNotifications

// Notifications without a push server. A free Apple account does not permit push.
// The app and the widgets ask the server when iOS gives them time, then show the news.
// Reminders and the briefing are planned before, so iOS shows them at the correct time.
actor NoticeCenter {
    static let shared = NoticeCenter()

    private let store: SharedStore
    private let center = UNUserNotificationCenter.current()
    private let lastKey = "noticeLastEvent"
    private let checkedKey = "noticeCheckedAt"

    init(store: SharedStore = .shared) { self.store = store }

    enum Permission: Sendable { case unknown, allowed, denied }

    func permission() async -> Permission {
        switch await center.notificationSettings().authorizationStatus {
        case .notDetermined: return .unknown
        case .denied: return .denied
        default: return .allowed
        }
    }

    func requestPermission() async -> Bool {
        (try? await center.requestAuthorization(options: [.alert, .sound, .badge])) ?? false
    }

    private var ready: Bool {
        get async {
            guard store.role != nil, store.prefs.notices else { return false }
            return await permission() == .allowed
        }
    }

    // A widget starts this check. All 13 widgets can load at the same time, so only one check runs.
    func checkFromWidget() async {
        let last = store.defaults.object(forKey: checkedKey) as? Date ?? .distantPast
        guard Date().timeIntervalSince(last) > 600, await ready else { return }
        store.defaults.set(Date(), forKey: checkedKey)
        let api = Api(store: store, timeout: 8)
        // iOS stops a widget that needs too much time.
        await withTaskGroup(of: Void.self) { group in
            group.addTask { await self.check(api, show: true) }
            group.addTask { try? await Task.sleep(for: .seconds(14)) }
            await group.next()
            group.cancelAll()
        }
    }

    // `show` is false while the user looks at the app. The bell in the app already shows the news.
    func check(_ api: Api, show: Bool) async {
        guard await ready else { return }
        let account = store.accountRevision
        store.defaults.set(Date(), forKey: checkedKey)
        guard let settings: SettingsDto = try? await api.get("/settings") else { return }
        if let page: VerlaufPage = try? await api.getFresh("/events?limit=40"), account == store.accountRevision {
            await handle(page.items, settings, show: show)
        }
        guard !Task.isCancelled else { return }
        async let exams: ExamsPage? = read("/exams", true, api)
        async let morning: BriefingPreview? = read("/briefing/morning", settings.briefingEnabled, api)
        async let evening: BriefingPreview? = read("/briefing/evening", settings.eveningEnabled, api)
        let (found, first, second) = await (exams, morning, evening)
        // Keep the earlier plan when the connection fails.
        guard let found, account == store.accountRevision, !Task.isCancelled else { return }
        await replacePlan(NoticeLogic.plan(settings: settings, exams: found.items, morning: first,
                                           evening: second, now: Date()))
    }

    private func read<Value: Decodable & Sendable>(_ path: String, _ on: Bool, _ api: Api) async -> Value? {
        on ? (try? await api.get(path)) : nil
    }

    private func handle(_ events: [VerlaufEvent], _ settings: SettingsDto, show: Bool) async {
        guard let newest = events.map(\.id).max() else {
            if store.defaults.object(forKey: lastKey) == nil { store.defaults.set(0, forKey: lastKey) }
            return
        }
        // The first check only finds the start point. Old entries are not news.
        guard let last = (store.defaults.object(forKey: lastKey) as? NSNumber)?.int64Value else {
            store.defaults.set(NSNumber(value: newest), forKey: lastKey)
            return
        }
        // The server started with a new database.
        let start = last > newest ? newest : last
        if show {
            for notice in NoticeLogic.fresh(events, after: start, settings, now: Date()) {
                do { try await add(notice.id, notice.title, notice.body, notice.url, trigger: nil) } catch { return }
            }
        }
        store.defaults.set(NSNumber(value: newest), forKey: lastKey)
    }

    private func replacePlan(_ plan: [PlannedNotice]) async {
        let wanted = Set(plan.map(\.id))
        let old = await center.pendingNotificationRequests().map(\.identifier)
            .filter { $0.hasPrefix(NoticeLogic.planPrefix) && !wanted.contains($0) }
        center.removePendingNotificationRequests(withIdentifiers: old)
        for notice in plan {
            var parts = Berlin.calendar.dateComponents([.year, .month, .day, .hour, .minute], from: notice.date)
            parts.calendar = Berlin.calendar
            parts.timeZone = Berlin.timeZone
            let trigger = UNCalendarNotificationTrigger(dateMatching: parts, repeats: false)
            try? await add(notice.id, notice.title, notice.body, notice.url, trigger: trigger)
        }
    }

    private func add(_ id: String, _ title: String, _ body: String, _ url: String, trigger: UNNotificationTrigger?) async throws {
        let content = UNMutableNotificationContent()
        content.title = title
        content.body = body
        content.sound = .default
        content.userInfo = ["url": url]
        try await center.add(UNNotificationRequest(identifier: id, content: content, trigger: trigger))
    }

    // Show a notification that the user asked for, for example the briefing now.
    func showNow(_ title: String, _ body: String, _ url: String) async -> Bool {
        guard await ready else { return false }
        return (try? await add("now-" + UUID().uuidString, title, body, url, trigger: nil)) != nil
    }

    func clearPlan() { center.removeAllPendingNotificationRequests() }

    func clearAll() {
        center.removeAllPendingNotificationRequests()
        center.removeAllDeliveredNotifications()
        store.defaults.removeObject(forKey: lastKey)
        store.defaults.removeObject(forKey: checkedKey)
    }
}
