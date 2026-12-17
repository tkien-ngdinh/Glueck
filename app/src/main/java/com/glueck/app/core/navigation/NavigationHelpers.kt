package com.glueck.app.core.navigation

import androidx.navigation.NavController
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination

/**
 * Checks whether [this] destination belongs to the given [destination] top-level tab,
 * including both its root tab route and any of its child screens (S01–S25).
 */
fun NavDestination?.isInTopLevelRoute(destination: AppRoute): Boolean {
    if (this == null) return false
    if (hierarchy.any { it.route == destination.route }) return true
    val screen = GlueckScreen.byRoutePattern(route)
    return screen?.topLevelTab == destination
}

/**
 * Checks whether [this] destination is strictly at the top-level tab root itself.
 */
fun NavDestination?.isAtTopLevelRoot(destination: AppRoute): Boolean =
    this?.hierarchy?.any { it.route == destination.route } == true

/**
 * Switches between the 5 top-level package tabs preserving back stack state.
 */
fun NavController.navigateToTopLevelRoute(destination: AppRoute) {
    if (currentDestination.isAtTopLevelRoot(destination)) return

    val startId = graph.findStartDestination().id
    if (destination.route == graph.findStartDestination().route) {
        popBackStack(startId, inclusive = false)
        return
    }

    navigate(destination.route) {
        popUpTo(startId) {
            saveState = true
        }
        launchSingleTop = true
        restoreState = true
    }
}

/**
 * Safely navigates to any registered [route] in the graph, guarding against blank routes,
 * unregistered destinations, and accidental double-taps.
 */
fun NavController.navigateSafe(
    route: String,
    singleTop: Boolean = true,
): Boolean {
    val trimmed = route.trim()
    if (trimmed.isEmpty()) return false

    val nodeExists = runCatching { graph.findNode(trimmed) != null }.getOrDefault(false)
    if (!nodeExists) return false

    if (singleTop && currentBackStackEntry?.destination?.route == trimmed) {
        return false
    }

    return runCatching {
        navigate(trimmed) {
            launchSingleTop = singleTop
        }
        true
    }.getOrDefault(false)
}

/**
 * Safely navigates to one of the 25 typed [GlueckScreen] destinations using [argValue].
 */
fun NavController.navigateToScreen(
    screen: GlueckScreen,
    argValue: String? = screen.defaultSampleArg,
    singleTop: Boolean = true,
): Boolean {
    val concreteRoute = runCatching { screen.createRoute(argValue) }.getOrNull() ?: return false
    return navigateSafe(route = concreteRoute, singleTop = singleTop)
}

/**
 * Pops the back stack only when a previous entry exists so rapid back presses never blank the host.
 */
fun NavController.popBackStackSafe(): Boolean {
    if (previousBackStackEntry == null) return false
    return popBackStack()
}
