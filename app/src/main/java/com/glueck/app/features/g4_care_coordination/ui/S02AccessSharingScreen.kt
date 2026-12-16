package com.glueck.app.features.g4_care_coordination.ui

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.glueck.app.R
import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.contracts.CallPolicy
import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.GrantStatus
import com.glueck.app.core.contracts.ProfileGrant
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.ui.DisclaimerBanner
import com.glueck.app.core.ui.GlueckBadgeTone
import com.glueck.app.core.ui.GlueckButton
import com.glueck.app.core.ui.GlueckButtonVariant
import com.glueck.app.core.ui.GlueckCard
import com.glueck.app.core.ui.GlueckStatusBadge
import com.glueck.app.core.ui.GlueckTextField

/**
 * S02 Profile Sharing & RBAC Management screen (C02).
 * Explicitly separates health scopes, household-scoped C05 inventory grants, and independent CallPolicy toggles.
 */
@Composable
fun S02AccessSharingScreen(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: S02AccessSharingViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    S02AccessSharingContent(
        state = state,
        onNavigateBack = onNavigateBack,
        onInviteeChanged = viewModel::onInviteeChanged,
        onPurposeChanged = viewModel::onPurposeChanged,
        onHouseholdIdChanged = viewModel::onHouseholdIdChanged,
        onRoleSelected = viewModel::onRoleSelected,
        onTtlSelected = viewModel::onTtlDaysSelected,
        onToggleHealthRead = viewModel::onToggleHealthRead,
        onToggleMedConfirm = viewModel::onToggleMedicationConfirm,
        onToggleCareTasks = viewModel::onToggleCareTasksHandoff,
        onToggleInventory = viewModel::onToggleInventoryScope,
        onToggleCallPolicy = viewModel::onToggleCallPolicy,
        onCreateGrant = viewModel::createGrant,
        onVerifyBackendAccess = viewModel::verifyBackendAccess,
        onRevokeScope = viewModel::revokeSingleScope,
        onRevokeCallPolicy = viewModel::revokeCallPolicyOnly,
        onRevokeAll = viewModel::revokeFullGrant,
        modifier = modifier,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun S02AccessSharingContent(
    state: S02UiState,
    onNavigateBack: () -> Unit,
    onInviteeChanged: (String) -> Unit,
    onPurposeChanged: (String) -> Unit,
    onHouseholdIdChanged: (String) -> Unit,
    onRoleSelected: (CareRole) -> Unit,
    onTtlSelected: (Int) -> Unit,
    onToggleHealthRead: (Boolean) -> Unit,
    onToggleMedConfirm: (Boolean) -> Unit,
    onToggleCareTasks: (Boolean) -> Unit,
    onToggleInventory: (Boolean) -> Unit,
    onToggleCallPolicy: (Boolean) -> Unit,
    onCreateGrant: () -> Unit,
    onVerifyBackendAccess: () -> Unit,
    onRevokeScope: (String, CareScope) -> Unit,
    onRevokeCallPolicy: (ProfileGrant) -> Unit,
    onRevokeAll: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = GlueckTheme.spacing
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(spacing.screenPadding),
        verticalArrangement = Arrangement.spacedBy(spacing.md),
    ) {
        G4ScreenHeader(
            title = stringResource(R.string.g4_s02_title),
            subtitle = stringResource(R.string.g4_s02_profile_label, state.profileId),
            onNavigateBack = onNavigateBack,
        )

        GlueckCard {
            Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                if (state.currentActorUid.isNotBlank() && state.currentActorRole != null) {
                    Text(
                        text = stringResource(
                            R.string.g4_session_signed_in,
                            state.currentActorDisplayName,
                            careRoleLabel(state.currentActorRole),
                        ),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = stringResource(R.string.g4_session_uid, state.currentActorUid),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Text(
                        text = stringResource(R.string.g4_session_signed_out),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        GlueckCard(containerColor = GlueckTheme.colors.infoContainer) {
            Text(
                text = stringResource(R.string.g4_s02_decouple_note),
                style = MaterialTheme.typography.bodySmall,
                color = GlueckTheme.colors.onInfoContainer,
            )
        }

        G4FeedbackBanner(state.feedback)

        // Form: Create new grant with strictly decoupled permission sections
        GlueckCard {
            Column(verticalArrangement = Arrangement.spacedBy(spacing.md)) {
                Text(
                    text = stringResource(R.string.g4_s02_new_grant_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                GlueckTextField(
                    value = state.inviteeNameInput,
                    onValueChange = onInviteeChanged,
                    label = stringResource(R.string.g4_s02_invitee_label),
                    placeholder = stringResource(R.string.g4_s02_invitee_placeholder),
                )
                if (state.quickFillUids.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                        verticalArrangement = Arrangement.spacedBy(spacing.xs),
                    ) {
                        state.quickFillUids.forEach { (role, uid) ->
                            FilterChip(
                                selected = state.inviteeNameInput == uid,
                                onClick = {
                                    onInviteeChanged(uid)
                                    onRoleSelected(role)
                                },
                                label = { Text(stringResource(R.string.g4_s02_quick_fill_uid, careRoleLabel(role))) },
                                modifier = Modifier.heightIn(min = spacing.minTouchTarget),
                            )
                        }
                    }
                }
                GlueckTextField(
                    value = state.purposeInput,
                    onValueChange = onPurposeChanged,
                    label = stringResource(R.string.g4_s02_purpose_label),
                    placeholder = stringResource(R.string.g4_s02_purpose_placeholder),
                )

                Text(
                    text = stringResource(R.string.g4_s02_role_label),
                    style = MaterialTheme.typography.labelLarge,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                    verticalArrangement = Arrangement.spacedBy(spacing.xs),
                ) {
                    listOf(
                        CareRole.FAMILY_CAREGIVER,
                        CareRole.EXTERNAL_HELPER,
                        CareRole.VIEW_ONLY,
                        CareRole.CARE_RECIPIENT,
                    ).forEach { role ->
                        FilterChip(
                            selected = state.selectedRole == role,
                            onClick = { onRoleSelected(role) },
                            label = { Text(careRoleLabel(role)) },
                            modifier = Modifier.heightIn(min = spacing.minTouchTarget),
                        )
                    }
                }

                Text(
                    text = stringResource(R.string.g4_s02_ttl_label),
                    style = MaterialTheme.typography.labelLarge,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                    verticalArrangement = Arrangement.spacedBy(spacing.xs),
                ) {
                    listOf(1, 7, 14, 0).forEach { days ->
                        val label = if (days == 0) {
                            stringResource(R.string.g4_s02_ttl_unlimited)
                        } else {
                            stringResource(R.string.g4_s02_ttl_days, days)
                        }
                        FilterChip(
                            selected = state.ttlDays == days,
                            onClick = { onTtlSelected(days) },
                            label = { Text(label) },
                            modifier = Modifier.heightIn(min = spacing.minTouchTarget),
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Text(
                    text = stringResource(R.string.g4_s02_scope_health_section),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                PermissionSwitchRow(
                    label = stringResource(R.string.g4_s02_scope_health_read),
                    checked = state.includeHealthRead,
                    onCheckedChange = onToggleHealthRead,
                )
                PermissionSwitchRow(
                    label = stringResource(R.string.g4_s02_scope_med_confirm),
                    checked = state.includeMedicationConfirm,
                    onCheckedChange = onToggleMedConfirm,
                )
                PermissionSwitchRow(
                    label = stringResource(R.string.g4_s02_scope_care_tasks),
                    checked = state.includeCareTasksHandoff,
                    onCheckedChange = onToggleCareTasks,
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Text(
                    text = stringResource(R.string.g4_s02_scope_inventory_section),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                PermissionSwitchRow(
                    label = stringResource(R.string.g4_s02_scope_inventory_read),
                    checked = state.includeInventoryScope,
                    onCheckedChange = onToggleInventory,
                )
                GlueckTextField(
                    value = state.householdId,
                    onValueChange = onHouseholdIdChanged,
                    label = stringResource(R.string.g4_s02_household_label),
                    placeholder = stringResource(R.string.g4_s02_household_placeholder),
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Text(
                    text = stringResource(R.string.g4_s02_call_policy_section),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                PermissionSwitchRow(
                    label = stringResource(R.string.g4_s02_call_policy_toggle),
                    checked = state.includeCallPolicy,
                    onCheckedChange = onToggleCallPolicy,
                )

                GlueckButton(
                    text = stringResource(R.string.g4_s02_btn_create_grant),
                    onClick = onCreateGrant,
                    leadingIcon = Icons.Rounded.PersonAdd,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        GlueckCard {
            Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                Text(
                    text = stringResource(R.string.g4_s02_verify_section),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                GlueckButton(
                    text = stringResource(R.string.g4_s02_btn_verify_backend),
                    onClick = onVerifyBackendAccess,
                    variant = GlueckButtonVariant.Secondary,
                    modifier = Modifier.fillMaxWidth(),
                )
                state.careTasksAccessAllowed?.let { allowed ->
                    GlueckStatusBadge(
                        text = stringResource(
                            if (allowed) R.string.g4_s02_verify_care_allowed else R.string.g4_s02_verify_care_denied,
                        ),
                        tone = if (allowed) GlueckBadgeTone.Success else GlueckBadgeTone.Danger,
                    )
                }
                state.medicationAccessAllowed?.let { allowed ->
                    GlueckStatusBadge(
                        text = stringResource(
                            if (allowed) R.string.g4_s02_verify_med_allowed else R.string.g4_s02_verify_med_denied,
                        ),
                        tone = if (allowed) GlueckBadgeTone.Success else GlueckBadgeTone.Danger,
                    )
                }
            }
        }

        // Active & historical grants list (both profile and household inventory grants)
        Text(
            text = stringResource(R.string.g4_s02_grants_list_title, state.grants.size),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground,
        )

        state.grants.forEach { grant ->
            GrantItemCard(
                grant = grant,
                onRevokeScope = { scope -> onRevokeScope(grant.grantId, scope) },
                onRevokeCallPolicy = { onRevokeCallPolicy(grant) },
                onRevokeAll = { onRevokeAll(grant.grantId) },
            )
        }

        DisclaimerBanner()
    }
}

@Composable
private fun PermissionSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val spacing = GlueckTheme.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = spacing.minTouchTarget),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier
                .weight(1f)
                .padding(end = spacing.sm),
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GrantItemCard(
    grant: ProfileGrant,
    onRevokeScope: (CareScope) -> Unit,
    onRevokeCallPolicy: () -> Unit,
    onRevokeAll: () -> Unit,
) {
    val spacing = GlueckTheme.spacing
    val statusTone = when (grant.status) {
        GrantStatus.ACTIVE -> GlueckBadgeTone.Success
        GrantStatus.PENDING_EFFECTIVE -> GlueckBadgeTone.Info
        GrantStatus.EXPIRED -> GlueckBadgeTone.Warning
        GrantStatus.REVOKED -> GlueckBadgeTone.Danger
    }
    val hasActiveCall = grant.callPolicy != null && !grant.callPolicy.isRevoked

    GlueckCard {
        Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${grant.granteeAccountId} (${careRoleLabel(grant.role)})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                GlueckStatusBadge(
                    text = grantStatusLabel(grant.status),
                    tone = statusTone,
                    icon = Icons.Rounded.Security,
                )
            }

            Text(
                text = stringResource(R.string.g4_s02_target_label, grant.profileId),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )

            Text(
                text = grant.purpose,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            GlueckStatusBadge(
                text = if (hasActiveCall) {
                    stringResource(R.string.g4_s02_call_allowed)
                } else {
                    stringResource(R.string.g4_s02_call_revoked)
                },
                tone = if (hasActiveCall) GlueckBadgeTone.Info else GlueckBadgeTone.Neutral,
                icon = Icons.Rounded.Call,
            )

            if (grant.scopes.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                    verticalArrangement = Arrangement.spacedBy(spacing.xs),
                ) {
                    grant.scopes.keys.forEach { scope ->
                        GlueckStatusBadge(text = careScopeLabel(scope), tone = GlueckBadgeTone.Neutral)
                    }
                }
            }

            if (grant.status == GrantStatus.ACTIVE && grant.role != CareRole.OWNER) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(spacing.xs),
                ) {
                    val revocableScope = grant.scopes.keys.firstOrNull()
                    if (revocableScope != null) {
                        GlueckButton(
                            text = stringResource(R.string.g4_s02_btn_revoke_scope, careScopeLabel(revocableScope)),
                            onClick = { onRevokeScope(revocableScope) },
                            variant = GlueckButtonVariant.Secondary,
                        )
                    }
                    if (hasActiveCall) {
                        GlueckButton(
                            text = stringResource(R.string.g4_s02_btn_revoke_call),
                            onClick = onRevokeCallPolicy,
                            variant = GlueckButtonVariant.Secondary,
                        )
                    }
                    GlueckButton(
                        text = stringResource(R.string.g4_s02_btn_revoke_all),
                        onClick = onRevokeAll,
                        variant = GlueckButtonVariant.Danger,
                    )
                }
            }
        }
    }
}

private fun previewS02State(): S02UiState = S02UiState(
    profileId = "profile-self-001",
    householdId = "household-demo-001",
    grants = listOf(
        ProfileGrant(
            grantId = "g-1",
            profileId = "profile-self-001",
            ownerAccountId = "fake-owner-001",
            granteeAccountId = "fake-family_caregiver-001",
            role = CareRole.FAMILY_CAREGIVER,
            purpose = "Medication reminders & handoff",
            scopes = mapOf(
                CareScope.MEDICATION to setOf(CareAction.READ, CareAction.CONFIRM_INTAKE),
                CareScope.EMERGENCY_CARD to setOf(CareAction.READ),
            ),
            callPolicy = CallPolicy("cp-1", true, true, true, true, 1L),
            status = GrantStatus.ACTIVE,
            effectiveFromEpochMillis = 1L,
            revision = 1L,
            updatedAtEpochMillis = 1L,
        ),
    ),
)

@Composable
private fun PreviewS02Host(darkTheme: Boolean, easyMode: Boolean) {
    GlueckTheme(darkTheme = darkTheme, easyMode = easyMode) {
        S02AccessSharingContent(
            state = previewS02State(),
            onNavigateBack = {},
            onInviteeChanged = {},
            onPurposeChanged = {},
            onHouseholdIdChanged = {},
            onRoleSelected = {},
            onTtlSelected = {},
            onToggleHealthRead = {},
            onToggleMedConfirm = {},
            onToggleCareTasks = {},
            onToggleInventory = {},
            onToggleCallPolicy = {},
            onCreateGrant = {},
            onVerifyBackendAccess = {},
            onRevokeScope = { _, _ -> },
            onRevokeCallPolicy = {},
            onRevokeAll = {},
        )
    }
}

@Preview(name = "S02 Light VI", showBackground = true)
@Composable
private fun PreviewS02Light() = PreviewS02Host(darkTheme = false, easyMode = false)

@Preview(name = "S02 Light EN", locale = "en", showBackground = true)
@Composable
private fun PreviewS02LightEn() = PreviewS02Host(darkTheme = false, easyMode = false)

@Preview(name = "S02 Dark Normal", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PreviewS02Dark() = PreviewS02Host(darkTheme = true, easyMode = false)

@Preview(name = "S02 Light EasyMode", showBackground = true)
@Composable
private fun PreviewS02Easy() = PreviewS02Host(darkTheme = false, easyMode = true)
