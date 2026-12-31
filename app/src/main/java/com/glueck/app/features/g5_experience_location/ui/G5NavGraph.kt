package com.glueck.app.features.g5_experience_location.ui

import androidx.compose.runtime.Composable
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.glueck.app.core.navigation.AppRoute
import com.glueck.app.core.navigation.GlueckScreen
import com.glueck.app.core.navigation.ScreenId
import com.glueck.app.core.navigation.navigateSafe
import com.glueck.app.core.navigation.navigateToScreen
import com.glueck.app.core.navigation.popBackStackSafe
import com.glueck.app.core.ui.APP_SETTINGS_ROUTE
import com.glueck.app.features.g5_experience_location.ui.assistant.AssistantRoute
import com.glueck.app.features.g5_experience_location.ui.emergency.EmergencyCardRoute
import com.glueck.app.features.g5_experience_location.ui.home.G5HomeRoute
import com.glueck.app.features.g5_experience_location.ui.location.LocationSharingRoute
import com.glueck.app.features.g5_experience_location.ui.reading.TrustedReadingRoute

/** The G5 tab and its five screens (S12, S13, S14, S15, S24). */
fun NavGraphBuilder.g5ExperienceLocationGraph(navController: NavController) {
    val back: () -> Unit = { navController.popBackStackSafe() }
    val s12 = GlueckScreen.byScreenId(ScreenId.S12)
    val s13 = GlueckScreen.byScreenId(ScreenId.S13)
    val s14 = GlueckScreen.byScreenId(ScreenId.S14)
    val s15 = GlueckScreen.byScreenId(ScreenId.S15)
    val s24 = GlueckScreen.byScreenId(ScreenId.S24)

    composable(AppRoute.FamilyHome.route) {
        G5HomeRoute(
            onOpen = { screen, arg -> navController.navigateToScreen(screen, arg) },
            onOpenSettings = { navController.navigateSafe(APP_SETTINGS_ROUTE) },
        )
    }
    g5Screen(s13) {
        G5HomeRoute(
            onOpen = { screen, arg -> navController.navigateToScreen(screen, arg) },
            onOpenSettings = { navController.navigateSafe(APP_SETTINGS_ROUTE) },
        )
    }
    g5Screen(s12) { EmergencyCardRoute(onBack = back) }
    g5Screen(s14) {
        AssistantRoute(
            onBack = back,
            onOpenScreen = { screen, arg -> navController.navigateToScreen(screen, arg) },
        )
    }
    g5Screen(s15) {
        TrustedReadingRoute(
            onBack = back,
            onOpenScreen = { screen, arg -> navController.navigateToScreen(screen, arg) },
        )
    }
    g5Screen(s24) { LocationSharingRoute(onBack = back) }
}

private fun NavGraphBuilder.g5Screen(
    screen: GlueckScreen,
    content: @Composable () -> Unit,
) {
    composable(route = screen.routePattern, arguments = screen.navArguments) { content() }
}
