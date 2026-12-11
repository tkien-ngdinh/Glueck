package com.glueck.app.features.g4_care_coordination.ui

import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import com.glueck.app.core.navigation.AppRoute
import com.glueck.app.core.navigation.GlueckScreen
import com.glueck.app.core.navigation.navigateToScreen
import com.glueck.app.core.navigation.popBackStackSafe

/**
 * Registers the G4 root hub and all 5 Week-1 FAKE screens (S02, S09, S10, S22, S23) in [AppNavHost].
 */
fun NavGraphBuilder.g4CareCoordinationGraph(navController: NavHostController) {
    composable(AppRoute.CareCoordination.route) {
        G4CareHubScreen(
            onOpenScreen = { screen -> navController.navigateToScreen(screen) },
        )
    }

    composable(
        route = GlueckScreen.S02AccessSharing.routePattern,
        arguments = GlueckScreen.S02AccessSharing.navArguments,
    ) {
        S02AccessSharingScreen(onNavigateBack = { navController.popBackStackSafe() })
    }

    composable(
        route = GlueckScreen.S09CareTasksHandoff.routePattern,
        arguments = GlueckScreen.S09CareTasksHandoff.navArguments,
    ) {
        S09CareTasksHandoffScreen(onNavigateBack = { navController.popBackStackSafe() })
    }

    composable(
        route = GlueckScreen.S10SupportShifts.routePattern,
        arguments = GlueckScreen.S10SupportShifts.navArguments,
    ) {
        S10SupportShiftsScreen(onNavigateBack = { navController.popBackStackSafe() })
    }

    composable(
        route = GlueckScreen.S22SharedAssets.routePattern,
        arguments = GlueckScreen.S22SharedAssets.navArguments,
    ) {
        S22SharedAssetsScreen(onNavigateBack = { navController.popBackStackSafe() })
    }

    composable(
        route = GlueckScreen.S23ShiftReplacement.routePattern,
        arguments = GlueckScreen.S23ShiftReplacement.navArguments,
    ) {
        S23ShiftReplacementScreen(onNavigateBack = { navController.popBackStackSafe() })
    }
}
