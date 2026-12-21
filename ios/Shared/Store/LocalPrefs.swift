import Foundation

enum ThemeMode: String, CaseIterable {
    case system, light, dark

    var title: String {
        switch self {
        case .system: return "System"
        case .light: return "Hell"
        case .dark: return "Dunkel"
        }
    }
}

struct LocalPrefs {
    let defaults: UserDefaults

    var theme: ThemeMode {
        get { ThemeMode(rawValue: defaults.string(forKey: "theme") ?? "") ?? .system }
        nonmutating set { defaults.set(newValue.rawValue, forKey: "theme") }
    }

    var hideDone: Bool {
        get { defaults.bool(forKey: "hideDone") }
        nonmutating set { defaults.set(newValue, forKey: "hideDone") }
    }

    var onlyUnexcused: Bool {
        get { defaults.bool(forKey: "onlyUnexcused") }
        nonmutating set { defaults.set(newValue, forKey: "onlyUnexcused") }
    }

    var liveLesson: Bool {
        get { defaults.bool(forKey: "liveLesson") }
        nonmutating set { defaults.set(newValue, forKey: "liveLesson") }
    }

    var sidebarCollapsed: Bool {
        get { defaults.bool(forKey: "sidebarCollapsed") }
        nonmutating set { defaults.set(newValue, forKey: "sidebarCollapsed") }
    }

    // On until the user turns it off. iOS asks for the permission separately.
    var notices: Bool {
        get { defaults.object(forKey: "notices") as? Bool ?? true }
        nonmutating set { defaults.set(newValue, forKey: "notices") }
    }

    func isOpen(_ group: String) -> Bool { defaults.bool(forKey: "open." + group) }

    func setOpen(_ group: String, _ value: Bool) {
        defaults.set(value, forKey: "open." + group)
    }
}
