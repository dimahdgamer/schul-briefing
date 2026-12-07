package de.gayjetlag.schule.ui.screens.login

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import de.gayjetlag.schule.AppContainer
import de.gayjetlag.schule.nav.AppNavigator
import de.gayjetlag.schule.ui.components.Button
import de.gayjetlag.schule.ui.components.ButtonKind
import de.gayjetlag.schule.ui.components.Logo
import de.gayjetlag.schule.ui.components.PasswordField
import de.gayjetlag.schule.ui.components.Text
import de.gayjetlag.schule.ui.components.reveal
import de.gayjetlag.schule.ui.theme.SchulTheme
import de.gayjetlag.schule.util.greeting
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.LocalTime

/** Port of frontend/js/views/login.js. Shown without the shell. */
@Composable
fun LoginScreen(nav: AppNavigator) {
    val c = SchulTheme.colors
    val t = SchulTheme.type
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }
    var password by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val hello = remember { greeting(LocalTime.now().hour) }

    fun submit() {
        if (busy) return
        if (password.isEmpty()) {
            error = "Bitte das Passwort eingeben."
            return
        }
        busy = true
        error = ""
        scope.launch {
            try {
                AppContainer.api.login(password)
                val me = AppContainer.api.me()
                focus.clearFocus()
                nav.onLoggedIn(me)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message?.takeIf { it.isNotEmpty() } ?: "Anmeldung fehlgeschlagen."
                busy = false
                runCatching { focusRequester.requestFocus() }
            }
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.ime))
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(Modifier.widthIn(max = 380.dp).fillMaxWidth().reveal(0)) {
            Logo(48.dp)
            Text(
                hello,
                Modifier.padding(top = 22.dp, bottom = 6.dp).semantics { heading() },
                style = t.displayLogin,
                color = c.ink,
            )
            Column(Modifier.padding(top = 26.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                PasswordField(
                    password,
                    { password = it },
                    Modifier.fillMaxWidth(),
                    placeholder = "Passwort oder Zugangscode",
                    large = true,
                    minHeight = 46.dp,
                    imeAction = ImeAction.Go,
                    onDone = ::submit,
                    focusRequester = focusRequester,
                )
                Text(
                    error,
                    Modifier.heightIn(min = 20.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    style = t.formError,
                    color = c.red,
                )
                Button("Anmelden", ::submit, Modifier.fillMaxWidth(), kind = ButtonKind.Primary, large = true, enabled = !busy)
            }
        }
    }
}
