package de.gayjetlag.schule.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.gayjetlag.schule.ui.theme.LocalContentColor
import de.gayjetlag.schule.ui.theme.LocalTextStyle
import de.gayjetlag.schule.ui.theme.Motion
import de.gayjetlag.schule.ui.theme.SchulTheme
import de.gayjetlag.schule.ui.theme.motion

/** .section: block with 28dp top margin and an optional SectionTitle. */
@Composable
fun Section(
    modifier: Modifier = Modifier,
    title: String? = null,
    aside: String? = null,
    asideLink: String? = null,
    onAsideLink: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier.fillMaxWidth().padding(top = 28.dp)) {
        if (title != null) SectionTitle(title, aside = aside, link = asideLink, onLink = onAsideLink)
        content()
    }
}

/**
 * .section-title: 15sp/600 ink, margin-bottom 10. aside = mono 12 muted on the right;
 * link = a 13.5sp text link on the right instead.
 */
@Composable
fun SectionTitle(
    title: String,
    modifier: Modifier = Modifier,
    aside: String? = null,
    link: String? = null,
    onLink: (() -> Unit)? = null,
) {
    val c = SchulTheme.colors
    val t = SchulTheme.type
    Row(
        modifier.fillMaxWidth().padding(bottom = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        Text(title, Modifier.weight(1f).semantics { heading() }, style = t.sectionTitle, color = c.ink)
        if (aside != null) Text(aside, style = t.sectionAside, color = c.muted)
        if (link != null && onLink != null) Text(link, Modifier.tap(onClick = onLink), style = t.sectionLink, color = c.muted)
    }
}

/** Builds a .display title whose "em" part is italic and muted: displayTitle("Montag, ", "7. Dezember"). */
@Composable
fun displayTitle(text: String, italic: String? = null, after: String? = null): AnnotatedString {
    val muted = SchulTheme.colors.muted
    return buildAnnotatedString {
        append(text)
        if (italic != null) withStyle(SpanStyle(fontStyle = FontStyle.Italic, color = muted)) { append(italic) }
        if (after != null) append(after)
    }
}

/** Size of .display: clamp(36px, 9.5vw, 52px). */
@Composable
fun displaySize(): Float = (LocalConfiguration.current.screenWidthDp * 0.095f).coerceIn(36f, 52f)

/**
 * .view-head: eyebrow line (optional, with a slot on the right such as a Stepper),
 * a display title and an optional lede. Padding 4/0/18.
 */
@Composable
fun ViewHead(
    title: AnnotatedString,
    modifier: Modifier = Modifier,
    eyebrow: (@Composable RowScope.() -> Unit)? = null,
    actions: (@Composable RowScope.() -> Unit)? = null,
    lede: String? = null,
) {
    val c = SchulTheme.colors
    val t = SchulTheme.type
    Column(modifier.fillMaxWidth().padding(top = 4.dp, bottom = 18.dp)) {
        if (eyebrow != null || actions != null) {
            DayBar(eyebrow = eyebrow, actions = actions)
        }
        Text(
            title,
            Modifier.semantics { heading() },
            style = t.display.copy(fontSize = displaySize().sp),
            color = c.ink,
        )
        if (lede != null) Text(lede, Modifier.padding(top = 10.dp).widthIn(max = 560.dp), style = t.lede, color = c.muted)
    }
}

@Composable
fun ViewHead(
    title: String,
    modifier: Modifier = Modifier,
    eyebrow: (@Composable RowScope.() -> Unit)? = null,
    actions: (@Composable RowScope.() -> Unit)? = null,
    lede: String? = null,
) = ViewHead(AnnotatedString(title), modifier, eyebrow, actions, lede)

/** .day-bar: eyebrow on the left, actions (Stepper) on the right, min height 40, margin-bottom 4. */
@Composable
fun DayBar(
    modifier: Modifier = Modifier,
    eyebrow: (@Composable RowScope.() -> Unit)? = null,
    actions: (@Composable RowScope.() -> Unit)? = null,
) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 40.dp).padding(bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            CompositionLocalProvider(
                LocalContentColor provides SchulTheme.colors.muted,
                LocalTextStyle provides SchulTheme.type.eyebrow,
            ) { eyebrow?.invoke(this) }
        }
        if (actions != null) Row(horizontalArrangement = Arrangement.spacedBy(6.dp), content = actions)
    }
}

/** .eyebrow text: 13.5sp/500 muted. */
@Composable
fun Eyebrow(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, style = SchulTheme.type.eyebrow, color = SchulTheme.colors.muted)
}

/** .stepper: two bordered icon buttons (arrow-left, arrow-right), gap 6. */
@Composable
fun Stepper(
    onPrev: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
    prevLabel: String = "Zurück",
    nextLabel: String = "Weiter",
) {
    Row(modifier.padding(end = 0.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        IconButton("arrow-left", prevLabel, onPrev, bordered = true)
        IconButton("arrow-right", nextLabel, onNext, bordered = true)
    }
}

/**
 * .page-head: serif 36sp page title, optional muted aside text or actions on the right.
 * Min height 52, padding 6/0/14.
 */
@Composable
fun PageHead(
    title: String,
    modifier: Modifier = Modifier,
    aside: String? = null,
    actions: (@Composable RowScope.() -> Unit)? = null,
) {
    val c = SchulTheme.colors
    val t = SchulTheme.type
    Row(
        modifier.fillMaxWidth().heightIn(min = 52.dp).padding(top = 6.dp, bottom = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, Modifier.weight(1f).semantics { heading() }, style = t.pageTitle, color = c.ink)
        if (aside != null) Text(aside, style = t.eyebrow, color = c.muted)
        if (actions != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), content = actions)
    }
}

/**
 * .group (details/summary): card with a 56dp summary row and a caret that turns 90° when open (200ms).
 * The body gets a 1dp top border. meta = mono 12 text before the caret. section = 28dp top margin.
 */
@Composable
fun CollapsibleGroup(
    title: String,
    open: Boolean,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    meta: String? = null,
    section: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = SchulTheme.colors
    val t = SchulTheme.type
    val angle by animateFloatAsState(if (open) 90f else 0f, motion(Motion.CHEVRON), label = "caret")
    CompositionLocalProvider(LocalInContainer provides true) {
        Column(modifier.fillMaxWidth().padding(top = if (section) 28.dp else 10.dp).surfaceBox()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 56.dp)
                    .tap(role = Role.Button) { onToggle(!open) }
                    .semantics { stateDescription = if (open) "ausgeklappt" else "eingeklappt" }
                    .padding(horizontal = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(title, Modifier.weight(1f), style = t.groupSummary, color = c.ink)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (meta != null) Text(meta, style = t.groupMeta, color = c.muted)
                    Icon("caret-right", Modifier.rotate(angle), tint = c.faint)
                }
            }
            AnimatedVisibility(open, enter = expandVertically(motion(Motion.CHEVRON)), exit = shrinkVertically(motion(Motion.CHEVRON))) {
                Column(Modifier.fillMaxWidth()) {
                    Box(Modifier.fillMaxWidth().height(1.dp).background(c.border))
                    content()
                }
            }
        }
    }
}

/** .group-label: muted 13sp label inside a group body. */
@Composable
fun GroupLabel(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.padding(start = 18.dp, end = 18.dp, top = 14.dp), style = SchulTheme.type.groupLabel, color = SchulTheme.colors.muted)
}

/**
 * .field row (settings): label and help on the left, a control on the right, padding 14/18.
 * stack = control below the label (.field.stack).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FieldRow(
    label: String,
    modifier: Modifier = Modifier,
    help: String? = null,
    stack: Boolean = false,
    control: @Composable () -> Unit,
) {
    val c = SchulTheme.colors
    val t = SchulTheme.type
    val labels: @Composable () -> Unit = {
        Column {
            Text(label, style = t.fieldLabel, color = c.ink)
            if (help != null) Text(help, Modifier.padding(top = 2.dp), style = t.fieldHelp, color = c.muted)
        }
    }
    if (stack) {
        Column(modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            labels()
            control()
        }
    } else {
        Row(
            modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1f)) { labels() }
            control()
        }
    }
}

