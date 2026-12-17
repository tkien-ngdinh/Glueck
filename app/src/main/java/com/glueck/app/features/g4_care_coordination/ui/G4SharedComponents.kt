package com.glueck.app.features.g4_care_coordination.ui

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.MedicalServices
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import com.glueck.app.R
import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.GrantStatus
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.navigation.GlueckScreen
import com.glueck.app.features.g4_care_coordination.ui.common.AppCommonRoutes
import com.glueck.app.core.ui.DisclaimerBanner
import com.glueck.app.core.ui.GlueckBadgeTone
import com.glueck.app.core.ui.GlueckButton
import com.glueck.app.core.ui.GlueckButtonVariant
import com.glueck.app.core.ui.GlueckCard
import com.glueck.app.core.ui.GlueckGradientBackground
import com.glueck.app.core.ui.GlueckStatusBadge
import com.glueck.app.features.g4_care_coordination.data.CareAssetStatus
import com.glueck.app.features.g4_care_coordination.data.CareTaskStatus
import com.glueck.app.features.g4_care_coordination.data.EngagementStatus
import com.glueck.app.features.g4_care_coordination.data.HandoffStatus
import com.glueck.app.features.g4_care_coordination.data.ReplacementStatus
import com.glueck.app.features.g4_care_coordination.data.ShiftStatus

// --- Localized VI/EN Enum Labels ---

@Composable
fun careRoleLabel(role: CareRole): String = stringResource(
    when (role) {
        CareRole.OWNER -> R.string.g4_role_owner
        CareRole.CARE_RECIPIENT -> R.string.g4_role_care_recipient
        CareRole.FAMILY_CAREGIVER -> R.string.g4_role_family_caregiver
        CareRole.EXTERNAL_HELPER -> R.string.g4_role_external_helper
        CareRole.VIEW_ONLY -> R.string.g4_role_view_only
    },
)

@Composable
fun grantStatusLabel(status: GrantStatus): String = stringResource(
    when (status) {
        GrantStatus.ACTIVE -> R.string.g4_grant_status_active
        GrantStatus.PENDING_EFFECTIVE -> R.string.g4_grant_status_pending
        GrantStatus.EXPIRED -> R.string.g4_grant_status_expired
        GrantStatus.REVOKED -> R.string.g4_grant_status_revoked
    },
)

@Composable
fun careScopeLabel(scope: CareScope): String = stringResource(
    when (scope) {
        CareScope.PROFILE_CORE -> R.string.g4_scope_profile_core
        CareScope.MEDICATION -> R.string.g4_scope_medication
        CareScope.HOUSEHOLD_INVENTORY -> R.string.g4_scope_household_inventory
        CareScope.VISITS_REPORTS -> R.string.g4_scope_visits_reports
        CareScope.HEALTH_TRACKING -> R.string.g4_scope_health_tracking
        CareScope.MATERNAL_CHILD -> R.string.g4_scope_maternal_child
        CareScope.VACCINATION -> R.string.g4_scope_vaccination
        CareScope.CARE_TASKS_HANDOFF -> R.string.g4_scope_care_tasks_handoff
        CareScope.SUPPORT_SHIFTS -> R.string.g4_scope_support_shifts
        CareScope.EMERGENCY_CARD -> R.string.g4_scope_emergency_card
        CareScope.SHARED_ASSETS -> R.string.g4_scope_shared_assets
        CareScope.LOCATION_SHARING -> R.string.g4_scope_location_sharing
        CareScope.CARE_CHAT -> R.string.g4_scope_care_chat
        CareScope.ACCESS_MANAGEMENT -> R.string.g4_scope_access_management
    },
)

@Composable
fun careTaskStatusLabel(status: CareTaskStatus): String = stringResource(
    when (status) {
        CareTaskStatus.PENDING -> R.string.g4_task_status_pending
        CareTaskStatus.CLAIMED -> R.string.g4_task_status_claimed
        CareTaskStatus.IN_PROGRESS -> R.string.g4_task_status_in_progress
        CareTaskStatus.DONE -> R.string.g4_task_status_done
    },
)

@Composable
fun handoffStatusLabel(status: HandoffStatus): String = stringResource(
    when (status) {
        HandoffStatus.DRAFT -> R.string.g4_handoff_status_draft
        HandoffStatus.SENT -> R.string.g4_handoff_status_sent
        HandoffStatus.ACKNOWLEDGED -> R.string.g4_handoff_status_acknowledged
    },
)

@Composable
fun engagementStatusLabel(status: EngagementStatus): String = stringResource(
    when (status) {
        EngagementStatus.PROPOSED -> R.string.g4_engagement_status_proposed
        EngagementStatus.AGREED -> R.string.g4_engagement_status_agreed
        EngagementStatus.ACTIVE -> R.string.g4_engagement_status_active
        EngagementStatus.CLOSED -> R.string.g4_engagement_status_closed
    },
)

@Composable
fun shiftStatusLabel(status: ShiftStatus): String = stringResource(
    when (status) {
        ShiftStatus.OPEN -> R.string.g4_shift_status_open
        ShiftStatus.CLAIMED -> R.string.g4_shift_status_claimed
        ShiftStatus.CANCELED -> R.string.g4_shift_status_canceled
    },
)

@Composable
fun careAssetStatusLabel(status: CareAssetStatus): String = stringResource(
    when (status) {
        CareAssetStatus.AVAILABLE -> R.string.g4_asset_status_available
        CareAssetStatus.RESERVED -> R.string.g4_asset_status_reserved
        CareAssetStatus.IN_USE -> R.string.g4_asset_status_in_use
        CareAssetStatus.NEEDS_CHECK -> R.string.g4_asset_status_needs_check
        CareAssetStatus.OUT_OF_SERVICE -> R.string.g4_asset_status_out_of_service
    },
)

@Composable
fun replacementStatusLabel(status: ReplacementStatus): String = stringResource(
    when (status) {
        ReplacementStatus.OPEN -> R.string.g4_replacement_status_open
        ReplacementStatus.OFFER_RECEIVED -> R.string.g4_replacement_status_offer_received
        ReplacementStatus.REPLACED -> R.string.g4_replacement_status_replaced
        ReplacementStatus.UNFILLED -> R.string.g4_replacement_status_unfilled
        ReplacementStatus.CANCELED -> R.string.g4_replacement_status_canceled
    },
)

/**
 * Shared top header for G4 detail screens with accessible back touch target and FAKE data badge.
 */
@Composable
fun G4ScreenHeader(
    title: String,
    subtitle: String? = null,
    onNavigateBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val spacing = GlueckTheme.spacing
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.xs),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            if (onNavigateBack != null) {
                IconButton(
                    onClick = onNavigateBack,
                    modifier = Modifier.sizeIn(
                        minWidth = spacing.minTouchTarget,
                        minHeight = spacing.minTouchTarget,
                    ),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.g4_back_content_desc),
                        tint = MaterialTheme.colorScheme.onBackground,
                    )
                }
            }
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f),
            )
            GlueckStatusBadge(
                text = stringResource(R.string.g4_fake_mode_badge),
                tone = GlueckBadgeTone.Info,
            )
        }
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Displays inline localized success/error feedback for G4 screen interactions.
 */
@Composable
fun G4FeedbackBanner(
    feedback: G4FeedbackMessage?,
    modifier: Modifier = Modifier,
) {
    if (feedback == null) return
    val extended = GlueckTheme.colors
    val spacing = GlueckTheme.spacing
    val container = if (feedback.isError) extended.dangerContainer else extended.successContainer
    val content = if (feedback.isError) extended.onDangerContainer else extended.onSuccessContainer
    val icon = if (feedback.isError) Icons.Rounded.ErrorOutline else Icons.Rounded.CheckCircle

    GlueckCard(containerColor = container, modifier = modifier) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = content)
            Text(
                text = stringResource(feedback.messageRes),
                style = MaterialTheme.typography.bodyMedium,
                color = content,
            )
        }
    }
}

/**
 * Root G4 Hub screen allowing direct 1-tap navigation to S02, S09, S10, S22, and S23.
 */
@Composable
fun G4CareHubScreen(
    onOpenScreen: (GlueckScreen) -> Unit,
    modifier: Modifier = Modifier,
    onOpenCommonRoute: (String) -> Unit = {},
) {
    val spacing = GlueckTheme.spacing
    val entries = listOf(
        Triple(GlueckScreen.S02AccessSharing, Icons.Rounded.Security, GlueckBadgeTone.Info),
        Triple(GlueckScreen.S09CareTasksHandoff, Icons.Rounded.TaskAlt, GlueckBadgeTone.Success),
        Triple(GlueckScreen.S10SupportShifts, Icons.Rounded.CalendarMonth, GlueckBadgeTone.Warning),
        Triple(GlueckScreen.S22SharedAssets, Icons.Rounded.MedicalServices, GlueckBadgeTone.Neutral),
        Triple(GlueckScreen.S23ShiftReplacement, Icons.Rounded.SwapHoriz, GlueckBadgeTone.Danger),
    )

    GlueckGradientBackground(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(spacing.screenPadding),
            verticalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            G4ScreenHeader(
                title = stringResource(R.string.g4_hub_title),
                subtitle = stringResource(R.string.g4_hub_subtitle),
            )

            entries.forEach { (screen, icon, tone) ->
                G4HubEntryCard(
                    screen = screen,
                    icon = icon,
                    tone = tone,
                    onOpen = { onOpenScreen(screen) },
                )
            }

            Text(
                text = stringResource(R.string.app_common_hub_section),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground,
            )
            listOf(
                Triple("APP-PROFILE", R.string.app_profile_title, AppCommonRoutes.PROFILE_SETUP),
                Triple("APP-PERMISSIONS", R.string.app_permissions_title, AppCommonRoutes.PERMISSIONS),
                Triple("APP-TERMS", R.string.app_terms_title, AppCommonRoutes.TERMS),
                Triple("APP-PRIVACY", R.string.app_privacy_title, AppCommonRoutes.PRIVACY),
            ).forEach { (code, titleRes, route) ->
                GlueckCard(onClick = { onOpenCommonRoute(route) }) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = code,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = stringResource(titleRes),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        GlueckStatusBadge(text = route, tone = GlueckBadgeTone.Neutral)
                    }
                }
            }

            DisclaimerBanner()
        }
    }
}

@Composable
private fun G4HubEntryCard(
    screen: GlueckScreen,
    icon: ImageVector,
    tone: GlueckBadgeTone,
    onOpen: () -> Unit,
) {
    val spacing = GlueckTheme.spacing
    GlueckCard(onClick = onOpen) {
        Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlueckStatusBadge(
                    text = "${screen.screenId.name} · ${screen.flowCode}",
                    tone = tone,
                    icon = icon,
                )
                Text(
                    text = screen.routePattern,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = stringResource(screen.titleRes),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(screen.summaryRes),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            GlueckButton(
                text = stringResource(R.string.g4_hub_open_action),
                onClick = onOpen,
                variant = GlueckButtonVariant.Secondary,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Preview(name = "G4 Hub Light VI", showBackground = true)
@Composable
private fun PreviewG4HubLight() {
    GlueckTheme(darkTheme = false, easyMode = false) { G4CareHubScreen(onOpenScreen = {}) }
}

@Preview(name = "G4 Hub Light EN", locale = "en", showBackground = true)
@Composable
private fun PreviewG4HubLightEn() {
    GlueckTheme(darkTheme = false, easyMode = false) { G4CareHubScreen(onOpenScreen = {}) }
}

@Preview(name = "G4 Hub Dark Easy", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PreviewG4HubDarkEasy() {
    GlueckTheme(darkTheme = true, easyMode = true) { G4CareHubScreen(onOpenScreen = {}) }
}
