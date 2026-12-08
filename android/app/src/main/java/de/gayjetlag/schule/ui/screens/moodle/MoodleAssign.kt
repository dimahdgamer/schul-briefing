package de.gayjetlag.schule.ui.screens.moodle

import android.webkit.MimeTypeMap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.gayjetlag.schule.AppContainer
import de.gayjetlag.schule.files.Upload
import de.gayjetlag.schule.nav.AppNavigator
import de.gayjetlag.schule.net.ApiError
import de.gayjetlag.schule.net.body
import de.gayjetlag.schule.net.dto.MoodleAssignment
import de.gayjetlag.schule.net.dto.MoodleUpload
import de.gayjetlag.schule.ui.components.Bento
import de.gayjetlag.schule.ui.components.Button
import de.gayjetlag.schule.ui.components.ButtonKind
import de.gayjetlag.schule.ui.components.Card
import de.gayjetlag.schule.ui.components.Check
import de.gayjetlag.schule.ui.components.Input
import de.gayjetlag.schule.ui.components.ListGroup
import de.gayjetlag.schule.ui.components.ScrollPage
import de.gayjetlag.schule.ui.components.Text
import de.gayjetlag.schule.ui.components.confirm
import de.gayjetlag.schule.ui.components.reveal
import de.gayjetlag.schule.ui.components.tap
import de.gayjetlag.schule.ui.components.toast
import de.gayjetlag.schule.ui.theme.Radii
import de.gayjetlag.schule.ui.theme.SchulTheme
import de.gayjetlag.schule.util.query
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject

/**
 * State of the submission form. The screen keeps it outside the view. Thus a reload (for example, after the
 * file picker) does not remove the picked files and the text. A new instance makes the form empty.
 */
class AssignForm {
    var picked by mutableStateOf<List<Upload.Picked>>(emptyList())

    /** null = not edited yet: show the submitted text. */
    var text by mutableStateOf<String?>(null)

    /** Ids of submitted files whose keep box is unticked. */
    val removed = mutableStateListOf<String>()
    var accepted by mutableStateOf(false)
    var error by mutableStateOf("")
    var busy by mutableStateOf(false)

    /** "Lade hoch 1/2 …" or "Gebe ab …" while sending. */
    var progress by mutableStateOf<String?>(null)
}

/** assignView(): tiles, task, feedback, own submission and the submission form. */
@Composable
fun AssignView(a: MoodleAssignment, today: String, form: AssignForm, nav: AppNavigator, onSubmitted: () -> Unit) {
    val c = SchulTheme.colors
    val info = a.assign
    val closed = !a.can_edit
    val files = rememberFileActions()

    ScrollPage {
        BackLink(a.course.name) { nav.navigate("#/moodle?course=${a.course.id}") }
        CourseHead(a.name, Modifier.reveal(0))
        Bento(Modifier.reveal(0)) {
            MdlTile("Fällig", dueValue(a, today), dueNote(a, today))
            MdlTile("Status", statusLabel(a.status), statusNote(a, today))
        }
        if (!a.text.isNullOrEmpty() || a.files.isNotEmpty() || a.links.isNotEmpty()) {
            MdlSection("Aufgabe", Modifier.reveal(1)) {
                TextBlock(a.text, collapse = false)
                if (a.files.isNotEmpty() || a.links.isNotEmpty()) {
                    ListGroup {
                        a.files.forEach { FileRow(a.course.id, it, files) }
                        a.links.forEach { LinkRow(it, nav) }
                    }
                }
            }
        }
        if (!a.feedback.isNullOrEmpty()) {
            MdlSection("Feedback", Modifier.reveal(2)) { TextBlock(a.feedback, collapse = false) }
        }
        if (a.submitted_files.isNotEmpty()) {
            MdlSection("Deine Abgabe", Modifier.reveal(3)) {
                if (!closed) MutedText("Haken weg: die Datei wird beim nächsten Abgeben entfernt.", top = 5.dp)
                ListGroup {
                    a.submitted_files.forEach { f ->
                        val keep = f.id !in form.removed
                        MdlRow(
                            mainModifier = Modifier.tap { files.view(filePath(a.course.id, f.id), f.name) },
                            leading = if (closed) null else {
                                {
                                    KeepBox(keep, "${f.name} in der Abgabe behalten") {
                                        if (keep) form.removed.add(f.id) else form.removed.remove(f.id)
                                    }
                                }
                            },
                        ) {
                            RowTitle(f.name)
                            RowSub(mdlSize(f.size))
                        }
                    }
                }
            }
        }
        if (!a.submitted_text.isNullOrEmpty() && closed) {
            MdlSection("Dein Text", Modifier.reveal(4)) { TextBlock(a.submitted_text, collapse = false) }
        }
        if (closed) {
            MutedText("Die Abgabe lässt sich nicht mehr ändern.", Modifier.reveal(5))
        } else if (!info.nosubmissions) {
            SubmitForm(a, form, nav, onSubmitted)
        }
        ExternalButton(a.url, "In Moodle öffnen", nav)
    }
}

/** A checkbox whose screen-reader state reads as ticked or not (the shared Check says "erledigt"). */
@Composable
private fun KeepBox(checked: Boolean, label: String, onToggle: () -> Unit) {
    Box(
        Modifier.clearAndSetSemantics {
            contentDescription = label
            stateDescription = if (checked) "angehakt" else "nicht angehakt"
            role = Role.Checkbox
            onClick { onToggle(); true }
        },
    ) {
        Check(checked, { onToggle() })
    }
}

@Composable
private fun SubmitForm(a: MoodleAssignment, form: AssignForm, nav: AppNavigator, onSubmitted: () -> Unit) {
    val c = SchulTheme.colors
    val t = SchulTheme.type
    val info = a.assign
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        // If the user cancels the picker, the list is empty: keep the earlier choice. A new choice replaces it.
        if (uris.isNotEmpty()) form.picked = uris.map { Upload.describe(context, it) }
    }

    fun send(final: Boolean) {
        if (form.busy) return
        val keep = a.submitted_files.filter { it.id !in form.removed }.map { it.id }
        val text = if (info.text_enabled) form.text ?: a.submitted_text.orEmpty() else null
        val hasStatement = info.statement.isNotEmpty()
        val accepted = hasStatement && form.accepted
        form.error = ""
        val problem = validateSubmission(
            info,
            form.picked.map { it.size },
            keep.size,
            text,
            hasStatement,
            accepted,
            final,
        )
        if (problem != null) {
            form.error = problem
            return
        }
        val picked = form.picked
        val names = a.submitted_files.filter { it.id in keep }.map { it.name } + picked.map { it.name }
        val removedNames = a.submitted_files.filter { it.id !in keep }.map { it.name }
        form.busy = true
        scope.launch {
            try {
                if (!confirm(confirmText(a.name, final, names, removedNames))) return@launch
                var draft = 0L
                picked.forEachIndexed { index, file ->
                    form.progress = "Lade hoch ${index + 1}/${picked.size} …"
                    val path = "/moodle/assign/${a.course.id}/${a.cmid}/upload" + query("name" to file.name, "draft" to draft)
                    val answer = try {
                        Upload.post(context, path, file.uri)
                    } catch (e: ApiError) {
                        throw ApiError(e.status, uploadErrorText(e, file.name), e.detail)
                    }
                    draft = if (answer is JsonObject) {
                        AppContainer.api.json.decodeFromJsonElement(MoodleUpload.serializer(), answer).draft
                    } else 0L
                }
                form.progress = "Gebe ab …"
                AppContainer.api.send(
                    "POST",
                    "/moodle/assign/${a.course.id}/${a.cmid}/submit",
                    body("draft" to draft, "keep" to keep, "text" to text, "final" to final, "accept" to accepted),
                )
                toast(if (final) "Abgegeben" else "Entwurf gespeichert")
                onSubmitted()
                nav.rerender()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                form.error = e.message.orEmpty()
            } finally {
                form.busy = false
                form.progress = null
            }
        }
    }

    MdlSection(if (a.status == "submitted") "Abgabe ändern" else "Abgeben", Modifier.reveal(5)) {
        Card(pad = true) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (info.file_enabled) {
                    Text("Dateien hinzufügen", style = t.fieldLabel, color = c.ink)
                    FilePickerBox(form.picked.size, enabled = !form.busy) {
                        picker.launch(pickerTypes(info.types))
                    }
                    form.picked.forEach { p ->
                        Text(
                            listOf(p.name, mdlSize(p.size)).filter { it.isNotEmpty() }.joinToString(" · "),
                            style = t.rowSub,
                            color = c.text,
                        )
                    }
                    val limits = limitsLine(info)
                    if (limits.isNotEmpty()) Text(limits, style = t.fieldHelp, color = c.muted)
                }
                if (info.text_enabled) {
                    Text("Text", style = t.fieldLabel, color = c.ink)
                    Input(
                        form.text ?: a.submitted_text.orEmpty(),
                        { form.text = it },
                        Modifier.fillMaxWidth(),
                        minHeight = 120.dp,
                        singleLine = false,
                    )
                }
                if (info.statement.isNotEmpty()) {
                    Row(
                        Modifier.fillMaxWidth().tap(role = null) { form.accepted = !form.accepted },
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        KeepBox(form.accepted, info.statement) { form.accepted = !form.accepted }
                        Text(info.statement, Modifier.weight(1f), style = t.body.copy(fontSize = 13.5.sp), color = c.text)
                    }
                }
                Text(
                    form.error,
                    Modifier.heightIn(min = 20.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    style = t.formError,
                    color = c.red,
                )
                Button(
                    form.progress ?: if (info.drafts) "Abgeben" else "Speichern und abgeben",
                    { send(true) },
                    Modifier.fillMaxWidth(),
                    kind = ButtonKind.Primary,
                    enabled = !form.busy,
                )
                if (info.drafts) {
                    Button(
                        "Nur als Entwurf speichern",
                        { send(false) },
                        Modifier.fillMaxWidth(),
                        kind = ButtonKind.Ghost,
                        small = true,
                        enabled = !form.busy,
                    )
                }
            }
        }
    }
}

/** Looks like the web's file input (.input): tap opens the system picker. */
@Composable
private fun FilePickerBox(count: Int, enabled: Boolean, onClick: () -> Unit) {
    val c = SchulTheme.colors
    val t = SchulTheme.type
    Row(
        Modifier
            .fillMaxWidth()
            .tap(enabled = enabled, onClick = onClick)
            .defaultMinSize(minHeight = 40.dp)
            .background(c.surface, Radii.r6)
            .border(1.dp, c.borderStrong, Radii.r6)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Dateien auswählen", style = t.buttonSmall, color = c.ink)
        Text(
            when (count) {
                0 -> "Keine Datei ausgewählt"
                1 -> "1 Datei"
                else -> "$count Dateien"
            },
            Modifier.weight(1f),
            style = t.input,
            color = c.muted,
            maxLines = 1,
        )
    }
}

/** MIME types for the picker: only when every allowed type is a known extension, else everything. */
private fun pickerTypes(types: String): Array<String> {
    val ext = acceptExtensions(types) ?: return arrayOf("*/*")
    val map = MimeTypeMap.getSingleton()
    val mimes = ext.map { map.getMimeTypeFromExtension(it) ?: return arrayOf("*/*") }
    return mimes.distinct().toTypedArray()
}
