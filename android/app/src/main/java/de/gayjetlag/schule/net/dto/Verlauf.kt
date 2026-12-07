package de.gayjetlag.schule.net.dto

import kotlinx.serialization.Serializable

/** One history event (db.py events()). The id is only used for paging with before=. */
@Serializable
data class VerlaufEvent(
    val id: Long = 0,
    val category: String = "",
    val title: String = "",
    val body: String = "",
    val created_at: String? = null,
    val seen: Boolean = false,
    val pushed: Boolean = false,
    val url: String? = null,
)

/** GET /events?limit=40[&before=id]. */
@Serializable
data class VerlaufPage(
    val items: List<VerlaufEvent> = emptyList(),
    val unseen: Int = 0,
)
