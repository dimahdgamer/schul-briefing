import Foundation

extension Route {
    var symbol: String {
        switch self {
        case .heute: return "house"
        case .woche: return "calendar-dots"
        case .aufgaben: return "notebook"
        case .moodle: return "student"
        case .post: return "envelope-simple"
        case .verlauf: return "bell-simple"
        case .einstellungen: return "gear-six"
        case .login: return "user"
        }
    }
}

struct AppNavigation {
    var selected: Route = .heute
    var paths: [Route: [HashRoute]] = [:]
    private var roots: [Route: HashRoute] = [:]
    private(set) var reload = 0

    static func tabs(isOwner: Bool) -> [Route] {
        var items: [Route] = [.heute, .woche, .aufgaben, .moodle]
        if isOwner { items.append(.post) }
        return items
    }

    func root(_ tab: Route) -> HashRoute { roots[tab] ?? HashRoute(tab.key) }

    var visibleRoute: Route {
        paths[selected]?.last?.route ?? selected
    }

    mutating func setRoot(_ route: HashRoute) {
        guard let tab = route.route, tab != .login else { return }
        roots[tab] = route
    }

    var overviewPath: String {
        if let date = root(.heute)["date"], date.count == 10, parseDate(date) != nil {
            return "/overview?date=" + date
        }
        return "/overview"
    }

    mutating func select(_ tab: Route) {
        if selected == tab {
            paths[tab] = []
            roots[tab] = nil
            reload &+= 1
        }
        selected = tab
    }

    mutating func open(_ route: HashRoute, isOwner: Bool) {
        let target = route.route ?? .heute
        if target == .verlauf || target == .einstellungen {
            if let index = paths[selected]?.firstIndex(of: route) {
                paths[selected] = Array((paths[selected] ?? []).prefix(index + 1))
            } else {
                paths[selected, default: []].append(route)
            }
            return
        }
        guard route.route != nil, Self.tabs(isOwner: isOwner).contains(target) else {
            selected = .heute
            roots[.heute] = nil
            paths[.heute] = []
            reload &+= 1
            return
        }

        selected = target
        var stack: [HashRoute] = []
        if target == .moodle, let course = route["course"], !course.isEmpty {
            stack.append(HashRoute("moodle", ["course": course]))
            if let assign = route["assign"], !assign.isEmpty { stack.append(route) }
        } else if target == .post, let thread = route["thread"], !thread.isEmpty {
            stack.append(route)
        } else {
            roots[target] = route
        }
        paths[target] = stack
    }
}
