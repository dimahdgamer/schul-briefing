package de.gayjetlag.schule.ui.screens.post

import androidx.compose.runtime.Composable
import de.gayjetlag.schule.nav.AppNavigator
import de.gayjetlag.schule.nav.HashRoute
import de.gayjetlag.schule.ui.components.EmptyState
import de.gayjetlag.schule.ui.components.PageHead
import de.gayjetlag.schule.ui.components.ScrollPage

/** Placeholder. The screen agent replaces this file; keep the signature. */
@Composable
fun PostScreen(route: HashRoute, nav: AppNavigator) {
    ScrollPage {
        PageHead("Post")
        EmptyState("kommt bald", text = route.hash)
    }
}
