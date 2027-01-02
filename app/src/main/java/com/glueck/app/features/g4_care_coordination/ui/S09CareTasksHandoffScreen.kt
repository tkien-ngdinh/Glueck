package com.glueck.app.features.g4_care_coordination.ui

import android.content.res.Configuration
import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.runtime.remember
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AddComment
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
import com.glueck.app.core.designsystem.GlueckTextStyles
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.designsystem.scaledForEasyMode
import com.glueck.app.core.ui.GlueckBadgeTone
import com.glueck.app.core.ui.GlueckButton
import com.glueck.app.core.ui.GlueckButtonVariant
import com.glueck.app.core.ui.GlueckCard
import com.glueck.app.core.ui.GlueckCircleIconButton
import com.glueck.app.core.ui.GlueckSegmentedTabs
import com.glueck.app.core.ui.GlueckStatusBadge
import com.glueck.app.core.ui.GlueckTextField
import com.glueck.app.core.ui.glueckBrandMarkMesh
import com.glueck.app.core.ui.glueckPageBackground
import com.glueck.app.core.ui.glueckProfileHeroMesh
import com.glueck.app.features.g4_care_coordination.data.C09CareCoordinationLogic
import com.glueck.app.features.g4_care_coordination.data.CareHandoffItem
import com.glueck.app.features.g4_care_coordination.data.CareTaskItem
import com.glueck.app.features.g4_care_coordination.data.CareTaskStatus
import com.glueck.app.features.g4_care_coordination.data.ContactAttemptChannel
import com.glueck.app.features.g4_care_coordination.data.ContactAttemptItem
import com.glueck.app.features.g4_care_coordination.data.ContactAttemptOutcome
import com.glueck.app.features.g4_care_coordination.data.HandoffAddendum
import com.glueck.app.features.g4_care_coordination.data.HandoffSourceKind
import com.glueck.app.features.g4_care_coordination.data.HandoffSourceOption
import com.glueck.app.features.g4_care_coordination.data.HandoffStatus

/**
 * S09 · Kế hoạch chăm sóc và bàn giao theo nguồn (Figma `2062:5085`/`2062:5214` &
 * `S09 · HANDOFF SOURCE · C09`).
 *
 * Displays live task progress, overdue follow-up escalation (`C09-T06`), dynamic care feed,
 * real source-backed handoff composer (read-only C04, ContactAttempt, C07), and append-only addendums.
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
        onSendHandoff = viewModel::sendNewHandoff,
        onAcknowledgeHandoff = viewModel::acknowledgeHandoff,
        onAddendumDraftChanged = viewModel::onAddendumDraftChanged,
        onAppendAddendum = viewModel::appendAddendum,
        onNewTaskTitleChanged = viewModel::onNewTaskTitleChanged,
        onNewTaskAssigneeChanged = viewModel::onNewTaskAssigneeChanged,
        onNewTaskTimeChanged = viewModel::onNewTaskTimeChanged,
        onCreateTask = viewModel::createTask,
        modifier = modifier,
        onNewEventTitleChanged = viewModel::onNewEventTitleChanged,
        onNewEventDetailChanged = viewModel::onNewEventDetailChanged,
        onPostCommunityEvent = viewModel::postCommunityEvent,
        onToggleHandoffSource = viewModel::onToggleHandoffSource,
        onTriggerTaskFollowUp = viewModel::triggerTaskFollowUp,
        onNewContactNameChanged = viewModel::onNewContactNameChanged,
        onNewContactSummaryChanged = viewModel::onNewContactSummaryChanged,
        onRecordContactAttempt = { viewModel.recordContactAttempt() },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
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
    onNewEventTitleChanged: (String) -> Unit = {},
    onNewEventDetailChanged: (String) -> Unit = {},
    onPostCommunityEvent: () -> Unit = {},
    onToggleHandoffSource: (String) -> Unit = {},
    onTriggerTaskFollowUp: (String) -> Unit = {},
    onNewContactNameChanged: (String) -> Unit = {},
    onNewContactSummaryChanged: (String) -> Unit = {},
    onRecordContactAttempt: () -> Unit = {},
    initialShowHandoffComposerSheet: Boolean = false,
) {
    val spacing = GlueckTheme.spacing
    val extended = GlueckTheme.colors
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.2f
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var showHandoffComposerSheet by rememberSaveable { mutableStateOf(initialShowHandoffComposerSheet) }

    val primaryOverdue = state.overdueTasks.firstOrNull()
    val doneCount = state.tasks.count { it.status == CareTaskStatus.DONE }
    val totalCount = state.tasks.size
    val progressRatio = if (totalCount == 0) 0f else (doneCount.toFloat() / totalCount.toFloat()).coerceIn(0.08f, 1f)
    val activeAssignee = state.tasks
        .firstOrNull { it.status != CareTaskStatus.DONE && it.assigneeName.isNotBlank() && it.assigneeName != "—" }
        ?.assigneeName
        ?: state.currentActorDisplayName.takeIf { it.isNotBlank() }
        ?: stringResource(R.string.g4_s09_hero_default_caregiver)
    val heroTimeLabel = C09CareCoordinationLogic.formatHourMinute(state.clockEpochMillis)

    val todayHandoffs = state.handoffs.filter {
        C09CareCoordinationLogic.isSameLocalDay(it.createdAtEpochMillis, state.clockEpochMillis)
    }
    val earlierHandoffs = state.handoffs.filterNot {
        C09CareCoordinationLogic.isSameLocalDay(it.createdAtEpochMillis, state.clockEpochMillis)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .glueckPageBackground(showBottomGlow = true)
            .statusBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(start = spacing.screenPadding, end = spacing.screenPadding, top = 0.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Top bar: Back circle + "Bàn giao ca" pill (opens source-backed composer sheet)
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
            if (state.canWrite) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = if (isDark) BorderStroke(1.dp, extended.cardBorder) else null,
                    onClick = { showHandoffComposerSheet = true },
                    modifier = Modifier
                        .heightIn(min = 40.dp)
                        .testTag("s09_open_handoff_sheet_btn"),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.g4_s09_btn_open_composer),
                            style = GlueckTextStyles.label14Medium.copy(fontWeight = FontWeight.SemiBold).scaledForEasyMode(),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }

        // Title matching Figma 2062:5085
        Text(
            text = stringResource(R.string.g4_figma_s09_title),
            style = MaterialTheme.typography.displaySmall.copy(letterSpacing = (-0.96).sp),
            color = MaterialTheme.colorScheme.onBackground,
        )

        // Segmented filter: Tất cả | Việc | Ghi chú
        GlueckSegmentedTabs(
            options = listOf(
                stringResource(R.string.g4_figma_s09_tab_all),
                stringResource(R.string.g4_figma_s09_tab_tasks),
                stringResource(R.string.g4_figma_s09_tab_notes),
            ),
            selectedIndex = selectedTab,
            onSelect = { selectedTab = it },
        )

        G4FeedbackBanner(state.feedback)

        // C09-T06 Overdue Unresponded Task Alert Card matching Figma S09 · HANDOFF SOURCE · C09
        if (primaryOverdue != null) {
            S09OverdueAlertCard(
                item = primaryOverdue,
                canEscalate = state.canWrite,
                onEscalate = { onTriggerTaskFollowUp(primaryOverdue.task.taskId) },
            )
        }

        // Dynamic Hero Care Progress Card (zero hardcoded names/times)
        val heroShape = RoundedCornerShape(26.dp)
        Surface(
            shape = heroShape,
            color = Color.Transparent,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 104.dp)
                .clip(heroShape)
                .glueckProfileHeroMesh(cornerRadius = 26.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = Color.White.copy(alpha = 0.16f),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF8BE2E3)),
                            )
                            Text(
                                text = stringResource(R.string.g4_figma_s09_hero_badge),
                                style = GlueckTextStyles.label12Medium.scaledForEasyMode(),
                                color = Color.White,
                            )
                        }
                    }
                    Text(
                        text = heroTimeLabel,
                        style = GlueckTextStyles.label12Medium.scaledForEasyMode(),
                        color = Color.White.copy(alpha = 0.85f),
                    )
                }

                Text(
                    text = stringResource(R.string.g4_s09_hero_dynamic_title, activeAssignee, doneCount, totalCount),
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White,
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (progressRatio > 0f) {
                        Box(
                            modifier = Modifier
                                .weight(progressRatio)
                                .height(4.dp)
                                .clip(CircleShape)
                                .background(Color.White),
                        )
                    }
                    if (progressRatio < 1f) {
                        Box(
                            modifier = Modifier
                                .weight((1f - progressRatio).coerceAtLeast(0.01f))
                                .height(4.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.35f)),
                        )
                    }
                }
            }
        }

        // Dynamic Activity Feed Card (replaces static Figma placeholder rows)
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = MaterialTheme.colorScheme.surface,
            border = null,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = stringResource(R.string.g4_figma_s09_today),
                    style = GlueckTextStyles.label13SemiBold.scaledForEasyMode(),
                    color = extended.textMuted,
                    modifier = Modifier.padding(horizontal = 6.dp),
                )

                var renderedToday = false
                if (selectedTab != 1) {
                    todayHandoffs.take(3).forEach { handoff ->
                        renderedToday = true
                        val isAcked = handoff.status == HandoffStatus.ACKNOWLEDGED
                        S09FeedRow(
                            iconRes = R.drawable.ic_s09_cube,
                            iconBg = if (isDark) Color(0xFF172C2F) else Color(0xFFEDE9FE),
                            iconTint = if (isDark) Color(0xFF8BE2E3) else Color(0xFF6D28D9),
                            title = handoff.summary,
                            subtitle = if (isAcked && !handoff.acknowledgedBy.isNullOrBlank()) {
                                stringResource(R.string.g4_s09_handoff_ack_by, handoff.acknowledgedBy)
                            } else {
                                "${handoff.sourceReference} · ${handoff.authorName}"
                            },
                            highlighted = !isAcked,
                            showUnreadDot = !isAcked,
                            onClick = if (!isAcked && state.canWrite) {
                                { onAcknowledgeHandoff(handoff.handoffId) }
                            } else {
                                null
                            },
                        )
                    }
                }

                if (selectedTab != 2) {
                    state.tasks.take(3).forEach { task ->
                        renderedToday = true
                        val isPending = task.status != CareTaskStatus.DONE
                        S09FeedRow(
                            iconRes = R.drawable.ic_sparkle,
                            useBrandMeshIcon = isPending,
                            iconBg = if (isDark) Color(0xFF172C2F) else Color(0xFFEAF8F5),
                            iconTint = if (isDark) Color(0xFF8BE2E3) else Color(0xFF006B6D),
                            title = task.title,
                            subtitle = stringResource(
                                R.string.g4_s09_task_meta,
                                task.scheduledTimeLabel,
                                task.assigneeName,
                                careTaskStatusLabel(task.status),
                            ),
                            highlighted = isPending,
                            showUnreadDot = isPending,
                            onClick = if (isPending && state.canWrite) {
                                { onAdvanceTask(task.taskId) }
                            } else {
                                null
                            },
                        )
                    }
                }

                if (selectedTab != 1) {
                    state.contactAttempts.take(2).forEach { attempt ->
                        renderedToday = true
                        S09FeedRow(
                            iconRes = R.drawable.ic_s09_card,
                            iconBg = if (isDark) Color(0xFF172C2F) else Color(0xFFEAF8F5),
                            iconTint = if (isDark) Color(0xFF8BE2E3) else Color(0xFF006B6D),
                            title = "${attempt.contactedName}: ${attempt.summary}",
                            subtitle = "${attempt.recordedAtLabel} · ${attempt.actorName}",
                            highlighted = false,
                            showUnreadDot = false,
                        )
                    }
                }

                if (!renderedToday) {
                    Text(
                        text = stringResource(R.string.g4_s09_feed_empty),
                        style = GlueckTextStyles.body13Regular.scaledForEasyMode(),
                        color = extended.textMuted,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
                    )
                }

                if (selectedTab != 1 && earlierHandoffs.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.g4_figma_s09_yesterday),
                        style = GlueckTextStyles.label13SemiBold.scaledForEasyMode(),
                        color = extended.textMuted,
                        modifier = Modifier.padding(horizontal = 6.dp),
                    )
                    earlierHandoffs.take(3).forEach { handoff ->
                        S09FeedRow(
                            iconRes = R.drawable.ic_star,
                            iconBg = if (isDark) Color(0xFF3B2C1B) else Color(0xFFFEF3C7),
                            iconTint = if (isDark) Color(0xFFFDB022) else Color(0xFFD97706),
                            title = handoff.summary,
                            subtitle = "${handoff.sourceReference} · ${handoff.authorName}",
                            highlighted = false,
                            showUnreadDot = false,
                        )
                    }
                }
            }
        }

        // Interactive C09 Tasks, Contact Log & Append-Only Handoffs
        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = stringResource(R.string.g4_figma_s09_actions_title),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )

        if (state.canWrite) {
            GlueckCard(border = null) {
                Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                    Text(
                        text = stringResource(R.string.g4_s09_new_task_title),
                        style = MaterialTheme.typography.titleSmall,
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
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("s09_create_task_btn"),
                    )
                }
            }

            // Quick C09 Contact Attempt log (user-declared contact outcome)
            GlueckCard(border = null) {
                Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                    Text(
                        text = stringResource(R.string.g4_s09_contact_section_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    GlueckTextField(
                        value = state.newContactName,
                        onValueChange = onNewContactNameChanged,
                        label = stringResource(R.string.g4_s09_contact_name_label),
                    )
                    GlueckTextField(
                        value = state.newContactSummary,
                        onValueChange = onNewContactSummaryChanged,
                        label = stringResource(R.string.g4_s09_contact_summary_label),
                    )
                    GlueckButton(
                        text = stringResource(R.string.g4_s09_btn_record_contact),
                        onClick = onRecordContactAttempt,
                        leadingIcon = Icons.Rounded.Phone,
                        variant = GlueckButtonVariant.Secondary,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        if (selectedTab != 2) {
            Text(
                text = stringResource(R.string.g4_s09_tasks_section, state.tasks.size),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            state.tasks.forEach { task ->
                val overdueInfo = state.overdueTasks.firstOrNull { it.task.taskId == task.taskId }
                val tone = when {
                    overdueInfo != null -> GlueckBadgeTone.Danger
                    task.status == CareTaskStatus.PENDING -> GlueckBadgeTone.Warning
                    task.status == CareTaskStatus.CLAIMED || task.status == CareTaskStatus.IN_PROGRESS -> GlueckBadgeTone.Info
                    else -> GlueckBadgeTone.Success
                }
                GlueckCard(border = null) {
                    Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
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
                            GlueckStatusBadge(
                                text = if (overdueInfo != null) {
                                    stringResource(R.string.g4_s09_overdue_badge)
                                } else {
                                    careTaskStatusLabel(task.status)
                                },
                                tone = tone,
                            )
                        }
                        Text(
                            text = stringResource(
                                R.string.g4_s09_task_meta,
                                task.scheduledTimeLabel,
                                task.assigneeName,
                                task.sourceLabel,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = extended.textMuted,
                        )
                        if (task.status != CareTaskStatus.DONE && state.canWrite) {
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
        }

        if (selectedTab != 1) {
            Text(
                text = stringResource(R.string.g4_s09_handoff_section),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            if (state.canWrite) {
                GlueckCard(border = null) {
                    Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                        GlueckTextField(
                            value = state.newHandoffSummary,
                            onValueChange = onNewHandoffChanged,
                            label = stringResource(R.string.g4_s09_new_handoff_label),
                            singleLine = false,
                        )
                        GlueckButton(
                            text = stringResource(R.string.g4_s09_btn_choose_sources),
                            onClick = { showHandoffComposerSheet = true },
                            variant = GlueckButtonVariant.Secondary,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        GlueckButton(
                            text = stringResource(R.string.g4_s09_btn_send_handoff),
                            onClick = { showHandoffComposerSheet = true },
                            leadingIcon = Icons.AutoMirrored.Rounded.Send,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            state.handoffs.forEach { handoff ->
                val draft = state.addendumDrafts[handoff.handoffId].orEmpty()
                GlueckCard(border = null) {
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
                                color = extended.textMuted,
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
                        Text(
                            text = handoff.summary,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        if (handoff.acknowledgedBy != null) {
                            Text(
                                text = stringResource(R.string.g4_s09_handoff_ack_by, handoff.acknowledgedBy),
                                style = MaterialTheme.typography.bodySmall,
                                color = extended.success,
                            )
                        } else if (state.canWrite) {
                            GlueckButton(
                                text = stringResource(R.string.g4_s09_btn_ack),
                                onClick = { onAcknowledgeHandoff(handoff.handoffId) },
                                leadingIcon = Icons.Rounded.Check,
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
                                color = extended.textMuted,
                            )
                        }
                        if (state.canWrite) {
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
            }
        }

        if (state.canWrite || state.supportEvents.isNotEmpty()) {
            G4CommunityEventsBoard(
                events = state.supportEvents,
                titleInput = state.newEventTitle,
                detailInput = state.newEventDetail,
                onTitleChanged = onNewEventTitleChanged,
                onDetailChanged = onNewEventDetailChanged,
                onPostEvent = onPostCommunityEvent,
                wrapInCard = true,
                canWrite = state.canWrite,
            )
        }

        Box(modifier = Modifier.height(1.dp).testTag("scroll_bottom_anchor"))
    }

    // Source-backed Handoff Composer Sheet matching Figma S09 · HANDOFF SOURCE · C09 (Light & Dark)
    if (showHandoffComposerSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showHandoffComposerSheet = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            contentWindowInsets = { WindowInsets.navigationBars.only(WindowInsetsSides.Bottom) },
        ) {
            S09HandoffSourceComposerSheetBody(
                state = state,
                onToggleSource = onToggleHandoffSource,
                onNoteChanged = onNewHandoffChanged,
                onSend = {
                    onSendHandoff()
                    showHandoffComposerSheet = false
                },
                onClose = { showHandoffComposerSheet = false },
            )
        }
    }
}

@Composable
private fun S09OverdueAlertCard(
    item: S09OverdueTaskItem,
    canEscalate: Boolean,
    onEscalate: () -> Unit,
) {
    val extended = GlueckTheme.colors
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = extended.dangerContainer,
        border = BorderStroke(1.dp, extended.danger.copy(alpha = 0.35f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("s09_overdue_card"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = item.task.title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = extended.onDangerContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                )
                GlueckStatusBadge(
                    text = stringResource(R.string.g4_s09_overdue_badge),
                    tone = GlueckBadgeTone.Danger,
                )
            }
            Text(
                text = stringResource(
                    R.string.g4_s09_overdue_meta,
                    item.task.scheduledTimeLabel,
                    item.task.assigneeName,
                    item.overdueMinutes,
                ),
                style = GlueckTextStyles.body12Regular.scaledForEasyMode(),
                color = extended.onDangerContainer.copy(alpha = 0.85f),
            )
            if (canEscalate) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = extended.danger,
                        onClick = onEscalate,
                        modifier = Modifier
                            .heightIn(min = 36.dp)
                            .testTag("s09_followup_escalate_btn"),
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        ) {
                            Text(
                                text = stringResource(
                                    if (item.followUpNotified) {
                                        R.string.g4_s09_btn_escalated
                                    } else {
                                        R.string.g4_s09_btn_escalate_followup
                                    },
                                ),
                                style = GlueckTextStyles.label13SemiBold.scaledForEasyMode(),
                                color = Color.White,
                            )
                        }
                    }
                    Text(
                        text = stringResource(R.string.g4_s09_overdue_hint),
                        style = GlueckTextStyles.body12Regular.scaledForEasyMode(),
                        color = extended.onDangerContainer.copy(alpha = 0.85f),
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun S09HandoffSourceComposerSheetBody(
    state: S09UiState,
    onToggleSource: (String) -> Unit,
    onNoteChanged: (String) -> Unit,
    onSend: () -> Unit,
    onClose: () -> Unit,
) {
    val spacing = GlueckTheme.spacing
    val extended = GlueckTheme.colors
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.2f
    val (sourceRef, previewBody) = state.handoffPreview
    val selectedCount = state.selectedHandoffSources.size
    val totalCount = state.availableHandoffSources.size
    var selectedFilter by remember { mutableStateOf<HandoffSourceKind?>(null) }
    val visibleSources = remember(state.availableHandoffSources, selectedFilter) {
        if (selectedFilter == null) {
            state.availableHandoffSources
        } else {
            state.availableHandoffSources.filter { it.kind == selectedFilter }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = spacing.screenPadding, vertical = spacing.xs)
            .testTag("s09_handoff_source_sheet"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.g4_s09_composer_title),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(R.string.g4_s09_composer_subtitle, selectedCount, totalCount),
                    style = GlueckTextStyles.body13Regular.scaledForEasyMode(),
                    color = extended.textMuted,
                )
            }
            Surface(
                shape = CircleShape,
                color = extended.raisedSurface,
                onClick = onClose,
                modifier = Modifier.size(36.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.g4_back_content_desc),
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }

        // Source filter tabs matching Figma S09 · HANDOFF SOURCE PICKER · C09
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val filterOptions = listOf(
                null to R.string.g4_s09_filter_all,
                HandoffSourceKind.MEDICATION_C04 to R.string.g4_s09_filter_med,
                HandoffSourceKind.CONTACT_ATTEMPT to R.string.g4_s09_filter_contact,
                HandoffSourceKind.HEALTH_SUMMARY_C07 to R.string.g4_s09_filter_health,
            )
            filterOptions.forEach { (kind, labelRes) ->
                val isSelectedTab = selectedFilter == kind
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (isSelectedTab) MaterialTheme.colorScheme.primary else extended.raisedSurface,
                    border = if (isSelectedTab) null else BorderStroke(1.dp, extended.cardBorder),
                    onClick = { selectedFilter = kind },
                ) {
                    Text(
                        text = stringResource(labelRes),
                        style = GlueckTextStyles.label12Medium.copy(fontWeight = FontWeight.SemiBold).scaledForEasyMode(),
                        color = if (isSelectedTab) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }
        }

        if (visibleSources.isEmpty()) {
            Text(
                text = stringResource(R.string.g4_s09_no_sources_available),
                style = GlueckTextStyles.body13Regular.scaledForEasyMode(),
                color = extended.textMuted,
            )
        } else {
            visibleSources.forEach { source ->
                val selected = source.sourceId in state.selectedHandoffSourceIds
                val cardBg = if (selected) extended.brandSoft else extended.raisedSurface
                val cardBorder = if (selected) {
                    BorderStroke(1.2.dp, MaterialTheme.colorScheme.primary)
                } else {
                    BorderStroke(1.dp, extended.cardBorder)
                }
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = cardBg,
                    border = cardBorder,
                    onClick = { onToggleSource(source.sourceId) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("s09_source_${source.sourceId}"),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            imageVector = if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                            contentDescription = null,
                            tint = if (selected) MaterialTheme.colorScheme.primary else extended.textMuted,
                            modifier = Modifier.size(22.dp),
                        )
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
                                    text = source.title,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f),
                                )
                                GlueckStatusBadge(
                                    text = when {
                                        source.readOnlyBadge -> stringResource(R.string.g4_s09_source_badge_readonly)
                                        selected -> stringResource(R.string.g4_s09_source_badge_selected)
                                        else -> stringResource(R.string.g4_s09_source_badge_optional)
                                    },
                                    tone = when {
                                        source.readOnlyBadge -> GlueckBadgeTone.Info
                                        selected -> GlueckBadgeTone.Success
                                        else -> GlueckBadgeTone.Neutral
                                    },
                                )
                            }
                            Text(
                                text = source.subtitle,
                                style = GlueckTextStyles.body12Regular.scaledForEasyMode(),
                                color = extended.textMuted,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        // Live Preview Card matching Figma S09 · HANDOFF SOURCE · C09
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = extended.raisedSurface,
            border = BorderStroke(1.dp, extended.cardBorder),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("s09_handoff_preview_card"),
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
                        text = stringResource(R.string.g4_s09_preview_title),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    GlueckStatusBadge(
                        text = stringResource(R.string.g4_s09_badge_append_only),
                        tone = GlueckBadgeTone.Info,
                    )
                }
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, extended.cardBorder),
                ) {
                    Text(
                        text = stringResource(R.string.g4_s09_preview_source_pill, sourceRef),
                        style = GlueckTextStyles.label12Medium.scaledForEasyMode(),
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
                Text(
                    text = previewBody.ifBlank { stringResource(R.string.g4_s09_preview_empty) },
                    style = GlueckTextStyles.body13Regular.scaledForEasyMode(),
                    color = if (previewBody.isBlank()) extended.textMuted else MaterialTheme.colorScheme.onSurface,
                )
                GlueckTextField(
                    value = state.newHandoffSummary,
                    onValueChange = onNoteChanged,
                    label = stringResource(R.string.g4_s09_composer_note_placeholder),
                    singleLine = false,
                )
                Text(
                    text = stringResource(R.string.g4_s09_composer_immutable_footer),
                    style = GlueckTextStyles.body12Regular.scaledForEasyMode(),
                    color = extended.textMuted,
                )
            }
        }

        G4TealPrimaryPillButton(
            text = stringResource(R.string.g4_s09_btn_send_handoff),
            onClick = onSend,
            enabled = previewBody.isNotBlank(),
            modifier = Modifier.testTag("s09_send_handoff_sheet_btn"),
        )
        Spacer(modifier = Modifier.height(spacing.md))
    }
}

@Composable
private fun S09FeedRow(
    @DrawableRes iconRes: Int,
    iconBg: Color,
    iconTint: Color,
    title: String,
    subtitle: String,
    highlighted: Boolean,
    showUnreadDot: Boolean,
    useBrandMeshIcon: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val extended = GlueckTheme.colors
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.2f
    val rowBg = when {
        highlighted && isDark -> Color(0xFF13262A)
        highlighted -> Color(0xFFF0F5FF)
        else -> Color.Transparent
    }
    val rowBorder = when {
        highlighted && isDark -> BorderStroke(1.dp, Color(0xFF1F474A))
        highlighted -> BorderStroke(1.dp, Color(0xFFD9E6FF))
        else -> null
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = rowBg,
        border = rowBorder,
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (useBrandMeshIcon) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .glueckBrandMarkMesh(cornerRadius = 20.dp),
                ) {
                    Icon(
                        painter = painterResource(iconRes),
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(20.dp),
                    )
                }
            } else {
                Surface(
                    shape = CircleShape,
                    color = iconBg,
                    modifier = Modifier.size(40.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(iconRes),
                            contentDescription = null,
                            tint = iconTint,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = title,
                    style = GlueckTextStyles.title15SemiBold.scaledForEasyMode(),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = GlueckTextStyles.body13Regular.scaledForEasyMode(),
                    color = extended.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (showUnreadDot) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(if (isDark) Color(0xFF49C8C3) else Color(0xFF006B6D)),
                )
            }
        }
    }
}

private const val S09_PREVIEW_DEVICE = "spec:width=412dp,height=915dp,dpi=420"

private fun previewS09State(): S09UiState {
    val task1 = CareTaskItem("t-1", "p-1", "Đo huyết áp sau ăn sáng", "Cô Mai", "09:00", "C09", CareTaskStatus.PENDING)
    return S09UiState(
        tasks = listOf(task1),
        overdueTasks = listOf(S09OverdueTaskItem(task = task1, overdueMinutes = 45L, followUpNotified = false)),
        handoffs = listOf(
            CareHandoffItem(
                handoffId = "h-1",
                profileId = "p-1",
                authorName = "Chị Lan",
                summary = "Đã đo huyết áp sáng 126/80 mmHg, tham chiếu bản ghi thuốc C04.",
                sourceReference = "C04 #occ-01 · C07 #v12",
                status = HandoffStatus.SENT,
                addendums = listOf(HandoffAddendum("a-1", "Chị Lan", "Ông ăn sáng tốt.", "09:15")),
            ),
        ),
        availableHandoffSources = listOf(
            HandoffSourceOption(
                sourceId = "c04:med-1",
                kind = HandoffSourceKind.MEDICATION_C04,
                title = "Thuốc C04 (chỉ đọc)",
                subtitle = "Metformin 500mg · 08:00 · Đã xác nhận uống",
                referenceCode = "C04 #occ-01",
                readOnlyBadge = true,
            ),
            HandoffSourceOption(
                sourceId = "contact:c-1",
                kind = HandoffSourceKind.CONTACT_ATTEMPT,
                title = "Nhật ký liên hệ",
                subtitle = "Chị Lan · 09:10 · Trao đổi lịch tái khám",
                referenceCode = "Contact #c-1",
                readOnlyBadge = false,
            ),
            HandoffSourceOption(
                sourceId = "c07:v-12",
                kind = HandoffSourceKind.HEALTH_SUMMARY_C07,
                title = "Chỉ số sức khỏe C07",
                subtitle = "Huyết áp 126/80 mmHg · Nhịp tim 74 bpm · 08:30",
                referenceCode = "C07 #v12",
                readOnlyBadge = false,
            ),
        ),
        selectedHandoffSourceIds = setOf("c04:med-1", "c07:v-12"),
    )
}

@Preview(name = "S09 Light VI", showBackground = true, device = S09_PREVIEW_DEVICE)
@Composable
private fun PreviewS09Light() {
    GlueckTheme(darkTheme = false, easyMode = false) {
        S09CareTasksHandoffContent(previewS09State(), {}, {}, {}, {}, {}, { _, _ -> }, {}, {}, {}, {}, {})
    }
}

@Preview(name = "S09 Dark Normal", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES, device = S09_PREVIEW_DEVICE)
@Composable
private fun PreviewS09Dark() {
    GlueckTheme(darkTheme = true, easyMode = false) {
        S09CareTasksHandoffContent(previewS09State(), {}, {}, {}, {}, {}, { _, _ -> }, {}, {}, {}, {}, {})
    }
}

@Preview(name = "S09 Light EasyMode", showBackground = true, device = S09_PREVIEW_DEVICE)
@Composable
private fun PreviewS09Easy() {
    GlueckTheme(darkTheme = false, easyMode = true) {
        S09CareTasksHandoffContent(previewS09State(), {}, {}, {}, {}, {}, { _, _ -> }, {}, {}, {}, {}, {})
    }
}
