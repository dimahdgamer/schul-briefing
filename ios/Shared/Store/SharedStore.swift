import Foundation

// Only immutable references to thread-safe system stores cross actor boundaries.
final class SharedStore: @unchecked Sendable {
    static let shared = SharedStore(group: .current)

    let group: AppGroup?
    let defaults: UserDefaults
    let cache: ResponseCache
    let cookies: HTTPCookieStorage
    var prefs: LocalPrefs { LocalPrefs(defaults: defaults) }

    private convenience init(group: AppGroup?) {
        if let group, let defaults = UserDefaults(suiteName: group.identifier) {
            self.init(
                group: group, defaults: defaults,
                cacheRoot: group.container.appendingPathComponent("Library/Caches", isDirectory: true),
                cookies: .sharedCookieStorage(forGroupContainerIdentifier: group.identifier)
            )
        } else {
            // The app still works locally if signing did not grant a group.
            self.init(group: nil, defaults: .standard, cacheRoot: .cachesDirectory, cookies: .shared)
        }
    }

    init(group: AppGroup?, defaults: UserDefaults, cacheRoot: URL, cookies: HTTPCookieStorage) {
        self.group = group
        self.defaults = defaults
        self.cookies = cookies
        cache = ResponseCache(directory: cacheRoot.appendingPathComponent("api", isDirectory: true))
    }

    var server: String {
        #if DEBUG
        if let saved = defaults.string(forKey: "server"), let valid = SchoolServer.validated(saved) {
            return valid
        }
        #endif
        return SchoolServer.production
    }

    var role: String? { defaults.string(forKey: "role") }
    var widgetReadAt: Date? { defaults.object(forKey: "widgetReadAt") as? Date }

    func recordWidgetRead() {
        defaults.set(Date(), forKey: "widgetReadAt")
    }

    func markWidgetChange() { defaults.set(true, forKey: "widgetChanged") }

    func consumeWidgetChange() -> Bool {
        let changed = defaults.bool(forKey: "widgetChanged")
        if changed { defaults.removeObject(forKey: "widgetChanged") }
        return changed
    }

    func setRole(_ role: String) {
        defaults.set(role, forKey: "role")
    }

    // Discard requests started by another process before an account change.
    var accountRevision: String { defaults.string(forKey: "accountRevision") ?? "" }
    var moodleRevision: String { defaults.string(forKey: "moodleRevision") ?? "" }

    func clearMoodle() {
        defaults.set(UUID().uuidString, forKey: "moodleRevision")
        cache.clearMoodle()
    }

    func clearAccount() {
        defaults.set(UUID().uuidString, forKey: "accountRevision")
        defaults.removeObject(forKey: "lessonStoppedOn")
        defaults.removeObject(forKey: "widgetChanged")
        defaults.removeObject(forKey: "lessonActiveUntil")
        defaults.removeObject(forKey: "role")
        defaults.removeObject(forKey: "widgetReadAt")
        cache.clear()
        for cookie in cookies.cookies ?? [] where cookie.name == Session.cookieName {
            cookies.deleteCookie(cookie)
        }
    }
}
