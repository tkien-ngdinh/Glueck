package com.glueck.app.features.g4_care_coordination.ui

import android.content.res.Configuration
import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.glueck.app.R
import com.glueck.app.core.designsystem.Charcoal700
import com.glueck.app.core.designsystem.Charcoal750
import com.glueck.app.core.designsystem.Charcoal800
import com.glueck.app.core.designsystem.Charcoal850
import com.glueck.app.core.designsystem.Cyan700
import com.glueck.app.core.designsystem.GlueckTextStyles
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.designsystem.Red700
import com.glueck.app.core.designsystem.Red750
import com.glueck.app.core.designsystem.Slate100
import com.glueck.app.core.designsystem.Slate200
import com.glueck.app.core.designsystem.Slate300
import com.glueck.app.core.designsystem.Slate50
import com.glueck.app.core.designsystem.Slate700
import com.glueck.app.core.designsystem.Teal300
import com.glueck.app.core.designsystem.Zinc150
import com.glueck.app.core.designsystem.scaledForEasyMode
import com.glueck.app.core.ui.GlueckAvatar
import com.glueck.app.core.ui.GlueckBadgeTone
import com.glueck.app.core.ui.GlueckCircleIconButton
import com.glueck.app.core.ui.GlueckStatusBadge
import com.glueck.app.core.ui.glueckBrandMarkMesh
import com.glueck.app.core.ui.glueckPageBackground
import com.glueck.app.features.g4_care_coordination.data.C23ShiftReplacementLogic
import com.glueck.app.features.g4_care_coordination.data.CareTaskItem
import com.glueck.app.features.g4_care_coordination.data.ReplacementCandidate
import com.glueck.app.features.g4_care_coordination.data.ReplacementStatus
import com.glueck.app.features.g4_care_coordination.data.ShiftReplacementItem

/**
 * S23 · Chuyển giao ca hỗ trợ (Figma `2062:8771`/`8902` & `S23 · DETAIL · C23 · Sáng / Tối`).
 *
 * Keeps the `Thay ca` tab aligned with the main Figma hero card while rendering the real Firestore
 * shift replacement detail, candidate offer/accept/decline workflow, and synced S09 handoff note
 * cleanly on the `Ca trực` and `Lịch sử` tabs.
 */
@Composable
fun S23ShiftReplacementScreen(
    onNavigateBack: () -> Unit,
    onOpenInviteHelper: () -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: S23ShiftReplacementViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    S23ShiftReplacementContent(
        state = state,
        onNavigateBack = onNavigateBack,
        onOpenInviteHelper = onOpenInviteHelper,
        onSelectCandidate = viewModel::selectCandidate,
        onHandoffNoteChanged = viewModel::onHandoffNoteChanged,
        onSendOfferForSelected = viewModel::sendReplacementOfferForSelected,
        onRecordOffer = { candidateId -> viewModel.recordCandidateOffer(candidateId, state.handoffNoteInput) },
        onConfirmReplace = viewModel::confirmReplacement,
        onMarkUnfilled = viewModel::markUnfilled,
        onCancel = viewModel::cancelReplacement,
        modifier = modifier,
        onDeclineOffer = viewModel::declineCandidateOffer,
        onSelectReplacement = viewModel::selectReplacement,
    )
}

@Composable
fun S23ShiftReplacementContent(
    state: S23UiState,
    onNavigateBack: () -> Unit,
    onOpenInviteHelper: () -> Unit,
    onSelectCandidate: (String) -> Unit,
    onHandoffNoteChanged: (String) -> Unit,
    onSendOfferForSelected: () -> Unit,
    onRecordOffer: (String) -> Unit,
    onConfirmReplace: (String, Long) -> Unit,
    onMarkUnfilled: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    onDeclineOffer: (String) -> Unit = {},
    onSelectReplacement: (String) -> Unit = {},
) {
    val spacing = GlueckTheme.spacing
    val extended = GlueckTheme.colors
    val isDark = GlueckTheme.isDark

    var selectedTopMode by rememberSaveable { mutableIntStateOf(1) }
    var searchQuery by rememberSaveable { mutableStateOf("") }

    val req = state.replacement
    val allCandidates = req?.candidates.orEmpty()
    val filteredCandidates = if (searchQuery.isBlank()) {
        allCandidates
    } else {
        allCandidates.filter { it.displayName.contains(searchQuery.trim(), ignoreCase = true) }
    }
    val selectedCandidate = state.selectedCandidate
    val activeReceiverName = selectedCandidate?.displayName ?: "—"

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
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Top bar: Back circle + 3 mode pills (Ca trực | Thay ca | Lịch sử)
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
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    listOf(
                        R.string.g4_figma_s23_pill_duty,
                        R.string.g4_figma_s23_pill_replace,
                        R.string.g4_figma_s23_pill_history,
                    ).forEachIndexed { idx, labelRes ->
                        val isSelected = selectedTopMode == idx
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (isSelected) extended.inverseCta else MaterialTheme.colorScheme.surface,
                            border = if (!isSelected && isDark) BorderStroke(1.dp, extended.cardBorder) else null,
                            onClick = { selectedTopMode = idx },
                            modifier = Modifier.heightIn(min = 38.dp),
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            ) {
                                Text(
                                    text = stringResource(labelRes),
                                    style = GlueckTextStyles.label13SemiBold.scaledForEasyMode(),
                                    color = if (isSelected) extended.onInverseCta else MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }
            }

            // Title matching Figma 2062:8771 / 2062:8902
            Text(
                text = stringResource(R.string.g4_figma_s23_title),
                style = MaterialTheme.typography.displaySmall.copy(letterSpacing = (-0.96).sp),
                color = MaterialTheme.colorScheme.onBackground,
            )

            G4FeedbackBanner(state.feedback)

            if (req == null && selectedTopMode == 1) {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, extended.cardBorder),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.g4_c23_err_request_not_found),
                            style = GlueckTextStyles.title15SemiBold.scaledForEasyMode(),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        if (state.replacements.isNotEmpty()) {
                            state.replacements.forEach { item ->
                                G4TealOutlinedPillButton(
                                    text = "${item.shiftTimeLabel} · ${item.originalHelperName}",
                                    onClick = { onSelectReplacement(item.requestId) },
                                )
                            }
                        }
                    }
                }
            }

            if (selectedTopMode == 1) {
                // ============================================================
                // Tab "Thay ca" — Figma S23 Main Frame (2062:8771 / 2062:8902)
                // ============================================================
                Surface(
                    shape = RoundedCornerShape(26.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = null,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = extended.raisedSurface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_search),
                                    contentDescription = null,
                                    tint = extended.textMuted,
                                    modifier = Modifier.size(18.dp),
                                )
                                Box(modifier = Modifier.weight(1f)) {
                                    if (searchQuery.isEmpty()) {
                                        Text(
                                            text = stringResource(R.string.g4_figma_s23_search_hint),
                                            style = GlueckTextStyles.body15Regular.scaledForEasyMode(),
                                            color = extended.textMuted,
                                        )
                                    }
                                    BasicTextField(
                                        value = searchQuery,
                                        onValueChange = { searchQuery = it },
                                        singleLine = true,
                                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                        textStyle = GlueckTextStyles.body15Regular.scaledForEasyMode().copy(
                                            color = MaterialTheme.colorScheme.onSurface,
                                        ),
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                        }

                        if (filteredCandidates.isEmpty()) {
                            Text(
                                text = stringResource(R.string.g4_s23_no_matching_candidates),
                                style = GlueckTextStyles.body13Regular.scaledForEasyMode(),
                                color = extended.textMuted,
                                modifier = Modifier.fillMaxWidth(),
                                textAlign = TextAlign.Center,
                            )
                        } else {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                                verticalAlignment = Alignment.Top,
                            ) {
                                filteredCandidates.forEachIndexed { idx, candidate ->
                                    val avatarRes = when (idx % 3) {
                                        0 -> R.drawable.avatar_ha
                                        1 -> R.drawable.avatar_me
                                        else -> R.drawable.avatar_minh_anh
                                    }
                                    S23HelperAvatar(
                                        label = candidate.displayName,
                                        avatarRes = avatarRes,
                                        initials = initialsOf(candidate.displayName),
                                        selected = candidate.candidateId == state.selectedCandidateId,
                                        hasConflict = candidate.hasOverlapConflict,
                                        onClick = { onSelectCandidate(candidate.candidateId) },
                                    )
                                }
                                S23AddHelperAvatar(
                                    label = stringResource(R.string.g4_figma_s02_avatar_add),
                                    onClick = onOpenInviteHelper,
                                )
                            }
                        }
                    }
                }

                // Shift #18 Summary + Handoff Note Card matching Figma
                Surface(
                    shape = RoundedCornerShape(26.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = null,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.g4_figma_s23_receiver_prefix, activeReceiverName),
                            style = GlueckTextStyles.body13Regular.scaledForEasyMode(),
                            color = extended.textMuted,
                        )

                        if (selectedCandidate?.hasOverlapConflict == true) {
                            GlueckStatusBadge(
                                text = stringResource(R.string.g4_c23_badge_conflict_short),
                                tone = GlueckBadgeTone.Danger,
                            )
                        } else if (selectedCandidate?.offered == true) {
                            GlueckStatusBadge(
                                text = stringResource(R.string.g4_c23_badge_offered_short),
                                tone = GlueckBadgeTone.Success,
                            )
                        }

                        val heroShiftWindow = when {
                            req != null && (req.shiftStartHour != 0 || req.shiftEndHour != 0) ->
                                String.format(java.util.Locale.US, "%02d:00 – %02d:00", req.shiftStartHour, req.shiftEndHour)
                            !req?.shiftTimeLabel.isNullOrBlank() ->
                                req!!.shiftTimeLabel.substringAfter("·").trim().ifBlank { req.shiftTimeLabel }
                            else -> "--:--"
                        }
                        Text(
                            text = heroShiftWindow,
                            style = MaterialTheme.typography.displaySmall.copy(
                                fontSize = 34.sp,
                                lineHeight = 40.sp,
                                fontWeight = FontWeight.Bold,
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center,
                        )

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.g4_figma_s23_handoff_time_label),
                                style = GlueckTextStyles.body13Regular.scaledForEasyMode(),
                                color = extended.textMuted,
                            )
                            Text(
                                text = req?.shiftTimeLabel?.takeIf { it.isNotBlank() } ?: "--:--",
                                style = GlueckTextStyles.label13SemiBold.scaledForEasyMode(),
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }

                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = Color.Transparent,
                            border = BorderStroke(1.dp, extended.cardBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 42.dp),
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                            ) {
                                if (state.handoffNoteInput.isEmpty()) {
                                    Text(
                                        text = stringResource(R.string.g4_figma_s23_note_placeholder),
                                        style = GlueckTextStyles.body15Regular.scaledForEasyMode(),
                                        color = extended.textSecondary,
                                        textAlign = TextAlign.Center,
                                    )
                                }
                                BasicTextField(
                                    value = state.handoffNoteInput,
                                    onValueChange = onHandoffNoteChanged,
                                    singleLine = true,
                                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                    textStyle = GlueckTextStyles.body15Regular.scaledForEasyMode().copy(
                                        color = MaterialTheme.colorScheme.onSurface,
                                        textAlign = TextAlign.Center,
                                    ),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                }

                // Profile Confirmation Info Banner matching Figma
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
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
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
                                text = state.profileDisplayName.ifBlank { stringResource(R.string.g4_c23_profile_fallback) },
                                style = GlueckTextStyles.title15SemiBold.scaledForEasyMode(),
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = when {
                                    selectedCandidate?.hasOverlapConflict == true ->
                                        stringResource(R.string.g4_s23_selected_conflict_hint)
                                    selectedCandidate?.offered == true ->
                                        stringResource(R.string.g4_s23_selected_offered_hint)
                                    else -> stringResource(R.string.g4_figma_s23_info_sub)
                                },
                                style = GlueckTextStyles.body13Regular.scaledForEasyMode(),
                                color = extended.textSecondary,
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, extended.cardBorder),
                            onClick = { selectedTopMode = 0 },
                            modifier = Modifier.heightIn(min = 36.dp),
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.g4_figma_s23_view_shift),
                                    style = GlueckTextStyles.label13SemiBold.scaledForEasyMode(),
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }
            } else if (req != null) {
                // ============================================================
                // Tabs "Ca trực" & "Lịch sử" — Figma S23 · HANDOFF PREVIEW · C23 (Sáng/Tối)
                // ============================================================
                S23ReplacementDetailView(
                    req = req,
                    profileDisplayName = state.profileDisplayName.ifBlank { stringResource(R.string.g4_c23_profile_fallback) },
                    pendingTasks = state.pendingTasks,
                    includesMedicationScope = state.includesMedicationConfirmScope,
                    revokeOldHelperCalls = !state.oldHelperHasOtherClaimedShifts,
                    onRecordOffer = onRecordOffer,
                    onAccept = { candId -> onConfirmReplace(candId, req.revision) },
                    onDecline = onDeclineOffer,
                    onMarkUnfilled = onMarkUnfilled,
                    onCancel = onCancel,
                    onBackToReplaceTab = { selectedTopMode = 1 },
                    canAcceptOfferForCandidate = { cand -> state.canAcceptAsCandidate(cand) },
                    canConfirmOffer = state.canConfirmCandidateOffer,
                    canDeclineOffer = state.canDeclineCandidateOffer,
                    canManageRequest = state.canManageReplacement,
                )
            } else {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = if (isDark) BorderStroke(1.dp, extended.cardBorder) else null,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(R.string.g4_c23_history_empty),
                        style = GlueckTextStyles.body13Regular.scaledForEasyMode(),
                        color = extended.textMuted,
                        modifier = Modifier.padding(18.dp),
                    )
                }
            }

            Box(modifier = Modifier.height(1.dp).testTag("scroll_bottom_anchor"))
        }

        // Bottom pinned CTA only on the "Thay ca" tab matching Figma S23
        if (selectedTopMode == 1) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = spacing.screenPadding, end = spacing.screenPadding, top = spacing.sm, bottom = 30.dp),
            ) {
                Button(
                    onClick = onSendOfferForSelected,
                    enabled = state.canSubmitReplacementOffer,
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
                        text = stringResource(R.string.g4_figma_s23_cta),
                        style = MaterialTheme.typography.titleMedium,
                        color = extended.onSaveCta,
                    )
                }
            }
        }
    }
}

@Composable
private fun S23ReplacementDetailView(
    req: ShiftReplacementItem,
    profileDisplayName: String,
    pendingTasks: List<CareTaskItem>,
    includesMedicationScope: Boolean,
    revokeOldHelperCalls: Boolean,
    onRecordOffer: (String) -> Unit,
    onAccept: (String) -> Unit,
    onDecline: (String) -> Unit,
    onMarkUnfilled: () -> Unit,
    onCancel: () -> Unit,
    onBackToReplaceTab: () -> Unit = {},
    canAcceptOfferForCandidate: (ReplacementCandidate) -> Boolean = { true },
    canConfirmOffer: Boolean = true,
    canDeclineOffer: Boolean = true,
    canManageRequest: Boolean = true,
) {
    val isDark = GlueckTheme.isDark
    val extended = GlueckTheme.colors
    val spacing = GlueckTheme.spacing
    val cardBorder = if (isDark) BorderStroke(1.dp, Charcoal750) else null
    val inputBg = if (isDark) Charcoal800 else Slate100
    val inputStroke = if (isDark) Charcoal750 else Slate200
    val subRowBg = if (isDark) Charcoal800 else Slate50
    val accentTeal = if (isDark) Teal300 else Cyan700
    val isFinalized = req.status == ReplacementStatus.REPLACED || req.status == ReplacementStatus.CANCELED

    val (statusLabelRes, statusTone) = when (req.status) {
        ReplacementStatus.OPEN -> R.string.g4_c23_status_open to GlueckBadgeTone.Info
        ReplacementStatus.OFFER_RECEIVED -> R.string.g4_c23_status_pending_confirm to GlueckBadgeTone.Warning
        ReplacementStatus.REPLACED -> R.string.g4_c23_status_replaced to GlueckBadgeTone.Success
        ReplacementStatus.UNFILLED -> R.string.g4_c23_status_unfilled to GlueckBadgeTone.Warning
        ReplacementStatus.CANCELED -> R.string.g4_c23_status_canceled to GlueckBadgeTone.Danger
    }

    val incomingCandidate = req.candidates.firstOrNull { it.offered && !it.hasOverlapConflict }
    val receiverLabel = req.confirmedReplacementName
        ?: incomingCandidate?.displayName
        ?: req.candidates.firstOrNull { !it.hasOverlapConflict }?.displayName
        ?: "—"

    // Card 1: Real C10 shift summary & synced S09 handoff note matching Figma S23 · HANDOFF PREVIEW · C23
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface,
        border = cardBorder,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("s23_real_shift_card"),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = C23ShiftReplacementLogic.formatShiftHeaderCode(req),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                GlueckStatusBadge(
                    text = stringResource(statusLabelRes),
                    tone = statusTone,
                )
            }
            Text(
                text = req.shiftTimeLabel,
                style = GlueckTextStyles.body13Regular.scaledForEasyMode(),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(R.string.g4_c23_profile_line, profileDisplayName),
                style = GlueckTextStyles.label13SemiBold.scaledForEasyMode(),
                color = accentTeal,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.g4_c23_giver_short, req.originalHelperName),
                    style = GlueckTextStyles.body12Regular.scaledForEasyMode(),
                    color = extended.textMuted,
                )
                Text(
                    text = stringResource(R.string.g4_c23_receiver_short, receiverLabel),
                    style = GlueckTextStyles.label12Medium.copy(fontWeight = FontWeight.SemiBold).scaledForEasyMode(),
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            if (!req.confirmedReplacementName.isNullOrBlank()) {
                Text(
                    text = stringResource(R.string.g4_s23_confirmed_by, req.confirmedReplacementName),
                    style = GlueckTextStyles.label13SemiBold.scaledForEasyMode(),
                    color = accentTeal,
                )
            }
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = inputBg,
                border = BorderStroke(1.dp, inputStroke),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = stringResource(R.string.g4_c23_handoff_sync_label),
                        style = GlueckTextStyles.body12Regular.copy(fontWeight = FontWeight.SemiBold).scaledForEasyMode(),
                        color = accentTeal,
                    )
                    Text(
                        text = req.handoffNote.ifBlank { stringResource(R.string.g4_c23_handoff_sync_empty) },
                        style = GlueckTextStyles.body13Regular.scaledForEasyMode(),
                        color = if (req.handoffNote.isBlank()) extended.textMuted else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }

    // Card 1B: 3-Block Handoff Preview (C02 shift-bounded / C09 unfinished tasks / C11 old call revoke)
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface,
        border = cardBorder,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("s23_handoff_preview_card"),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.g4_c23_preview_section_title),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface,
            )

            // 1. Shift-bounded C02 grant preview (no historical health scopes)
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = subRowBg,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.g4_c23_preview_block1_title),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (includesMedicationScope) {
                            GlueckStatusBadge(
                                text = stringResource(R.string.g4_c23_scope_chip_med),
                                tone = GlueckBadgeTone.Neutral,
                            )
                        }
                        GlueckStatusBadge(
                            text = stringResource(R.string.g4_c23_scope_chip_handoff),
                            tone = GlueckBadgeTone.Neutral,
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isDark) Color(0xFF0E2628) else Color(0xFFEAF7F5),
                        border = BorderStroke(1.dp, accentTeal.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = null,
                                tint = accentTeal,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = stringResource(R.string.g4_c23_no_history_banner),
                                style = GlueckTextStyles.label12Medium.copy(fontWeight = FontWeight.SemiBold).scaledForEasyMode(),
                                color = accentTeal,
                            )
                        }
                    }
                }
            }

            // 2. Real unfinished C09 tasks that will be bundled into the new handoff
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = subRowBg,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = stringResource(R.string.g4_c23_preview_block2_title, pendingTasks.size),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (pendingTasks.isEmpty()) {
                        Text(
                            text = stringResource(R.string.g4_c23_preview_tasks_empty),
                            style = GlueckTextStyles.body12Regular.scaledForEasyMode(),
                            color = extended.textMuted,
                        )
                    } else {
                        pendingTasks.take(4).forEach { task ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surface,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = task.title,
                                        style = GlueckTextStyles.label13SemiBold.scaledForEasyMode(),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = stringResource(R.string.g4_c23_preview_task_sub, task.scheduledTimeLabel),
                                        style = GlueckTextStyles.body12Regular.scaledForEasyMode(),
                                        color = extended.textMuted,
                                    )
                                }
                            }
                        }
                    }
                    Text(
                        text = stringResource(R.string.g4_c23_preview_block2_footer),
                        style = GlueckTextStyles.body12Regular.scaledForEasyMode(),
                        color = extended.textMuted,
                    )
                }
            }

            // 3. C11 call policy revocation preview for departing helper
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = if (revokeOldHelperCalls) extended.dangerContainer else subRowBg,
                border = if (revokeOldHelperCalls) BorderStroke(1.dp, extended.danger.copy(alpha = 0.35f)) else null,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.g4_c23_preview_block3_title),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = if (revokeOldHelperCalls) extended.onDangerContainer else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        GlueckStatusBadge(
                            text = stringResource(
                                if (revokeOldHelperCalls) {
                                    R.string.g4_c23_call_revoke_now_badge
                                } else {
                                    R.string.g4_c23_call_keep_other_shifts_badge
                                },
                            ),
                            tone = if (revokeOldHelperCalls) GlueckBadgeTone.Danger else GlueckBadgeTone.Info,
                        )
                    }
                    Text(
                        text = stringResource(
                            if (revokeOldHelperCalls) {
                                R.string.g4_c23_preview_block3_revoke_desc
                            } else {
                                R.string.g4_c23_preview_block3_keep_desc
                            },
                            req.originalHelperName,
                        ),
                        style = GlueckTextStyles.body12Regular.scaledForEasyMode(),
                        color = if (revokeOldHelperCalls) extended.onDangerContainer.copy(alpha = 0.9f) else extended.textMuted,
                    )
                    Text(
                        text = stringResource(R.string.g4_c23_preview_block3_incoming_note, receiverLabel),
                        style = GlueckTextStyles.label12Medium.scaledForEasyMode(),
                        color = accentTeal,
                    )
                }
            }

            if (!isFinalized && incomingCandidate != null && canConfirmOffer) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, extended.cardBorder),
                        onClick = onBackToReplaceTab,
                        modifier = Modifier
                            .weight(0.42f)
                            .heightIn(min = spacing.minTouchTarget),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = stringResource(R.string.g4_c23_btn_back_short),
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                    G4TealPrimaryPillButton(
                        text = stringResource(R.string.g4_c23_btn_confirm_handover),
                        onClick = { onAccept(incomingCandidate.candidateId) },
                        modifier = Modifier
                            .weight(0.58f)
                            .testTag("s23_confirm_handover_btn"),
                    )
                }
            }
        }
    }

    // Card 2: Candidates inside one unified card matching Figma S23 · DETAIL · C23
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface,
        border = cardBorder,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.g4_c23_candidates_section, req.candidates.size),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface,
            )

            req.candidates.forEach { cand ->
                val (badgeRes, badgeTone) = when {
                    cand.hasOverlapConflict -> R.string.g4_c23_badge_conflict_short to GlueckBadgeTone.Danger
                    cand.offered -> R.string.g4_c23_badge_offered_short to GlueckBadgeTone.Success
                    else -> R.string.g4_s23_candidate_available to GlueckBadgeTone.Neutral
                }
                val subtitleRes = when {
                    cand.hasOverlapConflict -> R.string.g4_c23_cand_conflict_sub
                    cand.offered -> R.string.g4_c23_cand_offered_sub
                    else -> R.string.g4_c23_cand_available_sub
                }

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = subRowBg,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = cand.displayName,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                            GlueckStatusBadge(
                                text = stringResource(badgeRes),
                                tone = badgeTone,
                            )
                        }
                        Text(
                            text = stringResource(subtitleRes),
                            style = GlueckTextStyles.body12Regular.scaledForEasyMode(),
                            color = if (cand.hasOverlapConflict) extended.danger else extended.textMuted,
                        )

                        if (!isFinalized && !cand.hasOverlapConflict) {
                            if (cand.offered) {
                                if (canConfirmOffer || canDeclineOffer) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        if (canConfirmOffer) {
                                            G4TealPrimaryPillButton(
                                                text = stringResource(R.string.g4_c23_btn_accept),
                                                onClick = { onAccept(cand.candidateId) },
                                                modifier = Modifier.weight(1f),
                                            )
                                        }
                                        if (canDeclineOffer) {
                                            Surface(
                                                shape = RoundedCornerShape(999.dp),
                                                color = if (isDark) Charcoal850 else Color.White,
                                                border = BorderStroke(1.dp, if (isDark) Charcoal700 else Slate300),
                                                onClick = { onDecline(cand.candidateId) },
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .heightIn(min = spacing.minTouchTarget),
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Text(
                                                        text = stringResource(R.string.g4_c23_btn_decline),
                                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                                        color = if (isDark) Zinc150 else Slate700,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            } else if (canAcceptOfferForCandidate(cand)) {
                                G4TealOutlinedPillButton(
                                    text = stringResource(R.string.g4_c23_btn_send_offer),
                                    onClick = { onRecordOffer(cand.candidateId) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Bottom Management Row ("Chưa có người nhận" | "Hủy yêu cầu")
    if (!isFinalized && canManageRequest) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            G4TealOutlinedPillButton(
                text = stringResource(R.string.g4_c23_btn_unfilled_short),
                onClick = onMarkUnfilled,
                modifier = Modifier.weight(1.08f),
            )
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = if (isDark) Red750 else Red700,
                onClick = onCancel,
                modifier = Modifier
                    .weight(0.92f)
                    .heightIn(min = spacing.minTouchTarget),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = stringResource(R.string.g4_s23_btn_cancel),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = Color.White,
                    )
                }
            }
        }
    }
}

@Composable
private fun S23HelperAvatar(
    label: String,
    selected: Boolean,
    hasConflict: Boolean,
    onClick: () -> Unit,
    @DrawableRes avatarRes: Int? = null,
    initials: String = "",
) {
    val extended = GlueckTheme.colors
    val borderColor = when {
        selected && hasConflict -> extended.danger
        selected -> MaterialTheme.colorScheme.primary
        hasConflict -> extended.danger.copy(alpha = 0.45f)
        else -> Color.Transparent
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .widthIn(min = 56.dp, max = 80.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(2.dp),
    ) {
        GlueckAvatar(
            initials = initials,
            avatarRes = avatarRes,
            sizeDp = 50.dp,
            borderWidth = if (selected || hasConflict) 2.dp else 0.dp,
            borderColor = borderColor,
        )
        Text(
            text = label,
            style = (if (selected) GlueckTextStyles.label12Medium.copy(fontWeight = FontWeight.Bold) else GlueckTextStyles.body12Regular).scaledForEasyMode(),
            color = when {
                hasConflict -> extended.danger
                selected -> MaterialTheme.colorScheme.onSurface
                else -> extended.textMuted
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun S23AddHelperAvatar(
    label: String,
    onClick: () -> Unit,
) {
    val extended = GlueckTheme.colors
    val strokeColor = extended.borderStrong
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .widthIn(min = 56.dp, max = 80.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(2.dp),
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
            maxLines = 1,
        )
    }
}

private fun initialsOf(name: String): String =
    name.trim().split(" ").filter { it.isNotEmpty() }.takeLast(2).map { it.first().uppercaseChar() }.joinToString("")

private const val S23_PREVIEW_DEVICE = "spec:width=412dp,height=915dp,dpi=420"

private fun previewS23State(): S23UiState = S23UiState(
    selectedCandidateId = "cand-01",
    replacement = ShiftReplacementItem(
        requestId = "shift-req-01",
        shiftId = "shift-01",
        shiftTimeLabel = "Ca chiều · 14:00 - 18:00",
        originalHelperName = "Cô Mai",
        reason = "Bận việc gia đình",
        handoffNote = "Nhớ đo huyết áp trước 16:00 và xác nhận liều thuốc tối.",
        scopePreview = "Hỗ trợ theo ca và bàn giao chăm sóc",
        pendingTasksCount = 2,
        revision = 1L,
        status = ReplacementStatus.OFFER_RECEIVED,
        candidates = listOf(
            ReplacementCandidate("cand-01", "Chị Hoa", hasOverlapConflict = false, offered = true),
            ReplacementCandidate("cand-02", "Anh Tuấn", hasOverlapConflict = true),
            ReplacementCandidate("cand-03", "Nguyễn Thu Hà", hasOverlapConflict = false, offered = false),
        ),
    ),
)

@Preview(name = "S23 Light VI", showBackground = true, device = S23_PREVIEW_DEVICE)
@Composable
private fun PreviewS23Light() {
    GlueckTheme(darkTheme = false, easyMode = false) {
        S23ShiftReplacementContent(previewS23State(), {}, {}, {}, {}, {}, {}, { _, _ -> }, {}, {})
    }
}

@Preview(name = "S23 Dark Normal", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES, device = S23_PREVIEW_DEVICE)
@Composable
private fun PreviewS23Dark() {
    GlueckTheme(darkTheme = true, easyMode = false) {
        S23ShiftReplacementContent(previewS23State(), {}, {}, {}, {}, {}, {}, { _, _ -> }, {}, {})
    }
}

@Preview(name = "S23 Light EasyMode", showBackground = true, device = S23_PREVIEW_DEVICE)
@Composable
private fun PreviewS23Easy() {
    GlueckTheme(darkTheme = false, easyMode = true) {
        S23ShiftReplacementContent(previewS23State(), {}, {}, {}, {}, {}, {}, { _, _ -> }, {}, {})
    }
}
