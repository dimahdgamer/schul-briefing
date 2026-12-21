import Foundation

struct AppGroup: Sendable {
    let identifier: String
    let container: URL

    static func resolve(
        alternate: [String], bundleIdentifier: String?, isExtension: Bool,
        containerURL: (String) -> URL?
    ) -> AppGroup? {
        var candidates = [String]()
        if let first = alternate.first, !first.isEmpty { candidates.append(first) }
        if var appID = bundleIdentifier, !appID.isEmpty {
            // A signer can append a team suffix after the widget component.
            if isExtension, let marker = appID.range(of: ".widgets", options: .backwards),
               marker.upperBound == appID.endIndex || appID[marker.upperBound] == "." {
                appID.removeSubrange(marker)
            }
            candidates.append("group." + appID)
        }
        candidates.append("group.de.gayjetlag.schule.ios")
        var tried = Set<String>()
        for candidate in candidates where tried.insert(candidate).inserted {
            if let url = containerURL(candidate) {
                return AppGroup(identifier: candidate, container: url)
            }
        }
        return nil
    }

    static let current: AppGroup? = {
        let bundle = Bundle.main
        return resolve(
            alternate: bundle.object(forInfoDictionaryKey: "ALTAppGroups") as? [String] ?? [],
            bundleIdentifier: bundle.bundleIdentifier,
            isExtension: bundle.bundleURL.pathExtension == "appex"
        ) {
            FileManager.default.containerURL(forSecurityApplicationGroupIdentifier: $0)
        }
    }()
}
