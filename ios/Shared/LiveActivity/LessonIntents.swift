import AppIntents
import Foundation

struct StartLessonIntent: LiveActivityIntent {
    static var title: LocalizedStringResource = "Laufende Stunde starten"
    static var openAppWhenRun = false

    func perform() async throws -> some IntentResult {
        #if SCHULE_APP
        await LessonActivityManager.shared.startManually()
        #endif
        return .result()
    }
}

@available(iOS 18.0, *)
struct ToggleLessonIntent: SetValueIntent, LiveActivityIntent {
    static var title: LocalizedStringResource = "Laufende Stunde"
    static var openAppWhenRun = false
    @Parameter(title: "Laufende Stunde") var value: Bool

    func perform() async throws -> some IntentResult {
        #if SCHULE_APP
        if value { await LessonActivityManager.shared.startManually() }
        else { await LessonActivityManager.shared.stop(manual: true) }
        #endif
        return .result()
    }
}

@available(iOS 18.0, *)
enum SchoolDestination: String, AppEnum {
    case heute
    static var typeDisplayRepresentation: TypeDisplayRepresentation = "Schule"
    static var caseDisplayRepresentations: [Self: DisplayRepresentation] = [.heute: "Heute"]
}

@available(iOS 18.0, *)
struct OpenTodayIntent: OpenIntent {
    static var title: LocalizedStringResource = "Heute"
    static var openAppWhenRun = true
    @Parameter(title: "Bereich") var target: SchoolDestination

    init() { target = .heute }

    @MainActor
    func perform() async throws -> some IntentResult {
        #if SCHULE_APP
        AppModel.shared.open(HashRoute.parse(WidgetLinks.today.absoluteString))
        #endif
        return .result()
    }
}
