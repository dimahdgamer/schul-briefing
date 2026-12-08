package de.gayjetlag.schule.net.dto

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

// Shared DTOs only. Every screen keeps its own DTOs in net/dto/<Name>.kt.

/** GET /me. role is "owner" or "friend"; null when not logged in. */
@Serializable
data class Me(
    val authenticated: Boolean = false,
    val role: String? = null,
    val label: String? = null,
    val demo: Boolean = false,
    val build: String? = null,
    val commit: String? = null,
) {
    val isOwner: Boolean get() = (role ?: "owner") == "owner"
}

/** {"ok": true} answers. */
@Serializable
data class Ok(val ok: Boolean = false)

/** GET /events?before=&limit=. Items stay raw here; the Verlauf screen has its own DTO. */
@Serializable
data class EventsPage(
    val items: List<JsonElement> = emptyList(),
    val unseen: Int = 0,
)

/** GET /status (service.py status()). */
@Serializable
data class Status(
    val last_success: String? = null,
    val last_attempt: String? = null,
    val last_error: String? = null,
    val module_errors: JsonObject? = null,
    val disabled_modules: List<String> = emptyList(),
    val account: Account? = null,
    val running: Boolean = false,
    val demo: Boolean = false,
    val devices: Int = 0,
    val next_briefing: JsonElement? = null,
)

/** "account" in GET /status and /overview. */
@Serializable
data class Account(
    val name: String? = null,
    @kotlinx.serialization.SerialName("class") val className: String? = null,
    val demo: Boolean = false,
)
