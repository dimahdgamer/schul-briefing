import ActivityKit
import Foundation
import WidgetKit

actor LessonActivityManager {
    static let shared = LessonActivityManager()
    private typealias Lesson = Activity<LessonAttributes>
    private let store = SharedStore.shared
    private var revision = 0
    private var observedID: String?
    private var observation: Task<Void, Never>?

    func stop(manual: Bool = false) async {
        revision &+= 1
        if manual { store.defaults.set(todayIso(), forKey: "lessonStoppedOn") }
        cancelObservation()
        publish(nil)
        for activity in Lesson.activities {
            await activity.end(nil, dismissalPolicy: .immediate)
        }
    }

    func startManually() async {
        guard store.role != nil else { return }
        let version = store.accountRevision
        let request = revision
        let cachedAt = store.cache.storedAt("/overview") ?? .distantPast
        if isoDate(cachedAt) != todayIso() || Date().timeIntervalSince(cachedAt) > 1800 {
            let _: OverviewDto? = try? await Api(store: store, timeout: 10).get("/overview")
        }
        guard request == revision, store.accountRevision == version, store.role != nil else { return }
        store.defaults.removeObject(forKey: "lessonStoppedOn")
        await refreshFromCache(allowStart: true, manual: true)
    }

    func refreshFromCache(allowStart: Bool, manual: Bool = false) async {
        let now = Date()
        let today = isoDate(now)
        let activities = Lesson.activities
        let canStart = allowStart && (manual || (store.prefs.liveLesson &&
            store.defaults.string(forKey: "lessonStoppedOn") != today))
        guard canStart || !activities.isEmpty else {
            if LessonControlStatus.running { publish(nil) }
            return
        }
        guard store.role != nil, ActivityAuthorizationInfo().areActivitiesEnabled else {
            await stop()
            return
        }
        revision &+= 1
        let operation = revision
        let account = store.accountRevision
        let paths = ["/overview", "/overview?date=" + today].sorted {
            (store.cache.storedAt($0) ?? .distantPast) > (store.cache.storedAt($1) ?? .distantPast)
        }
        let todayData = paths.lazy.compactMap { [store] path -> DayDto? in
            guard let data = store.cache.read(path),
                  let value = try? JSONDecoder().decode(OverviewDto.self, from: data),
                  value.today == today else { return nil }
            return value.day
        }.first
        let state = todayData.flatMap { LiveLessonState.make(day: $0, now: now) }
        let keep = activities.first { $0.attributes.day == today && state != nil && $0.attributes.limit > now }
        for item in activities where item.id != keep?.id {
            let end = min(item.content.state.lastEnd, item.attributes.limit)
            if item.attributes.day == today, now >= end {
                store.defaults.set(today, forKey: "lessonStoppedOn")
                await item.end(nil, dismissalPolicy: .after(end))
            } else {
                await item.end(nil, dismissalPolicy: .immediate)
            }
            guard operation == revision, store.accountRevision == account else { return }
        }
        guard let state else {
            cancelObservation()
            publish(nil)
            return
        }
        let content = ActivityContent(state: state, staleDate: state.countdownTo)
        if let keep {
            if keep.content.state != state { await keep.update(content) }
            guard operation == revision, store.accountRevision == account else { return }
            observe(keep, until: min(state.lastEnd, keep.attributes.limit))
        } else if canStart, store.defaults.string(forKey: "lessonStoppedOn") != today {
            let attributes = LessonAttributes(day: today, limit: now.addingTimeInterval(8 * 3600))
            do {
                let item = try Lesson.request(attributes: attributes, content: content, pushType: nil)
                observe(item, until: min(state.lastEnd, attributes.limit))
            } catch {
                publish(nil)
            }
        } else {
            publish(nil)
        }
    }

    private func observe(_ activity: Lesson, until: Date) {
        publish(until)
        guard observedID != activity.id else { return }
        cancelObservation()
        observedID = activity.id
        observation = Task {
            for await status in activity.activityStateUpdates {
                guard !Task.isCancelled, observedID == activity.id else { return }
                if status == .dismissed || status == .ended {
                    if status == .dismissed || Date() >= activity.attributes.limit {
                        store.defaults.set(activity.attributes.day, forKey: "lessonStoppedOn")
                    }
                    observedID = nil
                    publish(nil)
                    return
                }
            }
        }
    }

    private func cancelObservation() {
        observation?.cancel()
        observation = nil
        observedID = nil
    }

    private func publish(_ until: Date?) {
        guard (store.defaults.object(forKey: "lessonActiveUntil") as? Date) != until else { return }
        store.defaults.set(until, forKey: "lessonActiveUntil")
        if #available(iOS 18.0, *) {
            ControlCenter.shared.reloadControls(ofKind: LessonControlStatus.kind)
        }
    }
}
