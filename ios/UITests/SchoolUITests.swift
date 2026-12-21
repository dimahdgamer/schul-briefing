import XCTest

// These tests use the demo server. They also save a screenshot of each page for a visual check.
final class SchoolUITests: XCTestCase {
    private var app: XCUIApplication!
    private var isPad: Bool { UIDevice.current.userInterfaceIdiom == .pad }

    override func setUp() {
        super.setUp()
        continueAfterFailure = true
        XCUIDevice.shared.appearance = .dark
        XCUIDevice.shared.orientation = isPad ? .landscapeLeft : .portrait
    }

    private func start(_ route: String = "heute") {
        app = XCUIApplication()
        app.launchEnvironment = [
            "SCHULE_DEMO_SERVER": "http://localhost:8765", "SCHULE_DEMO_PASSWORD": "test", "SCHULE_DEMO_ROUTE": route
        ]
        app.launch()
        XCTAssertTrue(app.buttons["Woche"].firstMatch.waitForExistence(timeout: 60))
        sleep(4)
    }

    private func shot(_ name: String) {
        let image = XCUIScreen.main.screenshot()
        let folder = ProcessInfo.processInfo.environment["SHOTS"] ?? NSTemporaryDirectory()
        let file = URL(fileURLWithPath: folder).appendingPathComponent("\(isPad ? "ipad" : "iphone")-\(name).png")
        try? image.pngRepresentation.write(to: file)
    }

    // The app also has invisible buttons for the keyboard shortcuts. Tap only a visible button.
    private func open(_ title: String) {
        let tab = app.tabBars.buttons[title].firstMatch
        let all = app.buttons.matching(NSPredicate(format: "label == %@", title)).allElementsBoundByIndex
        guard let button = tab.exists ? tab : all.first(where: { $0.frame.minX.isFinite && $0.isHittable }) else {
            XCTFail("No visible button: \(title)")
            return
        }
        button.tap()
        sleep(3)
    }

    private var ownLesson: XCUIElement { app.buttons["Russisch: ausfallen lassen?"].firstMatch }

    private func swipe(_ element: XCUIElement, by distance: CGFloat) {
        let from = element.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5))
        from.press(forDuration: 0.03, thenDragTo: from.withOffset(CGVector(dx: distance, dy: 4)),
                   withVelocity: .fast, thenHoldForDuration: 0)
        sleep(2)
    }

    private var dayTitle: String {
        app.staticTexts.matching(NSPredicate(format: "label MATCHES %@", "^(Montag|Dienstag|Mittwoch|Donnerstag|Freitag), .*"))
            .firstMatch.label
    }

    func testPages() {
        start()
        shot("01-heute")
        app.swipeUp()
        sleep(1)
        shot("02-heute-unten")
        open("Woche")
        shot("03-woche")
        app.swipeUp()
        sleep(1)
        shot("04-woche-unten")
        open("Aufgaben")
        shot("05-aufgaben")
        open("Moodle")
        shot("06-moodle")
        open("Post")
        shot("07-post")
        open("Verlauf")
        shot("08-verlauf")
        open("Einstellungen")
        shot("09-einstellungen")
        XCUIDevice.shared.appearance = .light
        sleep(2)
        shot("10-einstellungen-hell")
        app.buttons["back"].firstMatch.tap()
        sleep(1)
        open("Heute")
        shot("11-heute-hell")
    }

    func testSwipeOnOwnLessonChangesTheDayOnly() {
        start()
        for _ in 0..<3 where !(ownLesson.exists && ownLesson.isHittable) { app.swipeUp(); sleep(1) }
        XCTAssertTrue(ownLesson.isHittable, "The demo data has no own lesson")
        let before = dayTitle
        swipe(ownLesson, by: -220)
        XCTAssertFalse(app.buttons["Fällt aus"].exists, "The swipe opened the menu")
        XCTAssertNotEqual(dayTitle, before, "The swipe did not change the day")
        shot("20-nach-wischen")
    }

    func testVerticalScrollKeepsTheDay() {
        start()
        let before = dayTitle
        app.swipeUp()
        app.swipeDown()
        sleep(1)
        XCTAssertEqual(dayTitle, before)
    }

    func testOwnLessonMenu() {
        start()
        for _ in 0..<3 where !(ownLesson.exists && ownLesson.isHittable) { app.swipeUp(); sleep(1) }
        ownLesson.tap()
        XCTAssertTrue(app.buttons["Fällt aus"].waitForExistence(timeout: 5))
        sleep(1)
        shot("21-kurs-menue")
        app.buttons["Abbrechen"].firstMatch.tap()
        sleep(1)
        XCTAssertFalse(app.buttons["Fällt aus"].exists)
    }

    func testBackButtonAndEdgeSwipe() {
        start("einstellungen")
        let title = app.staticTexts["Einstellungen"].firstMatch
        XCTAssertTrue(app.buttons["back"].firstMatch.waitForExistence(timeout: 10))
        app.buttons["back"].firstMatch.tap()
        sleep(1)
        XCTAssertFalse(app.buttons["back"].exists)
        guard !isPad else { return }
        open("Einstellungen")
        XCTAssertTrue(title.exists)
        let edge = app.coordinate(withNormalizedOffset: CGVector(dx: 0, dy: 0.5))
        edge.press(forDuration: 0.05, thenDragTo: app.coordinate(withNormalizedOffset: CGVector(dx: 0.9, dy: 0.5)))
        sleep(2)
        XCTAssertFalse(app.buttons["back"].exists, "The edge swipe did not go back")
    }

    func testSidebarKeepsIcons() throws {
        try XCTSkipUnless(isPad)
        start("woche")
        if app.buttons["Menü ausklappen"].exists { app.buttons["Menü ausklappen"].tap(); sleep(1) }
        app.buttons["Menü einklappen"].tap()
        sleep(1)
        shot("30-menue-klein")
        open("Aufgaben")
        shot("31-aufgaben-menue-klein")
        open("Woche")
        XCUIDevice.shared.orientation = .portrait
        sleep(2)
        shot("32-woche-hochkant")
        app.buttons["Menü ausklappen"].tap()
        sleep(1)
        shot("33-woche-hochkant-menue")
        XCUIDevice.shared.orientation = .landscapeLeft
    }
}
