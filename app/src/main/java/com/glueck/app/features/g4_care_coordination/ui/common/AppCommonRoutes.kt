package com.glueck.app.features.g4_care_coordination.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.glueck.app.core.designsystem.GlueckTextStyles
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.designsystem.scaledForEasyMode

/**
 * Canonical navigation routes for Glueck common setup, system permissions, and legal screens (#79).
 */
object AppCommonRoutes {
    const val PROFILE_SETUP = "app/profile-setup"
    const val PERMISSIONS = "app/permissions"
    const val TERMS = "app/terms"
    const val PRIVACY = "app/privacy"

    private val fullScreenRoutes = setOf(
        PROFILE_SETUP,
        PERMISSIONS,
        TERMS,
        PRIVACY,
        "access/{profileId}",
        "care/{profileId}",
        "support/{engagementId}",
        "assets/{householdId}",
        "shifts/replacement/{requestId}",
    )

    /**
     * Returns true when [route] renders its own full-screen Figma chrome without the shared shell bars.
     *
     * @param route Current NavDestination route pattern.
     * @return True if [GlueckScaffold] should hide the default top bar and bottom navigation bar.
     */
    fun isFullScreenRoute(route: String?): Boolean = route != null && route in fullScreenRoutes
}

/**
 * Shared 2-step progress pill ("Bước 1/2", "Bước 2/2") aligned with Figma 2074:1404 & 2074:1716.
 *
 * @param activeStep Current 1-based step index (1 or 2).
 * @param label Localized step caption.
 * @param modifier Optional layout modifier.
 */
@Composable
internal fun AppOnboardingStepPill(
    activeStep: Int,
    label: String,
    modifier: Modifier = Modifier,
) {
    val extended = GlueckTheme.colors
    val activeDot = extended.inverseCta
    val inactiveDot = extended.borderStrong

    Surface(
        shape = RoundedCornerShape(999.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = modifier.heightIn(min = 40.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            repeat(2) { index ->
                Box(
                    modifier = Modifier
                        .size(width = 14.dp, height = 5.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (index < activeStep) activeDot else inactiveDot),
                )
            }
            Text(
                text = label,
                style = GlueckTextStyles.label13SemiBold.scaledForEasyMode(),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(start = 4.dp),
            )
        }
    }
}
