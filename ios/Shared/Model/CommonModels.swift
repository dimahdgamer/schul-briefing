import Foundation

// The server omits the role for signed-out requests.
struct Me: Codable, Equatable, Sendable {
    var authenticated = false
    var role: String?
    var label: String?
    var demo = false
    var build: String?
    var commit: String?

    var isOwner: Bool { (role ?? "owner") == "owner" }

    private enum CodingKeys: String, CodingKey {
        case authenticated, role, label, demo, build
        case commit
    }
}

extension Me {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        authenticated = try values.decodeIfPresent(Bool.self, forKey: .authenticated) ?? authenticated
        role = try values.decodeIfPresent(String.self, forKey: .role)
        label = try values.decodeIfPresent(String.self, forKey: .label)
        demo = try values.decodeIfPresent(Bool.self, forKey: .demo) ?? demo
        build = try values.decodeIfPresent(String.self, forKey: .build)
        commit = try values.decodeIfPresent(String.self, forKey: .commit)
    }
}

struct Ok: Codable, Equatable, Sendable {
    var ok = false

    private enum CodingKeys: String, CodingKey {
        case ok
    }
}

extension Ok {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        ok = try values.decodeIfPresent(Bool.self, forKey: .ok) ?? ok
    }
}

typealias EventsPage = VerlaufPage

// The overview embeds the same status object without sync history.
struct Status: Codable, Equatable, Sendable {
    var lastSuccess: String?
    var lastAttempt: String?
    var lastError: String?
    var moduleErrors: [String: String] = [:]
    var disabledModules: [String] = []
    var account: Account?
    var running = false
    var demo = false
    var devices = 0
    var nextBriefing: NextBriefing?
    var syncs: [SyncLog] = []

    private enum CodingKeys: String, CodingKey {
        case account, running, demo, devices, syncs
        case lastSuccess = "last_success"
        case lastAttempt = "last_attempt"
        case lastError = "last_error"
        case moduleErrors = "module_errors"
        case disabledModules = "disabled_modules"
        case nextBriefing = "next_briefing"
    }
}

extension Status {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        lastSuccess = try values.decodeIfPresent(String.self, forKey: .lastSuccess)
        lastAttempt = try values.decodeIfPresent(String.self, forKey: .lastAttempt)
        lastError = try values.decodeIfPresent(String.self, forKey: .lastError)
        moduleErrors = try values.decodeIfPresent([String: String].self, forKey: .moduleErrors) ?? moduleErrors
        disabledModules = try values.decodeIfPresent([String].self, forKey: .disabledModules) ?? disabledModules
        account = try values.decodeIfPresent(Account.self, forKey: .account)
        running = try values.decodeIfPresent(Bool.self, forKey: .running) ?? running
        demo = try values.decodeIfPresent(Bool.self, forKey: .demo) ?? demo
        devices = try values.decodeIfPresent(Int.self, forKey: .devices) ?? devices
        nextBriefing = try values.decodeIfPresent(NextBriefing.self, forKey: .nextBriefing)
        syncs = try values.decodeIfPresent([SyncLog].self, forKey: .syncs) ?? syncs
    }
}

struct Account: Codable, Equatable, Sendable {
    var name: String?
    var className: String?
    var demo = false

    private enum CodingKeys: String, CodingKey {
        case name, demo
        case className = "class"
    }
}

extension Account {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        name = try values.decodeIfPresent(String.self, forKey: .name)
        className = try values.decodeIfPresent(String.self, forKey: .className)
        demo = try values.decodeIfPresent(Bool.self, forKey: .demo) ?? demo
    }
}
