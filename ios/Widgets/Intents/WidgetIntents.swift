import AppIntents
import Foundation
import WidgetKit

enum TagesplanModus: String, AppEnum {
    case automatic
    case tomorrow

    static var typeDisplayRepresentation: TypeDisplayRepresentation = "Modus"
    static var caseDisplayRepresentations: [TagesplanModus: DisplayRepresentation] = [
        .automatic: "Automatisch", .tomorrow: "Immer morgen"
    ]
}

struct TagesplanIntent: WidgetConfigurationIntent {
    static var title: LocalizedStringResource = "Tagesplan"
    @Parameter(title: "Modus", default: .automatic) var modus: TagesplanModus
}

struct Fach: AppEntity {
    let id: String
    static let all = Fach(id: "*")
    static var typeDisplayRepresentation: TypeDisplayRepresentation = "Fach"
    static var defaultQuery = FachQuery()
    var displayRepresentation: DisplayRepresentation {
        DisplayRepresentation(title: "\(id == Self.all.id ? "Alle" : id)")
    }
}

struct FachQuery: EntityQuery {
    func entities(for identifiers: [String]) async throws -> [Fach] {
        let options = try await suggestedEntities()
        return options.filter { identifiers.contains($0.id) }
    }

    func suggestedEntities() async throws -> [Fach] {
        let data = await WidgetData(refresh: false).load(.homework)
        let names = Set((data.homework?.items ?? []).map(\.subject).filter { !$0.isEmpty })
        let ordered = names.sorted { $0.localizedStandardCompare($1) == .orderedAscending }
        return [.all] + ordered.map { Fach(id: $0) }
    }

    func defaultResult() async -> Fach? { .all }
}

struct HausaufgabenIntent: WidgetConfigurationIntent {
    static var title: LocalizedStringResource = "Hausaufgaben"
    @Parameter(title: "Fach") var fach: Fach?
}

struct HausaufgabeErledigtIntent: AppIntent {
    static var title: LocalizedStringResource = "Hausaufgabe abhaken"
    static var openAppWhenRun = false
    static var isDiscoverable = false
    @Parameter(title: "Hausaufgabe") var id: String
    @Parameter(title: "Sitzung") var revision: String

    init() {}

    init(id: String) {
        self.id = id
        revision = SharedStore.shared.accountRevision
    }

    func perform() async throws -> some IntentResult {
        defer {
            WidgetCenter.shared.reloadTimelines(ofKind: SchoolWidgetKind.homework.rawValue)
            WidgetCenter.shared.reloadTimelines(ofKind: SchoolWidgetKind.glance.rawValue)
        }
        guard revision == SharedStore.shared.accountRevision else { return .result() }
        try await WidgetData().completeHomework(id)
        return .result()
    }
}
