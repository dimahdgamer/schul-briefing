package de.gayjetlag.schule.ui.screens.verlauf

import androidx.compose.runtime.Composable
import de.gayjetlag.schule.nav.AppNavigator
import de.gayjetlag.schule.nav.HashRoute
import de.gayjetlag.schule.ui.components.EmptyState
import de.gayjetlag.schule.ui.components.PageHead
import de.gayjetlag.schule.ui.components.ScrollPage

/** Placeholder. The screen agent replaces this file; keep the signature. */
@Composable
fun VerlaufScreen(route: HashRoute, nav: AppNavigator) {
    ScrollPage {
        PageHead("Verlauf")
        EmptyState("kommt bald", text = route.hash)
    }
}
