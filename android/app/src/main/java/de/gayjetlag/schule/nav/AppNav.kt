package de.gayjetlag.schule.nav

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import de.gayjetlag.schule.update.NowBarGuide
import de.gayjetlag.schule.update.NowBarGuideHost
import de.gayjetlag.schule.update.Updater
import kotlinx.coroutines.launch
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import de.gayjetlag.schule.AppContainer
import de.gayjetlag.schule.ui.components.ConfirmHost
import de.gayjetlag.schule.ui.components.LocalScrollReporter
import de.gayjetlag.schule.ui.components.LocalShellInsets
import de.gayjetlag.schule.ui.components.SheetHost
import de.gayjetlag.schule.ui.components.ShellInsets
import de.gayjetlag.schule.ui.components.ToastHost
import de.gayjetlag.schule.ui.screens.aufgaben.AufgabenScreen
import de.gayjetlag.schule.ui.screens.einstellungen.EinstellungenScreen
import de.gayjetlag.schule.ui.screens.heute.HeuteScreen
import de.gayjetlag.schule.ui.screens.login.LoginScreen
import de.gayjetlag.schule.ui.screens.moodle.MoodleScreen
import de.gayjetlag.schule.ui.screens.post.PostScreen
import de.gayjetlag.schule.ui.screens.verlauf.VerlaufScreen
import de.gayjetlag.schule.ui.screens.woche.WocheScreen
import de.gayjetlag.schule.ui.shell.TabBar
import de.gayjetlag.schule.ui.shell.TopBar
import de.gayjetlag.schule.ui.theme.SchulTheme
import de.gayjetlag.schule.ui.theme.Spacing

/** Root of the UI: boot (GET /me), navigation, shell bars and the overlay hosts. */
@Composable
fun AppRoot() {
    val context = LocalContext.current
    val controller = rememberNavController()
    val nav = remember(controller) { AppNavigator(controller, context) }
    val colors = SchulTheme.colors
    nav.colors = colors

    // Boot like app.js: GET /me decides between Login and Heute
    var start by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        val me = AppContainer.api.me()
        nav.me = me
        nav.role = me.role ?: "owner"
        start = if (me.authenticated) AppNavigator.pattern(Route.Heute) else AppNavigator.pattern(Route.Login)
    }

    Box(Modifier.fillMaxSize().background(colors.bg)) {
        val startRoute = start
        if (startRoute != null) {
            CompositionLocalProvider(LocalAppNavigator provides nav) {
                Shell(nav, startRoute)
            }
        }
        val bottom = with(LocalDensity.current) { WindowInsets.navigationBars.getBottom(this).toDp() } + Spacing.navHeight + 16.dp
        ToastHost(bottom)
        SheetHost()
        NowBarGuideHost()
        ConfirmHost()
    }
}

@Composable
private fun Shell(nav: AppNavigator, startRoute: String) {
    val entry by nav.controller.currentBackStackEntryAsState()
    val currentName = entry?.destination?.route?.substringBefore('?')
    val current = currentName?.let { Route.of(it) }
    val onLogin = current == Route.Login
    val density = LocalDensity.current
    val top = with(density) { WindowInsets.statusBars.getTop(this).toDp() } + Spacing.topBarHeight
    val bottom = with(density) { WindowInsets.navigationBars.getBottom(this).toDp() } + Spacing.navHeight

    // First start: role, shortcuts, badge, and a waiting deep link
    LaunchedEffect(Unit) {
        val me = nav.me
        if (startRoute != AppNavigator.pattern(Route.Login) && me != null) nav.onAuthenticated(me, showHome = false)
    }
    // 401 anywhere: back to Login
    LaunchedEffect(Unit) { AppContainer.api.unauthorized.collect { nav.toLogin() } }
    // Routes from notifications and shortcuts while the app runs
    LaunchedEffect(Unit) {
        DeepLinks.pending.collect { url ->
            if (url != null && nav.controller.currentDestination?.route != AppNavigator.pattern(Route.Login)) {
                DeepLinks.take()?.let { nav.navigate(it) }
            }
        }
    }
    // A push while the app is open: refresh badge and view (sw.js "push")
    LaunchedEffect(Unit) {
        DeepLinks.push.collect {
            nav.refreshBadge()
            if (nav.controller.currentDestination?.route != AppNavigator.pattern(Route.Login)) nav.rerender()
        }
    }
    // New app version on the server: ask at start and when the app comes back (at most every 6 hours)
    val updateContext = LocalContext.current
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        Updater.resume(updateContext)
        if (nav.controller.currentDestination?.route != AppNavigator.pattern(Route.Login)) {
            AppContainer.scope.launch { Updater.checkAndOffer(updateContext) }
        }
    }
    // Also right after the login (ON_RESUME came while the login screen was open)
    LaunchedEffect(onLogin, current != null) {
        if (current != null && !onLogin) AppContainer.scope.launch { Updater.checkAndOffer(updateContext) }
    }
    // One time after an update on Samsung phones: how to get the lesson into the Now Bar
    LaunchedEffect(onLogin, current != null) {
        if (current != null && !onLogin) NowBarGuide.offerAfterUpdate(updateContext)
    }
    // Back in the foreground after more than 60 s: load the view and the badge again
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        val onLoginNow = nav.controller.currentDestination?.route == AppNavigator.pattern(Route.Login)
        if (!onLoginNow && SystemClock.elapsedRealtime() - nav.lastRender > 60_000) {
            nav.rerender()
            nav.refreshBadge()
        }
    }
    // A new screen starts at the top
    LaunchedEffect(entry?.id) { nav.scrolled = false }

    val reduced = SchulTheme.reducedMotion
    CompositionLocalProvider(
        LocalShellInsets provides if (onLogin) ShellInsets() else ShellInsets(top, bottom),
        LocalScrollReporter provides { s: Boolean -> nav.scrolled = s },
    ) {
        Box(Modifier.fillMaxSize()) {
            NavHost(
                nav.controller,
                startDestination = startRoute,
                modifier = Modifier.fillMaxSize(),
                enterTransition = { screenEnter(reduced) },
                exitTransition = { screenExit(reduced) },
                popEnterTransition = { screenEnter(reduced) },
                popExitTransition = { screenExit(reduced) },
            ) {
                composable(AppNavigator.pattern(Route.Login)) { LoginScreen(nav) }
                screen(Route.Heute) { r -> HeuteScreen(r, nav) }
                screen(Route.Woche) { r -> WocheScreen(r, nav) }
                screen(Route.Aufgaben) { r -> AufgabenScreen(r, nav) }
                screen(Route.Moodle) { r -> MoodleScreen(r, nav) }
                screen(Route.Post) { r -> PostScreen(r, nav) }
                screen(Route.Verlauf) { r -> VerlaufScreen(r, nav) }
                screen(Route.Einstellungen) { r -> EinstellungenScreen(r, nav) }
            }
            if (!onLogin && current != null) {
                TopBar(nav, current, Modifier.align(Alignment.TopCenter))
                TabBar(nav, current, Modifier.align(Alignment.BottomCenter))
            }
        }
    }
}

private fun androidx.navigation.NavGraphBuilder.screen(route: Route, content: @Composable (HashRoute) -> Unit) {
    composable(
        AppNavigator.pattern(route),
        arguments = listOf(navArgument("q") { type = NavType.StringType; nullable = true; defaultValue = "" }),
    ) { entry: NavBackStackEntry ->
        val q = entry.arguments?.getString("q").orEmpty()
        val hashRoute = remember(q) { HashRoute(route.key, HashRoute.parseQuery(q)) }
        content(hashRoute)
    }
}
