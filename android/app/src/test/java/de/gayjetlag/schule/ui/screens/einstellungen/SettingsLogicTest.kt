package de.gayjetlag.schule.ui.screens.einstellungen

import de.gayjetlag.schule.net.dto.CourseDto
import de.gayjetlag.schule.net.ApiJson
import de.gayjetlag.schule.net.dto.BusChoice
import de.gayjetlag.schule.net.dto.BusEntry
import de.gayjetlag.schule.net.dto.BusLeg
import de.gayjetlag.schule.net.dto.BusStop
import de.gayjetlag.schule.net.dto.FriendDto
import de.gayjetlag.schule.net.dto.NextBriefing
import de.gayjetlag.schule.net.dto.SettingsDto
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsLogicTest {
    private fun obj(vararg pairs: Pair<String, String?>) =
        JsonObject(pairs.associate { (k, v) -> k to (if (v == null) JsonNull else JsonPrimitive(v)) })

    @Test fun pendingMergesHourMaps() {
        var pending = mergePatch(emptyMap(), mapOf("briefing_by_hour" to obj("1" to "07:00")))
        pending = mergePatch(pending, mapOf("briefing_by_hour" to obj("2" to "07:30"), "poll_interval" to JsonPrimitive(20)))
        pending = mergePatch(pending, mapOf("briefing_by_hour" to obj("1" to "06:55")))
        assertEquals(obj("1" to "06:55", "2" to "07:30"), pending["briefing_by_hour"])
        assertEquals(JsonPrimitive(20), pending["poll_interval"])
        // Other keys are replaced, not merged
        pending = mergePatch(pending, mapOf("poll_interval" to JsonPrimitive(30)))
        assertEquals(JsonPrimitive(30), pending["poll_interval"])
    }

    @Test fun pendingKeepsNullForRemoval() {
        val pending = mergePatch(mapOf("bus_by_hour" to obj("1" to "x")), mapOf("bus_by_hour" to obj("3" to null)))
        assertEquals(JsonNull, pending["bus_by_hour"]!!.jsonObject["3"])
    }

    @Test fun applyLocallyDropsRemovedHours() {
        val entry = JsonObject(mapOf("stop_id" to JsonPrimitive("a"), "time" to JsonPrimitive("07:10")))
        val settings = JsonObject(mapOf("bus_by_hour" to JsonObject(mapOf("1" to entry, "3" to entry))))
        val after = applyLocally(settings, mapOf("bus_by_hour" to obj("3" to null), "bus_enabled" to JsonPrimitive(true)))
        assertEquals(setOf("1"), after["bus_by_hour"]!!.jsonObject.keys)
        val s = ApiJson.decodeFromJsonElement<SettingsDto>(after)
        assertTrue(s.bus_enabled)
        assertEquals("07:10", s.bus_by_hour["1"]!!.time)
        // Defaults for missing keys
        assertEquals("auto", s.briefing_mode)
    }

    @Test fun nextBriefing() {
        assertEquals("Das Morgen-Briefing ist ausgeschaltet.", nextBriefingText(null, false).plain())
        assertEquals("", nextBriefingText(null, true).plain())
        assertEquals(
            "Nächstes Briefing: Dienstag, 8. Dezember um 07:20 (erste Stunde: 2.)",
            nextBriefingText(NextBriefing("2026-12-08", "07:20", "2", "auto"), true).plain(),
        )
        assertEquals(
            "Nächstes Briefing: Dienstag, 8. Dezember um 06:30 (kein Unterricht eingetragen, deshalb die feste Uhrzeit)",
            nextBriefingText(NextBriefing("2026-12-08", "06:30", null, "auto-fallback"), true).plain(),
        )
        assertEquals(
            "Nächstes Briefing: Dienstag, 8. Dezember um 06:30",
            nextBriefingText(NextBriefing("2026-12-08", "06:30", null, "fixed"), true).plain(),
        )
        assertTrue(nextBriefingText(NextBriefing("2026-12-08", "06:30", null, "fixed"), true)[1].mono)
    }

    private val legs = listOf(
        BusLeg("751", "Hbf", "s1", "Am Schließkothen", "D-Am Fettpott", "08:33", "08:40"),
        BusLeg("728", "Benrath", "s2", "D-Am Fettpott", "D-Klemensplatz", "08:43", "08:55"),
    )

    @Test fun connectionText() {
        assertEquals("keine Verbindung", busConnectionText(null).plain())
        assertEquals(
            "07:10 7 ab Schule → Hbf",
            busConnectionText(BusEntry(stop_id = "x", stop_name = "Schule", line = "7", direction = "Hbf", time = "07:10")).plain(),
        )
        assertEquals("07:10 ab Haltestelle", busConnectionText(BusEntry(stop_id = "x", time = "07:10")).plain())
        assertEquals(
            "08:33 751 ab Am Schließkothen · 08:43 728 ab D-Am Fettpott · an 08:55 Klemensplatz",
            busConnectionText(BusEntry(stop_id = "x", time = "08:33", legs = legs, dest_name = "Klemensplatz")).plain(),
        )
        assertEquals(
            "08:33 751 ab Am Schließkothen · 08:43 728 ab D-Am Fettpott · an 08:55 D-Klemensplatz",
            busJourneyText(legs, "").plain(),
        )
    }

    @Test fun choiceText() {
        assertEquals("07:12 7 → Hbf", busChoiceText(BusChoice(time = "07:12", line = "7", direction = "Hbf"), false).plain())
        assertEquals(
            "08:33 → 08:55 751 › 728 · 1× umsteigen in D-Am Fettpott",
            busChoiceText(BusChoice(time = "08:33", arrival = "08:55", changes = 1, legs = legs), true).plain(),
        )
        assertEquals(
            "08:33 → 08:40 751 · direkt",
            busChoiceText(BusChoice(time = "08:33", arrival = "08:40", changes = 0, legs = legs.take(1)), true).plain(),
        )
        assertEquals("Abfahrten ab A am Di 08.12.:", busChoicesIntro(false, "A", "", "2026-12-08"))
        assertEquals("Verbindungen A → B am Di 08.12.:", busChoicesIntro(true, "A", "B", "2026-12-08"))
        assertEquals("Keine Abfahrten ab A vor 08:00 gefunden.", busChoicesEmpty(false, "A", "", "08:00"))
        assertEquals("Keine Verbindung ab A nach B vor 08:00 gefunden.", busChoicesEmpty(true, "A", "B", "08:00"))
    }

    @Test fun journeyEntryKeepsLegs() {
        val e = busEntry(BusChoice(time = "08:33", arrival = "08:55", changes = 1, legs = legs), true, BusStop("s1", "A"), BusStop("d", "Klemensplatz"))
        assertEquals("751", e["line"]!!.jsonPrimitive.content)
        assertEquals("Hbf", e["direction"]!!.jsonPrimitive.content)
        assertEquals("Klemensplatz", e["dest_name"]!!.jsonPrimitive.content)
        assertEquals("s2", e["legs"]!!.jsonArray[1].jsonObject["from_id"]!!.jsonPrimitive.content)
        val d = busEntry(BusChoice(time = "07:12", line = "7", direction = "Hbf"), false, BusStop("s1", "A"), BusStop("", ""))
        assertFalse("legs" in d)
        assertEquals("7", d["line"]!!.jsonPrimitive.content)
    }

    @Test fun busTest() {
        assertEquals("Bus-Meldung gesendet" to false, busTestToast(true, 2, null))
        assertEquals("Kein Gerät registriert" to true, busTestToast(true, 0, null))
        assertEquals("Bus pünktlich" to true, busTestToast(false, 0, "Bus pünktlich"))
        assertEquals("Nichts zu melden" to true, busTestToast(false, 0, null))
    }

    @Test fun validity() {
        assertEquals("Mo 07.12. bis Fr 11.12.", courseValidity("2026-12-07", "2026-12-11"))
        assertEquals("ab Mo 07.12.", courseValidity("2026-12-07", ""))
        assertEquals("bis Fr 11.12.", courseValidity(null, "2026-12-11"))
        assertEquals("", courseValidity("", ""))
        assertEquals(
            "Do · 15:00–17:15 · Andere Schule · ab Mo 07.12.",
            courseSub(CourseDto(label = "Do · 15:00–17:15", place = "Andere Schule", from = "2026-12-07")),
        )
    }

    @Test fun subjectsSortGerman() {
        assertEquals(
            listOf("Biologie", "Deutsch", "Englisch", "Ökologie", "Physik"),
            subjectChoices(listOf("Physik", "Ökologie", "Deutsch", "Biologie"), listOf("Englisch", "Deutsch")),
        )
    }

    @Test fun friendLines() {
        val ago = { _: String? -> "vor 5 Min." }
        assertEquals("zuletzt aktualisiert vor 5 Min.", friendStatusLine(FriendDto(state = "ok"), ago))
        assertEquals("zuletzt aktualisiert vor 5 Min. · Fehler X", friendStatusLine(FriendDto(state = "ok", last_error = "Fehler X"), ago))
        assertTrue(friendStatusLine(FriendDto(state = "needs_login"), ago).startsWith("Das Login stimmt nicht mehr"))
        assertEquals("Nur der Kalender-Link.", friendUiLine(FriendDto(ui = "off")))
        assertEquals("Angeboten. Wird aktiv, sobald dein Freund zustimmt.", friendUiLine(FriendDto(ui = "offered")))
        assertEquals(
            "Nutzt die eigene App mit eigenem Zugangscode. Eigenes Passwort gesetzt.",
            friendUiLine(FriendDto(ui = "on", has_password = true)),
        )
        assertEquals(
            "Nutzt die eigene App mit eigenem Zugangscode. Noch kein eigenes Passwort, der Zugangscode gilt.",
            friendUiLine(FriendDto(ui = "on")),
        )
    }

    @Test fun smallTexts() {
        assertEquals("1 Gerät registriert", devicesText(1))
        assertEquals("0 Geräte registriert", devicesText(0))
        assertEquals("An 1 Gerät gesendet", deliveredText(1))
        assertEquals(null, deliveredText(0))
        assertEquals("alle 15 Min.", pollLabel(15))
        assertEquals("alle 30 Min.", weekendPollLabel(30))
        assertEquals("alle 2 Std.", weekendPollLabel(120))
        assertEquals("Klasse 9b · zuletzt erfolgreich gerade eben", accountLine("9b", "gerade eben"))
        assertEquals("zuletzt erfolgreich noch nie", accountLine("", "noch nie"))
        assertEquals(8, notifyRows().size) // Friends also have Post now: all rows for everybody
        assertEquals("Fehlzeiten", moduleName("absences"))
        assertEquals("unknown", moduleName("unknown"))
    }

    @Test fun statusDecodesAccountObject() {
        val json = """{"account":{"name":"Max M","class":"9b","demo":true},"syncs":[{"id":1,"started_at":"2026-12-07T08:00:00+00:00","ok":1,"changes":3,"trigger":"manual"},{"ok":null,"changes":0}],"next_briefing":{"date":"2026-12-08","time":"07:20","first_hour":null,"mode":"fixed"},"module_errors":{"letters":"kaputt"}}"""
        val s = ApiJson.decodeFromString<de.gayjetlag.schule.net.dto.SettingsStatus>(json)
        assertEquals("9b", s.account!!.className)
        assertEquals(1, s.syncs[0].ok)
        assertEquals(null, s.syncs[1].ok)
        assertEquals("fixed", s.next_briefing!!.mode)
    }
}
