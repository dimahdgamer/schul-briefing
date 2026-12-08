package de.gayjetlag.schule.ui.shell

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import de.gayjetlag.schule.nav.AppNavigator
import de.gayjetlag.schule.nav.Route
import de.gayjetlag.schule.ui.components.BadgeDot
import de.gayjetlag.schule.ui.components.Icon
import de.gayjetlag.schule.ui.components.IconButton
import de.gayjetlag.schule.ui.components.IconSize
import de.gayjetlag.schule.ui.components.Logo
import de.gayjetlag.schule.ui.components.Text
import de.gayjetlag.schule.ui.components.tap
import de.gayjetlag.schule.ui.theme.Motion
import de.gayjetlag.schule.ui.theme.Radii
import de.gayjetlag.schule.ui.theme.SchulTheme
import de.gayjetlag.schule.ui.theme.Spacing
import de.gayjetlag.schule.ui.theme.motion

/** Takes the touches on a bar so they do not reach the page below it. */
private fun Modifier.blockTouches(): Modifier = pointerInput(Unit) {
    awaitPointerEventScope { while (true) awaitPointerEvent() }
}

/** Tabs of app.js TABS. Post only for the owner. */
val TABS = listOf(
    Triple(Route.Heute, "Heute", "house"),
    Triple(Route.Woche, "Woche", "calendar-dots"),
    Triple(Route.Aufgaben, "Aufgaben", "notebook"),
    Triple(Route.Moodle, "Moodle", "student"),
    Triple(Route.Post, "Post", "envelope-simple"),
)

/** Mobile top bar: brand on the left, Verlauf (bell with badge) and Einstellungen on the right. */
@Composable
fun TopBar(nav: AppNavigator, current: Route?, modifier: Modifier = Modifier) {
    val c = SchulTheme.colors
    val line by animateColorAsState(if (nav.scrolled) c.border else Color.Transparent, motion(Motion.TOPBAR_BORDER), label = "topbarLine")
    Row(
        modifier
            .fillMaxWidth()
            .background(c.bg) // opaque: Compose has no backdrop blur like the web
            .drawBehind { drawRect(line, Offset(0f, size.height - 1.dp.toPx()), Size(size.width, 1.dp.toPx())) }
            .blockTouches()
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier
                .tap(role = Role.Button) { nav.navigateTab(Route.Heute) }
                .semantics { contentDescription = "Schule, zur Startseite" },
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Logo(30.dp)
            Text("Schule", style = SchulTheme.type.brandName, color = c.ink)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            IconButton(
                "bell-simple", "Verlauf", { nav.navigate("#/verlauf") },
                current = current == Route.Verlauf,
                badge = { BadgeDot(nav.badge) },
            )
            IconButton("gear-six", "Einstellungen", { nav.navigate("#/einstellungen") }, current = current == Route.Einstellungen)
        }
    }
}

/** Bottom tab bar: equal columns, amber 28x3 indicator with a 260ms scaleX animation. */
@Composable
fun TabBar(nav: AppNavigator, current: Route?, modifier: Modifier = Modifier) {
    val c = SchulTheme.colors
    val tabs = TABS.filter { nav.isOwner || it.first != Route.Post }
    Row(
        modifier
            .fillMaxWidth()
            .background(c.surface) // opaque: Compose has no backdrop blur like the web
            .drawBehind { drawRect(c.border, Offset.Zero, Size(size.width, 1.dp.toPx())) }
            .blockTouches()
            .windowInsetsPadding(WindowInsets.navigationBars)
            .height(Spacing.navHeight),
    ) {
        tabs.forEach { (route, label, icon) ->
            TabItem(label, icon, current == route, Modifier.weight(1f)) { nav.navigateTab(route) }
        }
    }
}

@Composable
private fun TabItem(label: String, icon: String, active: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val c = SchulTheme.colors
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val color by animateColorAsState(if (active) c.ink else c.faint, motion(Motion.COLOR), label = "tabColor")
    val indicator by animateFloatAsState(if (active) 1f else 0f, motion(Motion.TAB_INDICATOR), label = "tabIndicator")
    val iconScale by animateFloatAsState(if (pressed) 0.92f else 1f, motion(150), label = "tabPress")
    Box(
        modifier
            .fillMaxHeight()
            .clickable(source, null, role = Role.Tab, onClick = onClick)
            .semantics { selected = active },
        contentAlignment = Alignment.Center,
    ) {
        // top: -1px, over the bar's top border
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .offset(y = 0.dp)
                .size(28.dp, 3.dp)
                .graphicsLayer {
                    scaleX = indicator
                    transformOrigin = TransformOrigin.Center
                }
                .background(c.amber, Radii.tabIndicator)
        )
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Icon(icon, Modifier.graphicsLayer { scaleX = iconScale; scaleY = iconScale }, size = IconSize.Lg, tint = color)
            Text(label, style = SchulTheme.type.tab, color = color, maxLines = 1)
        }
    }
}

