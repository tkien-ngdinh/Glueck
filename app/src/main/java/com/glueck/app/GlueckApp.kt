package com.glueck.app

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.contracts.PushRouteResult
import com.glueck.app.core.data.AppLanguagePreference
import com.glueck.app.core.data.AppThemeMode
import com.glueck.app.core.data.DataSourceMode
import com.glueck.app.core.data.EasyModeManager
import com.glueck.app.core.data.LanguageManager
import com.glueck.app.core.data.ThemeModeManager
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.navigation.AppNavHost
import com.glueck.app.core.navigation.AppRoute
import com.glueck.app.core.navigation.GlueckScreen
import com.glueck.app.core.navigation.ScreenId
import com.glueck.app.core.navigation.navigateSafe
import com.glueck.app.core.navigation.navigateToTopLevelRoute
import com.glueck.app.core.navigation.navigateToScreen
import com.glueck.app.core.ui.APP_SETTINGS_ROUTE
import com.glueck.app.core.ui.GlueckBottomBar
import com.glueck.app.core.ui.GlueckGradientBackground
import com.glueck.app.core.ui.GlueckNavItem
import com.glueck.app.core.ui.LanguagePickerDialog
import com.glueck.app.core.ui.LocalBottomBarHidden
import com.glueck.app.core.ui.LocalOpenSettings
import com.glueck.app.core.ui.SettingsScreen
import com.glueck.app.features.g1_profile_comms.ui.isG1FullScreenRoute
import com.glueck.app.features.g1_profile_comms.ui.isG1RouteWithBottomBar
import com.glueck.app.features.g2_medication.data.G2ReminderTarget
import com.glueck.app.features.g2_medication.ui.isG2FullScreenRoute
import com.glueck.app.features.g2_medication.ui.isG2RouteWithBottomBar
import com.glueck.app.features.g4_care_coordination.ui.common.AppCommonRoutes
import com.glueck.app.features.g3_tracking_chat.data.FAMILY_CHANNEL
import com.glueck.app.features.g3_tracking_chat.ui.TrackingHubHeader
import com.glueck.app.features.g5_experience_location.widget.WidgetVerifiedRoute
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first

/**
 * Root Compose entry point hosting theme, locale, EasyMode, reminder deep links, and navigation shell.
 */
@Composable
fun GlueckApp(
    languageManager: LanguageManager,
    easyModeManager: EasyModeManager,
    authRepository: AuthRepository,
    dataSourceMode: DataSourceMode,
    modifier: Modifier = Modifier,
    themeModeManager: ThemeModeManager? = null,
    reminderTarget: StateFlow<G2ReminderTarget?>? = null,
    onReminderOpened: (G2ReminderTarget) -> Unit = {},
    pushTarget: StateFlow<PushRouteResult?>? = null,
    onPushOpened: (PushRouteResult) -> Unit = {},
    widgetTarget: StateFlow<WidgetVerifiedRoute?>? = null,
    onWidgetOpened: (WidgetVerifiedRoute) -> Unit = {},
) {
    val languagePreference by languageManager.preference.collectAsStateWithLifecycle()
    val easyMode by easyModeManager.easyMode.collectAsStateWithLifecycle()
    val themeMode = themeModeManager?.themeMode?.collectAsStateWithLifecycle()?.value ?: AppThemeMode.SYSTEM
    val darkTheme = when (themeMode) {
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
        AppThemeMode.LIGHT -> false
        AppThemeMode.DARK -> true
    }

    val navController = rememberNavController()
    val signOutScope = androidx.compose.runtime.rememberCoroutineScope()
    val target = reminderTarget?.collectAsStateWithLifecycle()?.value
    LaunchedEffect(target) {
        val reminder = target ?: return@LaunchedEffect
        navController.currentBackStackEntryFlow.first()
        navController.navigateToTopLevelRoute(AppRoute.Medication)
        if (reminder.profileId.isNotBlank()) {
            val screen = GlueckScreen.byScreenId(if (reminder.vaccination) ScreenId.S21 else ScreenId.S04)
            navController.navigate(screen.createRoute(reminder.profileId)) { launchSingleTop = true }
            navController.currentBackStackEntry?.savedStateHandle?.let { handle ->
                handle["reminderAction"] = reminder.action?.name
                handle["reminderOccurrence"] = reminder.occurrenceId
            }
        }
        onReminderOpened(reminder)
    }

    val activePush = pushTarget?.collectAsStateWithLifecycle()?.value
    LaunchedEffect(activePush) {
        val push = activePush ?: return@LaunchedEffect
        navController.currentBackStackEntryFlow.first()
        navController.navigateSafe(push.deepLinkRoute)
        onPushOpened(push)
    }

    val activeWidget = widgetTarget?.collectAsStateWithLifecycle()?.value
    LaunchedEffect(activeWidget) {
        val widget = activeWidget ?: return@LaunchedEffect
        navController.currentBackStackEntryFlow.first()
        if (widget.screenId == ScreenId.S13) {
            navController.navigateToTopLevelRoute(AppRoute.FamilyHome)
        } else {
            navController.navigateToScreen(GlueckScreen.byScreenId(widget.screenId), widget.routeArg)
        }
        onWidgetOpened(widget)
    }

    GlueckTheme(darkTheme = darkTheme, easyMode = easyMode) {
        GlueckLaunchGate(
            auth = authRepository,
            dataSourceMode = dataSourceMode,
            forceEnterApp = target != null,
        ) {
            GlueckShell(
                languagePreference = languagePreference,
                onSelectLanguage = languageManager::selectLanguage,
                easyMode = easyMode,
                onToggleEasyMode = easyModeManager::setEasyMode,
                themeMode = themeMode,
                onSelectThemeMode = { themeModeManager?.setThemeMode(it) },
                onSignOutRequested = { signOutScope.launch { authRepository.signOut() } },
                modifier = modifier,
                navController = navController,
            )
        }
    }
}

/**
 * Navigation shell coordinating chrome visibility across G1, G2, G3, G4/common, and G5 full-screen routes.
 */
@Composable
fun GlueckShell(
    languagePreference: AppLanguagePreference,
    onSelectLanguage: (AppLanguagePreference) -> Unit,
    modifier: Modifier = Modifier,
    easyMode: Boolean = false,
    onToggleEasyMode: (Boolean) -> Unit = {},
    themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    onSelectThemeMode: (AppThemeMode) -> Unit = {},
    onSignOutRequested: () -> Unit = {},
    navController: NavHostController = rememberNavController(),
) {
    val navEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navEntry?.destination?.route
    val isG5Home = currentRoute == "g5_experience_location" || currentRoute == "home-widget"
    val isG5Detail = currentRoute in setOf(
        "emergency/{profileId}",
        "assistant/{profileId}",
        "reading",
        "location-sharing",
        APP_SETTINGS_ROUTE,
    )

    AppNavHost(
        navController = navController,
        settingsScreen = { onBack ->
            SettingsScreen(
                themeMode = themeMode,
                onSelectThemeMode = onSelectThemeMode,
                languagePreference = languagePreference,
                onSelectLanguage = onSelectLanguage,
                easyMode = easyMode,
                onToggleEasyMode = onToggleEasyMode,
                onBack = onBack,
                onSignOut = {
                    onSignOutRequested()
                    navController.popBackStack(navController.graph.startDestinationId, inclusive = false)
                },
            )
        },
    ) { selectedRoute, onSelectRoute, destinationContent ->
        GlueckScaffold(
            currentRoute = currentRoute,
            languagePreference = languagePreference,
            onSelectLanguage = onSelectLanguage,
            easyMode = easyMode,
            onToggleEasyMode = onToggleEasyMode,
            onOpenSettings = { navController.navigateSafe(APP_SETTINGS_ROUTE) },
            onOpenTrackingChat = { navController.navigateToScreen(GlueckScreen.S25ChatChannels, FAMILY_CHANNEL) },
            showTopBar = !isG5Home && !isG5Detail,
            showBottomBar = !isG5Detail,
            selectedRoute = selectedRoute,
            onSelectRoute = onSelectRoute,
            modifier = modifier,
            destinationContent = destinationContent,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GlueckScaffold(
    currentRoute: String?,
    languagePreference: AppLanguagePreference,
    onSelectLanguage: (AppLanguagePreference) -> Unit,
    easyMode: Boolean,
    onToggleEasyMode: (Boolean) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenTrackingChat: () -> Unit,
    showTopBar: Boolean,
    showBottomBar: Boolean,
    selectedRoute: AppRoute?,
    onSelectRoute: (AppRoute) -> Unit,
    modifier: Modifier = Modifier,
    destinationContent: @Composable (Modifier) -> Unit,
) {
    var showLanguageDialog by rememberSaveable { mutableStateOf(false) }

    val bottomBarHidden = remember { mutableStateOf(false) }
    val isG4FullScreen = AppCommonRoutes.isFullScreenRoute(currentRoute)
    val fullScreen = isG1FullScreenRoute(currentRoute) || isG2FullScreenRoute(currentRoute) ||
        isG3FullScreenRoute(currentRoute) || isG4FullScreen
    val frameWithBar = !isG4FullScreen &&
        (isG1RouteWithBottomBar(currentRoute) || isG2RouteWithBottomBar(currentRoute))
    val isTrackingHub = currentRoute == AppRoute.HealthTracking.route
    val effectiveTopBar = showTopBar && !fullScreen
    val effectiveBottomBar = showBottomBar && (!fullScreen || (frameWithBar && !bottomBarHidden.value))
    val navItems = AppRoute.topLevelRoutes.map { destination ->
        GlueckNavItem(
            id = destination.route,
            label = stringResource(destination.labelRes),
            selectedIcon = destination.selectedIcon,
            unselectedIcon = destination.icon,
            iconRes = destination.iconRes,
            selectedIconRes = destination.selectedIconRes,
        )
    }

    GlueckGradientBackground(modifier = modifier) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = if (isTrackingHub) MaterialTheme.colorScheme.background else Color.Transparent,
            // Full-screen G1, G2, G3 and G4/APP-* frames handle system bars themselves.
            contentWindowInsets = if (fullScreen) WindowInsets(0, 0, 0, 0) else ScaffoldDefaults.contentWindowInsets,
            topBar = {
                if (effectiveTopBar && isTrackingHub) {
                    TrackingHubHeader(onOpenChat = onOpenTrackingChat, onOpenAccount = onOpenSettings)
                } else if (effectiveTopBar) {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = Color.Transparent,
                        ),
                        title = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.app_name),
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Surface(
                                    shape = MaterialTheme.shapes.small,
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                ) {
                                    Text(
                                        text = stringResource(R.string.shell_version),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                    )
                                }
                            }
                        },
                        actions = {
                            IconButton(onClick = onOpenSettings) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_sliders_horizontal),
                                    contentDescription = stringResource(R.string.app_settings_title),
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                            IconButton(onClick = { showLanguageDialog = true }) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_globe),
                                    contentDescription = stringResource(R.string.shell_language_button_desc),
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                        },
                    )
                }
            },
            bottomBar = {
                if (effectiveBottomBar) {
                    GlueckBottomBar(
                        items = navItems,
                        selectedId = selectedRoute?.route ?: AppRoute.FamilyHome.route,
                        onSelect = { navItem ->
                            AppRoute.topLevelRoutes.firstOrNull { it.route == navItem.id }?.let(onSelectRoute)
                        },
                    )
                }
            },
        ) { innerPadding ->
            CompositionLocalProvider(
                LocalBottomBarHidden provides bottomBarHidden,
                LocalOpenSettings provides onOpenSettings,
            ) {
                // Frames with the floating bar or without a top bar manage their own edge-to-edge padding.
                val underBar = (fullScreen && frameWithBar) || !effectiveTopBar
                destinationContent(if (underBar) Modifier else Modifier.padding(innerPadding))
            }
        }
    }

    if (showLanguageDialog) {
        LanguagePickerDialog(
            currentPreference = languagePreference,
            onSelectPreference = { selected ->
                showLanguageDialog = false
                onSelectLanguage(selected)
            },
            easyMode = easyMode,
            onToggleEasyMode = onToggleEasyMode,
            onDismiss = { showLanguageDialog = false },
        )
    }
}

private fun isG3FullScreenRoute(route: String?): Boolean {
    if (route == null) return false
    return listOf(ScreenId.S06, ScreenId.S07, ScreenId.S08, ScreenId.S20, ScreenId.S25).any { screenId ->
        val pattern = GlueckScreen.byScreenId(screenId).routePattern
        val routePrefix = pattern.substringBefore("{")
        route == pattern || (routePrefix != pattern && route.startsWith(routePrefix))
    }
}

@Preview(showBackground = true, locale = "vi")
@Composable
private fun GlueckShellPreviewVi() {
    GlueckTheme {
        GlueckShell(
            languagePreference = AppLanguagePreference.SYSTEM,
            onSelectLanguage = {},
        )
    }
}

@Preview(showBackground = true, locale = "en")
@Composable
private fun GlueckShellPreviewEn() {
    GlueckTheme {
        GlueckShell(
            languagePreference = AppLanguagePreference.ENGLISH,
            onSelectLanguage = {},
        )
    }
}
