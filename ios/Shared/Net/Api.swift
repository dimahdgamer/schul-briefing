import Foundation

enum ApiEvent: Sendable {
    case offline(Bool)
    case unauthorized
    case overviewStored
}

actor Api {
    private let session: Session
    private let store: SharedStore
    private let timeout: TimeInterval?
    private let notify: @MainActor @Sendable (ApiEvent) -> Void
    private(set) var offline = false

    init(store: SharedStore = .shared, timeout: TimeInterval? = nil,
         notify: @escaping @MainActor @Sendable (ApiEvent) -> Void = { _ in }) {
        self.store = store
        self.timeout = timeout
        session = Session(storage: store.cookies, timeout: timeout)
        self.notify = notify
    }

    func get<T: Decodable>(_ path: String) async throws -> T {
        try await send("GET", path)
    }

    func getFresh<T: Decodable>(_ path: String) async throws -> T {
        try await send("GET", path, allowFallback: false)
    }

    func post<T: Decodable>(_ path: String, body: (any Encodable)? = nil) async throws -> T {
        try await send("POST", path, body: body)
    }

    func put<T: Decodable>(_ path: String, body: (any Encodable)? = nil) async throws -> T {
        try await send("PUT", path, body: body)
    }

    func delete<T: Decodable>(_ path: String, body: (any Encodable)? = nil) async throws -> T {
        try await send("DELETE", path, body: body)
    }

    func cached<T: Decodable>(_ path: String) -> T? {
        guard let data = store.cache.read(path) else { return nil }
        return try? JSONDecoder().decode(T.self, from: data)
    }

    func cachedAt(_ path: String) -> Date? { store.cache.storedAt(path) }

    func storeCached<T: Encodable>(_ path: String, value: T) async {
        guard store.role != nil, let data = try? JSONEncoder().encode(value) else { return }
        await save(path, data: data)
    }

    func clearMoodle() { store.clearMoodle() }

    private func save(_ path: String, data: Data) async {
        let overview = path == "/overview" || path.hasPrefix("/overview?")
        // Do not reload the widgets when the server sent the same data again.
        let same = overview && store.cache.read(path) == data
        if store.cache.write(path, body: data), overview, !same { await notify(.overviewStored) }
    }

    private func revision(for path: String) -> String {
        store.accountRevision + (ResponseCache.isMoodle(path) ? ":" + store.moodleRevision : "")
    }

    private func request(_ method: String, _ path: String, body: Data? = nil) throws -> URLRequest {
        var request = try session.request(server: store.server, method: method, path: path, body: body)
        if let timeout { request.timeoutInterval = timeout }
        return request
    }

    private func send<T: Decodable>(_ method: String, _ path: String, body: (any Encodable)? = nil, allowFallback: Bool = true) async throws -> T {
        let version = revision(for: path)
        let payload = try body.map { try JSONEncoder().encode($0) }
        let request = try request(method, path, body: payload)
        let useCache = method == "GET" && store.cache.cacheable(path)
        let data: Data
        let response: URLResponse
        do {
            (data, response) = try await session.client.data(for: request)
        } catch {
            let failure = await transportError(error, path: path, version: version)
            guard version == revision(for: path), !Task.isCancelled else { throw CancellationError() }
            if allowFallback, (failure as? ApiError)?.status == 0, useCache, let stored: T = cached(path) { return stored }
            throw failure
        }
        let http = try await check(response, path: path, version: version, data: data)
        let value: T = try decode(data, response: http)
        guard version == revision(for: path) else { throw CancellationError() }
        session.acceptCookies(from: http)
        if useCache { await save(path, data: data) }
        guard version == revision(for: path) else { throw CancellationError() }
        if method == "GET" && offline {
            offline = false
            await notify(.offline(false))
        }
        guard version == revision(for: path) else { throw CancellationError() }
        return value
    }

    private func decode<T: Decodable>(_ data: Data, response: HTTPURLResponse) throws -> T {
        guard response.mimeType?.lowercased() == "application/json",
              let value = try? JSONDecoder().decode(T.self, from: data) else {
            throw URLError(.cannotParseResponse)
        }
        return value
    }

    private func check(_ response: URLResponse, path: String, version: String, data: Data) async throws -> HTTPURLResponse {
        try Task.checkCancellation()
        guard version == revision(for: path) else { throw CancellationError() }
        guard let http = response as? HTTPURLResponse else { throw URLError(.badServerResponse) }
        if http.statusCode == 401 && path != "/login" {
            clearSession()
            await notify(.unauthorized)
            throw ApiError(401, message: ApiError.notLoggedIn)
        }
        guard (200...299).contains(http.statusCode) else {
            throw ApiError(http.statusCode, detail: ApiError.detailOf(data))
        }
        return http
    }

    private func transportError(_ error: Error, path: String, version: String) async -> Error {
        if Task.isCancelled || (error as? URLError)?.code == .cancelled || version != revision(for: path) {
            return CancellationError()
        }
        guard let failure = error as? URLError else { return error }
        switch failure.code {
        case .notConnectedToInternet, .timedOut, .networkConnectionLost, .cannotFindHost,
             .cannotConnectToHost, .dnsLookupFailed, .internationalRoamingOff,
             .callIsActive, .dataNotAllowed, .resourceUnavailable:
            offline = true
            await notify(.offline(true))
            return ApiError.offline()
        default:
            return failure
        }
    }

    // Download to a private temporary location. Large Moodle files can be streamed by the server.
    func attachment(_ path: String, name: String) async throws -> Attachment {
        guard path.hasPrefix("/moodle/files/") || (path.hasPrefix("/thread/") && path.contains("/file/"))
        else { throw URLError(.badURL) }
        let version = revision(for: path)
        var fileRequest = try request("GET", path)
        fileRequest.setValue("*/*", forHTTPHeaderField: "Accept")
        let location: URL
        let response: URLResponse
        do {
            (location, response) = try await session.client.download(for: fileRequest)
        } catch {
            throw await transportError(error, path: path, version: version)
        }
        defer { try? FileManager.default.removeItem(at: location) }
        var detail = Data()
        if let http = response as? HTTPURLResponse, !(200...299).contains(http.statusCode),
           let handle = try? FileHandle(forReadingFrom: location) {
            detail = (try? handle.read(upToCount: 65536)) ?? Data()
            try? handle.close()
        }
        let http = try await check(response, path: path, version: version, data: detail)
        guard version == revision(for: path) else { throw CancellationError() }
        if path.hasPrefix("/thread/"), let size = try location.resourceValues(forKeys: [.fileSizeKey]).fileSize,
           size > 25 * 1024 * 1024 {
            throw ApiError(413, message: "Der Anhang ist zu groß für die App. Bitte in Schulmanager öffnen.")
        }
        session.acceptCookies(from: http)
        return try Attachment.move(location, response: http, fallback: name)
    }

    func download(_ path: String) async throws -> Data {
        let file = try await attachment(path, name: "Datei")
        defer { file.remove() }
        guard file.preview, file.url.pathExtension.lowercased() != "pdf" else { throw URLError(.cannotDecodeContentData) }
        return try Data(contentsOf: file.url)
    }

    func upload(_ path: String, data: Data, mimeType: String) async throws -> MoodleUpload {
        guard path.hasPrefix("/moodle/assign/"), path.contains("/upload?") else { throw URLError(.badURL) }
        guard !data.isEmpty else { throw ApiError(400, message: "Die Datei ist leer.") }
        guard data.count <= 95 * 1024 * 1024 else {
            throw ApiError(413, message: "Die Datei ist zu groß für die App (höchstens 95 MB).")
        }
        let version = revision(for: path)
        var uploadRequest = try request("POST", path)
        uploadRequest.setValue(mimeType.isEmpty ? "application/octet-stream" : mimeType, forHTTPHeaderField: "Content-Type")
        uploadRequest.timeoutInterval = 300
        let result: Data
        let response: URLResponse
        do {
            (result, response) = try await session.client.upload(for: uploadRequest, from: data)
        } catch {
            throw await transportError(error, path: path, version: version)
        }
        let http = try await check(response, path: path, version: version, data: result)
        guard version == revision(for: path) else { throw CancellationError() }
        let draft: MoodleUpload = try decode(result, response: http)
        guard draft.draft > 0 else { throw URLError(.cannotParseResponse) }
        session.acceptCookies(from: http)
        return draft
    }

    func me() async throws -> Me {
        let current: Me = try await get("/me")
        guard current.authenticated else {
            clearSession()
            await notify(.unauthorized)
            return current
        }
        store.setRole(current.role ?? "owner")
        return current
    }

    func restore() async throws -> Me {
        let previous = store.defaults.string(forKey: "server") ?? SchoolServer.production
        if previous != store.server || !session.hasSession(server: store.server) {
            clearSession()
            store.defaults.set(store.server, forKey: "server")
            return Me()
        }
        return try await me()
    }

    func login(password: String, server: String) async throws -> Me {
        #if DEBUG
        guard let target = SchoolServer.validated(server) else { throw URLError(.badURL) }
        #else
        let target = SchoolServer.production
        #endif
        clearSession()
        let attempt = store.accountRevision
        store.defaults.set(target, forKey: "server")
        do {
            let result: Ok = try await post("/login", body: ["password": password])
            guard result.ok, session.hasSession(server: target) else {
                throw ApiError(401, message: "Anmeldung fehlgeschlagen.")
            }
            let current = try await me()
            guard current.authenticated else { throw ApiError(401, message: ApiError.notLoggedIn) }
            return current
        } catch {
            if store.accountRevision == attempt { clearSession() }
            throw error
        }
    }

    func unseenEvents() async throws -> Int {
        let page: EventsPage = try await get("/events?limit=1")
        return page.unseen
    }

    func logout() async {
        let request = try? session.request(server: store.server, method: "POST", path: "/logout", body: nil)
        clearSession()
        await notify(.unauthorized)
        if let request { _ = try? await session.client.data(for: request) }
    }

    private func clearSession() {
        offline = false
        store.clearAccount()
    }
}
