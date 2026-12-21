import Foundation
import XCTest
@testable import Schule

final class StorageTests: XCTestCase {
    func testAppGroupUsesOnlyAccessibleContainers() {
        let home = URL(fileURLWithPath: "/sample/group")
        var attempted: [String] = []
        let signed = AppGroup.resolve(
            alternate: ["group.renamed", "group.other"], bundleIdentifier: "org.test.school.widgets", isExtension: true
        ) { name in
            attempted.append(name)
            return name == "group.org.test.school" ? home : nil
        }
        XCTAssertEqual(attempted, ["group.renamed", "group.org.test.school"])
        XCTAssertEqual(signed?.identifier, "group.org.test.school")
        XCTAssertEqual(signed?.container, home)
        XCTAssertNil(AppGroup.resolve(alternate: [], bundleIdentifier: nil, isExtension: false) { _ in nil })
    }

    func testAppAndExtensionChooseSameGroupAfterResigning() {
        for alternate in [[], ["group.changed.by.signer"]] {
            let app = AppGroup.resolve(alternate: alternate, bundleIdentifier: "de.example.ios.team", isExtension: false) {
                _ in FileManager.default.temporaryDirectory
            }
            let widget = AppGroup.resolve(alternate: alternate, bundleIdentifier: "de.example.ios.widgets.team", isExtension: true) {
                _ in FileManager.default.temporaryDirectory
            }
            XCTAssertEqual(app?.identifier, widget?.identifier)
            XCTAssertEqual(app?.identifier, alternate.first ?? "group.de.example.ios.team")
        }
        let fallback = "group.de.gayjetlag.schule.ios"
        XCTAssertEqual(AppGroup.resolve(alternate: [], bundleIdentifier: "other.id", isExtension: false) {
            $0 == fallback ? FileManager.default.temporaryDirectory : nil
        }?.identifier, fallback)
    }

    func testCachePartitionsQueriesAndClears() throws {
        let root = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        let cache = ResponseCache(directory: root)
        defer { cache.clear() }
        XCTAssertNil(cache.storedAt("/overview"))
        XCTAssertTrue(cache.write("/overview", body: Data("{}".utf8)))
        XCTAssertTrue(cache.write("/overview?date=2026-12-22", body: Data("[]".utf8)))
        XCTAssertNotNil(cache.storedAt("/overview"))
        XCTAssertEqual(cache.read("/overview"), Data("{}".utf8))
        XCTAssertEqual(cache.read("/overview?date=2026-12-22"), Data("[]".utf8))
        let files = try FileManager.default.contentsOfDirectory(atPath: root.path)
        XCTAssertEqual(files.count, 2)
        XCTAssertTrue(files.allSatisfy { $0.count == 69 && $0.hasSuffix(".json") })
        cache.clear()
        XCTAssertNil(cache.read("/overview"))
        XCTAssertNil(cache.read("/overview?date=2026-12-22"))
    }

    func testPrivatePathsNeverReachDisk() {
        let root = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        let cache = ResponseCache(directory: root)
        defer { cache.clear() }
        for path in ["/thread/501", "/thread/501?before=1", "/thread/501/file/2/3", "/friend/token",
                     "/friends/123/page-link", "/friends/1/page-link?test=1", "/invite/code", "/%74hread/501", "/thread%2F501", "/test/../thread/501"] {
            XCTAssertFalse(cache.cacheable(path))
            XCTAssertFalse(cache.write(path, body: Data("{}".utf8)))
            XCTAssertNil(cache.read(path))
        }
        XCTAssertTrue(cache.cacheable("/friends"))
        XCTAssertTrue(cache.cacheable("/inbox"))
        XCTAssertFalse(FileManager.default.fileExists(atPath: root.path))
    }

    func testPreferencesAreLocalAndPersistent() throws {
        let suite = "test." + UUID().uuidString
        let defaults = try XCTUnwrap(UserDefaults(suiteName: suite))
        defer { defaults.removePersistentDomain(forName: suite) }
        let prefs = LocalPrefs(defaults: defaults)
        XCTAssertEqual(prefs.theme, .system)
        XCTAssertFalse(prefs.liveLesson)
        prefs.theme = .dark
        prefs.liveLesson = true
        prefs.onlyUnexcused = true
        prefs.hideDone = true
        prefs.setOpen("konto", true)
        let reloaded = LocalPrefs(defaults: defaults)
        XCTAssertEqual(reloaded.theme.title, "Dunkel")
        XCTAssertTrue(reloaded.liveLesson && reloaded.onlyUnexcused && reloaded.hideDone && reloaded.isOpen("konto"))
    }

    func testDebugServerValidation() {
        XCTAssertEqual(SchoolServer.validated(" https://schule.gayjetlag.de/ "), SchoolServer.production)
        XCTAssertEqual(SchoolServer.validated("http://localhost:8765"), "http://localhost:8765")
        XCTAssertNotNil(SchoolServer.validated("http://192.168.10.5:8765"))
        XCTAssertNotNil(SchoolServer.validated("http://schule.local:8765"))
        for bad in ["http://example.org", "https://name:secret@school.org", "https://example.org?password=test",
                    "file:///test", "http://192.168.10.1.example.org", "https://school.org/api", "https://a.org#x"] {
            XCTAssertNil(SchoolServer.validated(bad))
        }
    }

    func testServerMessages() {
        XCTAssertEqual(ApiError.detailOf(Data(#"{"detail":"Falsches Passwort oder falscher Zugangscode"}"#.utf8)),
                       "Falsches Passwort oder falscher Zugangscode")
        XCTAssertEqual(ApiError.detailOf(Data(#"{"detail":[{"msg":"Ungültige Eingabe"}]}"#.utf8)),
                       "Ungültige Eingabe")
        XCTAssertNil(ApiError.detailOf(Data("<html>".utf8)))
        for code in 502...504 {
            XCTAssertEqual(ApiError(code).message, "Der Server antwortet gerade nicht (\(code)). Bitte gleich noch einmal versuchen.")
        }
        XCTAssertEqual(ApiError(500).message, "Fehler 500")
        XCTAssertEqual(ApiError(502, detail: "Hinweis").message, "Hinweis")
    }
}
