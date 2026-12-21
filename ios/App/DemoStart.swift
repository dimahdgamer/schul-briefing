#if DEBUG
import Foundation

// The UI tests and the screenshots in CI start the app with a local demo server.
@MainActor
enum DemoStart {
    private static let values = ProcessInfo.processInfo.environment
    static var active: Bool { values["SCHULE_DEMO_SERVER"] != nil }

    static func run(_ model: AppModel) async {
        guard let server = values["SCHULE_DEMO_SERVER"], let password = values["SCHULE_DEMO_PASSWORD"] else { return }
        if model.phase != .signedIn { try? await model.login(password: password, server: server) }
        if let route = values["SCHULE_DEMO_ROUTE"] { model.open(HashRoute.parse(route)) }
    }
}
#endif
