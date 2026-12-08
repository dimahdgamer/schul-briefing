package de.gayjetlag.schule.ui.screens.einstellungen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.gayjetlag.schule.ui.components.DividedColumn
import de.gayjetlag.schule.ui.components.Input
import de.gayjetlag.schule.ui.components.Select
import de.gayjetlag.schule.ui.components.Switch
import de.gayjetlag.schule.ui.components.Text
import de.gayjetlag.schule.ui.components.TimeInput
import de.gayjetlag.schule.ui.theme.GeistMono
import de.gayjetlag.schule.ui.theme.SchulTheme
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive

// Building blocks of the settings page (.group-body > .card > .field in app.css).

/** Shorthand for one-key patches. */
fun patch(key: String, value: JsonElement): Map<String, JsonElement> = mapOf(key to value)
fun patch(key: String, value: Boolean) = patch(key, JsonPrimitive(value))
fun patch(key: String, value: String) = patch(key, JsonPrimitive(value))
fun patch(key: String, value: Int) = patch(key, JsonPrimitive(value))

/** Segments as AnnotatedString: mono parts in Geist Mono, faint parts faint, bold parts 600. */
@Composable
fun segs(parts: List<Seg>): AnnotatedString {
    val c = SchulTheme.colors
    return buildAnnotatedString {
        parts.forEach { p ->
            val style = SpanStyle(
                fontFamily = if (p.mono) GeistMono else null,
                color = if (p.faint) c.faint else androidx.compose.ui.graphics.Color.Unspecified,
                fontWeight = if (p.bold) FontWeight(600) else null,
            )
            withStyle(style) { append(p.text) }
        }
    }
}

/**
 * The cards of one group body: no frame of their own, 1dp lines between them (.group-body > .card).
 * Each card is a [FieldCard].
 */
@Composable
fun GroupBody(content: @Composable () -> Unit) {
    DividedColumn(Modifier.fillMaxWidth(), content = content)
}

/** A .card inside a group: fields with 1dp lines between them (.field + .field). */
@Composable
fun FieldCard(content: @Composable () -> Unit) {
    DividedColumn(Modifier.fillMaxWidth(), content = content)
}

/** .field: padding 14/18; a row with the control on the right, or stacked (.field.stack). */
@Composable
fun Field(
    modifier: Modifier = Modifier,
    stack: Boolean = false,
    left: (@Composable ColumnScope.() -> Unit)? = null,
    right: (@Composable () -> Unit)? = null,
    below: (@Composable ColumnScope.() -> Unit)? = null,
) {
    if (stack) {
        Column(
            modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp),
            // .field is a flex box with gap 16, also when stacked
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (left != null) Column(content = left)
            below?.invoke(this)
        }
    } else {
        Row(
            modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) { left?.invoke(this) }
            right?.invoke()
        }
    }
}

@Composable
fun FieldLabel(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, style = SchulTheme.type.fieldLabel, color = SchulTheme.colors.ink)
}

@Composable
fun FieldLabel(text: AnnotatedString, modifier: Modifier = Modifier) {
    Text(text, modifier, style = SchulTheme.type.fieldLabel, color = SchulTheme.colors.ink)
}

@Composable
fun FieldHelp(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.padding(top = 2.dp), style = SchulTheme.type.fieldHelp, color = SchulTheme.colors.muted)
}

@Composable
fun FieldHelp(text: AnnotatedString, modifier: Modifier = Modifier) {
    Text(text, modifier.padding(top = 2.dp), style = SchulTheme.type.fieldHelp, color = SchulTheme.colors.muted)
}

/** Label with tags after it (wraps like inline content). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LabelWithTags(label: String, tags: @Composable () -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        FieldLabel(label, Modifier.align(Alignment.CenterVertically))
        tags()
    }
}

/** Field with label, help and a control on the right. */
@Composable
fun SettingRow(label: String, help: String? = null, control: @Composable () -> Unit) {
    Field(left = {
        FieldLabel(label)
        if (help != null) FieldHelp(help)
    }, right = control)
}

/**
 * .field.wrap: label and a wide control (such as Segmented). If the row is too
 * narrow, the control moves below the label instead of squeezing it.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WrapSettingRow(label: String, control: @Composable () -> Unit) {
    FlowRow(
        Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        FieldLabel(label, Modifier.align(Alignment.CenterVertically).padding(end = 16.dp))
        control()
    }
}

/** Toggle row bound to a boolean setting. */
@Composable
fun ToggleRow(store: SettingsStore, key: String, checked: Boolean, label: String, help: String? = null, a11y: String = label) {
    SettingRow(label, help) {
        Switch(checked, { store.save(patch(key, it)) }, contentDescription = a11y)
    }
}

/** Time input bound to a setting. An empty value is not saved (like the web). */
@Composable
fun TimeSetting(store: SettingsStore, key: String, value: String) {
    TimeInput(value, { v -> if (v.isNotEmpty()) store.save(patch(key, v)) })
}

/** Select bound to a numeric setting. */
@Composable
fun NumberSelect(store: SettingsStore, key: String, value: Int, values: List<Int>, label: (Int) -> String) {
    Select(value.toString(), values.map { it.toString() to label(it) }, { v ->
        v.toIntOrNull()?.let { store.save(patch(key, it)) }
    })
}

/**
 * Text input that saves on "change" like the web: when it loses focus or on Done, if the text changed.
 * The text is local, so the server's whitespace cleanup does not jump around while typing.
 */
@Composable
fun TextSetting(store: SettingsStore, key: String, value: String, modifier: Modifier = Modifier, maxLength: Int? = null) {
    var text by remember { mutableStateOf(value) }
    var saved by remember { mutableStateOf(value) }
    val commit = {
        if (text != saved) {
            saved = text
            store.save(patch(key, text))
        }
    }
    Input(
        text,
        { text = it },
        modifier.onFocusChanged { if (!it.hasFocus) commit() },
        maxLength = maxLength,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { commit() }),
    )
}

/** .copy-field: read-only mono input (12.5sp) plus a button. */
@Composable
fun CopyField(value: String, button: @Composable () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) {
            Input(
                value, {}, Modifier.fillMaxWidth(), readOnly = true, mono = true,
                textStyle = SchulTheme.type.inputMono.copy(fontSize = 12.5.sp),
            )
        }
        button()
    }
}
