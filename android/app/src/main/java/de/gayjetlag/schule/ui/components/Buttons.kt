package de.gayjetlag.schule.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import de.gayjetlag.schule.ui.theme.LocalContentColor
import de.gayjetlag.schule.ui.theme.Motion
import de.gayjetlag.schule.ui.theme.Radii
import de.gayjetlag.schule.ui.theme.SchulTheme

/** .btn variants. */
enum class ButtonKind { Default, Primary, Ghost }

/**
 * .btn: min height 42 (34 small, 46 large for login and Moodle), radius 6, 14sp/550, press scale 0.98.
 * Disabled = 50% opacity and no clicks.
 */
@Composable
fun Button(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    kind: ButtonKind = ButtonKind.Default,
    small: Boolean = false,
    large: Boolean = false,
    enabled: Boolean = true,
    icon: String? = null,
    minWidth: Dp = 0.dp,
) {
    ButtonBox(onClick, modifier, kind, small, large, enabled, minWidth) {
        if (icon != null) Icon(icon, size = IconSize.Sm)
        Text(text, style = if (small) SchulTheme.type.buttonSmall else SchulTheme.type.button, maxLines = 1)
    }
}

/** Button frame with free content (for a spinning icon or a counter). */
@Composable
fun ButtonBox(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    kind: ButtonKind = ButtonKind.Default,
    small: Boolean = false,
    large: Boolean = false,
    enabled: Boolean = true,
    minWidth: Dp = 0.dp,
    content: @Composable RowScope.() -> Unit,
) {
    val c = SchulTheme.colors
    val (fill, edge, fg) = when (kind) {
        ButtonKind.Default -> Triple(c.surface, c.borderStrong, c.ink)
        ButtonKind.Primary -> Triple(c.primary, c.primary, c.onPrimary)
        ButtonKind.Ghost -> Triple(Color.Transparent, Color.Transparent, c.ink)
    }
    val minH = when {
        large -> 46.dp
        small -> 34.dp
        else -> 42.dp
    }
    CompositionLocalProvider(LocalContentColor provides fg) {
        Row(
            modifier
                .alpha(if (enabled) 1f else 0.5f)
                .tap(enabled = enabled, pressedScale = 0.98f, durationMs = Motion.PRESS, onClick = onClick)
                .defaultMinSize(minWidth = minWidth, minHeight = minH)
                .background(fill, Radii.r6)
                .border(1.dp, edge, Radii.r6)
                .padding(horizontal = if (small) 12.dp else 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}

/** .btn-row: buttons in a wrapping row, gap 8. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun ButtonRow(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    androidx.compose.foundation.layout.FlowRow(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) { content() }
}

/** .link-btn: underlined muted text button. */
@Composable
fun LinkButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Text(
        text,
        modifier
            .alpha(if (enabled) 1f else 0.5f)
            .tap(enabled = enabled, onClick = onClick)
            .padding(vertical = 8.dp),
        style = SchulTheme.type.linkButton,
        color = SchulTheme.colors.muted,
        textDecoration = TextDecoration.Underline,
    )
}

/**
 * .icon-btn: 40x40, radius 10 (6 inside a card or list), press scale 0.96.
 * current = aria-current look (surface fill, inset border). bordered = stepper look.
 * badge is drawn at the top right (see BadgeDot).
 */
@Composable
fun IconButton(
    icon: String,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    iconSize: Dp = IconSize.Md,
    tint: Color = SchulTheme.colors.text,
    current: Boolean = false,
    bordered: Boolean = false,
    enabled: Boolean = true,
    background: Color = Color.Transparent,
    badge: (@Composable () -> Unit)? = null,
) {
    val c = SchulTheme.colors
    val shape = if (LocalInContainer.current) Radii.r6 else Radii.r10
    val fill = when {
        current || bordered -> c.surface
        else -> background
    }
    Box(
        modifier
            .alpha(if (enabled) 1f else 0.5f)
            .tap(enabled = enabled, pressedScale = 0.96f, durationMs = 150, role = Role.Button, onClick = onClick)
            .semantics { this.contentDescription = contentDescription }
            .size(size)
            .background(fill, shape)
            .then(
                when {
                    bordered -> Modifier.border(1.dp, c.borderStrong, shape)
                    current -> Modifier.border(1.dp, c.border, shape)
                    else -> Modifier
                }
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, size = iconSize, tint = tint)
        // Dot at top 3, right 1; the 2dp ring around it lies outside that box
        if (badge != null) Box(Modifier.align(Alignment.TopEnd).offset(x = 1.dp, y = 1.dp)) { badge() }
    }
}

/** .badge-dot: red pill with the count, 2dp bg ring. Hidden when count is 0. */
@Composable
fun BadgeDot(count: Int, modifier: Modifier = Modifier) {
    if (count <= 0) return
    val c = SchulTheme.colors
    val label = if (count > 99) "99+" else count.toString()
    Box(
        modifier
            .background(c.bg, Radii.pill)
            .padding(2.dp)
            .defaultMinSize(minWidth = 17.dp, minHeight = 17.dp)
            .background(c.red, Radii.pill)
            .padding(horizontal = 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = SchulTheme.type.badge, color = c.surface, maxLines = 1)
    }
}

