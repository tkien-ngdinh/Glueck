package com.glueck.app.features.g4_care_coordination.ui

import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import com.glueck.app.core.navigation.AppRoute
import com.glueck.app.core.navigation.GlueckScreen
import com.glueck.app.core.navigation.ScreenId
import com.glueck.app.core.navigation.navigateSafe
import com.glueck.app.core.navigation.navigateToScreen
import com.glueck.app.core.navigation.navigateToTopLevelRoute
import com.glueck.app.core.navigation.popBackStackSafe
import com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker
import com.glueck.app.features.g4_care_coordination.ui.common.AppCommonRoutes
import com.glueck.app.features.g4_care_coordination.ui.common.AppPermissionsScreen
import com.glueck.app.features.g4_care_coordination.ui.common.AppPrivacyScreen
import com.glueck.app.features.g4_care_coordination.ui.common.AppProfileSetupScreen
import com.glueck.app.features.g4_care_coordination.ui.common.AppTermsScreen

/**
 * Registers the G4 root hub, the 5 G4 screens (S02, S09, S10, S22, S23), and the 4 common
 * onboarding/permissions/legal screens (APP-PROFILE, APP-PERMISSIONS, APP-TERMS, APP-PRIVACY).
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
            onOpenCommonRoute = { route ->
                navController.navigateSafe(route)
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
        S10SupportShiftsScreen(
            onNavigateBack = { navController.popBackStackSafe() },
            onOpenShiftReplacement = { requestId ->
                navController.navigateSafe(GlueckScreen.S23ShiftReplacement.createRoute(requestId))
            },
        )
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
        S23ShiftReplacementScreen(
            onNavigateBack = { navController.popBackStackSafe() },
            onOpenInviteHelper = {
                navController.navigateSafe(
                    GlueckScreen.byScreenId(ScreenId.S02).createRoute(FakeAccessChecker.DEFAULT_PROFILE_ID),
                )
            },
        )
    }

    composable(AppCommonRoutes.PROFILE_SETUP) {
        AppProfileSetupScreen(
            onSkip = { navController.navigateToTopLevelRoute(AppRoute.FamilyHome) },
            onContinue = { navController.navigateSafe(AppCommonRoutes.PERMISSIONS) },
        )
    }

    composable(AppCommonRoutes.PERMISSIONS) {
        AppPermissionsScreen(
            onSkip = { navController.navigateToTopLevelRoute(AppRoute.FamilyHome) },
            onEnterApp = { navController.navigateToTopLevelRoute(AppRoute.FamilyHome) },
        )
    }

    composable(AppCommonRoutes.TERMS) {
        AppTermsScreen(onNavigateBack = { navController.popBackStackSafe() })
    }

    composable(AppCommonRoutes.PRIVACY) {
        AppPrivacyScreen(onNavigateBack = { navController.popBackStackSafe() })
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
