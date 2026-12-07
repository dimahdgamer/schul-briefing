package de.gayjetlag.schule.ui.screens.aufgaben

import de.gayjetlag.schule.AppContainer
import de.gayjetlag.schule.nav.AppNavigator
import de.gayjetlag.schule.net.dto.Exam
import de.gayjetlag.schule.net.dto.Leave
import de.gayjetlag.schule.net.dto.OwnData
import de.gayjetlag.schule.ui.components.FieldType
import de.gayjetlag.schule.ui.components.SheetField
import de.gayjetlag.schule.ui.components.ToastKind
import de.gayjetlag.schule.ui.components.openSheet
import de.gayjetlag.schule.ui.components.toast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

// Port of editHomework, editExam and editLeave of aufgaben.js.

/** GET /own. On an error: error toast and null, then the sheet does not open. */
private suspend fun loadOwn(): OwnData? = try {
    AppContainer.api.get<OwnData>("/own")
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    toast(e.message ?: e.toString(), ToastKind.Error)
    null
}

private fun json(values: Map<String, String>): JsonObject = JsonObject(values.mapValues { JsonPrimitive(it.value) })

private suspend fun save(path: String, existingId: String?, body: JsonObject) {
    if (existingId != null) AppContainer.api.put<JsonElement>("$path/$existingId", body)
    else AppContainer.api.post<JsonElement>(path, body)
}

private suspend fun remove(path: String, id: String) {
    AppContainer.api.delete<JsonElement>("$path/$id")
}

/** Sheet "Hausaufgabe eintragen" or "Hausaufgabe bearbeiten". existingId is the id of a manual entry. */
internal fun editHomework(existingId: String?, nav: AppNavigator, scope: CoroutineScope) {
    scope.launch {
        val own = loadOwn() ?: return@launch
        // The stored entry: its due is "" when the next lesson of the subject sets it
        val existing = existingId?.let { id -> own.homework.find { it.id == id } }
        openSheet(
            title = if (existing != null) "Hausaufgabe bearbeiten" else "Hausaufgabe eintragen",
            fields = listOf(
                SheetField("subject", "Fach", required = true, list = own.subjects, maxLength = 60, placeholder = "z. B. Mathematik"),
                SheetField("text", "Aufgabe", required = true, maxLength = 500, placeholder = "z. B. Seite 42, Nr. 3"),
                SheetField("due", "Fällig am (optional)", type = FieldType.Date, help = "Leer lassen: fällig in der nächsten Stunde des Fachs."),
            ),
            values = if (existing != null) mapOf("subject" to existing.subject, "text" to existing.text, "due" to existing.due) else emptyMap(),
            submitLabel = if (existing != null) "Speichern" else "Eintragen",
            onSubmit = { values ->
                val assigned = existing?.assigned?.takeIf { it.isNotEmpty() } ?: own.today
                save("/own/homework", existing?.id, json(values + ("assigned" to assigned)))
                toast(if (existing != null) "Hausaufgabe gespeichert" else "Hausaufgabe eingetragen")
                nav.rerender()
            },
            onDelete = existing?.let {
                {
                    remove("/own/homework", it.id)
                    toast("Hausaufgabe gelöscht")
                    nav.rerender()
                }
            },
        )
    }
}

/** Sheet "Klausur eintragen" or "Klausur bearbeiten". The end follows the start (+90 min) until it is changed. */
internal fun editExam(existing: Exam?, nav: AppNavigator, scope: CoroutineScope) {
    scope.launch {
        val own = loadOwn() ?: return@launch
        var endTouched = existing != null
        openSheet(
            title = if (existing != null) "Klausur bearbeiten" else "Klausur eintragen",
            fields = listOf(
                SheetField("subject", "Fach", required = true, list = own.subjects, maxLength = 60, placeholder = "z. B. Mathematik"),
                SheetField("date", "Datum", type = FieldType.Date, required = true),
                SheetField("start", "Von", type = FieldType.Time, required = true, half = true),
                SheetField("end", "Bis", type = FieldType.Time, required = true, half = true),
                SheetField("type", "Art", list = EXAM_TYPES, maxLength = 30),
                SheetField("comment", "Notiz (optional)", maxLength = 200, placeholder = "z. B. Raum"),
            ),
            values = if (existing != null) {
                mapOf(
                    "subject" to existing.subject, "date" to existing.date, "start" to existing.start,
                    "end" to existing.end, "type" to existing.type, "comment" to existing.comment,
                )
            } else {
                mapOf("date" to own.today, "type" to "Klausur")
            },
            submitLabel = if (existing != null) "Speichern" else "Eintragen",
            onChange = { change ->
                if (change.name == "end") endTouched = true
                // Exams mostly take two lessons: suggest the end until the user changes it
                val start = change.values["start"].orEmpty()
                if (change.name == "start" && !endTouched && start.isNotEmpty()) change.set("end", addMinutes(start, 90))
            },
            onSubmit = { values ->
                save("/own/exams", existing?.id, json(values))
                toast(if (existing != null) "Klausur gespeichert" else "Klausur eingetragen")
                nav.rerender()
            },
            onDelete = existing?.let {
                {
                    remove("/own/exams", it.id)
                    toast("Klausur gelöscht")
                    nav.rerender()
                }
            },
        )
    }
}

/** Sheet "Beurlaubung eintragen" or "Beurlaubung bearbeiten". Hours can only be set for a single day. */
internal fun editLeave(existing: Leave?, nav: AppNavigator, scope: CoroutineScope) {
    scope.launch {
        val own = loadOwn() ?: return@launch
        val hours = own.hours.map { it.hour to "${it.hour}. Stunde" }
        openSheet(
            title = if (existing != null) "Beurlaubung bearbeiten" else "Beurlaubung eintragen",
            fields = listOf(
                SheetField("from", "Von", type = FieldType.Date, required = true, half = true),
                SheetField("to", "Bis", type = FieldType.Date, half = true, help = "Leer lassen für einen einzelnen Tag"),
                SheetField(
                    "hour_from", "Ab", type = FieldType.Select, half = true,
                    options = listOf("" to "Ganzer Tag") + hours, visible = ::singleDay,
                ),
                SheetField(
                    "hour_to", "Bis einschließlich", type = FieldType.Select, half = true,
                    options = hours, visible = { singleDay(it) && !it["hour_from"].isNullOrEmpty() },
                ),
                SheetField("reason", "Grund (optional)", maxLength = 200, placeholder = "z. B. Arzttermin"),
            ),
            values = existing?.let(::leaveSheetValues) ?: mapOf("from" to own.today, "to" to "", "hour_from" to "", "hour_to" to "1"),
            submitLabel = if (existing != null) "Speichern" else "Eintragen",
            onChange = { change ->
                // A leave that starts in a lesson must not end before it
                if (change.name == "hour_from") {
                    adjustedHourTo(change.values["hour_from"].orEmpty(), change.values["hour_to"].orEmpty())?.let { change.set("hour_to", it) }
                }
            },
            onSubmit = { values ->
                save("/own/leaves", existing?.id, json(values))
                toast(if (existing != null) "Beurlaubung gespeichert" else "Beurlaubung eingetragen")
                nav.rerender()
            },
            onDelete = existing?.let {
                {
                    remove("/own/leaves", it.id)
                    toast("Beurlaubung gelöscht")
                    nav.rerender()
                }
            },
        )
    }
}
