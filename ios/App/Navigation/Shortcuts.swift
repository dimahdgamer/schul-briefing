import UIKit
import UserNotifications

@MainActor
enum Shortcuts {
    static func update(isOwner: Bool) {
        let shortcuts: [Route] = isOwner ? [.woche, .aufgaben, .post] : [.woche, .aufgaben]
        UIApplication.shared.shortcutItems = shortcuts.map {
            UIApplicationShortcutItem(
                type: $0.key, localizedTitle: $0.title, localizedSubtitle: nil,
                icon: UIApplicationShortcutIcon(templateImageName: $0.symbol), userInfo: nil
            )
        }
    }

    static func clear() { UIApplication.shared.shortcutItems = nil }

    static func handle(_ item: UIApplicationShortcutItem) -> Bool {
        guard let route = Route.of(item.type), [.woche, .aufgaben, .post].contains(route) else { return false }
        AppModel.shared.open(HashRoute(route.key))
        return true
    }
}

final class SchoolAppDelegate: NSObject, UIApplicationDelegate, UNUserNotificationCenterDelegate {
    func application(
        _ application: UIApplication,
        didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]? = nil
    ) -> Bool {
        UNUserNotificationCenter.current().delegate = self
        return true
    }

    nonisolated func userNotificationCenter(
        _ center: UNUserNotificationCenter, willPresent notification: UNNotification,
        withCompletionHandler completionHandler: @escaping (UNNotificationPresentationOptions) -> Void
    ) {
        completionHandler([.banner, .list, .sound])
    }

    // Open the page that the notification is about.
    nonisolated func userNotificationCenter(
        _ center: UNUserNotificationCenter, didReceive response: UNNotificationResponse,
        withCompletionHandler completionHandler: @escaping () -> Void
    ) {
        let url = response.notification.request.content.userInfo["url"] as? String
        DispatchQueue.main.async {
            MainActor.assumeIsolated { AppModel.shared.open(HashRoute.parse(url)) }
            completionHandler()
        }
    }

    func application(
        _ application: UIApplication,
        configurationForConnecting connectingSceneSession: UISceneSession,
        options: UIScene.ConnectionOptions
    ) -> UISceneConfiguration {
        if let shortcut = options.shortcutItem { _ = Shortcuts.handle(shortcut) }
        let config = UISceneConfiguration(name: nil, sessionRole: connectingSceneSession.role)
        config.delegateClass = ShortcutSceneDelegate.self
        return config
    }
}

final class ShortcutSceneDelegate: NSObject, UIWindowSceneDelegate {
    func windowScene(
        _ windowScene: UIWindowScene, performActionFor shortcutItem: UIApplicationShortcutItem,
        completionHandler: @escaping (Bool) -> Void
    ) {
        completionHandler(Shortcuts.handle(shortcutItem))
    }
}
