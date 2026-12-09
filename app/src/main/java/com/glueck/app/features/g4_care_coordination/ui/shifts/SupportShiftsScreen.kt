package com.glueck.app.features.g4_care_coordination.ui.shifts

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.glueck.app.R
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.navigation.GlueckScreen
import com.glueck.app.core.ui.GlueckBadgeTone
import com.glueck.app.core.ui.GlueckButton
import com.glueck.app.core.ui.GlueckButtonVariant
import com.glueck.app.core.ui.GlueckStatusBadge
import com.glueck.app.core.ui.GlueckTextField
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker
import com.glueck.app.features.g4_care_coordination.model.EngagementStatus
import com.glueck.app.features.g4_care_coordination.model.ShiftStatus
import com.glueck.app.features.g4_care_coordination.model.SupportEngagement
import com.glueck.app.features.g4_care_coordination.model.SupportShift
import com.glueck.app.features.g4_care_coordination.ui.common.G4ActionRow
import com.glueck.app.features.g4_care_coordination.ui.common.G4BodyText
import com.glueck.app.features.g4_care_coordination.ui.common.G4CardColumn
import com.glueck.app.features.g4_care_coordination.ui.common.G4ChoiceChip
import com.glueck.app.features.g4_care_coordination.ui.common.G4HeroCard
import com.glueck.app.features.g4_care_coordination.ui.common.G4Notice
import com.glueck.app.features.g4_care_coordination.ui.common.G4Screen
import com.glueck.app.features.g4_care_coordination.ui.common.G4SectionTitle
import com.glueck.app.features.g4_care_coordination.ui.common.G4SectionTitleText
import com.glueck.app.features.g4_care_coordination.ui.common.G4StateHost
import com.glueck.app.features.g4_care_coordination.ui.common.g4AccountLabel
import com.glueck.app.features.g4_care_coordination.ui.common.g4ShiftStatusRes

@Composable
fun SupportShiftsRoute(
    onBack: () -> Unit,
    onOpenReplacement: (String) -> Unit,
    viewModel: SupportShiftsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val form by viewModel.form.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()

    SupportShiftsScreen(
        state = state,
        form = form,
        messageRes = message,
        onBack = onBack,
        onRetry = viewModel::retry,
        onUpdateStatus = viewModel::updateEngagementStatus,
        onUpdateForm = viewModel::updateForm,
        onAddShift = viewModel::addShift,
        onOpenReplacement = onOpenReplacement,
    )
}

@Composable
fun SupportShiftsScreen(
    state: UiState<SupportEngagement>,
    form: AddShiftFormState,
    messageRes: Int?,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onUpdateStatus: (EngagementStatus) -> Unit,
    onUpdateForm: (String, ShiftSlotOption) -> Unit,
    onAddShift: () -> Unit,
    onOpenReplacement: (String) -> Unit,
) {
    G4Screen(titleRes = GlueckScreen.S10SupportShifts.titleRes, onBack = onBack) {
        G4Notice(messageRes)

        G4StateHost(state = state, onRetry = onRetry, emptyRes = R.string.g4_s10_empty) { engagement ->
            val (statusRes, tone, icon) = when (engagement.status) {
                EngagementStatus.PROPOSED -> Triple(R.string.g4_s10_status_proposed, GlueckBadgeTone.Info, Icons.Rounded.Schedule)
                EngagementStatus.ACTIVE -> Triple(R.string.g4_s10_status_active, GlueckBadgeTone.Success, Icons.Rounded.CheckCircle)
                EngagementStatus.PAUSED -> Triple(R.string.g4_s10_status_paused, GlueckBadgeTone.Warning, Icons.Rounded.Pause)
                EngagementStatus.CLOSED -> Triple(R.string.g4_s10_status_closed, GlueckBadgeTone.Danger, Icons.Rounded.Block)
            }

            G4HeroCard {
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
                        Icon(imageVector = Icons.Rounded.CalendarMonth, contentDescription = null)
                        Text(
                            text = stringResource(R.string.g4_s10_engagement_header, engagement.proposalVersion),
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                    GlueckStatusBadge(text = stringResource(statusRes), tone = tone, icon = icon)
                }

                Text(
                    text = stringResource(R.string.g4_s10_helper_label, engagement.helperName),
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    text = engagement.notes,
                    style = MaterialTheme.typography.bodyMedium,
                )

                if (engagement.status != EngagementStatus.CLOSED) {
                    G4ActionRow {
                        if (engagement.status != EngagementStatus.ACTIVE) {
                            GlueckButton(
                                text = stringResource(R.string.g4_s10_activate),
                                onClick = { onUpdateStatus(EngagementStatus.ACTIVE) },
                                leadingIcon = Icons.Rounded.PlayArrow,
                            )
                        }
                        if (engagement.status == EngagementStatus.ACTIVE) {
                            GlueckButton(
                                text = stringResource(R.string.g4_s10_pause),
                                onClick = { onUpdateStatus(EngagementStatus.PAUSED) },
                                variant = GlueckButtonVariant.Secondary,
                                leadingIcon = Icons.Rounded.Pause,
                            )
                        }
                        GlueckButton(
                            text = stringResource(R.string.g4_s10_close),
                            onClick = { onUpdateStatus(EngagementStatus.CLOSED) },
                            variant = GlueckButtonVariant.Danger,
                            leadingIcon = Icons.Rounded.Block,
                        )
                    }
                }
            }

            G4SectionTitleText(stringResource(R.string.g4_s10_shifts_section, engagement.shifts.size))
            G4CardColumn {
                engagement.shifts.forEachIndexed { index, shift ->
                    if (index > 0) HorizontalDivider()
                    ShiftRow(
                        shift = shift,
                        onRequestReplacement = { onOpenReplacement("shift-req-01") },
                    )
                }
            }

            if (engagement.status != EngagementStatus.CLOSED) {
                G4CardColumn {
                    G4SectionTitle(R.string.g4_s10_add_shift_section)
                    GlueckTextField(
                        value = form.title,
                        onValueChange = { onUpdateForm(it, form.slot) },
                        label = stringResource(R.string.g4_s10_shift_title_label),
                        enabled = !form.saving,
                    )
                    G4BodyText(stringResource(R.string.g4_s10_shift_slot_label), muted = true)
                    G4ActionRow {
                        G4ChoiceChip(
                            label = stringResource(R.string.g4_s10_slot_evening),
                            selected = form.slot == ShiftSlotOption.EVENING_VALID,
                            onClick = { onUpdateForm(form.title, ShiftSlotOption.EVENING_VALID) },
                        )
                        G4ChoiceChip(
                            label = stringResource(R.string.g4_s10_slot_morning),
                            selected = form.slot == ShiftSlotOption.MORNING_OVERLAP,
                            onClick = { onUpdateForm(form.title, ShiftSlotOption.MORNING_OVERLAP) },
                        )
                    }
                    GlueckButton(
                        text = stringResource(R.string.g4_s10_add_shift),
                        onClick = onAddShift,
                        enabled = form.title.isNotBlank(),
                        loading = form.saving,
                        leadingIcon = Icons.Rounded.Add,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Composable
private fun ShiftRow(
    shift: SupportShift,
    onRequestReplacement: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(GlueckTheme.spacing.xs)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = shift.title,
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f),
            )
            GlueckStatusBadge(
                text = stringResource(g4ShiftStatusRes(shift.status)),
                tone = GlueckBadgeTone.Info,
            )
        }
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
            G4BodyText(
                "${shift.startLabel} - ${shift.endLabel} - ${g4AccountLabel(shift.assignedToAccountId)}",
                muted = true,
            )
        }
        GlueckButton(
            text = stringResource(R.string.screen_s23_title),
            onClick = onRequestReplacement,
            variant = GlueckButtonVariant.Secondary,
            leadingIcon = Icons.Rounded.SwapHoriz,
        )
    }
}

@Preview(showBackground = true)
@Preview(showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun SupportShiftsScreenPreview() {
    GlueckTheme {
        SupportShiftsScreen(
            state = UiState.Success(
                SupportEngagement(
                    engagementId = "eng-01",
                    householdId = "household-01",
                    profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
                    helperId = FakeAccessChecker.ACTOR_EXTERNAL_HELPER,
                    helperName = "Cô Nguyễn Thị Lan",
                    proposalVersion = 1,
                    status = EngagementStatus.ACTIVE,
                    notes = "Hỗ trợ ca sáng & nhắc thuốc.",
                    shifts = listOf(
                        SupportShift(
                            shiftId = "s1",
                            engagementId = "eng-01",
                            title = "Ca sáng - Hỗ trợ sinh hoạt",
                            startEpochMillis = 0L,
                            endEpochMillis = 10_000L,
                            startLabel = "08:00",
                            endLabel = "12:00",
                            assignedToAccountId = FakeAccessChecker.ACTOR_EXTERNAL_HELPER,
                            status = ShiftStatus.SCHEDULED,
                        ),
                    ),
                ),
            ),
            form = AddShiftFormState(),
            messageRes = null,
            onBack = {},
            onRetry = {},
            onUpdateStatus = {},
            onUpdateForm = { _, _ -> },
            onAddShift = {},
            onOpenReplacement = {},
        )
    }
}
