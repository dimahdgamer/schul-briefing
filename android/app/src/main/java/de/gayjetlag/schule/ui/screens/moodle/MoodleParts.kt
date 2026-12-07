package de.gayjetlag.schule.ui.screens.moodle

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import de.gayjetlag.schule.ui.components.SectionTitle
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import de.gayjetlag.schule.files.FileOpener
import de.gayjetlag.schule.nav.AppNavigator
import de.gayjetlag.schule.net.dto.MoodleFile
import de.gayjetlag.schule.net.dto.MoodleLink
import de.gayjetlag.schule.ui.components.Button
import de.gayjetlag.schule.ui.components.ButtonKind
import de.gayjetlag.schule.ui.components.Icon
import de.gayjetlag.schule.ui.components.IconSize
import de.gayjetlag.schule.ui.components.LocalInContainer
import de.gayjetlag.schule.ui.components.Tag
import de.gayjetlag.schule.ui.components.Text
import de.gayjetlag.schule.ui.components.ToastKind
import de.gayjetlag.schule.ui.components.Tone
import de.gayjetlag.schule.ui.components.surfaceBox
import de.gayjetlag.schule.ui.components.tap
import de.gayjetlag.schule.ui.components.toast
import de.gayjetlag.schule.ui.theme.Motion
import de.gayjetlag.schule.ui.theme.Radii
import de.gayjetlag.schule.ui.theme.SchulTheme
import de.gayjetlag.schule.ui.theme.motion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** True inside a subsection list: row icons and icon buttons use radius 4 (.mdl-sub). */
val LocalInSub = staticCompositionLocalOf { false }

@Composable
private fun smallShape(): Shape = when {
    LocalInSub.current -> Radii.r4
    LocalInContainer.current -> Radii.r6
    else -> Radii.r10
}

/**
 * .row with full control: padding 14/16 (.mdl-module-head sets a different bottom), gap 14, items at the top.
 * onClick = the whole row is a link; mainModifier = only the main column is (a.row-main).
 */
@Composable
fun MdlRow(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    bottom: Dp = 14.dp,
    mainModifier: Modifier = Modifier,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Row(
        modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.tap(onClick = onClick) else Modifier)
            .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = bottom),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.Top,
    ) {
        leading?.invoke()
        Column(Modifier.weight(1f).then(mainModifier), content = content)
        trailing?.invoke()
    }
}

/** .row-icon (34dp) with a 20dp or, for course rows, a 16dp ("sm") icon. */
@Composable
fun MdlRowIcon(name: String, tone: Tone = Tone.Neutral, small: Boolean = false) {
    val c = SchulTheme.colors
    val shape = if (LocalInSub.current) Radii.r4 else Radii.r6
    Box(Modifier.size(34.dp).background(tone.bg(c), shape), contentAlignment = Alignment.Center) {
        Icon(name, size = if (small) IconSize.Sm else IconSize.Md, tint = tone.fg(c))
    }
}

/** .icon-btn with the radius of its container (10, 6 in a list, 4 in a subsection). */
@Composable
fun MdlIconButton(
    icon: String,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = SchulTheme.colors.text,
    background: Color = Color.Transparent,
    enabled: Boolean = true,
    pressed: Boolean? = null,
) {
    val shape = smallShape()
    Box(
        modifier
            .alpha(if (enabled) 1f else 0.5f)
            .tap(enabled = enabled, pressedScale = 0.96f, durationMs = 150, role = Role.Button, onClick = onClick)
            .semantics {
                this.contentDescription = contentDescription
                if (pressed != null) stateDescription = if (pressed) "an" else "aus"
            }
            .size(40.dp)
            .background(background, shape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, tint = tint)
    }
}

/** .mdl-pin: muted push pin; pressed = violet on violet-bg. */
@Composable
fun PinButton(selected: Boolean, courseName: String, enabled: Boolean, onClick: () -> Unit) {
    val c = SchulTheme.colors
    MdlIconButton(
        "push-pin",
        "${pinLabel(selected)}: $courseName",
        onClick,
        tint = if (selected) c.violet else c.muted,
        background = if (selected) c.violetBg else Color.Transparent,
        enabled = enabled,
        pressed = selected,
    )
}

/**
 * .section with a top margin that you can set. CSS margins collapse (tabs 18 + section 28 = 28).
 * Thus, a section directly below the tabs uses top = 10.
 */
@Composable
fun MdlSection(
    title: String?,
    modifier: Modifier = Modifier,
    aside: String? = null,
    top: Dp = 28.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier.fillMaxWidth().padding(top = top)) {
        if (!title.isNullOrEmpty()) SectionTitle(title, aside = aside)
        content()
    }
}

/** .page-head with the 28sp serif .mdl-course-title and optional actions. */
@Composable
fun CourseHead(title: String, modifier: Modifier = Modifier, actions: (@Composable androidx.compose.foundation.layout.RowScope.() -> Unit)? = null) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 52.dp).padding(top = 6.dp, bottom = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            Modifier.weight(1f).semantics { heading() },
            style = SchulTheme.type.courseTitle,
            color = SchulTheme.colors.ink,
        )
        if (actions != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, content = actions)
    }
}

/** .thread-nav: ghost small button with an arrow, pulled 12dp to the left. */
@Composable
fun BackLink(label: String, onClick: () -> Unit) {
    Row(Modifier.padding(top = 2.dp).offset(x = (-12).dp)) {
        Button(label, onClick, kind = ButtonKind.Ghost, small = true, icon = "arrow-left")
    }
}

/** A plain p.muted with the browser's 15px margins (top and bottom given separately). */
@Composable
fun MutedText(text: String, modifier: Modifier = Modifier, top: Dp = 15.dp, bottom: Dp = 15.dp) {
    Text(text, modifier.padding(top = top, bottom = bottom), style = SchulTheme.type.body, color = SchulTheme.colors.muted)
}

/** <details><summary> line with the disclosure marker (a caret that turns when open). */
@Composable
fun SummaryLine(
    label: String,
    open: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    style: androidx.compose.ui.text.TextStyle = SchulTheme.type.rowSub,
    color: Color = SchulTheme.colors.muted,
) {
    val angle by animateFloatAsState(if (open) 90f else 0f, motion(Motion.CHEVRON), label = "summary")
    Row(
        modifier
            .tap(role = Role.Button, onClick = onToggle)
            .semantics { stateDescription = if (open) "ausgeklappt" else "eingeklappt" },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon("caret-right", Modifier.rotate(angle), size = 12.dp, tint = color)
        Text(label, style = style, color = color)
    }
}

/** .mdl-text: 14sp, line height 1.5, 6dp top margin. The server sends plain text with line breaks. */
@Composable
fun MdlText(text: String, color: Color = SchulTheme.colors.text) {
    Text(
        text,
        Modifier.padding(top = 6.dp),
        style = SchulTheme.type.body.copy(fontSize = 14.sp, lineHeight = 1.5.em),
        color = color,
    )
}

/** textBlock(text, collapse): over 280 characters and collapse = behind "Text anzeigen". */
@Composable
fun TextBlock(text: String?, collapse: Boolean, color: Color = SchulTheme.colors.text) {
    if (text.isNullOrEmpty()) return
    if (collapse && text.length > COLLAPSE_CHARS) {
        var open by rememberSaveable(text) { mutableStateOf(false) }
        Column {
            SummaryLine("Text anzeigen", open, { open = !open }, Modifier.padding(top = 6.dp), style = SchulTheme.type.rowSub)
            if (open) MdlText(text, color)
        }
    } else {
        MdlText(text, color)
    }
}

/** .row-title, with overflow-wrap anywhere for file names. */
@Composable
fun RowTitle(text: String, color: Color = SchulTheme.colors.ink, small: Boolean = false) {
    val t = SchulTheme.type
    Text(text, style = if (small) t.rowTitle.copy(fontSize = 13.5.sp) else t.rowTitle, color = color)
}

@Composable
fun RowSub(text: String) {
    Text(text, Modifier.padding(top = 2.dp), style = SchulTheme.type.rowSub, color = SchulTheme.colors.muted)
}

/**
 * fileRow(): name and "folder · size · dd.MM." with the offline or skip tag. A tap opens the file,
 * the download button saves it to Downloads.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FileRow(courseId: Long, f: MoodleFile, files: FileActions) {
    val c = SchulTheme.colors
    val path = filePath(courseId, f.id)
    MdlRow(
        mainModifier = Modifier.tap { files.view(path, f.name) },
        trailing = {
            MdlIconButton("download-simple", "${f.name} speichern", { files.save("$path?download=1", f.name) })
        },
    ) {
        RowTitle(f.name)
        val meta = fileMeta(f)
        val tag: (@Composable () -> Unit)? = when {
            f.stored -> ({ Tag("offline", tone = Tone.Green) })
            !f.skip.isNullOrEmpty() -> ({ Tag(f.skip) })
            else -> null
        }
        if (tag == null) {
            RowSub(meta)
        } else {
            FlowRow(Modifier.padding(top = 2.dp), verticalArrangement = Arrangement.Center) {
                Text("$meta · ", Modifier.align(Alignment.CenterVertically), style = SchulTheme.type.rowSub, color = c.muted)
                Box(Modifier.align(Alignment.CenterVertically)) { tag() }
            }
        }
    }
}

/** linkRows(): label and a link icon with the host name; opens outside the app. */
@Composable
fun LinkRow(l: MoodleLink, nav: AppNavigator) {
    val c = SchulTheme.colors
    MdlRow(mainModifier = Modifier.tap { nav.openExternal(l.url) }) {
        RowTitle(l.label)
        Row(Modifier.padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon("link", size = IconSize.Sm, tint = c.muted)
            Text(" ${host(l.url)}", style = SchulTheme.type.rowSub, color = c.muted)
        }
    }
}

/** Ghost small button for a link out of the app (external()); nothing without a URL. */
@Composable
fun ExternalButton(url: String?, label: String, nav: AppNavigator, modifier: Modifier = Modifier) {
    if (url.isNullOrEmpty()) return
    Button(label, { nav.openExternal(url) }, modifier, kind = ButtonKind.Ghost, small = true)
}

/** .tile with .mdl-tile value (19sp); note null = no note, "" = an empty note (still a flex item). */
@Composable
fun MdlTile(label: String, value: String, note: String?) {
    val c = SchulTheme.colors
    val t = SchulTheme.type
    CompositionLocalProvider(LocalInContainer provides true) {
        Column(
            Modifier
                .heightIn(min = 104.dp)
                .surfaceBox()
                .padding(horizontal = 18.dp, vertical = 16.dp),
        ) {
            Text(label, style = t.tileLabel, color = c.muted)
            Spacer(Modifier.weight(1f).heightIn(min = 10.dp))
            Text(value, style = t.tileValue.copy(fontSize = 19.sp, lineHeight = 1.25.em), color = c.ink)
            if (note != null) {
                Spacer(Modifier.weight(1f).heightIn(min = 10.dp))
                if (note.isNotEmpty()) Text(note, style = t.tileNote, color = c.muted) else Box(Modifier.size(0.dp))
            }
        }
    }
}

/** Text style of .mdl-sub > details > summary: 14.5sp, weight 600. */
@Composable
fun subSummaryStyle() = SchulTheme.type.body.copy(fontSize = 14.5.sp, fontWeight = FontWeight(600), lineHeight = 1.35.em)

/** Opening and saving Moodle files, with toasts on errors. One file at a time per action. */
class FileActions(
    private val context: android.content.Context,
    private val scope: kotlinx.coroutines.CoroutineScope,
) {
    private val busy = mutableSetOf<String>()

    fun view(path: String, name: String) = run(path) {
        if (!FileOpener.view(context, path, name)) toast("Keine App zum Öffnen dieser Datei gefunden.", ToastKind.Error)
    }

    fun save(path: String, name: String) = run(path) {
        val saved = FileOpener.saveToDownloads(context, path, name)
        toast("In Downloads gespeichert: $saved")
    }

    private fun run(key: String, block: suspend () -> Unit) {
        if (!busy.add(key)) return
        scope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                toast(e.message?.takeIf { it.isNotEmpty() } ?: "Das hat nicht geklappt.", ToastKind.Error)
            } finally {
                busy.remove(key)
            }
        }
    }
}

@Composable
fun rememberFileActions(): FileActions {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    return remember(context, scope) { FileActions(context, scope) }
}
