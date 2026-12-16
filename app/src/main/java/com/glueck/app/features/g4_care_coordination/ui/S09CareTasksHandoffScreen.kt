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
import androidx.compose.material.icons.rounded.AddComment
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Send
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
import com.glueck.app.core.ui.GlueckTextField
import com.glueck.app.features.g4_care_coordination.data.CareHandoffItem
import com.glueck.app.features.g4_care_coordination.data.CareTaskItem
import com.glueck.app.features.g4_care_coordination.data.CareTaskStatus
import com.glueck.app.features.g4_care_coordination.data.HandoffAddendum
import com.glueck.app.features.g4_care_coordination.data.HandoffStatus

/**
 * S09 Care Tasks & Append-Only Handoffs screen (C09).
 * Sent handoffs are strictly immutable (append-only addendums, never edit/delete past lines).
 */
@Composable
fun S09CareTasksHandoffScreen(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: S09CareTasksHandoffViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    S09CareTasksHandoffContent(
        state = state,
        onNavigateBack = onNavigateBack,
        onAdvanceTask = viewModel::advanceTask,
        onNewHandoffChanged = viewModel::onNewHandoffSummaryChanged,
        onNewTaskTitleChanged = viewModel::onNewTaskTitleChanged,
        onNewTaskAssigneeChanged = viewModel::onNewTaskAssigneeChanged,
        onNewTaskTimeChanged = viewModel::onNewTaskTimeChanged,
        onCreateTask = viewModel::createTask,
        onSendHandoff = viewModel::sendNewHandoff,
        onAcknowledgeHandoff = viewModel::acknowledgeHandoff,
        onAddendumDraftChanged = viewModel::onAddendumDraftChanged,
        onAppendAddendum = viewModel::appendAddendum,
        modifier = modifier,
    )
}

@Composable
fun S09CareTasksHandoffContent(
    state: S09UiState,
    onNavigateBack: () -> Unit,
    onAdvanceTask: (String) -> Unit,
    onNewHandoffChanged: (String) -> Unit,
    onSendHandoff: () -> Unit,
    onAcknowledgeHandoff: (String) -> Unit,
    onAddendumDraftChanged: (String, String) -> Unit,
    onAppendAddendum: (String) -> Unit,
    onNewTaskTitleChanged: (String) -> Unit,
    onNewTaskAssigneeChanged: (String) -> Unit,
    onNewTaskTimeChanged: (String) -> Unit,
    onCreateTask: () -> Unit,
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
            title = stringResource(R.string.g4_s09_title),
            subtitle = stringResource(R.string.g4_s09_append_only_rule),
            onNavigateBack = onNavigateBack,
        )

        G4FeedbackBanner(state.feedback)

        GlueckCard {
            Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                Text(
                    text = stringResource(R.string.g4_s09_new_task_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                GlueckTextField(
                    value = state.newTaskTitle,
                    onValueChange = onNewTaskTitleChanged,
                    label = stringResource(R.string.g4_s09_task_title_label),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                ) {
                    GlueckTextField(
                        value = state.newTaskAssignee,
                        onValueChange = onNewTaskAssigneeChanged,
                        label = stringResource(R.string.g4_s09_task_assignee_label),
                        modifier = Modifier.weight(1f),
                    )
                    GlueckTextField(
                        value = state.newTaskTime,
                        onValueChange = onNewTaskTimeChanged,
                        label = stringResource(R.string.g4_s09_task_time_label),
                        modifier = Modifier.weight(0.65f),
                    )
                }
                GlueckButton(
                    text = stringResource(R.string.g4_s09_btn_create_task),
                    onClick = onCreateTask,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        // Care Tasks Section
        Text(
            text = stringResource(R.string.g4_s09_tasks_section, state.tasks.size),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground,
        )
        state.tasks.forEach { task ->
            val tone = when (task.status) {
                CareTaskStatus.PENDING -> GlueckBadgeTone.Warning
                CareTaskStatus.CLAIMED -> GlueckBadgeTone.Info
                CareTaskStatus.IN_PROGRESS -> GlueckBadgeTone.Info
                CareTaskStatus.DONE -> GlueckBadgeTone.Success
            }
            GlueckCard {
                Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = task.title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f),
                        )
                        GlueckStatusBadge(text = careTaskStatusLabel(task.status), tone = tone)
                    }
                    Text(
                        text = stringResource(
                            R.string.g4_s09_task_meta,
                            task.scheduledTimeLabel,
                            task.assigneeName,
                            task.sourceLabel,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (task.status != CareTaskStatus.DONE) {
                        val actionLabel = when (task.status) {
                            CareTaskStatus.PENDING -> stringResource(R.string.g4_s09_btn_claim)
                            CareTaskStatus.CLAIMED -> stringResource(R.string.g4_s09_btn_start)
                            CareTaskStatus.IN_PROGRESS -> stringResource(R.string.g4_s09_btn_complete)
                            CareTaskStatus.DONE -> ""
                        }
                        GlueckButton(
                            text = actionLabel,
                            onClick = { onAdvanceTask(task.taskId) },
                            variant = GlueckButtonVariant.Secondary,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }

        // Handoffs Section (Append-Only)
        Text(
            text = stringResource(R.string.g4_s09_handoff_section),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground,
        )
        GlueckCard {
            Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                GlueckTextField(
                    value = state.newHandoffSummary,
                    onValueChange = onNewHandoffChanged,
                    label = stringResource(R.string.g4_s09_new_handoff_label),
                    singleLine = false,
                )
                GlueckButton(
                    text = stringResource(R.string.g4_s09_btn_send_handoff),
                    onClick = onSendHandoff,
                    leadingIcon = Icons.Rounded.Send,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        state.handoffs.forEach { handoff ->
            val draft = state.addendumDrafts[handoff.handoffId].orEmpty()
            GlueckCard {
                Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(
                                R.string.g4_s09_handoff_source,
                                handoff.sourceReference,
                                handoff.authorName,
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        GlueckStatusBadge(
                            text = handoffStatusLabel(handoff.status),
                            tone = if (handoff.status == HandoffStatus.ACKNOWLEDGED) {
                                GlueckBadgeTone.Success
                            } else {
                                GlueckBadgeTone.Warning
                            },
                        )
                    }

                    // Immutable original handoff summary (no edit/delete UI provided)
                    Text(
                        text = handoff.summary,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )

                    if (handoff.acknowledgedBy != null) {
                        Text(
                            text = stringResource(R.string.g4_s09_handoff_ack_by, handoff.acknowledgedBy),
                            style = MaterialTheme.typography.bodySmall,
                            color = GlueckTheme.colors.success,
                        )
                    } else {
                        GlueckButton(
                            text = stringResource(R.string.g4_s09_btn_ack),
                            onClick = { onAcknowledgeHandoff(handoff.handoffId) },
                            leadingIcon = Icons.Rounded.Check,
                            variant = GlueckButtonVariant.Primary,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    Text(
                        text = stringResource(R.string.g4_s09_addendums_title, handoff.addendums.size),
                        style = MaterialTheme.typography.labelLarge,
                    )
                    handoff.addendums.forEach { addendum ->
                        Text(
                            text = "[${addendum.createdAtLabel} · ${addendum.authorName}] ${addendum.note}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    GlueckTextField(
                        value = draft,
                        onValueChange = { onAddendumDraftChanged(handoff.handoffId, it) },
                        label = stringResource(R.string.g4_s09_addendum_label),
                        singleLine = false,
                    )
                    GlueckButton(
                        text = stringResource(R.string.g4_s09_btn_append),
                        onClick = { onAppendAddendum(handoff.handoffId) },
                        leadingIcon = Icons.Rounded.AddComment,
                        variant = GlueckButtonVariant.Secondary,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        DisclaimerBanner()
    }
}

private fun previewS09State(): S09UiState = S09UiState(
    tasks = listOf(
        CareTaskItem("t-1", "p-1", "Morning BP check", "Chị Lan", "08:00", "C09", CareTaskStatus.CLAIMED),
    ),
    handoffs = listOf(
        CareHandoffItem(
            handoffId = "h-1",
            profileId = "p-1",
            authorName = "Chị Lan",
            summary = "BP 126/80 mmHg, morning medication verified via C04.",
            sourceReference = "C07 · C04",
            status = HandoffStatus.SENT,
            addendums = listOf(HandoffAddendum("a-1", "Chị Lan", "Breakfast finished.", "09:15")),
        ),
    ),
)

@Preview(name = "S09 Light VI", showBackground = true)
@Composable
private fun PreviewS09Light() {
    GlueckTheme(darkTheme = false, easyMode = false) {
        S09CareTasksHandoffContent(previewS09State(),
            {},
            {},
            {},
            {},
            {},
            { _, _ -> },
            {},
            onNewTaskTitleChanged = {},
            onNewTaskAssigneeChanged = {},
            onNewTaskTimeChanged = {},
            onCreateTask = {},
        )
    }
}

@Preview(name = "S09 Light EN", locale = "en", showBackground = true)
@Composable
private fun PreviewS09LightEn() {
    GlueckTheme(darkTheme = false, easyMode = false) {
        S09CareTasksHandoffContent(previewS09State(),
            {},
            {},
            {},
            {},
            {},
            { _, _ -> },
            {},
            onNewTaskTitleChanged = {},
            onNewTaskAssigneeChanged = {},
            onNewTaskTimeChanged = {},
            onCreateTask = {},
            )
    }
}

@Preview(name = "S09 Dark EasyMode", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PreviewS09DarkEasy() {
    GlueckTheme(darkTheme = true, easyMode = true) {
        S09CareTasksHandoffContent(previewS09State(),
            {},
            {},
            {},
            {},
            {},
            { _, _ -> },
            {},
            onNewTaskTitleChanged = {},
            onNewTaskAssigneeChanged = {},
            onNewTaskTimeChanged = {},
            onCreateTask = {},
            )
    }
}
