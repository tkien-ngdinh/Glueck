package com.glueck.app.features.g4_care_coordination.ui.care

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Schedule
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
import com.glueck.app.features.g4_care_coordination.model.CarePlanSnapshot
import com.glueck.app.features.g4_care_coordination.model.CareTaskItem
import com.glueck.app.features.g4_care_coordination.model.CareTaskStatus
import com.glueck.app.features.g4_care_coordination.model.HandoffEntry
import com.glueck.app.features.g4_care_coordination.ui.common.G4BodyText
import com.glueck.app.features.g4_care_coordination.ui.common.G4CardColumn
import com.glueck.app.features.g4_care_coordination.ui.common.G4HeroCard
import com.glueck.app.features.g4_care_coordination.ui.common.G4Notice
import com.glueck.app.features.g4_care_coordination.ui.common.G4Screen
import com.glueck.app.features.g4_care_coordination.ui.common.G4SectionTitle
import com.glueck.app.features.g4_care_coordination.ui.common.G4SectionTitleText
import com.glueck.app.features.g4_care_coordination.ui.common.G4StateHost
import com.glueck.app.features.g4_care_coordination.ui.common.g4AccountLabel
import com.glueck.app.features.g4_care_coordination.ui.common.g4FormatTime

@Composable
fun CareTasksHandoffRoute(
    onBack: () -> Unit,
    viewModel: CareTasksHandoffViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val taskForm by viewModel.taskForm.collectAsStateWithLifecycle()
    val handoffForm by viewModel.handoffForm.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()

    CareTasksHandoffScreen(
        state = state,
        taskForm = taskForm,
        handoffForm = handoffForm,
        messageRes = message,
        onBack = onBack,
        onRetry = viewModel::retry,
        onCycleTaskStatus = viewModel::cycleTaskStatus,
        onUpdateTaskForm = viewModel::updateTaskForm,
        onAddTask = viewModel::addTask,
        onUpdateHandoffForm = viewModel::updateHandoffForm,
        onAppendHandoff = viewModel::appendHandoff,
    )
}

@Composable
fun CareTasksHandoffScreen(
    state: UiState<CarePlanSnapshot>,
    taskForm: CareTaskFormState,
    handoffForm: HandoffFormState,
    messageRes: Int?,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onCycleTaskStatus: (String) -> Unit,
    onUpdateTaskForm: (String, String) -> Unit,
    onAddTask: () -> Unit,
    onUpdateHandoffForm: (String, String) -> Unit,
    onAppendHandoff: () -> Unit,
) {
    G4Screen(titleRes = GlueckScreen.S09CareTasksHandoff.titleRes, onBack = onBack) {
        G4Notice(messageRes)

        G4StateHost(state = state, onRetry = onRetry, emptyRes = R.string.g4_s09_empty) { snapshot ->
            val doneCount = snapshot.tasks.count { it.status == CareTaskStatus.DONE }
            G4HeroCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(GlueckTheme.spacing.sm),
                    ) {
                        Icon(imageVector = Icons.Rounded.Checklist, contentDescription = null)
                        Text(
                            text = stringResource(R.string.g4_s09_tasks_section, snapshot.tasks.size),
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                    GlueckStatusBadge(
                        text = "$doneCount/${snapshot.tasks.size}",
                        tone = if (doneCount == snapshot.tasks.size) GlueckBadgeTone.Success else GlueckBadgeTone.Info,
                        icon = Icons.Rounded.CheckCircle,
                    )
                }
                Text(
                    text = stringResource(R.string.g4_s09_handoff_notice),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }

            G4SectionTitleText(stringResource(R.string.g4_s09_tasks_section, snapshot.tasks.size))
            G4CardColumn {
                snapshot.tasks.forEachIndexed { index, task ->
                    if (index > 0) HorizontalDivider()
                    CareTaskRow(
                        task = task,
                        canWrite = snapshot.canWrite,
                        onCycleStatus = { onCycleTaskStatus(task.taskId) },
                    )
                }
            }

            if (snapshot.canWrite) {
                G4CardColumn {
                    GlueckTextField(
                        value = taskForm.title,
                        onValueChange = { onUpdateTaskForm(it, taskForm.dueAtLabel) },
                        label = stringResource(R.string.g4_s09_task_title_label),
                        enabled = !taskForm.saving,
                    )
                    GlueckTextField(
                        value = taskForm.dueAtLabel,
                        onValueChange = { onUpdateTaskForm(taskForm.title, it) },
                        label = stringResource(R.string.g4_s09_task_due_label),
                        enabled = !taskForm.saving,
                    )
                    GlueckButton(
                        text = stringResource(R.string.g4_s09_add_task),
                        onClick = onAddTask,
                        enabled = taskForm.title.isNotBlank(),
                        loading = taskForm.saving,
                        leadingIcon = Icons.Rounded.Add,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(GlueckTheme.spacing.sm),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
                G4SectionTitle(R.string.g4_s09_handoff_section)
            }

            G4CardColumn {
                snapshot.handoffs.forEachIndexed { index, entry ->
                    if (index > 0) HorizontalDivider()
                    HandoffEntryRow(entry)
                }
            }

            if (snapshot.canWrite) {
                G4CardColumn {
                    GlueckTextField(
                        value = handoffForm.sourceLabel,
                        onValueChange = { onUpdateHandoffForm(handoffForm.summary, it) },
                        label = stringResource(R.string.g4_s09_handoff_source_label),
                        enabled = !handoffForm.saving,
                    )
                    GlueckTextField(
                        value = handoffForm.summary,
                        onValueChange = { onUpdateHandoffForm(it, handoffForm.sourceLabel) },
                        label = stringResource(R.string.g4_s09_handoff_input_label),
                        singleLine = false,
                        enabled = !handoffForm.saving,
                    )
                    GlueckButton(
                        text = stringResource(R.string.g4_s09_append_handoff),
                        onClick = onAppendHandoff,
                        enabled = handoffForm.summary.isNotBlank(),
                        loading = handoffForm.saving,
                        leadingIcon = Icons.Rounded.History,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Composable
private fun CareTaskRow(
    task: CareTaskItem,
    canWrite: Boolean,
    onCycleStatus: () -> Unit,
) {
    val (statusRes, tone) = when (task.status) {
        CareTaskStatus.TODO -> R.string.g4_s09_task_todo to GlueckBadgeTone.Neutral
        CareTaskStatus.IN_PROGRESS -> R.string.g4_s09_task_in_progress to GlueckBadgeTone.Warning
        CareTaskStatus.DONE -> R.string.g4_s09_task_done to GlueckBadgeTone.Success
    }
    Column(verticalArrangement = Arrangement.spacedBy(GlueckTheme.spacing.xs)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = task.title,
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f),
            )
            GlueckStatusBadge(text = stringResource(statusRes), tone = tone)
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
            G4BodyText("${g4AccountLabel(task.assigneeId)} - ${task.dueAtLabel}", muted = true)
        }
        if (canWrite) {
            GlueckButton(
                text = stringResource(R.string.g4_s09_cycle_status),
                onClick = onCycleStatus,
                variant = GlueckButtonVariant.Secondary,
            )
        }
    }
}

@Composable
private fun HandoffEntryRow(entry: HandoffEntry) {
    Column(verticalArrangement = Arrangement.spacedBy(GlueckTheme.spacing.xs)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GlueckStatusBadge(text = entry.sourceLabel, tone = GlueckBadgeTone.Info)
            G4BodyText(g4FormatTime(entry.createdAtEpochMillis), muted = true)
        }
        G4BodyText(entry.summary)
        G4BodyText(g4AccountLabel(entry.authorId), muted = true)
    }
}

@Preview(showBackground = true)
@Preview(showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun CareTasksHandoffScreenPreview() {
    GlueckTheme {
        CareTasksHandoffScreen(
            state = UiState.Success(
                CarePlanSnapshot(
                    profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
                    canWrite = true,
                    tasks = listOf(
                        CareTaskItem(
                            taskId = "t1",
                            profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
                            title = "Đo huyết áp buổi chiều",
                            assigneeId = FakeAccessChecker.ACTOR_FAMILY_CAREGIVER,
                            dueAtLabel = "17:00",
                            status = CareTaskStatus.IN_PROGRESS,
                            updatedAtEpochMillis = 1_700_000_000_000L,
                        ),
                    ),
                    handoffs = listOf(
                        HandoffEntry(
                            entryId = "h1",
                            profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
                            authorId = FakeAccessChecker.ACTOR_FAMILY_CAREGIVER,
                            summary = "Đã uống thuốc huyết áp sáng 07:30.",
                            sourceLabel = "Ca sáng - Người thân",
                            createdAtEpochMillis = 1_700_000_000_000L,
                        ),
                    ),
                ),
            ),
            taskForm = CareTaskFormState(),
            handoffForm = HandoffFormState(),
            messageRes = null,
            onBack = {},
            onRetry = {},
            onCycleTaskStatus = {},
            onUpdateTaskForm = { _, _ -> },
            onAddTask = {},
            onUpdateHandoffForm = { _, _ -> },
            onAppendHandoff = {},
        )
    }
}
