package com.glueck.app.core.navigation

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FamilyRestroom
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Medication
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.ui.graphics.vector.ImageVector
import com.glueck.app.R

/**
 * Top-level route contract for the 5 independent Glueck packages (G1–G5).
 */
sealed class AppRoute(
    val route: String,
    @param:StringRes val labelRes: Int,
    val icon: ImageVector,
) {
    data object FamilyHome : AppRoute(
        route = "g5_experience_location",
        labelRes = R.string.nav_g5_home,
        icon = Icons.Outlined.Home,
    )

    data object ProfilesComms : AppRoute(
        route = "g1_profile_comms",
        labelRes = R.string.nav_g1_profiles,
        icon = Icons.Outlined.PersonOutline,
    )

    data object Medication : AppRoute(
        route = "g2_medication",
        labelRes = R.string.nav_g2_medication,
        icon = Icons.Outlined.Medication,
    )

    data object HealthTracking : AppRoute(
        route = "g3_tracking_chat",
        labelRes = R.string.nav_g3_health,
        icon = Icons.Outlined.FavoriteBorder,
    )

    data object CareCoordination : AppRoute(
        route = "g4_care_coordination",
        labelRes = R.string.nav_g4_care,
        icon = Icons.Outlined.FamilyRestroom,
    )

    companion object {
        val topLevelRoutes: List<AppRoute> = listOf(
            FamilyHome,
            ProfilesComms,
            Medication,
            HealthTracking,
            CareCoordination,
        )
    }
}
