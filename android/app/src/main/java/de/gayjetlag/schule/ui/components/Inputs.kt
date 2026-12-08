package de.gayjetlag.schule.ui.components

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import de.gayjetlag.schule.ui.theme.Motion
import de.gayjetlag.schule.ui.theme.Radii
import de.gayjetlag.schule.ui.theme.SchulTheme
import de.gayjetlag.schule.ui.theme.motion
import java.time.LocalDate
import java.util.Locale

/**
 * .input: min height 40 (44 in sheets, 46 on login: pass minHeight), padding 0 12, radius 6,
 * 2dp blue focus ring with 1dp offset; isError = 2dp red ring with 2dp offset.
 * large = 16sp text (sheet, login, compose). trailing = content inside the right edge.
 */
@Composable
fun Input(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    large: Boolean = false,
    minHeight: Dp = 40.dp,
    mono: Boolean = false,
    singleLine: Boolean = true,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    maxLength: Int? = null,
    isError: Boolean = false,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    focusRequester: FocusRequester? = null,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    textStyle: TextStyle? = null,
    padding: PaddingValues = PaddingValues(horizontal = 12.dp),
    trailing: (@Composable () -> Unit)? = null,
) {
    val c = SchulTheme.colors
    val t = SchulTheme.type
    val focused by interactionSource.collectIsFocusedAsState()
    val style = (textStyle ?: when {
        mono && large -> t.inputMonoLarge
        mono -> t.inputMono
        large -> t.inputLarge
        else -> t.input
    }).copy(color = c.ink)
    BasicTextField(
        value = value,
        onValueChange = { v -> onValueChange(if (maxLength != null) v.take(maxLength) else v) },
        modifier = modifier
            .outline(isError, c.red, 6.dp, offset = 2.dp)
            .outline(focused && !isError, c.blue, 6.dp, offset = 1.dp)
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier),
        enabled = enabled,
        readOnly = readOnly,
        textStyle = style,
        singleLine = singleLine,
        maxLines = maxLines,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        visualTransformation = visualTransformation,
        interactionSource = interactionSource,
        cursorBrush = SolidColor(c.ink),
        decorationBox = { inner ->
            Row(
                Modifier
                    .defaultMinSize(minHeight = minHeight)
                    .background(c.surface, Radii.r6)
                    .border(1.dp, c.borderStrong, Radii.r6)
                    .padding(padding),
                verticalAlignment = if (singleLine) Alignment.CenterVertically else Alignment.Top,
            ) {
                Box(Modifier.weight(1f).then(if (singleLine) Modifier else Modifier.padding(vertical = 10.dp))) {
                    if (value.isEmpty() && placeholder != null) {
                        Text(placeholder, style = style, color = c.faint, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    inner()
                }
                trailing?.invoke()
            }
        },
    )
}

/**
 * Password field with the eye button (ui.js passwordField). The button keeps the keyboard open.
 * contentDescription of the button: "Passwort anzeigen" / "Passwort verbergen".
 */
@Composable
fun PasswordField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    large: Boolean = false,
    minHeight: Dp = 40.dp,
    isError: Boolean = false,
    enabled: Boolean = true,
    imeAction: ImeAction = ImeAction.Done,
    onDone: (() -> Unit)? = null,
    focusRequester: FocusRequester? = null,
) {
    var show by rememberSaveable { mutableStateOf(false) }
    val c = SchulTheme.colors
    Input(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        placeholder = placeholder,
        large = large,
        minHeight = minHeight,
        isError = isError,
        enabled = enabled,
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.None,
            autoCorrectEnabled = false,
            keyboardType = KeyboardType.Password,
            imeAction = imeAction,
        ),
        keyboardActions = KeyboardActions(onDone = { onDone?.invoke() }, onGo = { onDone?.invoke() }),
        visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation(),
        focusRequester = focusRequester,
        padding = PaddingValues(start = 12.dp, end = 3.dp),
        trailing = {
            val label = if (show) "Passwort verbergen" else "Passwort anzeigen"
            Box(
                Modifier
                    .size(40.dp)
                    .background(Color.Transparent, Radii.r3)
                    .tap(role = Role.Button) { show = !show }
                    .semantics {
                        contentDescription = label
                        stateDescription = if (show) "an" else "aus"
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(if (show) "eye-slash" else "eye", tint = c.muted)
            }
        },
    )
}

/** A field-like box that opens a picker on tap (time, date, select). */
@Composable
private fun PickerBox(
    text: String,
    placeholder: String?,
    onClick: () -> Unit,
    modifier: Modifier,
    minHeight: Dp,
    style: TextStyle,
    isError: Boolean,
    enabled: Boolean,
    trailing: (@Composable () -> Unit)? = null,
) {
    val c = SchulTheme.colors
    Row(
        modifier
            .outline(isError, c.red, 6.dp, offset = 2.dp)
            .defaultMinSize(minHeight = minHeight)
            .background(c.surface, Radii.r6)
            .border(1.dp, c.borderStrong, Radii.r6)
            .tap(enabled = enabled, onClick = onClick)
            .padding(start = 12.dp, end = if (trailing != null) 4.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f)) {
            if (text.isEmpty()) Text(placeholder ?: "", style = style, color = c.faint, maxLines = 1)
            else Text(text, style = style, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        trailing?.invoke()
    }
}

/** Small clear button for optional pickers. */
@Composable
private fun ClearButton(onClear: () -> Unit) {
    Box(
        Modifier.size(36.dp).tap(role = Role.Button, onClick = onClear).semantics { contentDescription = "Leeren" },
        contentAlignment = Alignment.Center,
    ) { Icon("x", size = IconSize.Sm, tint = SchulTheme.colors.muted) }
}

/**
 * Time input "HH:MM" (input type=time): mono, 112dp wide by default; tap opens the 24-hour picker.
 * clearable shows an x when a value is set.
 */
@Composable
fun TimeInput(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier.width(112.dp),
    large: Boolean = false,
    minHeight: Dp = 40.dp,
    isError: Boolean = false,
    enabled: Boolean = true,
    clearable: Boolean = false,
    placeholder: String? = "--:--",
) {
    val context = LocalContext.current
    val t = SchulTheme.type
    PickerBox(
        text = value,
        placeholder = placeholder,
        onClick = {
            val (h, m) = value.split(":").let { (it.getOrNull(0)?.toIntOrNull() ?: 8) to (it.getOrNull(1)?.toIntOrNull() ?: 0) }
            TimePickerDialog(context, { _, hh, mm -> onValueChange(String.format(Locale.ROOT, "%02d:%02d", hh, mm)) }, h, m, true).show()
        },
        modifier = modifier,
        minHeight = minHeight,
        style = if (large) t.inputMonoLarge else t.inputMono,
        isError = isError,
        enabled = enabled,
        trailing = if (clearable && value.isNotEmpty()) ({ ClearButton { onValueChange("") } }) else null,
    )
}

/** Date input "YYYY-MM-DD" (input type=date): shows dd.MM.yyyy; tap opens the date picker. */
@Composable
fun DateInput(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    large: Boolean = false,
    minHeight: Dp = 40.dp,
    isError: Boolean = false,
    enabled: Boolean = true,
    clearable: Boolean = true,
    placeholder: String? = "TT.MM.JJJJ",
) {
    val context = LocalContext.current
    val t = SchulTheme.type
    val date = runCatching { LocalDate.parse(value.take(10)) }.getOrNull()
    val shown = date?.let { String.format(Locale.ROOT, "%02d.%02d.%04d", it.dayOfMonth, it.monthValue, it.year) } ?: ""
    PickerBox(
        text = shown,
        placeholder = placeholder,
        onClick = {
            val d = date ?: LocalDate.now()
            DatePickerDialog(context, { _, y, mo, day -> onValueChange(LocalDate.of(y, mo + 1, day).toString()) }, d.year, d.monthValue - 1, d.dayOfMonth)
                .apply { datePicker.firstDayOfWeek = java.util.Calendar.MONDAY }
                .show()
        },
        modifier = modifier,
        minHeight = minHeight,
        style = if (large) t.inputLarge else t.input,
        isError = isError,
        enabled = enabled,
        trailing = if (clearable && value.isNotEmpty()) ({ ClearButton { onValueChange("") } }) else null,
    )
}

/** select.input: shows the label of the chosen option; tap opens a list below the field. */
@Composable
fun Select(
    value: String,
    options: List<Pair<String, String>>,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    large: Boolean = false,
    minHeight: Dp = 40.dp,
    isError: Boolean = false,
    enabled: Boolean = true,
) {
    var open by remember { mutableStateOf(false) }
    var fieldWidth by remember { mutableStateOf(0) }
    val density = LocalDensity.current
    val c = SchulTheme.colors
    val t = SchulTheme.type
    val style = if (large) t.inputLarge else t.input
    // Like a <select> on the web: as wide as its text, so that a label next to it
    // keeps its space. A caller that wants full width passes Modifier.fillMaxWidth().
    Box(
        modifier
            .width(IntrinsicSize.Max)
            .widthIn(max = 200.dp)
            .onSizeChanged { fieldWidth = it.width },
    ) {
        PickerBox(
            text = options.firstOrNull { it.first == value }?.second ?: options.firstOrNull()?.second.orEmpty(),
            placeholder = null,
            onClick = { open = true },
            modifier = Modifier.fillMaxWidth(),
            minHeight = minHeight,
            style = style,
            isError = isError,
            enabled = enabled,
            trailing = { Icon("caret-right", Modifier.padding(start = 6.dp, end = 8.dp).rotate(90f), size = IconSize.Sm, tint = c.muted) },
        )
        if (open) {
            Popup(
                alignment = Alignment.TopStart,
                onDismissRequest = { open = false },
                properties = PopupProperties(focusable = true),
            ) {
                Column(
                    Modifier
                        .width(with(density) { fieldWidth.toDp() })
                        .heightIn(max = 360.dp)
                        .shadow(8.dp, Radii.sm)
                        .background(c.surface, Radii.sm)
                        .border(1.dp, c.border, Radii.sm)
                        .verticalScroll(rememberScrollState()),
                ) {
                    options.forEach { (v, label) ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .background(if (v == value) c.sunken else Color.Transparent)
                                .tap(role = Role.Button) { open = false; onValueChange(v) }
                                .semantics { selected = v == value }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(label, Modifier.weight(1f), style = style, color = c.ink)
                            if (v == value) Icon("check", size = IconSize.Sm, tint = c.ink)
                        }
                    }
                }
            }
        }
    }
}


/** .switch: 44x26 pill; off = border-strong track, on = ink track; 20dp thumb travels 18dp. */
@Composable
fun Switch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentDescription: String? = null,
) {
    val c = SchulTheme.colors
    val track by animateColorAsState(if (checked) c.ink else c.borderStrong, motion(Motion.SWITCH_TRACK), label = "track")
    val thumbColor by animateColorAsState(if (checked) c.bg else c.surface, motion(Motion.SWITCH_THUMB), label = "thumb")
    val x by animateDpAsState(if (checked) 18.dp else 0.dp, motion(Motion.SWITCH_THUMB), label = "thumbX")
    Box(
        modifier
            .enabledAlpha(enabled)
            .size(44.dp, 26.dp)
            .background(track, Radii.pill)
            .tap(enabled = enabled, role = Role.Switch) { onCheckedChange(!checked) }
            .semantics {
                if (contentDescription != null) this.contentDescription = contentDescription
                stateDescription = if (checked) "an" else "aus"
            },
    ) {
        Box(
            Modifier
                .offset(x = 3.dp + x, y = 3.dp)
                .size(20.dp)
                .shadow(1.dp, CircleShape)
                .background(thumbColor, CircleShape)
        )
    }
}

private fun Modifier.enabledAlpha(enabled: Boolean) = this.alpha(if (enabled) 1f else 0.5f)

/**
 * .chips: multi-select toggles, wrap, gap 6. Each chip 34 high, min 44 wide, mono 13.
 * Pressed = ink fill, bg text.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Chips(
    options: List<Pair<String, String>>,
    selected: Set<String>,
    onChange: (Set<String>) -> Unit,
    modifier: Modifier = Modifier,
    isError: Boolean = false,
    label: String? = null,
) {
    val c = SchulTheme.colors
    FlowRow(
        modifier
            .outline(isError, c.red, 6.dp, offset = 2.dp)
            .semantics { if (label != null) contentDescription = label },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        options.forEach { (value, text) ->
            val on = value in selected
            Box(
                Modifier
                    .defaultMinSize(minWidth = 44.dp)
                    .heightIn(min = 34.dp, max = 34.dp)
                    .background(if (on) c.ink else c.surface, Radii.r6)
                    .border(1.dp, if (on) c.ink else c.borderStrong, Radii.r6)
                    .tap(role = Role.Checkbox) { onChange(if (on) selected - value else selected + value) }
                    .semantics { stateDescription = if (on) "ausgewählt" else "nicht ausgewählt" }
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(text, style = SchulTheme.type.chip, color = if (on) c.bg else c.muted, maxLines = 1)
            }
        }
    }
}

/** .segmented: sunken pill group; the pressed item is a raised surface. */
@Composable
fun Segmented(
    options: List<Pair<String, String>>,
    selected: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = SchulTheme.colors
    Row(
        modifier
            .background(c.sunken, Radii.r9)
            .border(1.dp, c.border, Radii.r9)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        options.forEach { (value, label) ->
            val on = value == selected
            Box(
                Modifier
                    .then(if (on) Modifier.shadow(1.dp, Radii.xs, ambientColor = Color(0x0D000000), spotColor = Color(0x0D000000)) else Modifier)
                    .background(if (on) c.surface else Color.Transparent, Radii.xs)
                    .then(if (on) Modifier.border(1.dp, c.border, Radii.xs) else Modifier)
                    .tap(role = Role.Tab) { onSelect(value) }
                    .semantics { this.selected = on; role = Role.Tab }
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(label, style = SchulTheme.type.segmented, color = if (on) c.ink else c.muted, maxLines = 1)
            }
        }
    }
}
