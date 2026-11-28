package com.glueck.app.core.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.navigation.NavController
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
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

    layout(selectedRoute, navController::navigateToTopLevelRoute) { modifier ->
        NavHost(
            navController = navController,
            startDestination = AppRoute.FamilyHome.route,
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
        }
    }
}

private fun NavDestination?.isInTopLevelRoute(destination: AppRoute): Boolean =
    this?.hierarchy?.any { it.route == destination.route } == true

private fun NavController.navigateToTopLevelRoute(destination: AppRoute) {
    if (currentDestination.isInTopLevelRoute(destination)) return

    navigate(destination.route) {
        popUpTo(graph.findStartDestination().id) {
            saveState = true
        }
        launchSingleTop = true
        restoreState = true
    }
}
