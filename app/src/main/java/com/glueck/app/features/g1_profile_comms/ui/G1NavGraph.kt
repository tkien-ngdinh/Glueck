package com.glueck.app.features.g1_profile_comms.ui

import androidx.compose.runtime.Composable
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.glueck.app.core.navigation.AppRoute
import com.glueck.app.core.navigation.GlueckScreen
import com.glueck.app.core.navigation.ScreenId
import com.glueck.app.core.navigation.navigateToScreen
import com.glueck.app.core.navigation.popBackStackSafe
import com.glueck.app.features.g1_profile_comms.ui.call.CallRoute
import com.glueck.app.features.g1_profile_comms.ui.help.HelpRoute
import com.glueck.app.features.g1_profile_comms.ui.home.G1HomeRoute
import com.glueck.app.features.g1_profile_comms.ui.offline.OfflinePackRoute
import com.glueck.app.features.g1_profile_comms.ui.privacy.PrivateSpaceRoute
import com.glueck.app.features.g1_profile_comms.ui.profile.ProfileRoute

/** The G1 tab and its five screens. Route patterns stay those of [GlueckScreen]. */
fun NavGraphBuilder.g1ProfileCommsGraph(navController: NavController) {
    val back: () -> Unit = { navController.popBackStackSafe() }
    // Look screens up through the companion: touching a GlueckScreen object before the companion
    // is initialized makes `allScreens` contain null and crashes the app at start.
    val profile = GlueckScreen.byScreenId(ScreenId.S01)
    val call = GlueckScreen.byScreenId(ScreenId.S11)
    val privacy = GlueckScreen.byScreenId(ScreenId.S16)
    val help = GlueckScreen.byScreenId(ScreenId.S18)
    val offline = GlueckScreen.byScreenId(ScreenId.S19)

    composable(AppRoute.ProfilesComms.route) {
        G1HomeRoute(onOpen = { screen, arg -> navController.navigateToScreen(screen, arg) })
    }
    g1Screen(profile) { ProfileRoute(onBack = back) }
    g1Screen(call) { CallRoute(onBack = back) }
    g1Screen(privacy) { PrivateSpaceRoute(onBack = back) }
    g1Screen(help) {
        HelpRoute(
            onBack = back,
            onOpenCall = { navController.navigateToScreen(call, it) },
        )
    }
    g1Screen(offline) { OfflinePackRoute(onBack = back) }
}

private fun NavGraphBuilder.g1Screen(
    screen: GlueckScreen,
    content: @Composable () -> Unit,
) {
    composable(route = screen.routePattern, arguments = screen.navArguments) { content() }
}
