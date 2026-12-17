package com.glueck.app.core.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import com.glueck.app.core.ui.APP_SETTINGS_ROUTE
import com.glueck.app.core.ui.glueckScreenEnterTransition
import com.glueck.app.core.ui.glueckScreenExitTransition
import com.glueck.app.core.ui.rememberPrefersReducedMotion
import com.glueck.app.features.g1_profile_comms.ui.g1ProfileCommsGraph
import com.glueck.app.features.g2_medication.ui.g2MedicationGraph
import com.glueck.app.features.g3_tracking_chat.ui.g3TrackingChatGraph
import com.glueck.app.features.g5_experience_location.ui.g5ExperienceLocationGraph
import com.glueck.app.features.g4_care_coordination.ui.g4CareCoordinationGraph

@Composable
fun AppNavHost(
    navController: NavHostController,
    settingsScreen: @Composable (onBack: () -> Unit) -> Unit = {},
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
            g5ExperienceLocationGraph(navController)
            g1ProfileCommsGraph(navController)
            g2MedicationGraph(navController)
            g3TrackingChatGraph(navController)
            g4CareCoordinationGraph(navController)

            composable(APP_SETTINGS_ROUTE) {
                settingsScreen { navController.popBackStackSafe() }
            }

            GlueckScreen.allScreens.filterNot {
                it.packageOwner == GlueckPackage.G1 ||
                    it.packageOwner == GlueckPackage.G2 ||
                    it.packageOwner == GlueckPackage.G3 ||
                    it.packageOwner == GlueckPackage.G5 ||
                    it.packageOwner == GlueckPackage.G4
            }.forEach { screen ->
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
