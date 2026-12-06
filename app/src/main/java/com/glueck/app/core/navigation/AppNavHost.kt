package com.glueck.app.core.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import com.glueck.app.core.ui.glueckScreenEnterTransition
import com.glueck.app.core.ui.glueckScreenExitTransition
import com.glueck.app.core.ui.rememberPrefersReducedMotion
import com.glueck.app.features.g1_profile_comms.ui.G1ProfileCommsPlaceholderScreen
import com.glueck.app.features.g2_medication.ui.G2MedicationPlaceholderScreen
import com.glueck.app.features.g3_tracking_chat.ui.G3TrackingChatPlaceholderScreen
import com.glueck.app.features.g4_care_coordination.ui.G4CareCoordinationPlaceholderScreen
import com.glueck.app.features.g5_experience_location.ui.G5ExperiencePlaceholderScreen

@Composable
fun AppNavHost(
    navController: NavHostController,
    layout: @Composable (
        selectedRoute: AppRoute?,
        onSelectRoute: (AppRoute) -> Unit,
        destinationContent: @Composable (Modifier) -> Unit,
    ) -> Unit,
) {
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val selectedRoute = AppRoute.topLevelRoutes.firstOrNull { currentDestination.isInTopLevelRoute(it) }
    val reducedMotion = rememberPrefersReducedMotion()

    layout(selectedRoute, navController::navigateToTopLevelRoute) { modifier ->
        NavHost(
            navController = navController,
            startDestination = AppRoute.FamilyHome.route,
            enterTransition = { glueckScreenEnterTransition(reducedMotion) },
            exitTransition = { glueckScreenExitTransition(reducedMotion) },
            popEnterTransition = { glueckScreenEnterTransition(reducedMotion) },
            popExitTransition = { glueckScreenExitTransition(reducedMotion) },
            modifier = modifier,
        ) {
            composable(AppRoute.FamilyHome.route) {
                G5ExperiencePlaceholderScreen()
            }
            composable(AppRoute.ProfilesComms.route) {
                G1ProfileCommsPlaceholderScreen()
            }
            composable(AppRoute.Medication.route) {
                G2MedicationPlaceholderScreen()
            }
            composable(AppRoute.HealthTracking.route) {
                G3TrackingChatPlaceholderScreen()
            }
            composable(AppRoute.CareCoordination.route) {
                G4CareCoordinationPlaceholderScreen()
            }

            GlueckScreen.allScreens.forEach { screen ->
                composable(
                    route = screen.routePattern,
                    arguments = screen.navArguments,
                ) { entry ->
                    val argValue = screen.argName?.let { key ->
                        entry.arguments?.getString(key)
                    }
                    ScreenRoutePlaceholder(
                        screen = screen,
                        argValue = argValue,
                        canNavigateBack = navController.previousBackStackEntry != null,
                        onNavigateBack = { navController.popBackStackSafe() },
                    )
                }
            }
        }
    }
}
