package de.gayjetlag.schule.nav

import de.gayjetlag.schule.ui.screens.einstellungen.FcmRegistrar
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import androidx.browser.customtabs.CustomTabColorSchemeParams
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.toArgb
import androidx.navigation.NavHostController
import de.gayjetlag.schule.AppContainer
import de.gayjetlag.schule.net.dto.Me
import de.gayjetlag.schule.ui.components.Dialogs
import de.gayjetlag.schule.ui.components.closeSheet
import de.gayjetlag.schule.ui.theme.SchulColors
import de.gayjetlag.schule.widget.WidgetRefresh
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * What screens get to move around and talk to the shell (the web's ctx).
 * Get it as a parameter of the screen or with LocalAppNavigator.current.
 */
@Stable
class AppNavigator internal constructor(
    internal val controller: NavHostController,
    private val context: Context,
) {
    /** "owner" or "friend" (from GET /me). Friends have no Post. */
    var role by mutableStateOf("owner")
        internal set

    /** The last /me answer (label, demo, build, commit). */
    var me by mutableStateOf<Me?>(null)
        internal set

    val isOwner: Boolean get() = role == "owner"

    /** Unseen history events, shown on the bell. */
    var badge by mutableIntStateOf(0)
        private set

    /**
     * Changes on rerender(). Screens load in LaunchedEffect(route, nav.renderTick) so that
     * rerender() (and coming back after more than 60 s) loads them again.
     */
    var renderTick by mutableIntStateOf(0)
        private set

    /** Changes when the user taps the tab or link of the screen that already shows (Heute goes back to its day). */
    var reselectTick by mutableIntStateOf(0)
        private set

    /** True when the current page is scrolled (top bar border). Set by Page/ScrollPage. */
    var scrolled by mutableStateOf(false)
        internal set

    /** Colours for Custom Tabs; set by the shell. */
    internal var colors: SchulColors? = null

    internal var lastRender = SystemClock.elapsedRealtime()

    /**
     * Opens a hash route, like app.js navigate(hash, {replace}).
     * Unknown routes and Post for friends lead to Heute (replace).
     */
    fun navigate(hash: String, replace: Boolean = false) = navigate(HashRoute.parse(hash), replace)

    fun navigate(route: HashRoute, replace: Boolean = false) {
        val target = when {
            route.name == Route.Login.key -> {
                toLogin()
                return
            }
            route.route == null -> HashRoute(Route.Heute.key)
            else -> route
        }
        val redirected = target !== route
        // The screen that is already open: load it again in place, without a new screen and transition.
        if (isCurrent(target)) {
            reselectTick++
            rerender()
            return
        }
        val current = controller.currentBackStackEntry
        markRender()
        controller.navigate(destination(target)) {
            if ((replace || redirected) && current != null) popUpTo(current.destination.id) { inclusive = true }
        }
    }

    /**
     * A tap on a tab: back to the Heute root, then the tab on top (Heute itself replaces the root).
     * So the back stack stays short and back on Heute leaves the app.
     */
    fun navigateTab(route: Route) {
        if (isCurrent(HashRoute(route.key))) {
            reselectTick++
            rerender()
            return
        }
        markRender()
        controller.navigate(destination(HashRoute(route.key))) {
            popUpTo(pattern(Route.Heute)) { inclusive = route == Route.Heute }
        }
    }

    /** True when [route] (name and query) is the screen that shows now. */
    private fun isCurrent(route: HashRoute): Boolean {
        val entry = controller.currentBackStackEntry ?: return false
        if (entry.destination.route != pattern(route.route ?: return false)) return false
        return entry.arguments?.getString("q").orEmpty() == route.queryString.removePrefix("?")
    }

    /** Like history.back(). On the first screen it closes the app. */
    fun back() {
        if (!controller.popBackStack()) (context as? Activity)?.finish()
    }

    /** Opens a web link in a Custom Tab; other schemes (webcal:, mailto:) with ACTION_VIEW. False if no app. */
    fun openExternal(url: String): Boolean {
        val uri = Uri.parse(url)
        return try {
            if (uri.scheme == "http" || uri.scheme == "https") {
                val bar = colors?.bg?.toArgb()
                val builder = CustomTabsIntent.Builder().setShowTitle(true)
                if (bar != null) builder.setDefaultColorSchemeParams(CustomTabColorSchemeParams.Builder().setToolbarColor(bar).build())
                builder.build().launchUrl(context, uri)
            } else {
                context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            true
        } catch (_: ActivityNotFoundException) {
            false
        }
    }

    /** Opens the Android share sheet with a text (navigator.share). */
    fun share(text: String, title: String? = null) {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        if (title != null) send.putExtra(Intent.EXTRA_SUBJECT, title)
        context.startActivity(Intent.createChooser(send, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** Reloads the bell badge (GET /events?limit=1). Errors are ignored. */
    fun refreshBadge() {
        AppContainer.scope.launch {
            try {
                badge = AppContainer.api.unseenEvents()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // The badge is only cosmetic.
            }
        }
    }

    /** Loads the current screen again (app.js render()). */
    fun rerender() {
        markRender()
        renderTick++
    }

    /** POST /logout, forget cookie and cache, go to Login. */
    fun logout() {
        AppContainer.scope.launch {
            // Unregister while the session is still valid, or this phone keeps the pushes of this account.
            runCatching { if (FcmRegistrar.isRegistered()) FcmRegistrar.unregister() }
            AppContainer.api.logout()
            Shortcuts.clear(context)
            WidgetRefresh.poke(context) // the cache is empty now: the widget shows "Keine Daten"
            badge = 0
            toLogin()
        }
    }

    /** Shows Login and drops the back stack. */
    fun toLogin() {
        // Overlays live outside the NavHost: close them, or a sheet would stay on top of Login
        closeSheet()
        Dialogs.answer(false)
        if (controller.currentDestination?.route == pattern(Route.Login)) return
        controller.navigate(pattern(Route.Login)) {
            popUpTo(controller.graph.id) { inclusive = true }
        }
    }

    /** Called by Login after a successful POST /login and GET /me. */
    fun onLoggedIn(me: Me) = onAuthenticated(me, showHome = true)

    /** After login or boot: store the role, set shortcuts, and show Heute or the waiting deep link. */
    internal fun onAuthenticated(me: Me, showHome: Boolean) {
        this.me = me
        role = me.role ?: "owner"
        Shortcuts.update(context)
        // The server wants the token on every start (it may have dropped it).
        AppContainer.scope.launch {
            runCatching { if (FcmRegistrar.available && FcmRegistrar.isRegistered()) FcmRegistrar.register() }
        }
        if (showHome) {
            markRender()
            controller.navigate(destination(HashRoute(Route.Heute.key))) {
                popUpTo(controller.graph.id) { inclusive = true }
            }
        }
        DeepLinks.take()?.let { navigate(it) }
        refreshBadge()
    }

    internal fun markRender() {
        lastRender = SystemClock.elapsedRealtime()
    }

    companion object {
        /** Navigation-compose pattern of a route: "heute?q={q}". */
        fun pattern(route: Route): String = if (route == Route.Login) "login" else "${route.key}?q={q}"

        /** Concrete destination: "moodle?q=course%3D1%26assign%3D2" (the query is encoded once more). */
        fun destination(route: HashRoute): String =
            "${route.name}?q=" + Uri.encode(route.queryString.removePrefix("?"))
    }
}

val LocalAppNavigator = staticCompositionLocalOf<AppNavigator> { error("No AppNavigator") }
