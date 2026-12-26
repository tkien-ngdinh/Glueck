package com.glueck.app.core.navigation

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FamilyRestroom
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Medication
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.outlined.FamilyRestroom
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Medication
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NamedNavArgument
import androidx.navigation.NavType
import androidx.navigation.navArgument
import com.glueck.app.R
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/**
 * Top-level route contract for the 5 independent Glueck packages (G1–G5).
 */
sealed class AppRoute(
    val route: String,
    @param:StringRes val labelRes: Int,
    val icon: ImageVector,
    val selectedIcon: ImageVector = icon,
    @param:DrawableRes val iconRes: Int,
    @param:DrawableRes val selectedIconRes: Int = iconRes,
) {
    data object FamilyHome : AppRoute(
        route = "g5_experience_location",
        labelRes = R.string.nav_g5_home,
        icon = Icons.Outlined.Home,
        selectedIcon = Icons.Filled.Home,
        iconRes = R.drawable.ic_nav_home,
        selectedIconRes = R.drawable.ic_nav_home_filled,
    )

    data object ProfilesComms : AppRoute(
        route = "g1_profile_comms",
        labelRes = R.string.nav_g1_profiles,
        icon = Icons.Outlined.PersonOutline,
        selectedIcon = Icons.Filled.Person,
        iconRes = R.drawable.ic_nav_profiles,
        selectedIconRes = R.drawable.ic_nav_profiles_filled,
    )

    data object Medication : AppRoute(
        route = "g2_medication",
        labelRes = R.string.nav_g2_medication,
        icon = Icons.Outlined.Medication,
        selectedIcon = Icons.Filled.Medication,
        iconRes = R.drawable.ic_nav_meds,
        selectedIconRes = R.drawable.ic_nav_meds_filled,
    )

    data object HealthTracking : AppRoute(
        route = "g3_tracking_chat",
        labelRes = R.string.nav_g3_health,
        icon = Icons.Outlined.FavoriteBorder,
        selectedIcon = Icons.Filled.Favorite,
        iconRes = R.drawable.ic_nav_tracking,
        selectedIconRes = R.drawable.ic_nav_tracking_filled,
    )

    data object CareCoordination : AppRoute(
        route = "g4_care_coordination",
        labelRes = R.string.nav_g4_care,
        icon = Icons.Outlined.FamilyRestroom,
        selectedIcon = Icons.Filled.FamilyRestroom,
        iconRes = R.drawable.ic_nav_care,
        selectedIconRes = R.drawable.ic_nav_care_filled,
    )

    companion object {
        val topLevelRoutes: List<AppRoute> by lazy {
            listOf(
            FamilyHome,
            ProfilesComms,
            Medication,
            HealthTracking,
            CareCoordination,
        )
        }
    }
}

/**
 * Feature package owners in the Glueck modular monolith.
 */
enum class GlueckPackage {
    G1,
    G2,
    G3,
    G4,
    G5,
}

/**
 * Canonical screen codes S01–S25 matching docs/flows/PROPOSAL_SPEC.md.
 */
enum class ScreenId {
    S01,
    S02,
    S03,
    S04,
    S05,
    S06,
    S07,
    S08,
    S09,
    S10,
    S11,
    S12,
    S13,
    S14,
    S15,
    S16,
    S17,
    S18,
    S19,
    S20,
    S21,
    S22,
    S23,
    S24,
    S25,
}

/**
 * Navigation contract for all 25 core Glueck screens (S01–S25 / C01–C25).
 * Only lightweight IDs are passed as route arguments; rich state lives in repositories/Room.
 */
sealed class GlueckScreen(
    val screenId: ScreenId,
    val flowCode: String,
    val packageOwner: GlueckPackage,
    val topLevelTab: AppRoute,
    val routePattern: String,
    val argName: String?,
    val defaultSampleArg: String?,
    @param:StringRes val titleRes: Int,
    @param:StringRes val summaryRes: Int,
) {
    val navArguments: List<NamedNavArgument>
        get() = if (argName == null) {
            emptyList()
        } else {
            listOf(navArgument(argName) { type = NavType.StringType })
        }

    /**
     * Builds a concrete navigation route for this screen, validating and encoding path arguments.
     */
    fun createRoute(argValue: String? = defaultSampleArg): String {
        val key = argName ?: return routePattern
        val trimmed = argValue?.trim().orEmpty()
        require(trimmed.isNotEmpty()) {
            "Route argument '$key' for ${screenId.name} must not be blank."
        }
        val encoded = encodePathSegment(trimmed)
        return routePattern.replace("{$key}", encoded)
    }

    data object S01ProfileTimeline : GlueckScreen(
        screenId = ScreenId.S01,
        flowCode = "C01",
        packageOwner = GlueckPackage.G1,
        topLevelTab = AppRoute.ProfilesComms,
        routePattern = "profiles/{profileId}",
        argName = "profileId",
        defaultSampleArg = "profile-grandpa-01",
        titleRes = R.string.screen_s01_title,
        summaryRes = R.string.screen_s01_desc,
    )

    data object S02AccessSharing : GlueckScreen(
        screenId = ScreenId.S02,
        flowCode = "C02",
        packageOwner = GlueckPackage.G4,
        topLevelTab = AppRoute.CareCoordination,
        routePattern = "access/{profileId}",
        argName = "profileId",
        defaultSampleArg = "profile-grandpa-01",
        titleRes = R.string.screen_s02_title,
        summaryRes = R.string.screen_s02_desc,
    )

    data object S03MedicationImport : GlueckScreen(
        screenId = ScreenId.S03,
        flowCode = "C03",
        packageOwner = GlueckPackage.G2,
        topLevelTab = AppRoute.Medication,
        routePattern = "medication/import/{profileId}",
        argName = "profileId",
        defaultSampleArg = "profile-grandpa-01",
        titleRes = R.string.screen_s03_title,
        summaryRes = R.string.screen_s03_desc,
    )

    data object S04MedicationToday : GlueckScreen(
        screenId = ScreenId.S04,
        flowCode = "C04",
        packageOwner = GlueckPackage.G2,
        topLevelTab = AppRoute.Medication,
        routePattern = "medication/today/{profileId}",
        argName = "profileId",
        defaultSampleArg = "profile-grandpa-01",
        titleRes = R.string.screen_s04_title,
        summaryRes = R.string.screen_s04_desc,
    )

    data object S05HouseholdInventory : GlueckScreen(
        screenId = ScreenId.S05,
        flowCode = "C05",
        packageOwner = GlueckPackage.G2,
        topLevelTab = AppRoute.Medication,
        routePattern = "inventory/{householdId}",
        argName = "householdId",
        defaultSampleArg = "household-01",
        titleRes = R.string.screen_s05_title,
        summaryRes = R.string.screen_s05_desc,
    )

    data object S06VisitJourney : GlueckScreen(
        screenId = ScreenId.S06,
        flowCode = "C06",
        packageOwner = GlueckPackage.G3,
        topLevelTab = AppRoute.HealthTracking,
        routePattern = "visits/{visitId}",
        argName = "visitId",
        defaultSampleArg = "visit-01",
        titleRes = R.string.screen_s06_title,
        summaryRes = R.string.screen_s06_desc,
    )

    data object S07HealthTracking : GlueckScreen(
        screenId = ScreenId.S07,
        flowCode = "C07",
        packageOwner = GlueckPackage.G3,
        topLevelTab = AppRoute.HealthTracking,
        routePattern = "tracking/{profileId}",
        argName = "profileId",
        defaultSampleArg = "profile-grandpa-01",
        titleRes = R.string.screen_s07_title,
        summaryRes = R.string.screen_s07_desc,
    )

    data object S08MaternalChild : GlueckScreen(
        screenId = ScreenId.S08,
        flowCode = "C08",
        packageOwner = GlueckPackage.G3,
        topLevelTab = AppRoute.HealthTracking,
        routePattern = "maternal-child/{profileId}",
        argName = "profileId",
        defaultSampleArg = "profile-child-01",
        titleRes = R.string.screen_s08_title,
        summaryRes = R.string.screen_s08_desc,
    )

    data object S09CareTasksHandoff : GlueckScreen(
        screenId = ScreenId.S09,
        flowCode = "C09",
        packageOwner = GlueckPackage.G4,
        topLevelTab = AppRoute.CareCoordination,
        routePattern = "care/{profileId}",
        argName = "profileId",
        defaultSampleArg = "profile-grandpa-01",
        titleRes = R.string.screen_s09_title,
        summaryRes = R.string.screen_s09_desc,
    )

    data object S10SupportShifts : GlueckScreen(
        screenId = ScreenId.S10,
        flowCode = "C10",
        packageOwner = GlueckPackage.G4,
        topLevelTab = AppRoute.CareCoordination,
        routePattern = "support/{engagementId}",
        argName = "engagementId",
        defaultSampleArg = "eng-01",
        titleRes = R.string.screen_s10_title,
        summaryRes = R.string.screen_s10_desc,
    )

    data object S11TwoWayCall : GlueckScreen(
        screenId = ScreenId.S11,
        flowCode = "C11",
        packageOwner = GlueckPackage.G1,
        topLevelTab = AppRoute.ProfilesComms,
        routePattern = "calls/{callId}",
        argName = "callId",
        defaultSampleArg = "call-01",
        titleRes = R.string.screen_s11_title,
        summaryRes = R.string.screen_s11_desc,
    )

    data object S12EmergencyCard : GlueckScreen(
        screenId = ScreenId.S12,
        flowCode = "C12",
        packageOwner = GlueckPackage.G5,
        topLevelTab = AppRoute.FamilyHome,
        routePattern = "emergency/{profileId}",
        argName = "profileId",
        defaultSampleArg = "profile-grandpa-01",
        titleRes = R.string.screen_s12_title,
        summaryRes = R.string.screen_s12_desc,
    )

    data object S13HomeWidget : GlueckScreen(
        screenId = ScreenId.S13,
        flowCode = "C13",
        packageOwner = GlueckPackage.G5,
        topLevelTab = AppRoute.FamilyHome,
        routePattern = "home",
        argName = null,
        defaultSampleArg = null,
        titleRes = R.string.screen_s13_title,
        summaryRes = R.string.screen_s13_desc,
    )

    data object S14VietnameseAssistant : GlueckScreen(
        screenId = ScreenId.S14,
        flowCode = "C14",
        packageOwner = GlueckPackage.G5,
        topLevelTab = AppRoute.FamilyHome,
        routePattern = "assistant/{profileId}",
        argName = "profileId",
        defaultSampleArg = "profile-grandpa-01",
        titleRes = R.string.screen_s14_title,
        summaryRes = R.string.screen_s14_desc,
    )

    data object S15TrustedReading : GlueckScreen(
        screenId = ScreenId.S15,
        flowCode = "C15",
        packageOwner = GlueckPackage.G5,
        topLevelTab = AppRoute.FamilyHome,
        routePattern = "reading",
        argName = null,
        defaultSampleArg = null,
        titleRes = R.string.screen_s15_title,
        summaryRes = R.string.screen_s15_desc,
    )

    data object S16PrivateSpace : GlueckScreen(
        screenId = ScreenId.S16,
        flowCode = "C16",
        packageOwner = GlueckPackage.G1,
        topLevelTab = AppRoute.ProfilesComms,
        routePattern = "privacy",
        argName = null,
        defaultSampleArg = null,
        titleRes = R.string.screen_s16_title,
        summaryRes = R.string.screen_s16_desc,
    )

    data object S17PrescriptionTransition : GlueckScreen(
        screenId = ScreenId.S17,
        flowCode = "C17",
        packageOwner = GlueckPackage.G2,
        topLevelTab = AppRoute.Medication,
        routePattern = "medication/transition/{changeSetId}",
        argName = "changeSetId",
        defaultSampleArg = "cs-01",
        titleRes = R.string.screen_s17_title,
        summaryRes = R.string.screen_s17_desc,
    )

    data object S18HelpRequest : GlueckScreen(
        screenId = ScreenId.S18,
        flowCode = "C18",
        packageOwner = GlueckPackage.G1,
        topLevelTab = AppRoute.ProfilesComms,
        routePattern = "help/{requestId}",
        argName = "requestId",
        defaultSampleArg = "help-01",
        titleRes = R.string.screen_s18_title,
        summaryRes = R.string.screen_s18_desc,
    )

    data object S19OfflinePacks : GlueckScreen(
        screenId = ScreenId.S19,
        flowCode = "C19",
        packageOwner = GlueckPackage.G1,
        topLevelTab = AppRoute.ProfilesComms,
        routePattern = "offline-packs/{profileId}",
        argName = "profileId",
        defaultSampleArg = "profile-grandpa-01",
        titleRes = R.string.screen_s19_title,
        summaryRes = R.string.screen_s19_desc,
    )

    data object S20GoalsProgress : GlueckScreen(
        screenId = ScreenId.S20,
        flowCode = "C20",
        packageOwner = GlueckPackage.G3,
        topLevelTab = AppRoute.HealthTracking,
        routePattern = "goals/{profileId}",
        argName = "profileId",
        defaultSampleArg = "profile-mom-01",
        titleRes = R.string.screen_s20_title,
        summaryRes = R.string.screen_s20_desc,
    )

    data object S21VaccinationLog : GlueckScreen(
        screenId = ScreenId.S21,
        flowCode = "C21",
        packageOwner = GlueckPackage.G2,
        topLevelTab = AppRoute.Medication,
        routePattern = "vaccination/{profileId}",
        argName = "profileId",
        defaultSampleArg = "profile-child-01",
        titleRes = R.string.screen_s21_title,
        summaryRes = R.string.screen_s21_desc,
    )

    data object S22SharedAssets : GlueckScreen(
        screenId = ScreenId.S22,
        flowCode = "C22",
        packageOwner = GlueckPackage.G4,
        topLevelTab = AppRoute.CareCoordination,
        routePattern = "assets/{householdId}",
        argName = "householdId",
        defaultSampleArg = "household-01",
        titleRes = R.string.screen_s22_title,
        summaryRes = R.string.screen_s22_desc,
    )

    data object S23ShiftReplacement : GlueckScreen(
        screenId = ScreenId.S23,
        flowCode = "C23",
        packageOwner = GlueckPackage.G4,
        topLevelTab = AppRoute.CareCoordination,
        routePattern = "shifts/replacement/{requestId}",
        argName = "requestId",
        defaultSampleArg = "shift-req-01",
        titleRes = R.string.screen_s23_title,
        summaryRes = R.string.screen_s23_desc,
    )

    data object S24LocationSharing : GlueckScreen(
        screenId = ScreenId.S24,
        flowCode = "C24",
        packageOwner = GlueckPackage.G5,
        topLevelTab = AppRoute.FamilyHome,
        routePattern = "location-sharing",
        argName = null,
        defaultSampleArg = null,
        titleRes = R.string.screen_s24_title,
        summaryRes = R.string.screen_s24_desc,
    )

    data object S25ChatChannels : GlueckScreen(
        screenId = ScreenId.S25,
        flowCode = "C25",
        packageOwner = GlueckPackage.G3,
        topLevelTab = AppRoute.HealthTracking,
        routePattern = "channels/{channelId}",
        argName = "channelId",
        defaultSampleArg = "channel-family-01",
        titleRes = R.string.screen_s25_title,
        summaryRes = R.string.screen_s25_desc,
    )

    companion object {
        // Lazy: a screen object used first (a push in a new process) initializes this companion while
        // that object is still null.
        val allScreens: List<GlueckScreen> by lazy {
            listOf(
            S01ProfileTimeline,
            S02AccessSharing,
            S03MedicationImport,
            S04MedicationToday,
            S05HouseholdInventory,
            S06VisitJourney,
            S07HealthTracking,
            S08MaternalChild,
            S09CareTasksHandoff,
            S10SupportShifts,
            S11TwoWayCall,
            S12EmergencyCard,
            S13HomeWidget,
            S14VietnameseAssistant,
            S15TrustedReading,
            S16PrivateSpace,
            S17PrescriptionTransition,
            S18HelpRequest,
            S19OfflinePacks,
            S20GoalsProgress,
            S21VaccinationLog,
            S22SharedAssets,
            S23ShiftReplacement,
            S24LocationSharing,
            S25ChatChannels,
            )
        }

        private val byIdMap: Map<ScreenId, GlueckScreen> by lazy { allScreens.associateBy { it.screenId } }
        private val byPatternMap: Map<String, GlueckScreen> by lazy { allScreens.associateBy { it.routePattern } }

        fun byScreenId(screenId: ScreenId): GlueckScreen =
            byIdMap.getValue(screenId)

        fun byRoutePattern(routePattern: String?): GlueckScreen? =
            routePattern?.let { byPatternMap[it] }

        fun screensForPackage(pkg: GlueckPackage): List<GlueckScreen> =
            allScreens.filter { it.packageOwner == pkg }

        fun screensForTab(tab: AppRoute): List<GlueckScreen> =
            allScreens.filter { it.topLevelTab == tab }

        private fun encodePathSegment(segment: String): String =
            URLEncoder.encode(segment, StandardCharsets.UTF_8.name()).replace("+", "%20")
    }
}
