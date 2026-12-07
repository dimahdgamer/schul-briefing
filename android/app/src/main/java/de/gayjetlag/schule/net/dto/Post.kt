package de.gayjetlag.schule.net.dto

import kotlinx.serialization.Serializable

/** GET /inbox. */
@Serializable
data class Inbox(
    val threads: List<InboxThread> = emptyList(),
    val letters: List<InboxLetter> = emptyList(),
)

/** A conversation in the inbox (normalize.threads). Without subscription_id it opens in Schulmanager. */
@Serializable
data class InboxThread(
    val id: String? = null,
    val subscription_id: String? = null,
    val subject: String = "",
    val sender: String = "",
    val recipients: String = "",
    val can_answer: Boolean = false,
    val last_at: String? = null,
    val unread: Int = 0,
    val preview: String = "",
    val url: String = "",
)

/** A parent letter (normalize.letters). It always opens in Schulmanager. */
@Serializable
data class InboxLetter(
    val id: String? = null,
    val title: String = "",
    val sender: String = "",
    val sent_at: String? = null,
    val unread: Boolean = false,
    val deadline: String? = null,
    val url: String = "",
)

/** GET /thread/{id}[?before=id]. */
@Serializable
data class ThreadPage(
    val thread: ThreadInfo = ThreadInfo(),
    val items: List<ThreadMessage> = emptyList(),
    val more: Boolean = false,
)

@Serializable
data class ThreadInfo(
    val subscription_id: String = "",
    val subject: String = "",
    val sender: String = "",
    val recipients: String = "",
    val url: String = "",
    val unread: Int = 0,
    val can_answer: Boolean = false,
)

@Serializable
data class ThreadMessage(
    val id: String = "",
    val text: String = "",
    val at: String? = null,
    val sender: String = "",
    val mine: Boolean = false,
    val attachments: List<ThreadAttachment> = emptyList(),
)

/** type is the MIME type, size in bytes (0 = unknown). */
@Serializable
data class ThreadAttachment(
    val id: String = "",
    val name: String = "",
    val type: String = "",
    val size: Long = 0,
)

/** POST /thread/{id}/send. message is missing when Schulmanager gave an unexpected answer. */
@Serializable
data class SendResult(
    val message: ThreadMessage? = null,
    val duplicate: Boolean = false,
)
