package de.gayjetlag.schule.ui.screens.heute

import android.content.Context
import android.net.Uri
import de.gayjetlag.schule.AppContainer
import de.gayjetlag.schule.nav.AppNavigator
import de.gayjetlag.schule.net.body
import de.gayjetlag.schule.net.dto.CourseDto
import de.gayjetlag.schule.net.dto.LessonDto
import de.gayjetlag.schule.ui.components.FieldType
import de.gayjetlag.schule.ui.components.SheetField
import de.gayjetlag.schule.ui.components.openSheet
import de.gayjetlag.schule.ui.components.toast
import de.gayjetlag.schule.util.shortDate
import de.gayjetlag.schule.widget.WidgetRefresh

// Port of frontend/js/forms.js editCourse(): the sheet for an own lesson.
// Heute, Woche and the settings screen use it.

private val COURSE_DAYS = listOf("0" to "Mo", "1" to "Di", "2" to "Mi", "3" to "Do", "4" to "Fr")

private val COURSE_FIELDS = listOf(
    SheetField("subject", "Fach", required = true, maxLength = 60, placeholder = "z. B. Russisch"),
    SheetField("weekdays", "Wochentage", type = FieldType.Chips, required = true, options = COURSE_DAYS),
    SheetField("start", "Von", type = FieldType.Time, required = true, half = true),
    SheetField("end", "Bis", type = FieldType.Time, required = true, half = true),
    SheetField("place", "Ort (optional)", maxLength = 60, placeholder = "z. B. Andere Schule"),
    SheetField("from", "Gültig ab", type = FieldType.Date, half = true),
    SheetField("to", "Gültig bis", type = FieldType.Date, half = true, help = "Beide leer: gilt immer"),
)

/** Start values of the sheet for an existing course (weekdays as "0,3"). */
fun courseValues(existing: CourseDto?): Map<String, String?> {
    if (existing == null) return emptyMap()
    return mapOf(
        "subject" to existing.subject,
        "weekdays" to existing.weekdays.joinToString(","),
        "start" to existing.start,
        "end" to existing.end,
        "place" to existing.place,
        "from" to existing.from,
        "to" to existing.to,
    )
}

/** "0,3" to [0, 3]. */
fun parseWeekdays(value: String?): List<Int> =
    value.orEmpty().split(",").filter { it.isNotBlank() }.mapNotNull { it.trim().toIntOrNull() }

/**
 * Opens "Eigenen Unterricht eintragen" (existing = null) or "Unterricht bearbeiten".
 * Saves with POST /own/courses or PUT /own/courses/{id}; "Löschen" sends DELETE. Then the screen loads again.
 */
fun editCourse(existing: CourseDto?, nav: AppNavigator) {
    val api = AppContainer.api
    openSheet(
        title = if (existing != null) "Unterricht bearbeiten" else "Eigenen Unterricht eintragen",
        fields = COURSE_FIELDS,
        values = courseValues(existing),
        submitLabel = if (existing != null) "Speichern" else "Eintragen",
        onSubmit = { values ->
            val payload = body(
                "subject" to values["subject"].orEmpty(),
                "weekdays" to parseWeekdays(values["weekdays"]),
                "start" to values["start"].orEmpty(),
                "end" to values["end"].orEmpty(),
                "place" to values["place"].orEmpty(),
                "from" to values["from"].orEmpty(),
                "to" to values["to"].orEmpty(),
            )
            if (existing != null) api.send("PUT", "/own/courses/${existing.id}", payload)
            else api.send("POST", "/own/courses", payload)
            toast(if (existing != null) "Unterricht gespeichert" else "Unterricht eingetragen")
            nav.rerender()
        },
        onDelete = existing?.let { course ->
            {
                api.send("DELETE", "/own/courses/${course.id}")
                toast("Unterricht gelöscht")
                nav.rerender()
            }
        },
    )
}

/** Action text for an own lesson, also for TalkBack: "Fällt aus" or, when it is cancelled, "Findet doch statt". */
fun cancelLabel(lesson: LessonDto): String = if (lesson.own_cancelled) "Findet doch statt" else "Fällt aus"

/**
 * heute.js toggleCourse(): cancels an own lesson on this one day, or makes it take place again.
 * All other days of the course stay as they are.
 */
fun toggleCourse(lesson: LessonDto, context: Context, nav: AppNavigator) {
    openSheet(
        title = "${lesson.subject} am ${shortDate(lesson.date)}",
        fields = emptyList(),
        submitLabel = cancelLabel(lesson),
        onSubmit = {
            AppContainer.api.send(
                "POST",
                "/own/courses/${Uri.encode(lesson.course_id)}/cancel",
                body("date" to lesson.date, "cancelled" to !lesson.own_cancelled),
            )
            toast("${lesson.subject} ${if (lesson.own_cancelled) "findet statt" else "fällt aus"}")
            nav.rerender()
            // The stored days and weeks of the widgets are old now.
            WidgetRefresh.poke(context, fetch = true)
        },
    )
}
