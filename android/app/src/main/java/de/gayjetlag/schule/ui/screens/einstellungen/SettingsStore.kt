package de.gayjetlag.schule.ui.screens.einstellungen

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import de.gayjetlag.schule.AppContainer
import de.gayjetlag.schule.net.ApiJson
import de.gayjetlag.schule.net.dto.NextBriefing
import de.gayjetlag.schule.net.dto.SettingsDto
import de.gayjetlag.schule.net.dto.SettingsStatus
import de.gayjetlag.schule.ui.components.ToastKind
import de.gayjetlag.schule.ui.components.toast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement

/** Keys whose patches are merged per hour, not replaced (briefing_by_hour, bus_by_hour). */
internal val MERGED_KEYS = setOf("briefing_by_hour", "bus_by_hour")

/**
 * Merges a patch into a settings object (or into the pending batch).
 * Hour maps are merged entry by entry; a JSON null entry stays as null so the server removes it.
 */
fun mergePatch(base: Map<String, JsonElement>, patch: Map<String, JsonElement>): Map<String, JsonElement> {
    val out = base.toMutableMap()
    for ((key, value) in patch) {
        val old = out[key]
        out[key] = if (key in MERGED_KEYS && value is JsonObject && old is JsonObject) JsonObject(old + value) else value
    }
    return out
}

/** Applies a patch to the local settings like the server would: null hour entries are removed. */
fun applyLocally(settings: JsonObject, patch: Map<String, JsonElement>): JsonObject {
    val merged = mergePatch(settings, patch).toMutableMap()
    for (key in MERGED_KEYS) {
        val map = merged[key] as? JsonObject ?: continue
        merged[key] = JsonObject(map.filterValues { it !is JsonNull })
    }
    return JsonObject(merged)
}

/**
 * Auto-save of the settings page (einstellungen.js save/flush):
 * changes are collected in [pending] and sent as one PUT /settings 400 ms after the last change.
 * The answer becomes the new state (with changes made during the request applied again),
 * then the toast "Gespeichert" and a fresh next-briefing line from GET /status.
 */
class SettingsStore(initial: JsonObject, next: NextBriefing?) {
    /** The settings as the user sees them (server state plus unsent changes). */
    var raw by mutableStateOf(initial)
        private set

    /** Typed view of [raw]. */
    var s by mutableStateOf(decode(initial))
        private set

    /** next_briefing of the last /status. */
    var next by mutableStateOf(next)
        private set

    /** Counts the changes of the user, so that a reload can see a change made while it ran. */
    var edits = 0
        private set

    private val pending = mutableMapOf<String, JsonElement>()
    private var timer: Job? = null
    private val sending = Mutex()

    /** Replaces the state after a reload. */
    fun reset(initial: JsonObject, next: NextBriefing?) {
        set(initial)
        this.next = next
    }

    /** save({key: value}): local update now, PUT after 400 ms. */
    fun save(patch: Map<String, JsonElement>) {
        edits++
        set(applyLocally(raw, patch))
        val merged = mergePatch(pending, patch)
        pending.clear()
        pending.putAll(merged)
        timer?.cancel()
        timer = AppContainer.scope.launch {
            delay(DEBOUNCE_MS)
            // From here on a cancel() must not stop the running PUT (main thread, so no race).
            timer = null
            send()
        }
    }

    /** Sends the pending batch now (leaving the page, before a reload or logout). */
    fun flushNow() {
        timer?.cancel()
        if (pending.isEmpty()) return
        AppContainer.scope.launch { send() }
    }

    /** Sends the pending batch and waits for the answer. */
    suspend fun flush() {
        timer?.cancel()
        send()
    }

    private suspend fun send() {
        sending.withLock {
            if (pending.isEmpty()) return
            val body = JsonObject(pending.toMap())
            pending.clear()
            try {
                val fresh = AppContainer.api.put<JsonObject>("/settings", body)
                // Changes made while the request ran stay visible.
                set(applyLocally(fresh, pending))
                toast("Gespeichert")
                refreshNext()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                toast(e.message ?: "Fehler", ToastKind.Error)
            }
        }
    }

    /** Takes a full settings answer from a direct PUT (bus connection). */
    fun accept(fresh: JsonObject) {
        set(applyLocally(fresh, pending))
    }

    /** GET /status for the next-briefing line. Errors do not matter here. */
    suspend fun refreshNext() {
        try {
            next = AppContainer.api.get<SettingsStatus>("/status").next_briefing
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Only a display.
        }
    }

    private fun set(value: JsonObject) {
        raw = value
        s = decode(value)
    }

    companion object {
        const val DEBOUNCE_MS = 400L
        fun decode(value: JsonObject): SettingsDto = ApiJson.decodeFromJsonElement(value)
    }
}

/** Which groups are open. Kept in memory for the whole app session; only "Benachrichtigungen" at first. */
object OpenGroups {
    private val open = mutableStateMapOf("benachrichtigungen" to true)
    fun isOpen(key: String): Boolean = open[key] == true
    fun set(key: String, value: Boolean) {
        open[key] = value
    }
}
