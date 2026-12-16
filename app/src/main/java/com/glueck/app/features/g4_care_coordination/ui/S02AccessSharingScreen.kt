package com.glueck.app.features.g4_care_coordination.ui

import android.content.res.Configuration
import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.glueck.app.R
import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.contracts.CallPolicy
import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.GrantStatus
import com.glueck.app.core.contracts.ProfileGrant
import com.glueck.app.core.designsystem.GlueckTextStyles
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.designsystem.scaledForEasyMode
import com.glueck.app.core.ui.GlueckAvatar
import com.glueck.app.core.ui.GlueckBadgeTone
import com.glueck.app.core.ui.GlueckButton
import com.glueck.app.core.ui.GlueckButtonVariant
import com.glueck.app.core.ui.GlueckCard
import com.glueck.app.core.ui.GlueckCircleIconButton
import com.glueck.app.core.ui.GlueckStatusBadge
import com.glueck.app.core.ui.GlueckSwitch
import com.glueck.app.core.ui.GlueckTextField
import com.glueck.app.core.ui.glueckBrandMarkMesh
import com.glueck.app.core.ui.glueckPageBackground
import com.glueck.app.features.g4_care_coordination.ui.common.AppOnboardingStepPill

/**
 * S02 · Chia sẻ hồ sơ (Figma 2062:2959 Light / 2062:3087 Dark).
 * Preserves all C02 decoupled permission controls, backend verification, and grant management from #78.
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
    val extended = GlueckTheme.colors
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.2f

    var selectedPresetIndex by rememberSaveable { mutableIntStateOf(0) }
    var contactInput by rememberSaveable { mutableStateOf("ha@example.com") }
    var expiryReminderEnabled by rememberSaveable { mutableStateOf(false) }

    val defaultRecipient = stringResource(R.string.g4_figma_s02_recipient_default)
    val defaultPurpose = stringResource(R.string.g4_figma_s02_purpose_default)
    val displayedRecipient = state.inviteeNameInput.ifBlank { defaultRecipient }
    val displayedPurpose = state.purposeInput.ifBlank { defaultPurpose }

    Column(
        modifier = modifier
            .fillMaxSize()
            .glueckPageBackground(showBottomGlow = true)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(start = spacing.screenPadding, end = spacing.screenPadding, top = 11.dp, bottom = spacing.md),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Top bar: circular back button + Bước 2/2 pill
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlueckCircleIconButton(
                    iconRes = R.drawable.ic_chevron_left,
                    contentDescription = stringResource(R.string.g4_back_content_desc),
                    sizeDp = 44.dp,
                    bordered = false,
                    onClick = onNavigateBack,
                )
                AppOnboardingStepPill(
                    activeStep = 2,
                    label = stringResource(R.string.app_permissions_step),
                )
            }

            // Title matching Figma 2062:2959
            Text(
                text = stringResource(R.string.g4_figma_s02_title),
                style = MaterialTheme.typography.displaySmall.copy(letterSpacing = (-0.96).sp),
                color = MaterialTheme.colorScheme.onBackground,
            )

            G4FeedbackBanner(state.feedback)

            // Main Recipient + 3 stacked input fields card
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = MaterialTheme.colorScheme.surface,
                border = null,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // 5 Avatar quick selectors: Mẹ, Hà, Linh, GD (Gia đình), + Thêm
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top,
                    ) {
                        S02RecipientAvatarItem(
                            label = stringResource(R.string.g4_figma_s02_avatar_me),
                            avatarRes = R.drawable.avatar_me,
                            selected = selectedPresetIndex == 0,
                            onClick = {
                                selectedPresetIndex = 0
                                onInviteeChanged("Nguyễn Thu Hà")
                                contactInput = "ha@example.com"
                            },
                        )
                        S02RecipientAvatarItem(
                            label = stringResource(R.string.g4_figma_s02_avatar_ha),
                            avatarRes = R.drawable.avatar_ha,
                            selected = selectedPresetIndex == 1,
                            onClick = {
                                selectedPresetIndex = 1
                                val knownUid = state.quickFillUids[CareRole.FAMILY_CAREGIVER]
                                onInviteeChanged(knownUid ?: "Nguyễn Thu Hà")
                                onRoleSelected(CareRole.FAMILY_CAREGIVER)
                            },
                        )
                        S02RecipientAvatarItem(
                            label = stringResource(R.string.g4_figma_s02_avatar_linh),
                            avatarRes = R.drawable.avatar_minh_anh,
                            selected = selectedPresetIndex == 2,
                            onClick = {
                                selectedPresetIndex = 2
                                onInviteeChanged("Trần Khánh Linh")
                                contactInput = "linh@example.com"
                            },
                        )
                        S02RecipientAvatarItem(
                            label = stringResource(R.string.g4_figma_s02_avatar_family),
                            initials = "GD",
                            selected = selectedPresetIndex == 3,
                            onClick = {
                                selectedPresetIndex = 3
                                onRoleSelected(CareRole.FAMILY_CAREGIVER)
                            },
                        )
                        S02AddRecipientButton(
                            label = stringResource(R.string.g4_figma_s02_avatar_add),
                            onClick = {
                                selectedPresetIndex = 4
                                val firstQuickUid = state.quickFillUids.values.firstOrNull()
                                onInviteeChanged(firstQuickUid.orEmpty())
                            },
                        )
                    }

                    S02StackedFieldBox(
                        label = stringResource(R.string.g4_figma_s02_recipient_label),
                        value = displayedRecipient,
                        onValueChange = onInviteeChanged,
                    )
                    S02StackedFieldBox(
                        label = stringResource(R.string.g4_figma_s02_contact_label),
                        value = contactInput,
                        onValueChange = { contactInput = it },
                    )
                    S02StackedFieldBox(
                        label = stringResource(R.string.g4_figma_s02_purpose_label),
                        value = displayedPurpose,
                        onValueChange = onPurposeChanged,
                    )
                }
            }

            // 2 Quick Toggle Card matching Figma
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = MaterialTheme.colorScheme.surface,
                border = null,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    S02ToggleRow(
                        iconRes = R.drawable.ic_smartphone,
                        title = stringResource(R.string.g4_figma_s02_toggle_view_title),
                        subtitle = stringResource(R.string.g4_figma_s02_toggle_view_sub),
                        checked = state.includeHealthRead,
                        onCheckedChange = onToggleHealthRead,
                    )
                    S02ToggleRow(
                        iconRes = R.drawable.ic_shield_check,
                        title = stringResource(R.string.g4_figma_s02_toggle_remind_title),
                        subtitle = stringResource(R.string.g4_figma_s02_toggle_remind_sub),
                        checked = expiryReminderEnabled,
                        onCheckedChange = { enabled ->
                            expiryReminderEnabled = enabled
                            if (enabled) onTtlSelected(1)
                        },
                    )
                }
            }

            // TTL Info Callout Card matching Figma
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = if (isDark) Color(0xFF131D1E) else MaterialTheme.colorScheme.surface,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (isDark) Color(0xFF214A4A) else Color(0xFFD0ECE8),
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .glueckBrandMarkMesh(cornerRadius = 20.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_sparkle),
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.g4_figma_s02_ttl_banner_title),
                            style = GlueckTextStyles.title15SemiBold.scaledForEasyMode(),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(R.string.g4_figma_s02_ttl_banner_sub),
                            style = GlueckTextStyles.body13Regular.scaledForEasyMode(),
                            color = extended.textSecondary,
                        )
                    }
                }
            }

            // ================================================================
            // Below-the-fold #78 C02 Scope Controls, Backend Verification & Grants
            // ================================================================
            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = stringResource(R.string.g4_figma_s02_manage_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )

            if (state.currentActorUid.isNotBlank() && state.currentActorRole != null) {
                GlueckCard(border = null) {
                    Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                        Text(
                            text = stringResource(
                                R.string.g4_session_signed_in,
                                state.currentActorDisplayName,
                                careRoleLabel(state.currentActorRole),
                            ),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(R.string.g4_session_uid, state.currentActorUid),
                            style = MaterialTheme.typography.bodySmall,
                            color = extended.textMuted,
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
                    }
                }
            }

            GlueckCard(border = null) {
                Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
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

                    S02InlineSwitch(
                        label = stringResource(R.string.g4_s02_scope_med_confirm),
                        checked = state.includeMedicationConfirm,
                        onCheckedChange = onToggleMedConfirm,
                    )
                    S02InlineSwitch(
                        label = stringResource(R.string.g4_s02_scope_care_tasks),
                        checked = state.includeCareTasksHandoff,
                        onCheckedChange = onToggleCareTasks,
                    )
                    S02InlineSwitch(
                        label = stringResource(R.string.g4_s02_scope_inventory_read),
                        checked = state.includeInventoryScope,
                        onCheckedChange = onToggleInventory,
                    )
                    if (state.includeInventoryScope) {
                        GlueckTextField(
                            value = state.householdId,
                            onValueChange = onHouseholdIdChanged,
                            label = stringResource(R.string.g4_s02_household_label),
                            placeholder = stringResource(R.string.g4_s02_household_placeholder),
                        )
                    }
                    S02InlineSwitch(
                        label = stringResource(R.string.g4_s02_call_policy_toggle),
                        checked = state.includeCallPolicy,
                        onCheckedChange = onToggleCallPolicy,
                    )
                }
            }

            // Backend Access Verification Card (#78)
            GlueckCard(border = null) {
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

            // Active & historical grants list
            Text(
                text = stringResource(R.string.g4_s02_grants_list_title, state.grants.size),
                style = MaterialTheme.typography.titleMedium,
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

            Box(modifier = Modifier.height(1.dp).testTag("scroll_bottom_anchor"))
        }

        // Bottom pinned pill CTA matching Figma ("Xác nhận chia sẻ")
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = spacing.screenPadding, end = spacing.screenPadding, top = spacing.sm, bottom = 24.dp),
        ) {
            Button(
                onClick = {
                    if (state.inviteeNameInput.isBlank()) onInviteeChanged(defaultRecipient)
                    if (state.purposeInput.isBlank()) onPurposeChanged(defaultPurpose)
                    onCreateGrant()
                },
                shape = RoundedCornerShape(999.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = extended.saveCtaSurface,
                    contentColor = extended.onSaveCta,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 54.dp),
            ) {
                Text(
                    text = stringResource(R.string.g4_figma_s02_cta),
                    style = MaterialTheme.typography.titleMedium,
                    color = extended.onSaveCta,
                )
            }
        }
    }
}

@Composable
private fun S02RecipientAvatarItem(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    @DrawableRes avatarRes: Int? = null,
    initials: String = "",
) {
    val extended = GlueckTheme.colors
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 2.dp, vertical = 2.dp),
    ) {
        GlueckAvatar(
            initials = initials,
            avatarRes = avatarRes,
            sizeDp = 50.dp,
            borderWidth = if (selected) 2.dp else 0.dp,
            borderColor = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
        )
        Text(
            text = label,
            style = (if (selected) GlueckTextStyles.label12Medium.copy(fontWeight = FontWeight.Bold) else GlueckTextStyles.body12Regular).scaledForEasyMode(),
            color = if (selected) MaterialTheme.colorScheme.onSurface else extended.textMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun S02AddRecipientButton(
    label: String,
    onClick: () -> Unit,
) {
    val extended = GlueckTheme.colors
    val strokeColor = extended.borderStrong
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 2.dp, vertical = 2.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(50.dp),
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawCircle(
                    color = strokeColor,
                    style = Stroke(
                        width = 1.5.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f),
                    ),
                )
            }
            Text(
                text = "+",
                style = MaterialTheme.typography.titleLarge,
                color = extended.textSecondary,
            )
        }
        Text(
            text = label,
            style = GlueckTextStyles.body12Regular.scaledForEasyMode(),
            color = extended.textMuted,
        )
    }
}

@Composable
private fun S02StackedFieldBox(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
) {
    val extended = GlueckTheme.colors
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = extended.raisedSurface,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = label,
                style = GlueckTextStyles.body12Regular.scaledForEasyMode(),
                color = extended.textMuted,
            )
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                textStyle = GlueckTextStyles.title15SemiBold.scaledForEasyMode().copy(
                    color = MaterialTheme.colorScheme.onSurface,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun S02ToggleRow(
    @DrawableRes iconRes: Int,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val spacing = GlueckTheme.spacing
    val extended = GlueckTheme.colors
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.2f

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.md),
    ) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = if (isDark) Color(0xFF172C2F) else Color(0xFFEAF8F5),
            modifier = Modifier.size(44.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    painter = painterResource(iconRes),
                    contentDescription = null,
                    tint = if (isDark) Color(0xFF8BE2E3) else Color(0xFF006B6D),
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = GlueckTextStyles.title15SemiBold.scaledForEasyMode(),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = GlueckTextStyles.body13Regular.scaledForEasyMode(),
                color = extended.textMuted,
            )
        }
        GlueckSwitch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun S02InlineSwitch(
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
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .weight(1f)
                .padding(end = spacing.sm),
        )
        GlueckSwitch(checked = checked, onCheckedChange = onCheckedChange)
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

    GlueckCard(border = null) {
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

private const val S02_PREVIEW_DEVICE = "spec:width=412dp,height=915dp,dpi=420"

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
            purpose = "Hỗ trợ lịch khám tuần này",
            scopes = mapOf(
                CareScope.MEDICATION to setOf(CareAction.READ, CareAction.CONFIRM_INTAKE),
                CareScope.CARE_TASKS_HANDOFF to setOf(CareAction.READ, CareAction.WRITE),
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

@Preview(name = "S02 Light VI", showBackground = true, device = S02_PREVIEW_DEVICE)
@Composable
private fun PreviewS02Light() = PreviewS02Host(darkTheme = false, easyMode = false)

@Preview(name = "S02 Dark Normal", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES, device = S02_PREVIEW_DEVICE)
@Composable
private fun PreviewS02Dark() = PreviewS02Host(darkTheme = true, easyMode = false)

@Preview(name = "S02 Light EasyMode", showBackground = true, device = S02_PREVIEW_DEVICE)
@Composable
private fun PreviewS02Easy() = PreviewS02Host(darkTheme = false, easyMode = true)
