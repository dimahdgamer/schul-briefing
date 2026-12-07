// TEMP: replace with ui.screens.heute.editCourse after merge
// (and CourseDto with net.dto.CourseDto from net/dto/Heute.kt). Delete this file then.
package de.gayjetlag.schule.ui.screens.einstellungen

import de.gayjetlag.schule.AppContainer
import de.gayjetlag.schule.nav.AppNavigator
import de.gayjetlag.schule.net.body
import de.gayjetlag.schule.ui.components.FieldType
import de.gayjetlag.schule.ui.components.SheetField
import de.gayjetlag.schule.ui.components.openSheet
import de.gayjetlag.schule.ui.components.toast
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/** One own course of GET /own (with label and next date from the server). TEMP copy. */
@Serializable
data class CourseDto(
    val id: String = "",
    val subject: String = "",
    val weekdays: List<Int> = emptyList(),
    val start: String = "",
    val end: String = "",
    val place: String = "",
    val from: String = "",
    val to: String = "",
    val label: String = "",
    val next: String? = null,
)

private val COURSE_DAYS = listOf("0" to "Mo", "1" to "Di", "2" to "Mi", "3" to "Do", "4" to "Fr")

/** Port of forms.js editCourse(existing, ctx). TEMP copy. */
fun editCourse(existing: CourseDto?, nav: AppNavigator) {
    openSheet(
        title = if (existing != null) "Unterricht bearbeiten" else "Eigenen Unterricht eintragen",
        fields = listOf(
            SheetField("subject", "Fach", required = true, maxLength = 60, placeholder = "z. B. Russisch"),
            SheetField("weekdays", "Wochentage", FieldType.Chips, required = true, options = COURSE_DAYS),
            SheetField("start", "Von", FieldType.Time, required = true, half = true),
            SheetField("end", "Bis", FieldType.Time, required = true, half = true),
            SheetField("place", "Ort (optional)", maxLength = 60, placeholder = "z. B. Andere Schule"),
            SheetField("from", "Gültig ab", FieldType.Date, half = true),
            SheetField("to", "Gültig bis", FieldType.Date, half = true, help = "Beide leer: gilt immer"),
        ),
        values = if (existing != null) {
            mapOf(
                "subject" to existing.subject,
                "weekdays" to existing.weekdays.joinToString(","),
                "start" to existing.start,
                "end" to existing.end,
                "place" to existing.place,
                "from" to existing.from,
                "to" to existing.to,
            )
        } else emptyMap(),
        submitLabel = if (existing != null) "Speichern" else "Eintragen",
        onSubmit = { values ->
            val days = values["weekdays"].orEmpty().split(",").filter { it.isNotBlank() }.map { it.trim().toInt() }
            val payload = body(
                "subject" to values["subject"], "weekdays" to days, "start" to values["start"], "end" to values["end"],
                "place" to values["place"], "from" to values["from"], "to" to values["to"],
            )
            if (existing != null) AppContainer.api.put<JsonElement>("/own/courses/${existing.id}", payload)
            else AppContainer.api.post<JsonElement>("/own/courses", payload)
            toast(if (existing != null) "Unterricht gespeichert" else "Unterricht eingetragen")
            nav.rerender()
        },
        onDelete = if (existing != null) {
            {
                AppContainer.api.delete<JsonElement>("/own/courses/${existing.id}")
                toast("Unterricht gelöscht")
                nav.rerender()
            }
        } else null,
    )
}
