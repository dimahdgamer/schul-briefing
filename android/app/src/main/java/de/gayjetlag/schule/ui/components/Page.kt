package de.gayjetlag.schule.ui.components

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import de.gayjetlag.schule.ui.theme.Spacing

/** Space the shell takes at the top (status bar + top bar) and bottom (tab bar + nav bar). */
data class ShellInsets(val top: Dp = 0.dp, val bottom: Dp = 0.dp)

/** Provided by the shell. Pages use it so the content scrolls under the translucent bars. */
val LocalShellInsets = staticCompositionLocalOf { ShellInsets() }

/** Provided by the shell: report true when the page is scrolled (shows the top bar border). */
val LocalScrollReporter = staticCompositionLocalOf<(Boolean) -> Unit> { {} }

@Composable
private fun pagePadding(): PaddingValues {
    val shell = LocalShellInsets.current
    val ime = with(LocalDensity.current) { WindowInsets.ime.getBottom(this).toDp() }
    return PaddingValues(
        start = Spacing.pagePad,
        end = Spacing.pagePad,
        top = shell.top + Spacing.pageTop,
        bottom = maxOf(shell.bottom + Spacing.pageBottomExtra, ime + 16.dp),
    )
}

/**
 * Standard screen container (.main) as a LazyColumn: page padding, max width 880, content under the bars,
 * and scroll reporting for the top bar border. Use for long or lazy lists.
 */
@Composable
fun Page(
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    content: LazyListScope.() -> Unit,
) {
    val report = LocalScrollReporter.current
    // Also again when the reporter changes (a pager page that becomes the current one), so the top bar is right at once.
    LaunchedEffect(state, report) {
        snapshotFlow { state.firstVisibleItemIndex > 0 || state.firstVisibleItemScrollOffset > 0 }.collect { report(it) }
    }
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            Modifier.fillMaxSize().widthIn(max = Spacing.maxContentWidth + Spacing.pagePad * 2),
            state = state,
            contentPadding = pagePadding(),
            content = content,
        )
    }
}

/** Standard screen container as a scrolling Column. Use for screens without long lists. */
@Composable
fun ScrollPage(
    modifier: Modifier = Modifier,
    scroll: ScrollState = rememberScrollState(),
    content: @Composable ColumnScope.() -> Unit,
) {
    val report = LocalScrollReporter.current
    LaunchedEffect(scroll, report) { snapshotFlow { scroll.value > 0 }.collect { report(it) } }
    Box(modifier.fillMaxSize().verticalScroll(scroll), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier
                .widthIn(max = Spacing.maxContentWidth + Spacing.pagePad * 2)
                .fillMaxWidth()
                .padding(pagePadding()),
            content = content,
        )
    }
}
