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
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EditNote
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
import com.glueck.app.core.ui.GlueckTextField
import com.glueck.app.features.g4_care_coordination.data.EngagementStatus
import com.glueck.app.features.g4_care_coordination.data.ShiftStatus
import com.glueck.app.features.g4_care_coordination.data.SupportEngagementItem
import com.glueck.app.features.g4_care_coordination.data.SupportShiftItem

/**
 * S10 Support Engagements & Shift Allocation screen (C10).
 * Supports versioned proposals, shift overlap rejection, and engagement closure.
 */
@Composable
fun S10SupportShiftsScreen(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: S10SupportShiftsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    S10SupportShiftsContent(
        state = state,
        onNavigateBack = onNavigateBack,
        onCounterChanged = viewModel::onCounterProposalChanged,
        onAcceptProposal = viewModel::acceptProposal,
        onSubmitCounter = viewModel::submitCounterProposal,
        onCloseEngagement = viewModel::closeEngagement,
        onClaimShift = viewModel::claimShift,
        modifier = modifier,
    )
}

@Composable
fun S10SupportShiftsContent(
    state: S10UiState,
    onNavigateBack: () -> Unit,
    onCounterChanged: (String) -> Unit,
    onAcceptProposal: (Long) -> Unit,
    onSubmitCounter: () -> Unit,
    onCloseEngagement: () -> Unit,
    onClaimShift: (String) -> Unit,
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
            title = stringResource(R.string.g4_s10_title),
            onNavigateBack = onNavigateBack,
        )

        G4FeedbackBanner(state.feedback)

        val eng = state.engagement
        if (eng == null) {
            GlueckCard {
                Text(
                    text = stringResource(R.string.g4_common_not_found),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            val tone = when (eng.status) {
                EngagementStatus.PROPOSED -> GlueckBadgeTone.Warning
                EngagementStatus.AGREED, EngagementStatus.ACTIVE -> GlueckBadgeTone.Success
                EngagementStatus.CLOSED -> GlueckBadgeTone.Danger
            }
            GlueckCard {
                Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = eng.helperName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f),
                        )
                        GlueckStatusBadge(text = engagementStatusLabel(eng.status), tone = tone)
                    }
                    Text(
                        text = stringResource(R.string.g4_s10_proposal_rev, eng.proposalRevision, eng.periodLabel),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = eng.scopeSummary,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    if (eng.status != EngagementStatus.CLOSED) {
                        GlueckButton(
                            text = stringResource(R.string.g4_s10_btn_accept_proposal),
                            onClick = { onAcceptProposal(eng.proposalRevision) },
                            leadingIcon = Icons.Rounded.Check,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        GlueckTextField(
                            value = state.counterProposalInput,
                            onValueChange = onCounterChanged,
                            label = stringResource(R.string.g4_s10_counter_label),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                        ) {
                            GlueckButton(
                                text = stringResource(R.string.g4_s10_btn_counter),
                                onClick = onSubmitCounter,
                                variant = GlueckButtonVariant.Secondary,
                                leadingIcon = Icons.Rounded.EditNote,
                                modifier = Modifier.weight(1f),
                            )
                            GlueckButton(
                                text = stringResource(R.string.g4_s10_btn_close),
                                onClick = onCloseEngagement,
                                variant = GlueckButtonVariant.Danger,
                                leadingIcon = Icons.Rounded.Close,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }

        Text(
            text = stringResource(R.string.g4_s10_shifts_section, state.shifts.size),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )

        state.shifts.forEach { shift ->
            val tone = when (shift.status) {
                ShiftStatus.OPEN -> GlueckBadgeTone.Warning
                ShiftStatus.CLAIMED -> GlueckBadgeTone.Success
                ShiftStatus.CANCELED -> GlueckBadgeTone.Danger
            }
            GlueckCard {
                Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "${shift.dayLabel} · ${shift.timeWindowLabel()}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f),
                        )
                        GlueckStatusBadge(text = shiftStatusLabel(shift.status), tone = tone)
                    }
                    Text(
                        text = if (shift.assignedHelperName != null) {
                            stringResource(R.string.g4_s10_shift_assignee, shift.assignedHelperName)
                        } else {
                            stringResource(R.string.g4_s10_shift_unassigned)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (shift.status == ShiftStatus.OPEN) {
                        GlueckButton(
                            text = stringResource(R.string.g4_s10_btn_claim_shift),
                            onClick = { onClaimShift(shift.shiftId) },
                            variant = GlueckButtonVariant.Secondary,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }

        DisclaimerBanner()
    }
}

private fun previewS10State(): S10UiState = S10UiState(
    engagement = SupportEngagementItem(
        engagementId = "engagement-01",
        helperName = "Cô Mai",
        scopeSummary = "MEDICATION (READ, CONFIRM_INTAKE) · CARE_TASKS_HANDOFF",
        periodLabel = "08/12 - 15/12/2026",
        proposalRevision = 2L,
        status = EngagementStatus.PROPOSED,
    ),
    shifts = listOf(
        SupportShiftItem("s-1", "engagement-01", "2026-12-08", 14, 18, "Cô Mai", ShiftStatus.CLAIMED),
        SupportShiftItem("s-2", "engagement-01", "2026-12-08", 16, 20, null, ShiftStatus.OPEN),
    ),
)

@Preview(name = "S10 Light VI", showBackground = true)
@Composable
private fun PreviewS10Light() {
    GlueckTheme(darkTheme = false, easyMode = false) {
        S10SupportShiftsContent(previewS10State(), {}, {}, {}, {}, {}, {})
    }
}

@Preview(name = "S10 Light EN", locale = "en", showBackground = true)
@Composable
private fun PreviewS10LightEn() {
    GlueckTheme(darkTheme = false, easyMode = false) {
        S10SupportShiftsContent(previewS10State(), {}, {}, {}, {}, {}, {})
    }
}

@Preview(name = "S10 Dark EasyMode", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PreviewS10DarkEasy() {
    GlueckTheme(darkTheme = true, easyMode = true) {
        S10SupportShiftsContent(previewS10State(), {}, {}, {}, {}, {}, {})
    }
}
