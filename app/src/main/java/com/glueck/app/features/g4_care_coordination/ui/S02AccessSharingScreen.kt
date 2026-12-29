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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GppBad
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import com.glueck.app.features.g4_care_coordination.data.AccessAuditAction
import com.glueck.app.features.g4_care_coordination.data.AccessAuditEntry
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.foundation.background
import androidx.compose.runtime.remember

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
        onSelectAuditFilter = viewModel::selectAuditFilter,
        onRefreshAuditLogs = viewModel::refreshAuditLogs,
        modifier = modifier,
    )
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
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
    onSelectAuditFilter: (S02AuditFilter) -> Unit = {},
    onRefreshAuditLogs: () -> Unit = {},
) {
    val spacing = GlueckTheme.spacing
    val extended = GlueckTheme.colors
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.2f

    var selectedPresetIndex by rememberSaveable { mutableIntStateOf(0) }
    var expiryReminderEnabled by rememberSaveable { mutableStateOf(false) }
    var showAuditSheet by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .glueckPageBackground(showBottomGlow = true)
            .statusBarsPadding()
            .imePadding(),
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(start = spacing.screenPadding, end = spacing.screenPadding, top = 0.dp, bottom = spacing.md),
            verticalArrangement = Arrangement.spacedBy(10.dp),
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
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = if (isDark) BorderStroke(1.dp, extended.cardBorder) else null,
                    onClick = {
                        onRefreshAuditLogs()
                        showAuditSheet = true
                    },
                    modifier = Modifier
                        .heightIn(min = 44.dp)
                        .testTag("s02_open_audit_btn"),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.g4_s02_btn_audit_log),
                            style = GlueckTextStyles.label13SemiBold.scaledForEasyMode(),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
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
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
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
                                onRoleSelected(CareRole.CARE_RECIPIENT)
                                onInviteeChanged(state.quickFillUids[CareRole.CARE_RECIPIENT].orEmpty())
                            },
                        )
                        S02RecipientAvatarItem(
                            label = stringResource(R.string.g4_figma_s02_avatar_ha),
                            avatarRes = R.drawable.avatar_ha,
                            selected = selectedPresetIndex == 1,
                            onClick = {
                                selectedPresetIndex = 1
                                onRoleSelected(CareRole.FAMILY_CAREGIVER)
                                onInviteeChanged(state.quickFillUids[CareRole.FAMILY_CAREGIVER].orEmpty())
                            },
                        )
                        S02RecipientAvatarItem(
                            label = stringResource(R.string.g4_figma_s02_avatar_linh),
                            avatarRes = R.drawable.avatar_minh_anh,
                            selected = selectedPresetIndex == 2,
                            onClick = {
                                selectedPresetIndex = 2
                                onRoleSelected(CareRole.VIEW_ONLY)
                                onInviteeChanged(state.quickFillUids[CareRole.VIEW_ONLY].orEmpty())
                            },
                        )
                        S02RecipientAvatarItem(
                            label = stringResource(R.string.g4_figma_s02_avatar_family),
                            initials = "GD",
                            selected = selectedPresetIndex == 3,
                            onClick = {
                                selectedPresetIndex = 3
                                onRoleSelected(CareRole.EXTERNAL_HELPER)
                                onInviteeChanged(state.quickFillUids[CareRole.EXTERNAL_HELPER].orEmpty())
                            },
                        )
                        S02AddRecipientButton(
                            label = stringResource(R.string.g4_figma_s02_avatar_add),
                            onClick = {
                                selectedPresetIndex = 4
                                onInviteeChanged("")
                            },
                        )
                    }

                    S02StackedFieldBox(
                        label = stringResource(R.string.g4_figma_s02_recipient_label),
                        value = state.inviteeNameInput,
                        placeholder = stringResource(R.string.g4_s02_invitee_placeholder),
                        onValueChange = onInviteeChanged,
                    )
                    S02StackedFieldBox(
                        label = stringResource(R.string.g4_s02_role_label),
                        value = careRoleLabel(state.selectedRole),
                        onValueChange = {},
                        readOnly = true,
                    )
                    S02StackedFieldBox(
                        label = stringResource(R.string.g4_figma_s02_purpose_label),
                        value = state.purposeInput,
                        placeholder = stringResource(R.string.g4_figma_s02_purpose_default),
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
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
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
                color = if (isDark) extended.statTintPrimary else MaterialTheme.colorScheme.surface,
                border = BorderStroke(
                    width = 1.dp,
                    color = extended.navPillBorder.copy(alpha = if (isDark) 0.45f else 0.85f),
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
            Spacer(modifier = Modifier.height(16.dp))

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
                .padding(start = spacing.screenPadding, end = spacing.screenPadding, top = spacing.sm, bottom = 30.dp),
        ) {
            Button(
                onClick = onCreateGrant,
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

    if (showAuditSheet) {
        S02AccessAuditSheet(
            entries = state.filteredAuditEntries,
            loading = state.auditLoading,
            loadError = state.auditLoadError,
            selectedFilter = state.auditFilter,
            onSelectFilter = onSelectAuditFilter,
            onRetry = onRefreshAuditLogs,
            onDismiss = { showAuditSheet = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun S02AccessAuditSheet(
    entries: List<AccessAuditEntry>,
    loading: Boolean,
    loadError: G4FeedbackMessage?,
    selectedFilter: S02AuditFilter,
    onSelectFilter: (S02AuditFilter) -> Unit,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
) {
    val spacing = GlueckTheme.spacing
    val extended = GlueckTheme.colors
    val scheme = MaterialTheme.colorScheme
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val zeroPhiBg = extended.statTintPrimary
    val zeroPhiText = extended.onBrandSoft
    val cardBg = extended.raisedSurface
    val cardBorder = extended.cardBorder

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = scheme.surface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        contentWindowInsets = { WindowInsets.navigationBars.only(WindowInsetsSides.Bottom) },
        dragHandle = null,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.875f)
                .padding(horizontal = spacing.screenPadding)
                .padding(top = 10.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .padding(bottom = 2.dp)
                    .size(width = 36.dp, height = 4.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(scheme.onSurfaceVariant.copy(alpha = 0.35f)),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.g4_s02_audit_title),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = scheme.onSurface,
                )
                Surface(
                    shape = CircleShape,
                    color = cardBg,
                    border = BorderStroke(1.dp, cardBorder),
                    onClick = onDismiss,
                    modifier = Modifier.size(36.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.g4_s02_audit_close_btn),
                            tint = scheme.onSurface,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            // Zero-PHI shield pill
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = zeroPhiBg,
                border = BorderStroke(1.dp, zeroPhiText.copy(alpha = 0.25f)),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.VerifiedUser,
                        contentDescription = null,
                        tint = zeroPhiText,
                        modifier = Modifier.size(15.dp),
                    )
                    Text(
                        text = stringResource(R.string.g4_s02_audit_zero_phi_badge),
                        style = GlueckTextStyles.label12Medium.copy(fontWeight = FontWeight.SemiBold).scaledForEasyMode(),
                        color = zeroPhiText,
                    )
                }
            }

            // Filter pills + count
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        S02AuditFilter.ALL to R.string.g4_s02_audit_filter_all,
                        S02AuditFilter.GRANTED to R.string.g4_s02_audit_filter_granted,
                        S02AuditFilter.REVOKED to R.string.g4_s02_audit_filter_revoked,
                    ).forEach { (filter, labelRes) ->
                        val active = selectedFilter == filter
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (active) extended.brandAction else cardBg,
                            border = if (active) null else BorderStroke(1.dp, cardBorder),
                            onClick = { onSelectFilter(filter) },
                            modifier = Modifier.heightIn(min = 34.dp),
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                            ) {
                                Text(
                                    text = stringResource(labelRes),
                                    style = GlueckTextStyles.label12Medium.copy(
                                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                                    ).scaledForEasyMode(),
                                    color = if (active) extended.onBrandAction else scheme.onSurface,
                                )
                            }
                        }
                    }
                }
                Text(
                    text = stringResource(R.string.g4_s02_audit_count, entries.size),
                    style = GlueckTextStyles.body12Regular.scaledForEasyMode(),
                    color = extended.textMuted,
                )
            }

            when {
                loadError != null -> {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        contentAlignment = Alignment.Center,
                    ) {
                        Surface(
                            shape = RoundedCornerShape(24.dp),
                            color = extended.dangerContainer.copy(alpha = 0.35f),
                            border = BorderStroke(1.dp, extended.danger.copy(alpha = 0.35f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("s02_audit_error_card"),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 24.dp, vertical = 28.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.GppBad,
                                    contentDescription = null,
                                    tint = extended.danger,
                                    modifier = Modifier.size(32.dp),
                                )
                                Text(
                                    text = stringResource(loadError.messageRes),
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = scheme.onSurface,
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                )
                                GlueckButton(
                                    text = stringResource(R.string.g4_s02_audit_retry_btn),
                                    onClick = onRetry,
                                    variant = GlueckButtonVariant.Primary,
                                    modifier = Modifier.testTag("s02_audit_retry_btn"),
                                )
                            }
                        }
                    }
                }

                loading && entries.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        androidx.compose.material3.CircularProgressIndicator(
                            color = scheme.primary,
                            strokeWidth = 3.dp,
                        )
                    }
                }

                entries.isEmpty() -> {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = cardBg,
                        border = BorderStroke(1.dp, cardBorder),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .testTag("s02_audit_empty_card"),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 24.dp, vertical = 48.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = zeroPhiBg,
                                border = BorderStroke(1.dp, zeroPhiText.copy(alpha = 0.25f)),
                                modifier = Modifier.size(64.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.VerifiedUser,
                                        contentDescription = null,
                                        tint = zeroPhiText,
                                        modifier = Modifier.size(28.dp),
                                    )
                                }
                            }
                            Text(
                                text = stringResource(R.string.g4_s02_audit_empty_title),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = scheme.onSurface,
                            )
                            Text(
                                text = stringResource(R.string.g4_s02_audit_empty_sub),
                                style = GlueckTextStyles.body13Regular.scaledForEasyMode(),
                                color = extended.textMuted,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            )
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = scheme.surface,
                                border = BorderStroke(1.dp, cardBorder),
                            ) {
                                Text(
                                    text = stringResource(R.string.g4_s02_audit_empty_pill),
                                    style = GlueckTextStyles.label12Medium.copy(fontWeight = FontWeight.SemiBold).scaledForEasyMode(),
                                    color = scheme.onSurface,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                )
                            }
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = scheme.surface,
                        border = BorderStroke(1.dp, cardBorder),
                        onClick = onDismiss,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = stringResource(R.string.g4_s02_audit_close_btn),
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = scheme.onSurface,
                            )
                        }
                    }
                }

                else -> {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        entries.forEach { entry ->
                            S02AuditRowCard(entry = entry)
                        }
                    }

                    // Bottom Zero-PHI notice box pinned cleanly matching Figma
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = zeroPhiBg,
                        border = BorderStroke(1.dp, zeroPhiText.copy(alpha = 0.25f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(zeroPhiText),
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = stringResource(R.string.g4_s02_audit_footer_title),
                                    style = GlueckTextStyles.label13SemiBold.scaledForEasyMode(),
                                    color = zeroPhiText,
                                )
                                Text(
                                    text = stringResource(R.string.g4_s02_audit_footer_sub),
                                    style = GlueckTextStyles.body12Regular.scaledForEasyMode(),
                                    color = zeroPhiText.copy(alpha = 0.85f),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun localizedScopeLabel(rawScope: String): String = when (rawScope) {
    CareScope.PROFILE_CORE.name -> stringResource(R.string.g4_s02_scope_short_profile)
    CareScope.MEDICATION.name -> stringResource(R.string.g4_s02_scope_short_medication)
    CareScope.VISITS_REPORTS.name -> stringResource(R.string.g4_s02_scope_short_visits)
    CareScope.HEALTH_TRACKING.name -> stringResource(R.string.g4_s02_scope_short_health)
    CareScope.MATERNAL_CHILD.name -> stringResource(R.string.g4_s02_scope_short_maternal)
    CareScope.VACCINATION.name -> stringResource(R.string.g4_s02_scope_short_vaccination)
    CareScope.CARE_TASKS_HANDOFF.name -> stringResource(R.string.g4_s02_scope_short_tasks)
    CareScope.SUPPORT_SHIFTS.name -> stringResource(R.string.g4_s02_scope_short_shifts)
    CareScope.EMERGENCY_CARD.name -> stringResource(R.string.g4_s02_scope_short_emergency)
    CareScope.CARE_CHAT.name -> stringResource(R.string.g4_s02_scope_short_chat)
    CareScope.HOUSEHOLD_INVENTORY.name -> stringResource(R.string.g4_s02_scope_short_inventory)
    CareScope.SHARED_ASSETS.name -> stringResource(R.string.g4_s02_scope_short_assets)
    else -> stringResource(R.string.g4_s02_scope_short_generic)
}

@Composable
private fun S02AuditRowCard(
    entry: AccessAuditEntry,
) {
    val extended = GlueckTheme.colors
    val scheme = MaterialTheme.colorScheme
    val cardBg = extended.raisedSurface
    val cardBorder = extended.cardBorder

    val isGrant = entry.action == AccessAuditAction.GRANT_CREATED || entry.action == AccessAuditAction.GRANT_UPDATED
    val isExpired = entry.action == AccessAuditAction.GRANT_EXPIRED

    val iconTint = when {
        isGrant -> extended.success
        isExpired -> extended.warning
        else -> extended.danger
    }
    val iconBg = when {
        isGrant -> extended.successContainer
        isExpired -> extended.warningContainer
        else -> extended.dangerContainer
    }
    val badgeTone = when {
        isGrant -> GlueckBadgeTone.Success
        isExpired -> GlueckBadgeTone.Warning
        else -> GlueckBadgeTone.Danger
    }
    val badgeRes = when {
        isGrant -> R.string.g4_s02_audit_badge_granted
        isExpired -> R.string.g4_s02_audit_badge_expired
        else -> R.string.g4_s02_audit_badge_revoked
    }

    val localizedScopes = entry.scopes.distinct().map { localizedScopeLabel(it) }
    val scopesJoined = localizedScopes.joinToString(", ")

    val titleText = when (entry.action) {
        AccessAuditAction.GRANT_CREATED ->
            if (scopesJoined.isNotEmpty()) stringResource(R.string.g4_s02_audit_act_grant_created_scoped, scopesJoined)
            else stringResource(R.string.g4_s02_audit_act_grant_created)
        AccessAuditAction.GRANT_UPDATED ->
            if (scopesJoined.isNotEmpty()) stringResource(R.string.g4_s02_audit_act_grant_updated_scoped, scopesJoined)
            else stringResource(R.string.g4_s02_audit_act_grant_updated)
        AccessAuditAction.SCOPE_REVOKED ->
            if (scopesJoined.isNotEmpty()) stringResource(R.string.g4_s02_audit_act_scope_revoked_scoped, scopesJoined)
            else stringResource(R.string.g4_s02_audit_act_scope_revoked)
        AccessAuditAction.CALL_POLICY_REVOKED -> stringResource(R.string.g4_s02_audit_act_call_revoked)
        AccessAuditAction.GRANT_REVOKED ->
            if (scopesJoined.isNotEmpty()) stringResource(R.string.g4_s02_audit_act_grant_revoked_scoped, scopesJoined)
            else stringResource(R.string.g4_s02_audit_act_grant_revoked)
        AccessAuditAction.DEVICE_REVOKED ->
            if (!entry.deviceLabel.isNullOrBlank()) stringResource(R.string.g4_s02_audit_act_device_revoked_named, entry.deviceLabel)
            else stringResource(R.string.g4_s02_audit_act_device_revoked)
        AccessAuditAction.ENGAGEMENT_CLOSED -> stringResource(R.string.g4_s02_audit_act_engagement_closed)
        AccessAuditAction.GRANT_EXPIRED ->
            if (scopesJoined.isNotEmpty()) stringResource(R.string.g4_s02_audit_act_grant_expired_scoped, scopesJoined)
            else stringResource(R.string.g4_s02_audit_act_grant_expired)
    }

    val shortUid = entry.subjectAccountId.ifBlank { entry.actorId }.let { uid ->
        if (uid.length > 14) "${uid.take(6)}…${uid.takeLast(4)}" else uid
    }
    val subjectLine = when {
        !entry.deviceId.isNullOrBlank() -> stringResource(R.string.g4_s02_audit_subject_device, entry.deviceId, shortUid)
        entry.subjectDisplayName.isNotBlank() -> stringResource(R.string.g4_s02_audit_subject_named, entry.subjectDisplayName, shortUid)
        else -> shortUid
    }
    val isToday = remember(entry.occurredAtEpochMillis) {
        entry.occurredAtEpochMillis > 0L && android.text.format.DateUtils.isToday(entry.occurredAtEpochMillis)
    }
    val rawTime = remember(entry.occurredAtEpochMillis, isToday) {
        when {
            entry.occurredAtEpochMillis <= 0L -> "--:--"
            isToday -> SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(entry.occurredAtEpochMillis))
            else -> SimpleDateFormat("dd/MM/yyyy, HH:mm", Locale.getDefault()).format(Date(entry.occurredAtEpochMillis))
        }
    }
    val timeText = if (isToday) stringResource(R.string.g4_s02_audit_today, rawTime) else rawTime

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = cardBg,
        border = BorderStroke(1.dp, cardBorder),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                shape = CircleShape,
                color = iconBg,
                border = BorderStroke(1.dp, iconTint.copy(alpha = 0.28f)),
                modifier = Modifier.size(40.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = when {
                            isGrant -> Icons.Rounded.VerifiedUser
                            isExpired -> Icons.Rounded.Schedule
                            else -> Icons.Rounded.GppBad
                        },
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = titleText,
                        style = GlueckTextStyles.title15SemiBold.scaledForEasyMode(),
                        color = scheme.onSurface,
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp),
                    )
                    GlueckStatusBadge(
                        text = stringResource(badgeRes),
                        tone = badgeTone,
                    )
                }
                Text(
                    text = subjectLine,
                    style = GlueckTextStyles.body13Regular.scaledForEasyMode(),
                    color = extended.textSecondary,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Schedule,
                        contentDescription = null,
                        tint = extended.textMuted,
                        modifier = Modifier.size(13.dp),
                    )
                    Text(
                        text = stringResource(R.string.g4_s02_audit_time_server, timeText),
                        style = GlueckTextStyles.body12Regular.scaledForEasyMode(),
                        color = extended.textMuted,
                    )
                }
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
            borderWidth = 0.dp,
            borderColor = Color.Transparent,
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
    placeholder: String = "",
    readOnly: Boolean = false,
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
                .padding(horizontal = 14.dp, vertical = 7.dp),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Text(
                text = label,
                style = GlueckTextStyles.body12Regular.scaledForEasyMode(),
                color = extended.textMuted,
            )
            Box(modifier = Modifier.fillMaxWidth()) {
                if (value.isEmpty() && placeholder.isNotEmpty()) {
                    Text(
                        text = placeholder,
                        style = GlueckTextStyles.title15SemiBold.scaledForEasyMode(),
                        color = extended.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    readOnly = readOnly,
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

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.md),
    ) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = extended.statTintPrimary,
            modifier = Modifier.size(44.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    painter = painterResource(iconRes),
                    contentDescription = null,
                    tint = extended.onBrandSoft,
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
