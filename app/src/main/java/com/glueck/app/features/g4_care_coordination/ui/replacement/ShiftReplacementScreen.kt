package com.glueck.app.features.g4_care_coordination.ui.replacement

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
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
import com.glueck.app.features.g4_care_coordination.model.ReplacementStatus
import com.glueck.app.features.g4_care_coordination.model.ShiftReplacementRequest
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

@Composable
fun ShiftReplacementRoute(
    onBack: () -> Unit,
    viewModel: ShiftReplacementViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val form by viewModel.form.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()

    ShiftReplacementScreen(
        state = state,
        form = form,
        messageRes = message,
        onBack = onBack,
        onRetry = viewModel::retry,
        onUpdateReason = viewModel::updateReason,
        onUpdateCandidate = viewModel::updateCandidate,
        onSubmit = viewModel::submitReplacementRequest,
        onRespond = viewModel::respond,
        onCancel = viewModel::cancel,
    )
}

@Composable
fun ShiftReplacementScreen(
    state: UiState<List<ShiftReplacementRequest>>,
    form: ReplacementFormState,
    messageRes: Int?,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onUpdateReason: (String) -> Unit,
    onUpdateCandidate: (String) -> Unit,
    onSubmit: () -> Unit,
    onRespond: (String, Boolean) -> Unit,
    onCancel: (String) -> Unit,
) {
    G4Screen(titleRes = GlueckScreen.S23ShiftReplacement.titleRes, onBack = onBack) {
        G4Notice(messageRes)

        G4StateHost(state = state, onRetry = onRetry, emptyRes = R.string.g4_s23_empty) { requests ->
            val featured = requests.firstOrNull {
                it.status == ReplacementStatus.OPEN || it.status == ReplacementStatus.PENDING_CONFIRMATION
            }
            if (featured != null) {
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
                            Icon(imageVector = Icons.Rounded.SwapHoriz, contentDescription = null)
                            Text(
                                text = "${featured.shiftTitle} - ${featured.shiftTimeLabel}",
                                style = MaterialTheme.typography.titleMedium,
                            )
                        }
                        GlueckStatusBadge(
                            text = stringResource(
                                if (featured.status == ReplacementStatus.OPEN) R.string.g4_s23_status_open
                                else R.string.g4_s23_status_pending,
                            ),
                            tone = GlueckBadgeTone.Warning,
                            icon = Icons.Rounded.Schedule,
                        )
                    }
                    Text(text = featured.reason, style = MaterialTheme.typography.bodyMedium)
                    Text(
                        text = stringResource(R.string.g4_s23_candidate_label, g4AccountLabel(featured.candidateHelperId)),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    G4ActionRow {
                        GlueckButton(
                            text = stringResource(R.string.g4_s23_accept),
                            onClick = { onRespond(featured.requestId, true) },
                            leadingIcon = Icons.Rounded.Check,
                        )
                        GlueckButton(
                            text = stringResource(R.string.g4_s23_decline),
                            onClick = { onRespond(featured.requestId, false) },
                            variant = GlueckButtonVariant.Secondary,
                            leadingIcon = Icons.Rounded.Close,
                        )
                        GlueckButton(
                            text = stringResource(R.string.g4_s23_cancel),
                            onClick = { onCancel(featured.requestId) },
                            variant = GlueckButtonVariant.Danger,
                            leadingIcon = Icons.Rounded.Block,
                        )
                    }
                }
            }

            G4CardColumn {
                G4SectionTitle(R.string.g4_s23_create_section)
                G4ActionRow {
                    listOf(
                        FakeAccessChecker.ACTOR_FAMILY_CAREGIVER,
                        FakeAccessChecker.ACTOR_OWNER,
                    ).forEach { candidateId ->
                        G4ChoiceChip(
                            label = g4AccountLabel(candidateId),
                            selected = form.candidateHelperId == candidateId,
                            onClick = { onUpdateCandidate(candidateId) },
                        )
                    }
                }
                GlueckTextField(
                    value = form.reason,
                    onValueChange = onUpdateReason,
                    label = stringResource(R.string.g4_s23_reason_label),
                    singleLine = false,
                    enabled = !form.submitting,
                )
                GlueckButton(
                    text = stringResource(R.string.g4_s23_create_action),
                    onClick = onSubmit,
                    enabled = form.reason.isNotBlank(),
                    loading = form.submitting,
                    leadingIcon = Icons.Rounded.Add,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            val remaining = if (featured != null) requests.filterNot { it.requestId == featured.requestId } else requests
            if (remaining.isNotEmpty()) {
                G4SectionTitleText(stringResource(R.string.g4_s23_requests_section, remaining.size))
                remaining.forEach { request ->
                    ReplacementRequestCard(
                        request = request,
                        onAccept = { onRespond(request.requestId, true) },
                        onDecline = { onRespond(request.requestId, false) },
                        onCancel = { onCancel(request.requestId) },
                    )
                }
            }
        }
    }
}

@Composable
private fun ReplacementRequestCard(
    request: ShiftReplacementRequest,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
    onCancel: () -> Unit,
) {
    val (statusRes, tone, icon) = when (request.status) {
        ReplacementStatus.OPEN -> Triple(R.string.g4_s23_status_open, GlueckBadgeTone.Info, Icons.Rounded.Schedule)
        ReplacementStatus.PENDING_CONFIRMATION -> Triple(R.string.g4_s23_status_pending, GlueckBadgeTone.Warning, Icons.Rounded.Schedule)
        ReplacementStatus.ACCEPTED -> Triple(R.string.g4_s23_status_accepted, GlueckBadgeTone.Success, Icons.Rounded.CheckCircle)
        ReplacementStatus.DECLINED -> Triple(R.string.g4_s23_status_declined, GlueckBadgeTone.Danger, Icons.Rounded.Close)
        ReplacementStatus.CANCELLED -> Triple(R.string.g4_s23_status_cancelled, GlueckBadgeTone.Neutral, Icons.Rounded.Block)
    }

    G4CardColumn {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "${request.shiftTitle} - ${request.shiftTimeLabel}",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f),
            )
            GlueckStatusBadge(text = stringResource(statusRes), tone = tone, icon = icon)
        }
        G4BodyText(request.reason)
        G4BodyText(
            stringResource(R.string.g4_s23_candidate_label, g4AccountLabel(request.candidateHelperId)),
            muted = true,
        )

        val isPending = request.status == ReplacementStatus.OPEN ||
            request.status == ReplacementStatus.PENDING_CONFIRMATION
        if (isPending) {
            G4ActionRow {
                GlueckButton(
                    text = stringResource(R.string.g4_s23_accept),
                    onClick = onAccept,
                    leadingIcon = Icons.Rounded.Check,
                )
                GlueckButton(
                    text = stringResource(R.string.g4_s23_decline),
                    onClick = onDecline,
                    variant = GlueckButtonVariant.Secondary,
                    leadingIcon = Icons.Rounded.Close,
                )
                GlueckButton(
                    text = stringResource(R.string.g4_s23_cancel),
                    onClick = onCancel,
                    variant = GlueckButtonVariant.Danger,
                    leadingIcon = Icons.Rounded.Block,
                )
            }
        }
    }
}

@Preview(showBackground = true)
@Preview(showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ShiftReplacementScreenPreview() {
    GlueckTheme {
        ShiftReplacementScreen(
            state = UiState.Success(
                listOf(
                    ShiftReplacementRequest(
                        requestId = "shift-req-01",
                        engagementId = "eng-01",
                        shiftId = "shift-01",
                        shiftTitle = "Ca sáng - Hỗ trợ sinh hoạt",
                        shiftTimeLabel = "08:00 - 12:00",
                        requestedBy = FakeAccessChecker.ACTOR_EXTERNAL_HELPER,
                        candidateHelperId = FakeAccessChecker.ACTOR_FAMILY_CAREGIVER,
                        reason = "Bận việc gia đình buổi sáng thứ Bảy",
                        status = ReplacementStatus.PENDING_CONFIRMATION,
                        updatedAtEpochMillis = 0L,
                    ),
                ),
            ),
            form = ReplacementFormState(),
            messageRes = null,
            onBack = {},
            onRetry = {},
            onUpdateReason = {},
            onUpdateCandidate = {},
            onSubmit = {},
            onRespond = { _, _ -> },
            onCancel = {},
        )
    }
}
