package com.glueck.app.features.g4_care_coordination.ui

import androidx.compose.runtime.Composable
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.glueck.app.core.navigation.AppRoute
import com.glueck.app.core.navigation.GlueckScreen
import com.glueck.app.core.navigation.ScreenId
import com.glueck.app.core.navigation.navigateToScreen
import com.glueck.app.core.navigation.popBackStackSafe
import com.glueck.app.features.g4_care_coordination.ui.access.AccessSharingRoute
import com.glueck.app.features.g4_care_coordination.ui.assets.SharedAssetsRoute
import com.glueck.app.features.g4_care_coordination.ui.care.CareTasksHandoffRoute
import com.glueck.app.features.g4_care_coordination.ui.home.G4HomeRoute
import com.glueck.app.features.g4_care_coordination.ui.replacement.ShiftReplacementRoute
import com.glueck.app.features.g4_care_coordination.ui.shifts.SupportShiftsRoute

/** The G4 tab and its five screens (S02, S09, S10, S22, S23). */
fun NavGraphBuilder.g4CareCoordinationGraph(navController: NavController) {
    val back: () -> Unit = { navController.popBackStackSafe() }
    val s02 = GlueckScreen.byScreenId(ScreenId.S02)
    val s09 = GlueckScreen.byScreenId(ScreenId.S09)
    val s10 = GlueckScreen.byScreenId(ScreenId.S10)
    val s22 = GlueckScreen.byScreenId(ScreenId.S22)
    val s23 = GlueckScreen.byScreenId(ScreenId.S23)

    composable(AppRoute.CareCoordination.route) {
        G4HomeRoute(onOpen = { screen, arg -> navController.navigateToScreen(screen, arg) })
    }
    g4Screen(s02) { AccessSharingRoute(onBack = back) }
    g4Screen(s09) { CareTasksHandoffRoute(onBack = back) }
    g4Screen(s10) {
        SupportShiftsRoute(
            onBack = back,
            onOpenReplacement = { reqId -> navController.navigateToScreen(s23, reqId) },
        )
    }
    g4Screen(s22) { SharedAssetsRoute(onBack = back) }
    g4Screen(s23) { ShiftReplacementRoute(onBack = back) }
}

private fun NavGraphBuilder.g4Screen(
    screen: GlueckScreen,
    content: @Composable () -> Unit,
) {
    composable(route = screen.routePattern, arguments = screen.navArguments) { content() }
}
