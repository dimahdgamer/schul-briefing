package de.gayjetlag.schule.ui.screens.einstellungen

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import de.gayjetlag.schule.AppContainer
import de.gayjetlag.schule.nav.AppNavigator
import de.gayjetlag.schule.nav.HashRoute
import de.gayjetlag.schule.ui.components.Button
import de.gayjetlag.schule.ui.components.EmptyState
import de.gayjetlag.schule.ui.components.FieldRow
import de.gayjetlag.schule.ui.components.ListGroup
import de.gayjetlag.schule.ui.components.PageHead
import de.gayjetlag.schule.ui.components.ScrollPage
import de.gayjetlag.schule.ui.components.Segmented
import de.gayjetlag.schule.ui.theme.ThemeMode
import kotlinx.coroutines.launch

/**
 * Placeholder. The screen agent replaces this file; keep the signature.
 * It already has the theme switch and logout so the shell can be tested.
 */
@Composable
fun EinstellungenScreen(route: HashRoute, nav: AppNavigator) {
    val scope = rememberCoroutineScope()
    val theme by AppContainer.prefs.theme.collectAsState(ThemeMode.System)
    ScrollPage {
        PageHead("Einstellungen")
        EmptyState("kommt bald", text = route.hash)
        ListGroup(Modifier.padding(top = 28.dp)) {
            FieldRow("Darstellung") {
                Segmented(
                    ThemeMode.entries.map { it.key to it.label },
                    theme.key,
                    { key -> scope.launch { AppContainer.prefs.setTheme(ThemeMode.of(key)) } },
                )
            }
        }
        Button("Abmelden", { nav.logout() }, Modifier.padding(top = 28.dp), icon = "sign-out")
    }
}
