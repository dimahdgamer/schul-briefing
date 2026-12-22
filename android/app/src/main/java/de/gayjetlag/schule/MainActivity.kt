package de.gayjetlag.schule

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.lifecycleScope
import de.gayjetlag.schule.nav.AppRoot
import de.gayjetlag.schule.nav.DeepLinks
import de.gayjetlag.schule.ui.theme.SchulTheme
import de.gayjetlag.schule.ui.theme.ThemeMode
import de.gayjetlag.schule.ui.theme.isDarkTheme
import de.gayjetlag.schule.widget.WidgetRefresh
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        // Read the theme before the first frame, like the inline script in index.html
        val initial = runBlocking { AppContainer.prefs.theme.first() }
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) handle(intent)
        setContent {
            val mode by AppContainer.prefs.theme.collectAsState(initial)
            val dark = isDarkTheme(mode)
            LaunchedEffect(dark) {
                val style = if (dark) SystemBarStyle.dark(Color.TRANSPARENT)
                else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                enableEdgeToEdge(style, style)
            }
            SchulTheme(dark) { AppRoot() }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    /** The widgets show what the app loaded or changed. */
    override fun onStop() {
        super.onStop()
        WidgetRefresh.poke(this)
    }

    private fun handle(intent: Intent?) {
        DeepLinks.handle(intent)
        // Debug only: adb shell am start -n de.gayjetlag.schule.debug/de.gayjetlag.schule.MainActivity --es theme dark|light|system
        if (BuildConfig.DEBUG) {
            intent?.getStringExtra("theme")?.let { key ->
                lifecycleScope.launch { AppContainer.prefs.setTheme(ThemeMode.of(key)) }
            }
        }
    }
}
