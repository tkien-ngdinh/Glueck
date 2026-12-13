package com.glueck.app.features.g4_care_coordination.ui

import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import com.glueck.app.core.navigation.AppRoute
import com.glueck.app.core.navigation.GlueckScreen
import com.glueck.app.core.navigation.navigateToScreen
import com.glueck.app.core.navigation.popBackStackSafe
import com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker

/**
 * Registers the G4 root hub and all 5 Week-1 FAKE screens (S02, S09, S10, S22, S23) in [AppNavHost].
 * Maps seeded demo route IDs explicitly at the Hub navigation boundary so repositories never alias unknown IDs.
 */
fun NavGraphBuilder.g4CareCoordinationGraph(navController: NavHostController) {
    composable(AppRoute.CareCoordination.route) {
        G4CareHubScreen(
            onOpenScreen = { screen ->
                navController.navigateToScreen(
                    screen = screen,
                    argValue = demoRouteArgFor(screen),
                )
            },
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

private fun demoRouteArgFor(screen: GlueckScreen): String? = when (screen) {
    GlueckScreen.S02AccessSharing,
    GlueckScreen.S09CareTasksHandoff,
    -> FakeAccessChecker.DEFAULT_PROFILE_ID
    GlueckScreen.S10SupportShifts -> FakeAccessChecker.DEFAULT_ENGAGEMENT_ID
    GlueckScreen.S22SharedAssets -> FakeAccessChecker.DEFAULT_HOUSEHOLD_ID
    GlueckScreen.S23ShiftReplacement -> "shift-req-01"
    else -> screen.defaultSampleArg
}
