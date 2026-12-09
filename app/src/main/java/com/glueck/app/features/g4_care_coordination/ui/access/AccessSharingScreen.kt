package com.glueck.app.features.g4_care_coordination.ui.access

import android.content.res.Configuration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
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
import com.glueck.app.core.navigation.GlueckScreen
import com.glueck.app.core.ui.GlueckBadgeTone
import com.glueck.app.core.ui.GlueckButton
import com.glueck.app.core.ui.GlueckButtonVariant
import com.glueck.app.core.ui.GlueckStatusBadge
import com.glueck.app.core.ui.GlueckTextField
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker
import com.glueck.app.features.g4_care_coordination.model.AccessSharingSnapshot
import com.glueck.app.features.g4_care_coordination.model.CallPolicyBinding
import com.glueck.app.features.g4_care_coordination.model.GrantCategory
import com.glueck.app.features.g4_care_coordination.ui.common.G4ActionRow
import com.glueck.app.features.g4_care_coordination.ui.common.G4BodyText
import com.glueck.app.features.g4_care_coordination.ui.common.G4CardColumn
import com.glueck.app.features.g4_care_coordination.ui.common.G4ChoiceChip
import com.glueck.app.features.g4_care_coordination.ui.common.G4HeroCard
import com.glueck.app.features.g4_care_coordination.ui.common.G4IconBox
import com.glueck.app.features.g4_care_coordination.ui.common.G4Notice
import com.glueck.app.features.g4_care_coordination.ui.common.G4Screen
import com.glueck.app.features.g4_care_coordination.ui.common.G4SectionTitle
import com.glueck.app.features.g4_care_coordination.ui.common.G4SectionTitleText
import com.glueck.app.features.g4_care_coordination.ui.common.G4StateHost
import com.glueck.app.features.g4_care_coordination.ui.common.g4AccountLabel
import com.glueck.app.features.g4_care_coordination.ui.common.g4FormatTime
import com.glueck.app.features.g4_care_coordination.ui.common.g4RoleLabelRes
import com.glueck.app.features.g4_care_coordination.ui.common.g4ScopeLabelRes

@Composable
fun AccessSharingRoute(
    onBack: () -> Unit,
    viewModel: AccessSharingViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val form by viewModel.form.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()

    AccessSharingScreen(
        state = state,
        form = form,
        messageRes = message,
        onBack = onBack,
        onRetry = viewModel::retry,
        onUpdateForm = viewModel::updateForm,
        onToggleScope = viewModel::toggleScope,
        onSubmit = viewModel::submitInviteAndGrant,
        onRevokeScope = viewModel::revokeScope,
        onRevokeGrant = viewModel::revokeGrant,
        onRevokeCallPolicy = viewModel::revokeCallPolicy,
    )
}

@Composable
fun AccessSharingScreen(
    state: UiState<AccessSharingSnapshot>,
    form: InviteFormState,
    messageRes: Int?,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onUpdateForm: (
        inviteeLabel: String,
        inviteeAccountId: String,
        purpose: String,
        role: CareRole,
        category: GrantCategory,
        ttlHours: Int?,
        includeCallPolicy: Boolean,
    ) -> Unit,
    onToggleScope: (CareScope) -> Unit,
    onSubmit: () -> Unit,
    onRevokeScope: (String, CareScope) -> Unit,
    onRevokeGrant: (String) -> Unit,
    onRevokeCallPolicy: (String) -> Unit,
) {
    var showInviteForm by rememberSaveable { mutableStateOf(false) }

    G4Screen(titleRes = GlueckScreen.S02AccessSharing.titleRes, onBack = onBack) {
        G4HeroCard {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(GlueckTheme.spacing.sm),
            ) {
                Icon(imageVector = Icons.Rounded.Security, contentDescription = null)
                Text(
                    text = stringResource(R.string.g4_s02_policy_notice),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        G4Notice(messageRes)

        G4StateHost(state = state, onRetry = onRetry, emptyRes = R.string.g4_s02_empty) { snapshot ->
            if (!snapshot.canManage) {
                G4CardColumn {
                    G4BodyText(stringResource(R.string.g4_s02_readonly_hint), muted = true)
                }
            } else {
                G4CardColumn {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.g4_s02_invite_section),
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f),
                        )
                        GlueckButton(
                            text = if (showInviteForm) {
                                stringResource(R.string.action_close)
                            } else {
                                stringResource(R.string.g4_s02_grant_action)
                            },
                            onClick = { showInviteForm = !showInviteForm },
                            variant = if (showInviteForm) GlueckButtonVariant.Secondary else GlueckButtonVariant.Primary,
                            leadingIcon = if (showInviteForm) Icons.Rounded.ExpandLess else Icons.Rounded.Add,
                        )
                    }

                    AnimatedVisibility(visible = showInviteForm) {
                        Column(verticalArrangement = Arrangement.spacedBy(GlueckTheme.spacing.sm)) {
                            HorizontalDivider()
                            InviteGrantFormContent(
                                form = form,
                                onUpdateForm = onUpdateForm,
                                onToggleScope = onToggleScope,
                                onSubmit = {
                                    onSubmit()
                                    showInviteForm = false
                                },
                            )
                        }
                    }
                }
            }

            G4SectionTitleText(
                stringResource(R.string.g4_s02_grants_section, snapshot.grants.size),
            )
            snapshot.grants.forEach { grant ->
                GrantCard(
                    grant = grant,
                    canManage = snapshot.canManage,
                    onRevokeScope = { scope -> onRevokeScope(grant.grantId, scope) },
                    onRevokeGrant = { onRevokeGrant(grant.grantId) },
                )
            }

            G4SectionTitle(R.string.g4_s02_call_policies_section)
            if (snapshot.callPolicies.isEmpty()) {
                G4CardColumn {
                    G4BodyText(stringResource(R.string.g4_s02_call_policies_empty), muted = true)
                }
            } else {
                snapshot.callPolicies.forEach { binding ->
                    CallPolicyCard(
                        binding = binding,
                        canManage = snapshot.canManage,
                        onRevokeCall = { onRevokeCallPolicy(binding.calleeAccountId) },
                    )
                }
            }
        }
    }
}

@Composable
private fun InviteGrantFormContent(
    form: InviteFormState,
    onUpdateForm: (
        inviteeLabel: String,
        inviteeAccountId: String,
        purpose: String,
        role: CareRole,
        category: GrantCategory,
        ttlHours: Int?,
        includeCallPolicy: Boolean,
    ) -> Unit,
    onToggleScope: (CareScope) -> Unit,
    onSubmit: () -> Unit,
) {
    G4ActionRow {
        GrantCategory.entries.forEach { category ->
            val labelRes = when (category) {
                GrantCategory.MEDICAL_CARE -> R.string.g4_s02_category_medical
                GrantCategory.HOUSEHOLD_INVENTORY -> R.string.g4_s02_category_inventory
                GrantCategory.CALL_ONLY -> R.string.g4_s02_category_call_only
            }
            G4ChoiceChip(
                label = stringResource(labelRes),
                selected = form.category == category,
                onClick = {
                    onUpdateForm(
                        form.inviteeLabel,
                        form.inviteeAccountId,
                        form.purpose,
                        form.role,
                        category,
                        form.ttlHours,
                        form.includeCallPolicy,
                    )
                },
            )
        }
    }

    GlueckTextField(
        value = form.inviteeLabel,
        onValueChange = {
            onUpdateForm(
                it,
                form.inviteeAccountId,
                form.purpose,
                form.role,
                form.category,
                form.ttlHours,
                form.includeCallPolicy,
            )
        },
        label = stringResource(R.string.g4_s02_invitee_label),
        enabled = !form.submitting,
    )

    GlueckTextField(
        value = form.inviteeAccountId,
        onValueChange = {
            onUpdateForm(
                form.inviteeLabel,
                it,
                form.purpose,
                form.role,
                form.category,
                form.ttlHours,
                form.includeCallPolicy,
            )
        },
        label = stringResource(R.string.g4_s02_invitee_account),
        enabled = !form.submitting,
    )

    GlueckTextField(
        value = form.purpose,
        onValueChange = {
            onUpdateForm(
                form.inviteeLabel,
                form.inviteeAccountId,
                it,
                form.role,
                form.category,
                form.ttlHours,
                form.includeCallPolicy,
            )
        },
        label = stringResource(R.string.g4_s02_purpose_label),
        enabled = !form.submitting,
    )

    if (form.category == GrantCategory.MEDICAL_CARE) {
        val selectableScopes = listOf(
            CareScope.PROFILE_CORE,
            CareScope.MEDICATION,
            CareScope.CARE_TASKS_HANDOFF,
            CareScope.SUPPORT_SHIFTS,
            CareScope.EMERGENCY_CARD,
        )
        G4ActionRow {
            selectableScopes.forEach { scope ->
                G4ChoiceChip(
                    label = stringResource(g4ScopeLabelRes(scope)),
                    selected = scope in form.selectedScopes,
                    onClick = { onToggleScope(scope) },
                )
            }
        }
        G4ChoiceChip(
            label = stringResource(R.string.g4_s02_include_call),
            selected = form.includeCallPolicy,
            onClick = {
                onUpdateForm(
                    form.inviteeLabel,
                    form.inviteeAccountId,
                    form.purpose,
                    form.role,
                    form.category,
                    form.ttlHours,
                    !form.includeCallPolicy,
                )
            },
        )
    }

    G4BodyText(stringResource(R.string.g4_s02_ttl_label), muted = true)
    G4ActionRow {
        listOf(
            24 to R.string.g4_s02_ttl_24h,
            168 to R.string.g4_s02_ttl_7d,
            null to R.string.g4_s02_ttl_unlimited,
        ).forEach { (hours, labelRes) ->
            G4ChoiceChip(
                label = stringResource(labelRes),
                selected = form.ttlHours == hours,
                onClick = {
                    onUpdateForm(
                        form.inviteeLabel,
                        form.inviteeAccountId,
                        form.purpose,
                        form.role,
                        form.category,
                        hours,
                        form.includeCallPolicy,
                    )
                },
            )
        }
    }

    GlueckButton(
        text = stringResource(R.string.g4_s02_grant_action),
        onClick = onSubmit,
        enabled = form.inviteeLabel.isNotBlank() && form.inviteeAccountId.isNotBlank(),
        loading = form.submitting,
        leadingIcon = Icons.Rounded.Add,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun GrantCard(
    grant: ProfileGrant,
    canManage: Boolean,
    onRevokeScope: (CareScope) -> Unit,
    onRevokeGrant: () -> Unit,
) {
    val (statusRes, tone, icon) = when (grant.status) {
        GrantStatus.ACTIVE -> Triple(R.string.g4_s02_status_active, GlueckBadgeTone.Success, Icons.Rounded.CheckCircle)
        GrantStatus.EXPIRED -> Triple(R.string.g4_s02_status_expired, GlueckBadgeTone.Warning, Icons.Rounded.Schedule)
        GrantStatus.REVOKED -> Triple(R.string.g4_s02_status_revoked, GlueckBadgeTone.Danger, Icons.Rounded.Block)
        GrantStatus.PENDING_EFFECTIVE -> Triple(R.string.g4_s02_status_pending, GlueckBadgeTone.Info, Icons.Rounded.Schedule)
    }

    G4CardColumn {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = g4AccountLabel(grant.granteeAccountId),
                    style = MaterialTheme.typography.titleSmall,
                )
                G4BodyText(stringResource(g4RoleLabelRes(grant.role)), muted = true)
            }
            GlueckStatusBadge(text = stringResource(statusRes), tone = tone, icon = icon)
        }

        G4BodyText(grant.purpose)

        val ttlText = grant.expiresAtEpochMillis?.let {
            stringResource(R.string.g4_s02_ttl_info, g4FormatTime(it))
        } ?: stringResource(R.string.g4_s02_no_expiry)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(GlueckTheme.spacing.xs),
        ) {
            Icon(
                imageVector = Icons.Rounded.Schedule,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            G4BodyText(ttlText, muted = true)
        }

        if (grant.scopes.isNotEmpty()) {
            G4ActionRow {
                grant.scopes.keys.forEach { scope ->
                    val scopeLabel = stringResource(g4ScopeLabelRes(scope))
                    if (canManage && grant.role != CareRole.OWNER && grant.status == GrantStatus.ACTIVE) {
                        GlueckButton(
                            text = stringResource(R.string.g4_s02_revoke_scope, scopeLabel),
                            onClick = { onRevokeScope(scope) },
                            variant = GlueckButtonVariant.Secondary,
                            leadingIcon = Icons.Rounded.Close,
                        )
                    } else {
                        GlueckStatusBadge(text = scopeLabel, tone = GlueckBadgeTone.Neutral)
                    }
                }
            }
        }

        if (canManage && grant.role != CareRole.OWNER && grant.status == GrantStatus.ACTIVE) {
            GlueckButton(
                text = stringResource(R.string.g4_s02_revoke_grant),
                onClick = onRevokeGrant,
                variant = GlueckButtonVariant.Danger,
                leadingIcon = Icons.Rounded.Block,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun CallPolicyCard(
    binding: CallPolicyBinding,
    canManage: Boolean,
    onRevokeCall: () -> Unit,
) {
    G4CardColumn {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(GlueckTheme.spacing.sm),
                modifier = Modifier.weight(1f),
            ) {
                G4IconBox(icon = Icons.Rounded.Call)
                Column {
                    Text(
                        text = g4AccountLabel(binding.calleeAccountId),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    G4BodyText(g4AccountLabel(binding.callerAccountId), muted = true)
                }
            }
            val (statusRes, tone) = if (binding.policy.isRevoked) {
                R.string.g4_s02_status_revoked to GlueckBadgeTone.Danger
            } else {
                R.string.g4_s02_status_active to GlueckBadgeTone.Success
            }
            GlueckStatusBadge(text = stringResource(statusRes), tone = tone)
        }
        if (canManage && !binding.policy.isRevoked) {
            GlueckButton(
                text = stringResource(R.string.g4_s02_revoke_call),
                onClick = onRevokeCall,
                variant = GlueckButtonVariant.Secondary,
                leadingIcon = Icons.Rounded.Block,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Preview(showBackground = true)
@Preview(showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AccessSharingScreenPreview() {
    val sampleGrant = ProfileGrant(
        grantId = "grant-1",
        profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
        ownerAccountId = FakeAccessChecker.ACTOR_OWNER,
        granteeAccountId = FakeAccessChecker.ACTOR_FAMILY_CAREGIVER,
        role = CareRole.FAMILY_CAREGIVER,
        purpose = "Hỗ trợ nhắc thuốc và bàn giao chăm sóc",
        scopes = mapOf(CareScope.MEDICATION to setOf(CareAction.READ)),
        status = GrantStatus.ACTIVE,
        effectiveFromEpochMillis = 0L,
        revision = 1L,
        updatedAtEpochMillis = 0L,
    )
    GlueckTheme {
        AccessSharingScreen(
            state = UiState.Success(
                AccessSharingSnapshot(
                    profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
                    canManage = true,
                    grants = listOf(sampleGrant),
                    invites = emptyList(),
                    callPolicies = listOf(
                        CallPolicyBinding(
                            callerAccountId = FakeAccessChecker.ACTOR_OWNER,
                            calleeAccountId = FakeAccessChecker.ACTOR_FAMILY_CAREGIVER,
                            policy = CallPolicy("cp-1", true, true, true, true, 0L),
                        ),
                    ),
                ),
            ),
            form = InviteFormState(),
            messageRes = null,
            onBack = {},
            onRetry = {},
            onUpdateForm = { _, _, _, _, _, _, _ -> },
            onToggleScope = {},
            onSubmit = {},
            onRevokeScope = { _, _ -> },
            onRevokeGrant = {},
            onRevokeCallPolicy = {},
        )
    }
}
