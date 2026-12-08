package de.gayjetlag.schule.ui.screens.einstellungen

import de.gayjetlag.schule.net.dto.CourseDto
import de.gayjetlag.schule.ui.screens.heute.editCourse
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import de.gayjetlag.schule.nav.AppNavigator
import de.gayjetlag.schule.ui.components.Button
import de.gayjetlag.schule.ui.components.Tag
import de.gayjetlag.schule.util.shortDate

/** Group 8: Eigener Unterricht. */
@Composable
fun CoursesGroup(courses: List<CourseDto>, nav: AppNavigator) {
    GroupBody {
        FieldCard {
            Field(stack = true, left = {
                FieldHelp("Unterricht, den der Schulmanager nicht kennt, z. B. ein Kurs an einer anderen Schule. Er steht jede Woche im Plan und zählt für den Schluss. In Ferien und an Feiertagen fällt er aus, eine Beurlaubung gilt auch für ihn.")
            })
            courses.forEach { c ->
                Field(left = {
                    LabelWithTags(c.subject) { Tag("Extern") }
                    FieldHelp(courseSub(c))
                    val next = c.next
                    if (!next.isNullOrEmpty()) {
                        FieldHelp(
                            buildAnnotatedString {
                                append("Nächster Termin: ")
                                withStyle(SpanStyle(fontWeight = FontWeight(600))) { append(shortDate(next)) }
                            },
                        )
                    } else {
                        FieldHelp("Kein Termin in den nächsten vier Monaten. Bitte Wochentag, Gültigkeit und Ferien prüfen.")
                    }
                }, right = {
                    Button("Bearbeiten", { editCourse(c, nav) }, small = true)
                })
            }
            Field(left = {
                Button("+ Eigenen Unterricht eintragen", { editCourse(null, nav) }, small = true)
            })
        }
    }
}
