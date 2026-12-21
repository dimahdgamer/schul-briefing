import AppIntents
import Foundation
import WidgetKit

extension SchoolEntry: TimelineEntry {}

struct OverviewProvider: TimelineProvider {
    let kind: SchoolWidgetKind
    var tomorrow = false
    var subject: String?

    func placeholder(in context: Context) -> SchoolEntry {
        SchoolEntry(date: Date())
    }

    func getSnapshot(in context: Context, completion: @escaping (SchoolEntry) -> Void) {
        Task { completion(await snapshot()) }
    }

    func getTimeline(in context: Context, completion: @escaping (Timeline<SchoolEntry>) -> Void) {
        Task { completion(await timeline()) }
    }

    func snapshot() async -> SchoolEntry {
        let data = await WidgetData(refresh: false).load(kind, tomorrow: tomorrow, subject: subject)
        return SchoolEntry(date: Date(), data: data)
    }

    private func payload() async -> WidgetPayload {
        // Bound the entire chain, including dependent requests for another school day.
        await withTaskGroup(of: WidgetPayload?.self, returning: WidgetPayload.self) { group in
            group.addTask { await WidgetData().load(kind, tomorrow: tomorrow, subject: subject) }
            group.addTask {
                try? await Task.sleep(for: .seconds(10))
                return nil
            }
            let first = await group.next()
            group.cancelAll()
            if let result = first ?? nil { return result }
            return await WidgetData(refresh: false).load(kind, tomorrow: tomorrow, subject: subject)
        }
    }

    func timeline() async -> Timeline<SchoolEntry> {
        // The widgets load in the background more frequently than the app. Use that time for the news.
        async let notices: Void = NoticeCenter.shared.checkFromWidget()
        let data = await payload()
        await notices
        let now = Date()
        let times = kind.timed ? WidgetClock.timeline(data.overview?.day, from: now) : [now]
        let entries = times.map { SchoolEntry(date: $0, data: data) }
        return Timeline(entries: entries, policy: .after(data.refreshDate(now, for: kind)))
    }
}

struct TagesplanProvider: AppIntentTimelineProvider {
    func placeholder(in context: Context) -> SchoolEntry { SchoolEntry(date: Date()) }

    func snapshot(for configuration: TagesplanIntent, in context: Context) async -> SchoolEntry {
        await OverviewProvider(kind: .day, tomorrow: configuration.modus == .tomorrow).snapshot()
    }

    func timeline(for configuration: TagesplanIntent, in context: Context) async -> Timeline<SchoolEntry> {
        await OverviewProvider(kind: .day, tomorrow: configuration.modus == .tomorrow).timeline()
    }
}

struct HausaufgabenProvider: AppIntentTimelineProvider {
    func placeholder(in context: Context) -> SchoolEntry { SchoolEntry(date: Date()) }

    private func provider(_ configuration: HausaufgabenIntent) -> OverviewProvider {
        let name = configuration.fach?.id
        return OverviewProvider(kind: .homework, subject: name == Fach.all.id ? nil : name)
    }

    func snapshot(for configuration: HausaufgabenIntent, in context: Context) async -> SchoolEntry {
        await provider(configuration).snapshot()
    }

    func timeline(for configuration: HausaufgabenIntent, in context: Context) async -> Timeline<SchoolEntry> {
        await provider(configuration).timeline()
    }
}
