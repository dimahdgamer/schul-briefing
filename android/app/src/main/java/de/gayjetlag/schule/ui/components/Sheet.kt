package de.gayjetlag.schule.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import de.gayjetlag.schule.ui.theme.LocalReducedMotion
import de.gayjetlag.schule.ui.theme.Motion
import de.gayjetlag.schule.ui.theme.Radii
import de.gayjetlag.schule.ui.theme.SchulColors
import de.gayjetlag.schule.ui.theme.SchulTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Field types of sheet.js. */
enum class FieldType { Text, Date, Time, Select, Chips }

/**
 * One field of openSheet (sheet.js fields[]).
 * options: [value to label] for Select and Chips. list: suggestions for Text (datalist).
 * visible: hides the field; a hidden field is read as "" on submit.
 */
data class SheetField(
    val name: String,
    val label: String,
    val type: FieldType = FieldType.Text,
    val required: Boolean = false,
    val half: Boolean = false,
    val list: List<String>? = null,
    val options: List<Pair<String, String>> = emptyList(),
    val help: String? = null,
    val maxLength: Int? = null,
    val placeholder: String? = null,
    val visible: ((Map<String, String>) -> Boolean)? = null,
)

/** Argument of onChange: the changed field, all (raw) values, and set(name, value) for dependent fields. */
class SheetChange(val name: String, val values: Map<String, String>, val set: (String, String) -> Unit)

internal class SheetSpec(
    val title: String,
    val fields: List<SheetField>,
    val values: Map<String, String?>,
    val submitLabel: String,
    val onSubmit: suspend (Map<String, String>) -> Unit,
    val onDelete: (suspend () -> Unit)?,
    val onChange: ((SheetChange) -> Unit)?,
)

internal object Sheets {
    var current by mutableStateOf<SheetSpec?>(null)
}

/**
 * Port of sheet.js openSheet(): a bottom sheet with a form.
 * values: start values as strings (chips as "0,3", dates "YYYY-MM-DD", times "HH:MM").
 * onSubmit gets the trimmed values; throw an exception to show its message in the sheet.
 * onDelete adds "Löschen" (asks "Diesen Eintrag wirklich löschen?" first).
 */
fun openSheet(
    title: String,
    fields: List<SheetField>,
    values: Map<String, String?> = emptyMap(),
    submitLabel: String = "Speichern",
    onSubmit: suspend (Map<String, String>) -> Unit,
    onDelete: (suspend () -> Unit)? = null,
    onChange: ((SheetChange) -> Unit)? = null,
) {
    Sheets.current = SheetSpec(title, fields, values, submitLabel, onSubmit, onDelete, onChange)
}

/** Closes the open sheet, if any. */
fun closeSheet() {
    Sheets.current = null
}

/** Draws the open sheet. The shell places it over the screens. */
@Composable
fun SheetHost() {
    val spec = Sheets.current ?: return
    androidx.compose.runtime.key(spec) { SheetView(spec) }
}

@Composable
private fun SheetView(spec: SheetSpec) {
    val c = SchulTheme.colors
    val t = SchulTheme.type
    val reduced = LocalReducedMotion.current
    val scope = rememberCoroutineScope()
    val scroll = rememberScrollState()
    val values = remember {
        mutableStateMapOf<String, String>().apply {
            spec.fields.forEach { f ->
                val v = spec.values[f.name] ?: ""
                // Like <select>: a value that is not an option means the first option
                put(f.name, if (f.type == FieldType.Select && f.options.none { it.first == v }) f.options.firstOrNull()?.first ?: v else v)
            }
        }
    }
    var error by remember { mutableStateOf<String?>(null) }
    var invalid by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val anim = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(Unit) { anim.animateTo(1f, tween(if (reduced) 0 else Motion.SHEET_IN, easing = Motion.ease)) }

    fun raw(): Map<String, String> = spec.fields.associate { it.name to (values[it.name] ?: "").trim() }
    fun read(): Map<String, String> {
        val all = raw()
        return spec.fields.associate { f -> f.name to if (f.visible != null && !f.visible.invoke(all)) "" else all.getValue(f.name) }
    }
    fun show(message: String, field: String? = null) {
        error = message
        invalid = field
        scope.launch { scroll.animateScrollTo(0) }
    }
    fun input(name: String, value: String) {
        values[name] = value
        if (invalid == name) invalid = null
        spec.onChange?.invoke(SheetChange(name, raw()) { n, v -> values[n] = v })
    }
    fun run(action: suspend () -> Unit) {
        error = null
        busy = true
        scope.launch {
            try {
                action()
                closeSheet()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                show(e.message?.takeIf { it.isNotEmpty() } ?: "Das hat nicht geklappt.")
            } finally {
                busy = false
            }
        }
    }
    fun submit() {
        val v = read()
        val missing = spec.fields.firstOrNull { it.required && v[it.name].isNullOrEmpty() }
        if (missing != null) {
            show("${missing.label} fehlt.", missing.name)
            return
        }
        run { spec.onSubmit(v) }
    }

    BackHandler { closeSheet() }
    val wide = LocalConfiguration.current.screenWidthDp >= 640
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = anim.value }
            .background(SchulColors.Backdrop)
            .clickable(remember { MutableInteractionSource() }, null) { closeSheet() }
            .statusBarsPadding()
            .imePadding(),
        contentAlignment = if (wide) Alignment.Center else Alignment.BottomCenter,
    ) {
        val shape = if (wide) Radii.lg else Radii.sheet
        Column(
            Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .heightIn(max = maxHeight * 0.92f)
                .graphicsLayer { translationY = (1f - anim.value) * 28f * density }
                .background(c.surface, shape)
                .border(1.dp, c.border, shape)
                .clickable(remember { MutableInteractionSource() }, null) {}
                .semantics { paneTitle = spec.title }
                .verticalScroll(scroll)
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(spec.title, Modifier.weight(1f).semantics { heading() }, style = t.sheetTitle, color = c.ink)
                Button("Abbrechen", { closeSheet() }, kind = ButtonKind.Ghost, small = true)
            }
            if (error != null) {
                Text(
                    error!!,
                    Modifier
                        .fillMaxWidth()
                        .background(c.redBg, Radii.sm)
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                        .semantics { liveRegion = LiveRegionMode.Assertive },
                    style = t.notice,
                    color = c.red,
                )
            }
            SheetGrid(spec.fields, values, raw(), invalid, ::input)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                if (spec.onDelete != null) {
                    Button("Löschen", {
                        scope.launch { if (confirm("Diesen Eintrag wirklich löschen?")) run { spec.onDelete.invoke() } }
                    }, small = true, enabled = !busy)
                } else Spacer(Modifier)
                Button(spec.submitLabel, ::submit, kind = ButtonKind.Primary, enabled = !busy, minWidth = 140.dp)
            }
            if (!wide) Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
        }
    }
}

/** 2-column grid, gap 14/12. A field spans both columns unless half. */
@Composable
private fun SheetGrid(
    fields: List<SheetField>,
    values: Map<String, String>,
    raw: Map<String, String>,
    invalid: String?,
    onInput: (String, String) -> Unit,
) {
    val shown = fields.filter { it.visible == null || it.visible.invoke(raw) }
    // Pack like CSS grid auto-placement: half fields fill a row two by two
    val rows = mutableListOf<List<SheetField>>()
    var pending: SheetField? = null
    for (f in shown) {
        if (f.half) {
            if (pending != null) { rows += listOf(pending, f); pending = null } else pending = f
        } else {
            if (pending != null) { rows += listOf(pending); pending = null }
            rows += listOf(f)
        }
    }
    if (pending != null) rows += listOf(pending)
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        rows.forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { f ->
                    SheetFieldView(f, values[f.name] ?: "", invalid == f.name, Modifier.weight(1f)) { onInput(f.name, it) }
                }
                if (row.size == 1 && row[0].half) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun SheetFieldView(
    field: SheetField,
    value: String,
    isInvalid: Boolean,
    modifier: Modifier,
    onValue: (String) -> Unit,
) {
    val c = SchulTheme.colors
    val t = SchulTheme.type
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(field.label, style = t.fieldLabel, color = if (isInvalid) c.red else c.ink)
        when (field.type) {
            FieldType.Text -> {
                val source = remember { MutableInteractionSource() }
                val focused by source.collectIsFocusedAsState()
                Input(
                    value, onValue, Modifier.fillMaxWidth(),
                    placeholder = field.placeholder, large = true, minHeight = 44.dp,
                    maxLength = field.maxLength, isError = isInvalid, interactionSource = source,
                )
                val list = field.list.orEmpty()
                if (focused && list.isNotEmpty()) {
                    val q = value.trim().lowercase()
                    val matches = list.filter { it.lowercase().contains(q) && !it.equals(value.trim(), ignoreCase = true) }.take(6)
                    if (matches.isNotEmpty()) {
                        ListGroup(shape = Radii.r6) {
                            matches.forEach { m ->
                                Text(
                                    m,
                                    Modifier.fillMaxWidth().tap { onValue(m) }.padding(horizontal = 12.dp, vertical = 10.dp),
                                    style = t.input,
                                    color = c.ink,
                                )
                            }
                        }
                    }
                }
            }
            FieldType.Date -> DateInput(value, onValue, Modifier.fillMaxWidth(), large = true, minHeight = 44.dp, isError = isInvalid, clearable = !field.required)
            FieldType.Time -> TimeInput(value, onValue, Modifier.fillMaxWidth(), large = true, minHeight = 44.dp, isError = isInvalid, clearable = !field.required)
            FieldType.Select -> Select(value, field.options, onValue, Modifier.fillMaxWidth(), large = true, minHeight = 44.dp, isError = isInvalid)
            FieldType.Chips -> {
                val selected = value.split(",").filter { it.isNotEmpty() }.toSet()
                Chips(
                    field.options, selected,
                    { set -> onValue(field.options.map { it.first }.filter { it in set }.joinToString(",")) },
                    isError = isInvalid, label = field.label,
                )
            }
        }
        if (field.help != null) Text(field.help, style = t.fieldHelp, color = c.muted)
    }
}

