package de.gayjetlag.schule.ui.screens.woche

import androidx.compose.runtime.Composable
import de.gayjetlag.schule.nav.AppNavigator
import de.gayjetlag.schule.nav.HashRoute
import de.gayjetlag.schule.ui.components.EmptyState
import de.gayjetlag.schule.ui.components.PageHead
import de.gayjetlag.schule.ui.components.ScrollPage

/** Placeholder. The screen agent replaces this file; keep the signature. */
@Composable
fun WocheScreen(route: HashRoute, nav: AppNavigator) {
    ScrollPage {
        PageHead("Woche")
        EmptyState("kommt bald", text = route.hash)
    }
}
