import Foundation

enum SchoolServer {
    static let production = "https://schule.gayjetlag.de"

    static func validated(_ input: String) -> String? {
        let address = input.trimmingCharacters(in: .whitespacesAndNewlines)
        guard var parts = URLComponents(string: address),
              let scheme = parts.scheme?.lowercased(), let host = parts.host?.lowercased(),
              !host.isEmpty, parts.user == nil, parts.password == nil, parts.query == nil,
              parts.fragment == nil, parts.path.isEmpty || parts.path == "/",
              (1...65535).contains(parts.port ?? 443) else { return nil }
        guard scheme == "https" || (scheme == "http" && isLocal(host)) else { return nil }
        parts.scheme = scheme
        parts.host = host
        parts.path = ""
        return parts.url?.absoluteString
    }

    private static func isLocal(_ host: String) -> Bool {
        if host == "localhost" || host == "[::1]" || host == "::1" || host.hasSuffix(".local") { return true }
        let fields = host.split(separator: ".", omittingEmptySubsequences: false)
        if fields.count == 1 { return !host.contains(":") && host.contains(where: { $0.isLetter }) }
        let bytes = fields.compactMap { UInt8($0) }
        guard fields.count == 4, bytes.count == 4, bytes.map({ String($0) }).joined(separator: ".") == host
        else { return false }
        return bytes[0] == 10 || bytes[0] == 127 ||
            (bytes[0] == 172 && (16...31).contains(bytes[1])) ||
            (bytes[0] == 192 && bytes[1] == 168) || (bytes[0] == 169 && bytes[1] == 254)
    }
}

// API endpoints are final. Never forward a password or session to a redirect.
private final class NoRedirects: NSObject, URLSessionTaskDelegate {
    func urlSession(
        _ session: URLSession, task: URLSessionTask,
        willPerformHTTPRedirection response: HTTPURLResponse,
        newRequest request: URLRequest, completionHandler: @escaping (URLRequest?) -> Void
    ) {
        completionHandler(nil)
    }
}

final class Session {
    static let cookieName = "schule_session"
    static let connectionTimeout: TimeInterval = 15
    static let transferTimeout: TimeInterval = 60

    private let storage: HTTPCookieStorage
    let client: URLSession

    init(storage: HTTPCookieStorage, timeout: TimeInterval? = nil) {
        self.storage = storage
        let config = URLSessionConfiguration.ephemeral
        config.urlCache = nil
        config.requestCachePolicy = .reloadIgnoringLocalCacheData
        config.urlCredentialStorage = nil
        config.httpCookieStorage = storage
        // Commit cookies explicitly only after the account generation was checked.
        config.httpShouldSetCookies = false
        config.timeoutIntervalForRequest = timeout ?? Self.transferTimeout
        if let timeout { config.timeoutIntervalForResource = timeout }
        config.waitsForConnectivity = false
        client = URLSession(configuration: config, delegate: NoRedirects(), delegateQueue: nil)
    }

    deinit { client.invalidateAndCancel() }

    private func sessionCookies(for url: URL) -> [HTTPCookie] {
        (storage.cookies(for: url) ?? []).filter {
            $0.name == Self.cookieName && ($0.expiresDate ?? .distantFuture) > Date()
        }
    }

    func hasSession(server: String) -> Bool {
        guard let url = URL(string: server + "/api/me") else { return false }
        return !sessionCookies(for: url).isEmpty
    }

    func request(server: String, method: String, path: String, body: Data?) throws -> URLRequest {
        guard path.hasPrefix("/"), !path.contains("#"),
              let url = URL(string: server + "/api" + path) else { throw URLError(.badURL) }
        var request = URLRequest(url: url)
        request.httpMethod = method
        request.httpShouldHandleCookies = false
        request.cachePolicy = .reloadIgnoringLocalCacheData
        // URLSession has no separate socket connect deadline. Bound the identity probe.
        request.timeoutInterval = path == "/me" ? Self.connectionTimeout : Self.transferTimeout
        request.setValue("application/json", forHTTPHeaderField: "Accept")
        let version = Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "1.0"
        request.setValue("SchuleiOS/" + version, forHTTPHeaderField: "User-Agent")
        if let body {
            request.httpBody = body
            request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        }
        let cookies = sessionCookies(for: url)
        if !cookies.isEmpty && path != "/login" {
            for (field, value) in HTTPCookie.requestHeaderFields(with: cookies) {
                request.setValue(value, forHTTPHeaderField: field)
            }
        }
        return request
    }

    func acceptCookies(from response: HTTPURLResponse) {
        guard let url = response.url, let header = response.value(forHTTPHeaderField: "Set-Cookie") else { return }
        let cookies = HTTPCookie.cookies(withResponseHeaderFields: ["Set-Cookie": header], for: url)
        for cookie in cookies where cookie.name == Self.cookieName {
            guard cookie.domain.lowercased().trimmingCharacters(in: CharacterSet(charactersIn: ".")) == url.host?.lowercased()
            else { continue }
            if (cookie.expiresDate ?? .distantFuture) <= Date() {
                storage.deleteCookie(cookie)
            } else {
                storage.setCookie(cookie)
            }
        }
    }
}
