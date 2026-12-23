package com.aeropad.console.ui.navigation

import androidx.core.content.edit
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.aeropad.console.di.studioViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.currentBackStackEntryAsState
import com.aeropad.console.model.GamepadMappingMode
import com.aeropad.console.model.HidConnectionState
import com.aeropad.console.model.ThemeMode
import com.aeropad.console.ui.components.GlassDock
import com.aeropad.console.ui.components.OnboardingOverlay
import com.aeropad.console.viewmodel.HostLayoutsViewModel
import com.aeropad.console.viewmodel.SettingsViewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.aeropad.console.ui.screens.connection.ConnectionScreen
import com.aeropad.console.ui.screens.devices.DevicesScreen
import com.aeropad.console.ui.screens.HomeScreen
import com.aeropad.console.ui.studio.ControlLibrary
import com.aeropad.console.ui.studio.ControlLauncherSheet
import com.aeropad.console.ui.studio.LocalOpenLauncher
import com.aeropad.console.ui.studio.studioControls
import com.aeropad.console.ui.studio.LocalStudioNavigate
import com.aeropad.console.ui.gestures.contactInk
import androidx.compose.runtime.CompositionLocalProvider
import com.aeropad.console.ui.components.DockMetrics
import com.aeropad.console.ui.screens.permission.PermissionScreen
import com.aeropad.console.ui.screens.gamepad.GamepadScreen
import com.aeropad.console.ui.screens.fullkeyboard.FullKeyboardScreen
import com.aeropad.console.ui.screens.airmouse.AirMouseScreen
import com.aeropad.console.ui.screens.androidremote.AndroidControlScreen
import com.aeropad.console.ui.screens.androidremote.TouchControlScreen
import com.aeropad.console.ui.screens.shortcuts.ShortcutDeckScreen
import com.aeropad.console.ui.screens.texttools.TextToolsScreen
import com.aeropad.console.ui.screens.mylayout.MyLayoutScreen
import com.aeropad.console.ui.screens.pccombo.PcComboScreen
import com.aeropad.console.ui.screens.gamepadbuilder.GamepadBuilderScreen
import com.aeropad.console.ui.screens.health.ConnectionHealthScreen
import com.aeropad.console.ui.screens.help.HelpScreen
import com.aeropad.console.ui.screens.keyboard.KeyboardScreen
import com.aeropad.console.ui.screens.editor.LayoutEditorScreen
import com.aeropad.console.ui.screens.layouts.LayoutsScreen
import com.aeropad.console.ui.screens.macros.MacrosScreen
import com.aeropad.console.ui.screens.mouse.MouseScreen
import com.aeropad.console.ui.screens.multimedia.MultimediaScreen
import com.aeropad.console.ui.screens.numpad.NumpadScreen
import com.aeropad.console.ui.screens.power.WindowsPowerScreen
import com.aeropad.console.ui.screens.presenter.PresenterScreen
import com.aeropad.console.ui.screens.settings.SettingsScreen as AdvancedSettingsScreen
import com.aeropad.console.ui.screens.SettingsScreen

/**
 * Central navigation graph.
 *
 * Dead routes D1 (SCANNER), D2 (COMBO_PROFILES), and R4 (PREVIEW_3D) removed.
 */
object Routes {
    const val HOME = "home"
    const val CONTROLS = "controls"
    const val STUDIO = "studio"
    const val ADVANCED = "advanced_settings"
    const val PERMISSIONS = "permissions"
    const val CONNECTION = "connection"
    const val DEVICES = "devices"
    const val MOUSE = "mouse"
    const val KEYBOARD = "keyboard"
    const val NUMPAD = "numpad"
    const val MULTIMEDIA = "multimedia"
    const val PRESENTER = "presenter"
    const val GAMEPAD = "gamepad"
    const val ANDROID = "android_remote"
    const val TOUCH = "touch_screen"
    const val SHORTCUTS = "shortcut_decks"
    const val WINDOWS_POWER = "windows_power"
    const val TEXT = "text_clips"
    const val MY_LAYOUT = "my_layout"
    const val SETTINGS = "settings"
    const val HELP = "help"
    const val LAYOUTS = "layouts"
    const val LAYOUT_EDITOR = "layout_editor"
    const val MACROS = "macros"
    const val GAMEPAD_BUILDER = "gamepad_builder"
    const val FULL_KEYBOARD = "full_keyboard"
    const val PC_COMBO = "pc_combo"
    const val AIR_MOUSE = "air_mouse"
    const val CONNECTION_HEALTH = "connection_health"
}

@Composable
fun AeroPadApp(
    /** V2 MATRIX 8 — start destination override (launcher shortcuts). */
    startRoute: String = Routes.HOME
) {
    val navController = rememberNavController()
    val settingsViewModel: SettingsViewModel = studioViewModel()
    val hostLayoutsVm: HostLayoutsViewModel = studioViewModel()
    val healthVm: com.aeropad.console.viewmodel.ConnectionHealthViewModel = studioViewModel()
    val appSettings by settingsViewModel.app.collectAsStateWithLifecycle()
    val connState by healthVm.connection.collectAsStateWithLifecycle()
    val backStack by navController.currentBackStackEntryAsState()
    val rawRoute = backStack?.destination?.route
    // Destinations with optional query parameters report their pattern
    // (e.g. "layouts?new={new}"). Hub comparisons — dock visibility, bottom
    // padding, active tab — must use the bare route.
    val currentRoute = rawRoute?.substringBefore('?')
    val sideDock = DockMetrics.useRail()

    val catalogRoutes = remember { studioControls.map { it.route }.toSet() }
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("studio_workspace",android.content.Context.MODE_PRIVATE) }
    var recentCsv by remember { mutableStateOf(prefs.getString("recent_controls", "").orEmpty()) }
    var launcherOpen by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(currentRoute) {
        if(currentRoute != null && currentRoute in catalogRoutes) {
            val next=(listOf(currentRoute)+recentCsv.split(',')).filter { it in catalogRoutes }.distinct().take(4).joinToString(",")
            if(next!=recentCsv){recentCsv=next;prefs.edit{putString("recent_controls",next)}}
        }
    }

    // UI/UX redesign: dock shows only on the four top-level hubs so control
    // surfaces (mouse/keyboard/gamepad...) keep the full screen.
    val dockRoutes = setOf(Routes.HOME, Routes.CONTROLS, Routes.LAYOUTS, Routes.SETTINGS)

    // A4 + V2 MATRIX 5 b2 — Auto-apply per-host tuning overrides on connect + spoken alerts.
    val view = androidx.compose.ui.platform.LocalView.current
    var lastAnnounced by remember { mutableStateOf<String?>(null) }
    var lastAppliedHost by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(connState) {
        if (connState is HidConnectionState.Connected) {
            val addr = (connState as HidConnectionState.Connected).device.address
            if (addr != lastAppliedHost) {
                lastAppliedHost = addr
                hostLayoutsVm.profileFor(addr)?.let { profile ->
                    if (profile.mouseSensitivity >= 0) {
                        settingsViewModel.setMouseSensitivity(profile.mouseSensitivity)
                    }
                    if (profile.keyTapDelayMs >= 0) {
                        settingsViewModel.setKeyTapDelayMs(profile.keyTapDelayMs)
                    }
                    if (profile.gamepadMode.isNotBlank()) {
                        runCatching { GamepadMappingMode.valueOf(profile.gamepadMode) }
                            .getOrNull()?.let { settingsViewModel.setGamepadMode(it) }
                    }
                    if (profile.themeMode.isNotBlank()) {
                        runCatching { ThemeMode.valueOf(profile.themeMode) }
                            .getOrNull()?.let { settingsViewModel.setTheme(it) }
                    }
                    // F19 — the remaining per-host overrides.
                    if (profile.scrollSpeed >= 0) {
                        settingsViewModel.setScrollSpeed(profile.scrollSpeed)
                    }
                    if (profile.hapticIntensity.isNotBlank()) {
                        runCatching {
                            com.aeropad.console.model.HapticIntensity.valueOf(profile.hapticIntensity)
                        }.getOrNull()?.let { settingsViewModel.setHapticIntensity(it) }
                    }
                }
            }
        } else {
            lastAppliedHost = null
        }

        if (appSettings.spokenAlerts) {
            val message = when (val s = connState) {
                is HidConnectionState.Connected -> "Connected to ${s.device.name}"
                is HidConnectionState.Error -> "Connection lost"
                else -> null
            }
            if (message != null && message != lastAnnounced) {
                lastAnnounced = message
                @Suppress("DEPRECATION")
                view.announceForAccessibility(message)
            }
            if (message == null) lastAnnounced = null
        }
    }

    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    val go: (String) -> Unit = { route ->
        keyboard?.hide();focus.clearFocus()
        when {
            route == currentRoute -> Unit
            route in dockRoutes -> navController.navigate(route) {
                popUpTo(Routes.HOME){saveState=true};launchSingleTop=true;restoreState=true
            }
            navController.previousBackStackEntry?.destination?.route==route -> navController.popBackStack()
            else -> navController.navigate(route){launchSingleTop=true}
        }
    }
    val back: () -> Unit = {
        keyboard?.hide();focus.clearFocus()
        if (navController.previousBackStackEntry != null) navController.popBackStack()
        else navController.navigate(Routes.HOME) { popUpTo(navController.graph.id) { inclusive = false }; launchSingleTop = true }
    }
    // Do not offer a shortcut out of an editor where it would bypass the unsaved-edit prompt.
    val launchable = currentRoute in dockRoutes || (currentRoute in catalogRoutes && currentRoute !in setOf(Routes.GAMEPAD_BUILDER, Routes.MACROS))
    CompositionLocalProvider(com.aeropad.console.ui.studio.LocalConsoleRoute provides currentRoute,LocalStudioNavigate provides go, LocalOpenLauncher provides if(launchable) ({launcherOpen=true}) else null) {
    Box(modifier = Modifier.fillMaxSize()) {

    // SECTION 3D — card-flip screen transitions: incoming screen rotates in
    // around the Y axis (12° -> 0°) with a slide, like turning a card.
    // Under Reduce Motion this collapses to a plain fast fade.
    val reduceMotion = com.aeropad.console.ui.components.LocalReduceMotion.current
    NavHost(
        navController = navController,
        // Round 14 — never hand the NavHost a destination that is not a direct
        // child of the graph: doing so throws IllegalArgumentException and takes
        // the app down before it draws (found by the feature audit).
        startDestination = com.aeropad.console.domain.RouteGuard.sanitize(startRoute),
        // UI fix — keyboard (IME) insets. The activity runs edge-to-edge and no
        // screen called imePadding(), so opening the on-screen keyboard covered
        // the text field on all 11 screens that have one (Keyboard, Text & Clips,
        // Settings search, Full Board, Macros, Layouts, Layout Editor, Gamepad
        // Pro, Pad Builder, Voice sheet). Handling it once here — instead of in
        // every screen — fixes them together, and also keeps the dock clear of
        // the keyboard because the whole host shrinks with the IME.
        modifier = Modifier.fillMaxSize().padding(start = if (sideDock && currentRoute in dockRoutes) DockMetrics.railWidth else 0.dp,bottom = if (!sideDock && currentRoute in dockRoutes) DockMetrics.height() else 0.dp).imePadding().contactInk(currentRoute in setOf(Routes.MOUSE, Routes.FULL_KEYBOARD, Routes.KEYBOARD, Routes.NUMPAD, Routes.PC_COMBO, Routes.TOUCH)),
        enterTransition = { fadeIn(tween(if (reduceMotion) 0 else 160)) },
        exitTransition = { fadeOut(tween(if (reduceMotion) 0 else 120)) },
        popEnterTransition = { fadeIn(tween(if (reduceMotion) 0 else 160)) },
        popExitTransition = { fadeOut(tween(if (reduceMotion) 0 else 120)) }
    ) {
        composable(Routes.STUDIO) { com.aeropad.console.ui.studio.CreatorHub(go) }
        composable(Routes.CONTROLS) { ControlLibrary(go) }
        composable(Routes.HOME) {
            HomeScreen(
                // launchSingleTop: a double-tap on a tile must never push the
                // same destination twice (duplicate back-stack entries made
                // Back feel broken).
                onNavigate = go
            )
        }
        composable(Routes.PERMISSIONS) {
            PermissionScreen(
                onGranted = {
                    navController.navigate(Routes.CONNECTION) {
                        popUpTo(Routes.PERMISSIONS) { inclusive = true }
                    }
                },
                onBack = back
            )
        }
        composable(Routes.CONNECTION) {
            ConnectionScreen(
                onBack = back,
                onOpenDevices = { go(Routes.DEVICES) }
            )
        }
        composable(Routes.DEVICES) {
            DevicesScreen(
                onBack = back,
                onOpenConnection = { go(Routes.CONNECTION) }
            )
        }
        composable(Routes.SETTINGS) { SettingsScreen(go,onBack=back) }
        composable("${Routes.ADVANCED}?section={section}", arguments = listOf(navArgument("section") { type=NavType.StringType;defaultValue="" })) { entry ->
            AdvancedSettingsScreen(
                initialQuery=entry.arguments?.getString("section").orEmpty(),
                onBack = back,
                onOpenHealth = {
                    navController.navigate(Routes.CONNECTION_HEALTH) { launchSingleTop = true }
                },
                onReplayTutorial = {
                    go(Routes.HELP)
                }
            )
        }
        composable(Routes.MOUSE) {
            MouseScreen(
                onBack = back,
                onOpenAirMouse = {
                    navController.navigate(Routes.AIR_MOUSE) { launchSingleTop = true }
                }
            )
        }
        composable(Routes.KEYBOARD) {
            KeyboardScreen(
                onBack = back,
                onOpenFullBoard = {
                    navController.navigate(Routes.FULL_KEYBOARD) { launchSingleTop = true }
                }
            )
        }
        composable(Routes.NUMPAD) { NumpadScreen(onBack = back) }
        composable(Routes.MULTIMEDIA) { MultimediaScreen(onBack = back) }
        composable(Routes.PRESENTER) { PresenterScreen(onBack = back) }
        composable(Routes.GAMEPAD) {
            GamepadScreen(
                onBack = back,
                onOpenBuilder = {
                    navController.navigate(Routes.GAMEPAD_BUILDER) { launchSingleTop = true }
                }
            )
        }
        composable(Routes.ANDROID) {
            AndroidControlScreen(
                onBack = back,
                onOpenTouch = {
                    navController.navigate(Routes.TOUCH) { launchSingleTop = true }
                }
            )
        }
        composable(Routes.TOUCH) { TouchControlScreen(onBack = back) }
        composable(Routes.SHORTCUTS) {
            ShortcutDeckScreen(
                onBack = back,
                onOpenWindowsPower = {
                    navController.navigate(Routes.WINDOWS_POWER) { launchSingleTop = true }
                }
            )
        }
        composable(Routes.WINDOWS_POWER) { WindowsPowerScreen(onBack = back) }
        composable(Routes.TEXT) { TextToolsScreen(onBack = back) }
        composable(Routes.MY_LAYOUT) { MyLayoutScreen(onBack = back) }
        composable(Routes.CONNECTION_HEALTH) {
            ConnectionHealthScreen(onBack = back)
        }
        composable(Routes.HELP) { HelpScreen(onBack = back) }
        composable("${Routes.LAYOUTS}?new={new}",arguments=listOf(navArgument("new"){type=NavType.BoolType;defaultValue=false})){ entry ->
            LayoutsScreen(
                initiallyCreate=entry.arguments?.getBoolean("new")==true,
                onBack = back,
                onEdit = { id -> navController.navigate("${Routes.LAYOUT_EDITOR}/$id") },
                onOpenGamepadBuilder = {
                    navController.navigate(Routes.GAMEPAD_BUILDER) { launchSingleTop = true }
                },
                onOpenPcCombo = {
                    navController.navigate(Routes.PC_COMBO) { launchSingleTop = true }
                },
                onOpenMyLayout = {
                    navController.navigate(Routes.MY_LAYOUT) { launchSingleTop = true }
                }
            )
        }
        composable(Routes.MACROS) { MacrosScreen(onBack = back) }
        composable(Routes.GAMEPAD_BUILDER) { GamepadBuilderScreen(onBack = back) }
        composable(Routes.FULL_KEYBOARD) { FullKeyboardScreen(onBack = back) }
        composable(Routes.PC_COMBO) {
            PcComboScreen(
                onBack = back,
                onOpenPower = {
                    navController.navigate(Routes.WINDOWS_POWER) { launchSingleTop = true }
                }
            )
        }
        composable(Routes.AIR_MOUSE) { AirMouseScreen(onBack = back) }
        composable(
            route = "${Routes.LAYOUT_EDITOR}/{profileId}",
            arguments = listOf(navArgument("profileId") { type = NavType.LongType })
        ) {
            LayoutEditorScreen(onBack = back)
        }
    }

    // UI fix — tell the current screen how much bottom space the floating dock
    // is covering, so it can reserve room instead of hiding content behind it.
    // SettingsScreen previously had NO bottom padding at all, so its final rows
    // could never be scrolled clear of the dock.
    // Floating glass dock (top-level hubs only)
    if (currentRoute in dockRoutes) {
        GlassDock(
            currentRoute = currentRoute,
            onNavigate = go,
            modifier = Modifier.align(if(sideDock) Alignment.CenterStart else Alignment.BottomCenter)
        )
    }

    // Session tools live in a sheet, never on top of a trackpad, key, or editor handle.
    if(launcherOpen && launchable) ControlLauncherSheet(connState,recentCsv.split(',').filter { it!=currentRoute && it in catalogRoutes },
        onClearRecent={recentCsv="";prefs.edit{remove("recent_controls")}},
        onDismiss={launcherOpen=false},onSelect={route->
            launcherOpen=false
            if(route!=currentRoute && currentRoute in catalogRoutes && route in catalogRoutes) {
                keyboard?.hide();focus.clearFocus()
                navController.navigate(route){popUpTo(rawRoute!!){inclusive=true};launchSingleTop=true}
            } else go(route)
        })



    // V2 PART A — real FPS overlay (Choreographer-measured); toggle in
    // Settings. Lifecycle-safe: stops measuring the moment it's disabled.
    if (appSettings.fpsOverlay) {
        androidx.compose.runtime.DisposableEffect(Unit) {
            com.aeropad.console.perf.FrameStats.start()
            onDispose { com.aeropad.console.perf.FrameStats.stop() }
        }
        val frameStats by com.aeropad.console.perf.FrameStats.stats.collectAsStateWithLifecycle()
        androidx.compose.material3.Text(
            text = "${frameStats.fps} fps" +
                if (frameStats.jankPercent > 0) " • ${frameStats.jankPercent}% jank" else "",
            color = when {
                frameStats.jankPercent > 20 -> androidx.compose.ui.graphics.Color(0xFFE74C3C)
                frameStats.jankPercent > 5 -> androidx.compose.ui.graphics.Color(0xFFF1C40F)
                else -> androidx.compose.ui.graphics.Color(0xFF2ECC71)
            },
            style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(top = 42.dp, start = 12.dp)
                .background(
                    androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.45f),
                    androidx.compose.foundation.shape.RoundedCornerShape(6.dp)
                )
                .padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }

    } // CompositionLocalProvider
    } // Box
}

