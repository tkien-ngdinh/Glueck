package com.glueck.app.features.g4_care_coordination.ui

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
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
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.ui.DisclaimerBanner
import com.glueck.app.core.ui.GlueckBadgeTone
import com.glueck.app.core.ui.GlueckButton
import com.glueck.app.core.ui.GlueckButtonVariant
import com.glueck.app.core.ui.GlueckCard
import com.glueck.app.core.ui.GlueckStatusBadge
import com.glueck.app.features.g4_care_coordination.data.ReplacementCandidate
import com.glueck.app.features.g4_care_coordination.data.ReplacementStatus
import com.glueck.app.features.g4_care_coordination.data.ShiftReplacementItem

/**
 * S23 Shift Replacement screen (C23).
 * Models OPEN -> OFFER_RECEIVED -> REPLACED / UNFILLED / CANCELED with revision preview.
 */
@Composable
fun S23ShiftReplacementScreen(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: S23ShiftReplacementViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    S23ShiftReplacementContent(
        state = state,
        onNavigateBack = onNavigateBack,
        onRecordOffer = viewModel::recordCandidateOffer,
        onConfirmReplace = viewModel::confirmReplacement,
        onMarkUnfilled = viewModel::markUnfilled,
        onCancel = viewModel::cancelReplacement,
        modifier = modifier,
    )
}

@Composable
fun S23ShiftReplacementContent(
    state: S23UiState,
    onNavigateBack: () -> Unit,
    onRecordOffer: (String) -> Unit,
    onConfirmReplace: (String, Long) -> Unit,
    onMarkUnfilled: () -> Unit,
    onCancel: () -> Unit,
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
            title = stringResource(R.string.g4_s23_title),
            onNavigateBack = onNavigateBack,
        )

        G4FeedbackBanner(state.feedback)

        val req = state.replacement
        if (req == null) {
            GlueckCard {
                Text(
                    text = stringResource(R.string.g4_common_not_found),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            val tone = when (req.status) {
                ReplacementStatus.OPEN -> GlueckBadgeTone.Warning
                ReplacementStatus.OFFER_RECEIVED -> GlueckBadgeTone.Info
                ReplacementStatus.REPLACED -> GlueckBadgeTone.Success
                ReplacementStatus.UNFILLED, ReplacementStatus.CANCELED -> GlueckBadgeTone.Danger
            }
            GlueckCard {
                Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.g4_s23_preview_title, req.revision),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f),
                        )
                        GlueckStatusBadge(
                            text = replacementStatusLabel(req.status),
                            tone = tone,
                            icon = Icons.Rounded.SwapHoriz,
                        )
                    }
                    Text(
                        text = stringResource(R.string.g4_s23_shift_info, req.shiftTimeLabel, req.originalHelperName),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        text = stringResource(R.string.g4_s23_reason, req.reason),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Text(
                        text = req.scopePreview,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = stringResource(R.string.g4_s23_pending_tasks, req.pendingTasksCount),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    if (req.confirmedReplacementName != null) {
                        Text(
                            text = stringResource(R.string.g4_s23_confirmed_by, req.confirmedReplacementName),
                            style = MaterialTheme.typography.titleSmall,
                            color = GlueckTheme.colors.success,
                        )
                    }
                }
            }

            Text(
                text = stringResource(R.string.g4_s23_candidates_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )

            req.candidates.forEach { cand ->
                val badgeText = when {
                    cand.hasOverlapConflict -> stringResource(R.string.g4_s23_candidate_overlap)
                    cand.offered -> stringResource(R.string.g4_s23_candidate_offered)
                    else -> stringResource(R.string.g4_s23_candidate_available)
                }
                val badgeTone = when {
                    cand.hasOverlapConflict -> GlueckBadgeTone.Danger
                    cand.offered -> GlueckBadgeTone.Success
                    else -> GlueckBadgeTone.Neutral
                }
                GlueckCard {
                    Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = cand.displayName,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f),
                            )
                            GlueckStatusBadge(text = badgeText, tone = badgeTone)
                        }
                        if (req.status != ReplacementStatus.REPLACED && req.status != ReplacementStatus.CANCELED) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                            ) {
                                GlueckButton(
                                    text = stringResource(R.string.g4_s23_btn_record_offer),
                                    onClick = { onRecordOffer(cand.candidateId) },
                                    variant = GlueckButtonVariant.Secondary,
                                    modifier = Modifier.weight(1f),
                                )
                                GlueckButton(
                                    text = stringResource(R.string.g4_s23_btn_confirm_replace),
                                    onClick = { onConfirmReplace(cand.candidateId, req.revision) },
                                    leadingIcon = Icons.Rounded.Check,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }

            if (req.status != ReplacementStatus.REPLACED && req.status != ReplacementStatus.CANCELED) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                ) {
                    GlueckButton(
                        text = stringResource(R.string.g4_s23_btn_mark_unfilled),
                        onClick = onMarkUnfilled,
                        variant = GlueckButtonVariant.Secondary,
                        modifier = Modifier.weight(1f),
                    )
                    GlueckButton(
                        text = stringResource(R.string.g4_s23_btn_cancel),
                        onClick = onCancel,
                        variant = GlueckButtonVariant.Danger,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        DisclaimerBanner()
    }
}

private fun previewS23State(): S23UiState = S23UiState(
    replacement = ShiftReplacementItem(
        requestId = "shift-req-01",
        shiftId = "shift-01",
        shiftTimeLabel = "2026-12-08 · 14:00 - 18:00",
        originalHelperName = "Cô Mai",
        reason = "Family emergency",
        scopePreview = "MEDICATION + CARE_TASKS_HANDOFF (14:00 - 18:00)",
        pendingTasksCount = 2,
        revision = 1L,
        status = ReplacementStatus.OFFER_RECEIVED,
        candidates = listOf(
            ReplacementCandidate("c-1", "Chị Hoa", hasOverlapConflict = false, offered = true),
            ReplacementCandidate("c-2", "Anh Tuấn", hasOverlapConflict = true),
        ),
    ),
)

@Preview(name = "S23 Light VI", showBackground = true)
@Composable
private fun PreviewS23Light() {
    GlueckTheme(darkTheme = false, easyMode = false) {
        S23ShiftReplacementContent(previewS23State(), {}, {}, { _, _ -> }, {}, {})
    }
}

@Preview(name = "S23 Light EN", locale = "en", showBackground = true)
@Composable
private fun PreviewS23LightEn() {
    GlueckTheme(darkTheme = false, easyMode = false) {
        S23ShiftReplacementContent(previewS23State(), {}, {}, { _, _ -> }, {}, {})
    }
}

@Preview(name = "S23 Dark EasyMode", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PreviewS23DarkEasy() {
    GlueckTheme(darkTheme = true, easyMode = true) {
        S23ShiftReplacementContent(previewS23State(), {}, {}, { _, _ -> }, {}, {})
    }
}
