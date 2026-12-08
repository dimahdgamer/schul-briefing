package de.gayjetlag.schule.net.dto

import de.gayjetlag.schule.ui.screens.einstellungen.CourseDto // TEMP: replace with net.dto.CourseDto (Heute.kt) after merge
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

// DTOs of the Einstellungen screen. Defaults follow db.py DEFAULT_SETTINGS.

/** GET/PUT /settings. The screen keeps the raw JsonObject and decodes this view from it. */
@Serializable
data class SettingsDto(
    val briefing_enabled: Boolean = true,
    val briefing_mode: String = "auto",
    val briefing_time: String = "06:30",
    val briefing_by_hour: Map<String, String> = emptyMap(),
    val evening_enabled: Boolean = false,
    val evening_time: String = "19:00",
    val reminder_enabled: Boolean = true,
    val reminder_time: String = "17:00",
    val reminder_days: List<Int> = emptyList(),
    val notify_lessons: Boolean = true,
    val notify_homework: Boolean = true,
    val notify_exams: Boolean = true,
    val notify_letters: Boolean = true,
    val notify_messages: Boolean = true,
    val notify_calendar: Boolean = true,
    val notify_absences: Boolean = true,
    val notify_moodle: Boolean = true,
    val written_subjects: List<String> = emptyList(),
    val bus_enabled: Boolean = false,
    val bus_stop_id: String = "",
    val bus_stop_name: String = "",
    val bus_line: String = "",
    val bus_dest_id: String = "",
    val bus_dest_name: String = "",
    val bus_mode: String = "fixed",
    val bus_time: String = "07:10",
    val bus_offset: Int = 40,
    val bus_by_hour: Map<String, BusEntry> = emptyMap(),
    val bus_lead: Int = 20,
    val bus_watch: Int = 90,
    val bus_push: String = "problems",
    val poll_interval: Int = 15,
    val poll_start: String = "06:00",
    val poll_end: String = "21:30",
    val weekend_poll_interval: Int = 60,
)

/** One saved bus connection of bus_by_hour. legs only for a journey (with destination). */
@Serializable
data class BusEntry(
    val stop_id: String = "",
    val stop_name: String = "",
    val line: String = "",
    val direction: String = "",
    val time: String = "",
    val legs: List<BusLeg> = emptyList(),
    val dest_name: String = "",
)

/** One ride of a journey. from_id must go back to the server unchanged (db.py _bus_leg checks it). */
@Serializable
data class BusLeg(
    val line: String = "",
    val direction: String = "",
    val from_id: String = "",
    val from_name: String = "",
    val to_name: String = "",
    val dep: String = "",
    val arr: String = "",
)

/** GET /status for this screen. The shared Status in Common.kt types account as a String, which fails. */
@Serializable
data class SettingsStatus(
    val last_success: String? = null,
    val last_error: String? = null,
    val module_errors: Map<String, JsonElement> = emptyMap(),
    val disabled_modules: List<String> = emptyList(),
    val account: StatusAccount? = null,
    val demo: Boolean = false,
    val next_briefing: NextBriefing? = null,
    val syncs: List<SyncLog> = emptyList(),
)

@Serializable
data class StatusAccount(
    val name: String? = null,
    @SerialName("class") val className: String? = null,
)

/** mode: "fixed", "auto" or "auto-fallback". */
@Serializable
data class NextBriefing(
    val date: String? = null,
    val time: String? = null,
    val first_hour: String? = null,
    val mode: String? = null,
)

/** One row of sync_log. ok is 0/1 and null while the sync runs. */
@Serializable
data class SyncLog(
    val started_at: String? = null,
    val trigger: String? = null,
    val ok: Int? = null,
    val changes: Int = 0,
)

/** GET /ical. events_* only for the owner. */
@Serializable
data class IcalLinks(
    val url: String = "",
    val webcal: String = "",
    val events_url: String? = null,
    val events_webcal: String? = null,
)

/** GET /push/devices. Only the count is shown. */
@Serializable
data class PushDevices(val devices: List<JsonElement> = emptyList())

/** GET /bell. */
@Serializable
data class BellDto(val hours: List<BellHour> = emptyList())

@Serializable
data class BellHour(val hour: String = "", val start: String = "", val end: String = "")

/** GET /own: only the parts this screen uses. */
@Serializable
data class OwnSettingsDto(
    val courses: List<CourseDto> = emptyList(),
    val subjects: List<String> = emptyList(),
)

/** GET /friends (owner only). */
@Serializable
data class FriendsDto(
    val friends: List<FriendDto> = emptyList(),
    val invites: List<InviteDto> = emptyList(),
)

/** state: "ok", "waiting", "needs_login". ui: "off", "offered", "on". */
@Serializable
data class FriendDto(
    val id: String = "",
    val label: String = "",
    val state: String = "",
    val ui: String = "off",
    val has_password: Boolean = false,
    val last_success: String? = null,
    val last_error: String? = null,
)

@Serializable
data class InviteDto(
    val token: String = "",
    val label: String = "",
    val expires: String = "",
    val url: String = "",
)

/** GET /bus/stops?q= */
@Serializable
data class BusStops(val items: List<BusStop> = emptyList())

@Serializable
data class BusStop(val id: String = "", val name: String = "")

/**
 * GET /bus/choices. journeys = false: items are departures {time, line, direction};
 * journeys = true: items are journeys {time, arrival, changes, legs}.
 */
@Serializable
data class BusChoices(
    val date: String = "",
    val start: String = "",
    val journeys: Boolean = false,
    val items: List<BusChoice> = emptyList(),
)

@Serializable
data class BusChoice(
    val time: String = "",
    val line: String = "",
    val direction: String = "",
    val arrival: String = "",
    val changes: Int = 0,
    val legs: List<BusLeg> = emptyList(),
)

/** POST /bus/test */
@Serializable
data class BusTestResult(
    val sent: Boolean = false,
    val delivered: Int = 0,
    val text: String? = null,
)

/** {delivered} of /push/test and /briefing/morning/send. */
@Serializable
data class Delivered(val delivered: Int = 0)

/** GET /briefing/{kind}: only the push text is shown. */
@Serializable
data class BriefingPreview(val push: BriefingPush = BriefingPush())

@Serializable
data class BriefingPush(val title: String = "", val body: String = "")

/** POST /sync and /friends/{id}/sync. */
@Serializable
data class SyncResult(
    val ok: Boolean = false,
    val changes: Int = 0,
    val error: String? = null,
)

/** GET /friends/{id}/page-link */
@Serializable
data class PageLink(val url: String = "")
