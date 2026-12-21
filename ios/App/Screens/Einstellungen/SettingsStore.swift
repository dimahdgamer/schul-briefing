import Foundation
import Observation

struct SettingsLoaded: Sendable {
    let settings: SettingsDto
    let status: SettingsStatus
    var calendar: IcalLinks
    let hours: [BellHour]
    let own: OwnSettingsDto
    let friends: FriendsDto?

    static func load(api: Api, owner: Bool, cached: Bool) async throws -> Self {
        async let settings: SettingsDto = read("/settings", api, cached)
        async let status: SettingsStatus = read("/status", api, cached)
        async let calendar: IcalLinks = read("/ical", api, cached)
        async let bell: BellDto = read("/bell", api, cached)
        async let own: OwnSettingsDto = read("/own", api, cached)
        let friends: FriendsDto? = owner ? try await read("/friends", api, cached) : nil
        return try await Self(settings: settings, status: status, calendar: calendar,
                              hours: bell.hours, own: own, friends: friends)
    }

    private static func read<Value: Decodable & Sendable>(
        _ path: String, _ api: Api, _ cached: Bool
    ) async throws -> Value {
        if !cached { return try await api.get(path) }
        guard let value: Value = await api.cached(path) else { throw URLError(.resourceUnavailable) }
        return value
    }
}

@MainActor
@Observable
final class SettingsStore {
    private(set) var data: SettingsLoaded?
    private(set) var settings = SettingsDto()
    private(set) var next: NextBriefing?
    private(set) var loadError: String?
    private(set) var busy: Set<String> = []

    @ObservationIgnored private let accountRevision = SharedStore.shared.accountRevision
    @ObservationIgnored private weak var model: AppModel?
    @ObservationIgnored private var confirmed = SettingsDto()
    @ObservationIgnored private var pending: SettingsPatch = [:]
    @ObservationIgnored private var edits = 0
    @ObservationIgnored private var revision = UUID()
    @ObservationIgnored private var timer: Task<Void, Never>?
    @ObservationIgnored private var writing: Task<Bool, Never>?

    private var signedIn: Bool {
        model?.phase == .signedIn && SharedStore.shared.accountRevision == accountRevision
    }

    var hours: [BellHour] {
        (data?.hours ?? []).filter { settings.briefingByHour[$0.hour] != nil }
    }

    func reload(_ app: AppModel) async {
        model = app
        let request = UUID()
        revision = request
        await flush()
        guard revision == request, !Task.isCancelled, signedIn else { return }
        let before = edits
        loadError = nil
        if data == nil, let stored = try? await SettingsLoaded.load(api: app.api, owner: app.isOwner, cached: true) {
            guard revision == request, !Task.isCancelled, signedIn else { return }
            accept(stored)
        }
        do {
            let loaded = try await SettingsLoaded.load(api: app.api, owner: app.isOwner, cached: false)
            guard revision == request, !Task.isCancelled, signedIn else { return }
            if before == edits {
                accept(loaded)
            } else {
                // A concurrent PUT has the more recent settings and next briefing.
                data = loaded
                await flush()
                if signedIn { await app.api.storeCached("/settings", value: confirmed) }
            }
        } catch is CancellationError {
            return
        } catch {
            if revision == request && data == nil { loadError = error.localizedDescription }
        }
    }

    private func accept(_ loaded: SettingsLoaded) {
        data = loaded
        settings = loaded.settings
        confirmed = loaded.settings
        next = loaded.status.nextBriefing
    }

    func save(_ patch: SettingsPatch) {
        do {
            settings = try applyLocally(settings, patch)
            pending = mergePatch(pending, patch)
            edits += 1
        } catch {
            report(error)
            return
        }
        timer?.cancel()
        timer = Task {
            do { try await Task.sleep(for: .milliseconds(400)) } catch { return }
            timer = nil
            await flush()
        }
    }

    // Only the debounce timer is cancellable. Never overlap PUTs, including on exit.
    @discardableResult
    func flush(message: String = "Gespeichert") async -> Bool {
        timer?.cancel()
        timer = nil
        var success = true
        while let active = writing {
            let saved = await active.value
            success = success && saved
        }
        guard !pending.isEmpty else { return success }
        guard let model, signedIn else {
            pending.removeAll()
            return false
        }
        let patch = pending
        pending.removeAll()
        let request = Task<Bool, Never> { @MainActor in
            defer { writing = nil }
            do {
                let fresh: SettingsDto = try await model.api.put("/settings", body: jsonBody(patch))
                guard signedIn else { return false }
                confirmed = fresh
                settings = try applyLocally(fresh, pending)
                model.toast = SchoolToast(message)
                model.checkNoticesSoon()
                await model.api.storeCached("/settings", value: fresh)
                if let status: SettingsStatus = try? await model.api.get("/status") {
                    next = status.nextBriefing
                }
                if signedIn && (patch["written_subjects"] != nil || patch.keys.contains(where: { $0.hasPrefix("bus_") })) {
                    Task { await model.dataChanged() }
                }
                return true
            } catch {
                settings = (try? applyLocally(confirmed, pending)) ?? confirmed
                report(error)
                return false
            }
        }
        writing = request
        let saved = await request.value
        return success && saved
    }

    func updateCalendar(_ links: IcalLinks) async {
        guard let model, signedIn else { return }
        revision = UUID()
        data?.calendar = links
        await model.api.storeCached("/ical", value: links)
    }

    func run(_ key: String, _ action: @escaping @MainActor () async throws -> Void) {
        guard signedIn, busy.insert(key).inserted else { return }
        Task {
            defer { busy.remove(key) }
            do { try await action() } catch { report(error) }
        }
    }

    private func report(_ error: Error) {
        guard !(error is CancellationError), let model, signedIn else { return }
        model.toast = SchoolToast(error.localizedDescription, error: true)
    }
}
