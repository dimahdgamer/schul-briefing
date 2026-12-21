import Foundation

// One reader per provider request. Never retain a payload across accounts.
actor WidgetData {
    private let store: SharedStore
    private let api: Api
    private let revision: String
    private let moodleRevision: String
    private let now: Date
    private let today: String
    private let minutes: Int
    private let refresh: Bool
    private var oldest: Date?
    private var stale = false

    init(now: Date = Date(), refresh: Bool = true, store: SharedStore = .shared) {
        self.store = store
        api = Api(store: store, timeout: 10)
        self.now = now
        today = isoDate(now)
        minutes = WidgetClock.minutes(now)
        self.refresh = refresh
        revision = store.accountRevision
        moodleRevision = store.moodleRevision
    }

    private var signedIn: Bool {
        store.group != nil && store.role != nil && store.accountRevision == revision &&
            store.defaults.string(forKey: "server") == store.server
    }

    private func expired(_ saved: Date?, _ age: TimeInterval) -> Bool {
        guard let saved else { return true }
        return now.timeIntervalSince(saved) >= age || isoDate(saved) != today
    }

    private func read<Value: Decodable & Sendable>(_ path: String, age: TimeInterval = 1800,
                                                    force: Bool = false, stamp: Bool = true) async -> Value? {
        guard signedIn else { return nil }
        var result: Value? = await api.cached(path)
        var saved = await api.cachedAt(path)
        if refresh && !Task.isCancelled && (force || result == nil || expired(saved, age)) {
            do {
                result = try await api.get(path) as Value
                saved = await api.cachedAt(path) ?? now
                if stamp, await api.offline { stale = true }
            } catch {
                if stamp && result != nil { stale = true }
            }
        }
        guard signedIn, result != nil else { return nil }
        if stamp, let saved {
            oldest = min(oldest ?? saved, saved)
            if expired(saved, age) { stale = true }
        }
        return result
    }

    private func overview() async -> OverviewDto? {
        let previous: OverviewDto? = await api.cached("/overview")
        let over = dayIsOver(previous?.day, today, minutes)
        let saved = await api.cachedAt("/overview")
        let crossedEnd = over && !dayIsOver(previous?.day, today, saved.map(WidgetClock.minutes) ?? 0)
        return await read("/overview", force: crossedEnd)
    }

    private func dated(_ day: String) async -> OverviewDto? {
        guard isoDate(parseDate(day)) == day, !day.isEmpty else { return nil }
        return await read("/overview" + query(("date", day)))
    }

    private func schedule(_ tomorrow: Bool) async -> OverviewDto? {
        if tomorrow { return await dated(addDays(today, 1)) }
        guard let current = await overview() else { return nil }
        if dayIsOver(current.day, today, minutes), let next = await dated(current.followingSchoolDay) {
            return next
        }
        return current
    }

    func load(_ kind: SchoolWidgetKind, tomorrow: Bool = false, subject: String? = nil) async -> WidgetPayload {
        guard signedIn else { return WidgetPayload() }
        var data = WidgetPayload()
        data.owner = store.role == "owner"
        switch kind {
        case .schedule, .wide, .day, .hours:
            data.overview = await schedule(tomorrow)
        case .homework:
            data.homework = await read("/homework")
            data.subject = subject
        case .exam:
            async let summary = overview()
            async let exams: ExamsPage? = read("/exams")
            data.overview = await summary
            data.exams = await exams
        case .bus:
            data = await bus()
        case .changes:
            let current = await overview()
            if current?.day.date == today { data.overview = current }
            else { data.overview = await dated(today) }
            let next = data.overview?.followingSchoolDay ?? current?.nextSchoolDay ?? ""
            if current?.day.date == next { data.following = current?.day }
            else { data.following = await dated(next)?.day }
        case .moodle:
            data.moodle = await read("/moodle")
        case .week:
            let current = await overview()
            let monday = WidgetLogic.weekMonday(today, minutes, current?.day)
            data.overview = current
            data.week = await read("/week" + query(("start", monday)))
            if data.week == nil, let cached: WeekDto = await api.cached("/week"), cached.monday == monday {
                data.week = cached
                oldest = await api.cachedAt("/week")
                stale = true
            }
        case .holiday:
            data.overview = await overview()
            if let overview = data.overview, overview.day.date != today,
               overview.holidays.contains(where: { $0.start <= today && $0.end >= today }),
               let current = await dated(today) {
                data.overview = current
            }
        case .post:
            var me: Me? = await api.cached("/me")
            let saved = await api.cachedAt("/me")
            if refresh && !Task.isCancelled && (me == nil || expired(saved, 1800)) {
                // A signed-out /me is a 200 response. Use the same session reset as the app.
                if let verified = try? await api.me() { me = verified }
            }
            if me?.authenticated == false { return WidgetPayload() }
            data.owner = store.role == "owner" && (me?.isOwner ?? true)
            if data.owner == true {
                async let summary = overview()
                async let inbox: Inbox? = read("/inbox")
                data.overview = await summary
                data.inbox = await inbox
            }
        case .glance:
            async let summary = schedule(false)
            async let homework: HomeworkPage? = read("/homework")
            data.overview = await summary
            data.homework = await homework
        }
        guard signedIn, kind != .moodle || store.moodleRevision == moodleRevision else { return WidgetPayload() }
        data.savedAt = oldest
        data.stale = stale
        if data.hasValues || (kind == .post && data.owner == false) { store.recordWidgetRead() }
        return data
    }

    private struct BusSchedule: Decodable, Sendable {
        var wanted: String?
        var hour: String?
    }

    private func bus() async -> WidgetPayload {
        let settings: SettingsDto? = await api.cached("/settings")
        let current: OverviewDto? = await api.cached("/overview")
        let previous: BusSchedule? = await api.cached("/bus")
        let window = WidgetLogic.busWindow(current?.day, today, previous?.wanted, previous?.hour, settings)
        let age: TimeInterval = window?.contains(now) == true ? 900 : 1800
        async let summary = overview()
        async let status: BusDto? = read("/bus", age: age, stamp: false)
        var data = WidgetPayload()
        data.bus = await status
        data.overview = await summary
        let actual: BusSchedule? = await api.cached("/bus")
        data.busWindow = WidgetLogic.busWindow(data.overview?.day, today, actual?.wanted, actual?.hour, settings)
        oldest = await api.cachedAt("/bus")
        if data.bus != nil { stale = expired(oldest, age) }
        return data
    }

    // Only confirmed changes enter the shared cache. Failed taps leave the original row intact.
    func completeHomework(_ id: String) async throws {
        guard signedIn, !id.isEmpty, id != ".", id != "..",
              let encoded = id.addingPercentEncoding(withAllowedCharacters: .alphanumerics.union(CharacterSet(charactersIn: "-._~"))),
              let page: HomeworkPage = await api.cached("/homework"),
              page.items.contains(where: { $0.id == id && !$0.done }) else { return }
        let result: Ok = try await api.post("/homework/" + encoded, body: ["done": true])
        guard result.ok, signedIn else { return }
        store.markWidgetChange()
        guard var updated: HomeworkPage = await api.cached("/homework"), signedIn,
              let index = updated.items.firstIndex(where: { $0.id == id }) else { return }
        updated.items[index].done = true
        await api.storeCached("/homework", value: updated)
        guard signedIn, var overview: OverviewDto = await api.cached("/overview") else { return }
        overview.openHomework = updated.items.filter { !$0.done && $0.due >= today }.count
        if let position = overview.day.homeworkDue.firstIndex(where: { $0.id == id }) {
            overview.day.homeworkDue[position].done = true
        }
        await api.storeCached("/overview", value: overview)
    }
}
