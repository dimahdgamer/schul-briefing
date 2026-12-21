import XCTest
@testable import Schule

final class SettingsLogicTests: XCTestCase {
    func testPendingMergesHourMaps() {
        var pending = mergePatch([:], ["briefing_by_hour": ["1": "07:00"]])
        pending = mergePatch(pending, ["briefing_by_hour": ["2": "07:30"], "poll_interval": 20])
        pending = mergePatch(pending, ["briefing_by_hour": ["1": "06:55"]])
        XCTAssertEqual(pending["briefing_by_hour"] as? [String: String], ["1": "06:55", "2": "07:30"])
        XCTAssertEqual(pending["poll_interval"] as? Int, 20)
        pending = mergePatch(pending, ["poll_interval": 30])
        XCTAssertEqual(pending["poll_interval"] as? Int, 30)
    }

    func testPendingKeepsNullForRemoval() {
        let pending = mergePatch(["bus_by_hour": ["1": "x"]], ["bus_by_hour": ["3": NSNull()]])
        XCTAssertTrue((pending["bus_by_hour"] as? SettingsPatch)?["3"] is NSNull)
    }

    func testApplyLocallyDropsRemovedHours() throws {
        let entry = ["stop_id": "a", "time": "07:10"]
        let raw: SettingsPatch = ["bus_by_hour": ["1": entry, "3": entry]]
        let after = applyLocally(raw, ["bus_by_hour": ["3": NSNull()], "bus_enabled": true])
        let settings = try JSONDecoder().decode(SettingsDto.self, from: JSONSerialization.data(withJSONObject: after))
        XCTAssertEqual(Array(settings.busByHour.keys), ["1"])
        XCTAssertTrue(settings.busEnabled)
        XCTAssertEqual(settings.busByHour["1"]?.time, "07:10")
        XCTAssertEqual(settings.briefingMode, "auto")
        let updated = try applyLocally(settings, ["bus_by_hour": ["1": NSNull()], "reminder_days": [1, 7]])
        XCTAssertTrue(updated.busByHour.isEmpty)
        XCTAssertEqual(updated.reminderDays, [1, 7])
        XCTAssertTrue(updated.busEnabled)
    }

    func testNextBriefing() {
        XCTAssertEqual(nextBriefingText(nil, false).plain(), "Das Morgen-Briefing ist ausgeschaltet.")
        XCTAssertEqual(nextBriefingText(nil, true).plain(), "")
        var next = NextBriefing(date: "2026-12-08", time: "07:20", firstHour: "2", mode: "auto")
        XCTAssertEqual(nextBriefingText(next, true).plain(), "Nächstes Briefing: Dienstag, 8. Dezember um 07:20 (erste Stunde: 2.)")
        next = NextBriefing(date: "2026-12-08", time: "06:30", mode: "auto-fallback")
        XCTAssertEqual(nextBriefingText(next, true).plain(), "Nächstes Briefing: Dienstag, 8. Dezember um 06:30 (kein Unterricht eingetragen, deshalb die feste Uhrzeit)")
        next.mode = "fixed"
        XCTAssertEqual(nextBriefingText(next, true).plain(), "Nächstes Briefing: Dienstag, 8. Dezember um 06:30")
        XCTAssertTrue(nextBriefingText(next, true)[1].mono)
    }

    private let legs = [
        BusLeg(line: "751", direction: "Hbf", fromId: "s1", fromName: "Am Schließkothen", toName: "D-Am Fettpott", dep: "08:33", arr: "08:40"),
        BusLeg(line: "728", direction: "Benrath", fromId: "s2", fromName: "D-Am Fettpott", toName: "D-Klemensplatz", dep: "08:43", arr: "08:55")
    ]

    func testConnectionText() {
        XCTAssertEqual(busConnectionText(nil).plain(), "keine Verbindung")
        let school = BusEntry(stopId: "x", stopName: "Schule", line: "7", direction: "Hbf", time: "07:10")
        XCTAssertEqual(busConnectionText(school).plain(), "07:10 7 ab Schule → Hbf")
        XCTAssertEqual(busConnectionText(BusEntry(stopId: "x", time: "07:10")).plain(), "07:10 ab Haltestelle")
        let transfer = BusEntry(stopId: "x", time: "08:33", legs: legs, destName: "Klemensplatz")
        XCTAssertEqual(busConnectionText(transfer).plain(), "08:33 751 ab Am Schließkothen · 08:43 728 ab D-Am Fettpott · an 08:55 Klemensplatz")
        XCTAssertEqual(busJourneyText(legs, "").plain(), "08:33 751 ab Am Schließkothen · 08:43 728 ab D-Am Fettpott · an 08:55 D-Klemensplatz")
    }

    func testChoiceText() {
        let stop = BusChoice(time: "07:12", line: "7", direction: "Hbf")
        let transfer = BusChoice(time: "08:33", arrival: "08:55", changes: 1, legs: legs)
        let direct = BusChoice(time: "08:33", arrival: "08:40", legs: Array(legs.prefix(1)))
        XCTAssertEqual(busChoiceText(stop, false).plain(), "07:12\u{a0}7 → Hbf")
        XCTAssertEqual(busChoiceText(transfer, true).plain(), "08:33 → 08:55\u{a0}751 › 728 · 1× umsteigen in D-Am Fettpott")
        XCTAssertEqual(busChoiceText(direct, true).plain(), "08:33 → 08:40\u{a0}751 · direkt")
        XCTAssertEqual(busChoicesIntro(false, "A", "", "2026-12-08"), "Abfahrten ab A am Di 08.12.:")
        XCTAssertEqual(busChoicesIntro(true, "A", "B", "2026-12-08"), "Verbindungen A → B am Di 08.12.:")
        XCTAssertEqual(busChoicesEmpty(false, "A", "", "08:00"), "Keine Abfahrten ab A vor 08:00 gefunden.")
        XCTAssertEqual(busChoicesEmpty(true, "A", "B", "08:00"), "Keine Verbindung ab A nach B vor 08:00 gefunden.")
    }

    func testJourneyEntryKeepsLegs() {
        let stop = BusStop(id: "s1", name: "A")
        let transfer = BusChoice(time: "08:33", arrival: "08:55", changes: 1, legs: legs)
        let entry = busEntry(transfer, true, stop, BusStop(id: "d", name: "Klemensplatz"))
        XCTAssertEqual(entry["line"] as? String, "751")
        XCTAssertEqual(entry["direction"] as? String, "Hbf")
        XCTAssertEqual(entry["dest_name"] as? String, "Klemensplatz")
        XCTAssertEqual((entry["legs"] as? [[String: String]])?[1]["from_id"], "s2")
        let direct = busEntry(BusChoice(time: "07:12", line: "7", direction: "Hbf"), false, stop, BusStop())
        XCTAssertNil(direct["legs"])
        XCTAssertEqual(direct["line"] as? String, "7")
    }

    func testBusTest() {
        XCTAssertTrue(busTestToast(true, 2, nil) == ("Bus-Meldung gesendet", false))
        XCTAssertTrue(busTestToast(true, 0, nil) == ("Kein Gerät registriert", true))
        XCTAssertTrue(busTestToast(false, 0, "Bus pünktlich") == ("Bus pünktlich", true))
        XCTAssertTrue(busTestToast(false, 0, nil) == ("Nichts zu melden", true))
    }

    func testValidity() {
        XCTAssertEqual(courseValidity("2026-12-07", "2026-12-11"), "Mo 07.12. bis Fr 11.12.")
        XCTAssertEqual(courseValidity("2026-12-07", ""), "ab Mo 07.12.")
        XCTAssertEqual(courseValidity(nil, "2026-12-11"), "bis Fr 11.12.")
        XCTAssertEqual(courseValidity("", ""), "")
        let course = CourseDto(place: "Andere Schule", from: "2026-12-07", label: "Do · 15:00–17:15")
        XCTAssertEqual(courseSub(course), "Do · 15:00–17:15 · Andere Schule · ab Mo 07.12.")
    }

    func testSubjectsSortGerman() {
        XCTAssertEqual(subjectChoices(["Physik", "Ökologie", "Deutsch", "Biologie"], ["Englisch", "Deutsch"]),
                       ["Biologie", "Deutsch", "Englisch", "Ökologie", "Physik"])
    }

    func testFriendLines() {
        let ago = { (_: String?) in "vor 5 Min." }
        XCTAssertEqual(friendStatusLine(FriendDto(state: "ok"), ago), "zuletzt aktualisiert vor 5 Min.")
        XCTAssertEqual(friendStatusLine(FriendDto(state: "ok", lastError: "Fehler X"), ago), "zuletzt aktualisiert vor 5 Min. · Fehler X")
        XCTAssertTrue(friendStatusLine(FriendDto(state: "needs_login"), ago).hasPrefix("Das Login stimmt nicht mehr"))
        XCTAssertEqual(friendUiLine(FriendDto(ui: "off")), "Nur der Kalender-Link.")
        XCTAssertEqual(friendUiLine(FriendDto(ui: "offered")), "Angeboten. Wird aktiv, sobald dein Freund zustimmt.")
        XCTAssertEqual(friendUiLine(FriendDto(ui: "on", hasPassword: true)), "Nutzt die eigene App mit eigenem Zugangscode. Eigenes Passwort gesetzt.")
        XCTAssertEqual(friendUiLine(FriendDto(ui: "on")), "Nutzt die eigene App mit eigenem Zugangscode. Noch kein eigenes Passwort, der Zugangscode gilt.")
    }

    func testSmallTexts() {
        XCTAssertEqual(devicesText(1), "1 Gerät registriert")
        XCTAssertEqual(devicesText(0), "0 Geräte registriert")
        XCTAssertEqual(deliveredText(1), "An 1 Gerät gesendet")
        XCTAssertNil(deliveredText(0))
        XCTAssertEqual(pollLabel(15), "alle 15 Min.")
        XCTAssertEqual(weekendPollLabel(30), "alle 30 Min.")
        XCTAssertEqual(weekendPollLabel(120), "alle 2 Std.")
        XCTAssertEqual(accountLine("9b", "gerade eben"), "Klasse 9b · zuletzt erfolgreich gerade eben")
        XCTAssertEqual(accountLine("", "noch nie"), "zuletzt erfolgreich noch nie")
        XCTAssertEqual(notifyRows().count, 8)
        XCTAssertEqual(moduleName("absences"), "Fehlzeiten")
        XCTAssertEqual(moduleName("unknown"), "unknown")
    }

    func testStatusDecodesAccountObject() throws {
        let json = #"{"account":{"name":"Max M","class":"9b","demo":true},"syncs":[{"id":1,"started_at":"2026-12-07T08:00:00+00:00","ok":1,"changes":3,"trigger":"manual"},{"ok":null,"changes":0}],"next_briefing":{"date":"2026-12-08","time":"07:20","first_hour":null,"mode":"fixed"},"module_errors":{"letters":"kaputt"}}"#
        let status = try JSONDecoder().decode(SettingsStatus.self, from: Data(json.utf8))
        XCTAssertEqual(status.account?.className, "9b")
        XCTAssertEqual(status.syncs[0].ok, 1)
        XCTAssertNil(status.syncs[1].ok)
        XCTAssertEqual(status.nextBriefing?.mode, "fixed")
    }
}
