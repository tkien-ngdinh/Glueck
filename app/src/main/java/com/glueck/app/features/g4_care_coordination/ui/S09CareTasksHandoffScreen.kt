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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddComment
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.glueck.app.core.ui.glueckProfileHeroMesh
import com.glueck.app.core.ui.glueckPageBackground
import com.glueck.app.features.g4_care_coordination.data.CareHandoffItem
import com.glueck.app.features.g4_care_coordination.data.CareTaskItem
import com.glueck.app.features.g4_care_coordination.data.CareTaskStatus
import com.glueck.app.features.g4_care_coordination.data.HandoffAddendum
import com.glueck.app.features.g4_care_coordination.data.HandoffStatus

/**
 * S09 · Kế hoạch chăm sóc và bàn giao (Figma 2062:5085 Light / 2062:5214 Dark).
 * Renders the Figma hero shift banner + Today/Yesterday feed while preserving all real #78 C09
 * task assignment, immutable append-only handoffs, acknowledgement, and addendum actions.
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
        onNewEventTitleChanged = viewModel::onNewEventTitleChanged,
        onNewEventDetailChanged = viewModel::onNewEventDetailChanged,
        onPostCommunityEvent = viewModel::postCommunityEvent,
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
    onNewEventTitleChanged: (String) -> Unit = {},
    onNewEventDetailChanged: (String) -> Unit = {},
    onPostCommunityEvent: () -> Unit = {},
) {
    val spacing = GlueckTheme.spacing
    val extended = GlueckTheme.colors
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.2f
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }

    val pendingHandoff = state.handoffs.firstOrNull { it.status != HandoffStatus.ACKNOWLEDGED }
    val pendingTask = state.tasks.firstOrNull { it.status == CareTaskStatus.PENDING }
        ?: state.tasks.firstOrNull { it.status != CareTaskStatus.DONE }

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
        // Top bar: Back circle + "Đã xem" pill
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
                onClick = { pendingHandoff?.let { onAcknowledgeHandoff(it.handoffId) } },
                modifier = Modifier.heightIn(min = 40.dp),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                ) {
                    Text(
                        text = stringResource(R.string.g4_figma_s09_seen_pill),
                        style = GlueckTextStyles.label14Medium.copy(fontWeight = FontWeight.SemiBold).scaledForEasyMode(),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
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

        // Hero Shift Banner Card matching Figma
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
                        text = "15:16",
                        style = GlueckTextStyles.label12Medium.scaledForEasyMode(),
                        color = Color.White.copy(alpha = 0.85f),
                    )
                }

                Text(
                    text = stringResource(R.string.g4_figma_s09_hero_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White,
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .weight(0.76f)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(Color.White),
                    )
                    Box(
                        modifier = Modifier
                            .weight(0.24f)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.35f)),
                    )
                }
            }
        }

        // Main Today / Yesterday Activity Card matching Figma 2062:5085
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = MaterialTheme.colorScheme.surface,
            border = null,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = stringResource(R.string.g4_figma_s09_today),
                    style = GlueckTextStyles.label13SemiBold.scaledForEasyMode(),
                    color = extended.textMuted,
                    modifier = Modifier.padding(horizontal = 6.dp),
                )

                if (selectedTab != 1) {
                    S09FeedRow(
                        iconRes = R.drawable.ic_s09_cube,
                        iconBg = if (isDark) Color(0xFF172C2F) else Color(0xFFEDE9FE),
                        iconTint = if (isDark) Color(0xFF8BE2E3) else Color(0xFF6D28D9),
                        title = stringResource(R.string.g4_figma_s09_row1_title),
                        subtitle = if (pendingHandoff?.status == HandoffStatus.ACKNOWLEDGED) {
                            stringResource(R.string.g4_s09_handoff_ack_by, pendingHandoff.acknowledgedBy.orEmpty())
                        } else {
                            stringResource(R.string.g4_figma_s09_row1_sub)
                        },
                        highlighted = true,
                        showUnreadDot = pendingHandoff != null,
                        onClick = { pendingHandoff?.let { onAcknowledgeHandoff(it.handoffId) } },
                    )
                }

                if (selectedTab != 2) {
                    S09FeedRow(
                        iconRes = R.drawable.ic_sparkle,
                        useBrandMeshIcon = true,
                        iconBg = Color.Transparent,
                        iconTint = Color.White,
                        title = stringResource(R.string.g4_figma_s09_row2_title),
                        subtitle = stringResource(R.string.g4_figma_s09_row2_sub),
                        highlighted = true,
                        showUnreadDot = pendingTask != null && pendingTask.status != CareTaskStatus.DONE,
                        onClick = { pendingTask?.let { onAdvanceTask(it.taskId) } },
                    )
                }

                if (selectedTab != 2) {
                    S09FeedRow(
                        iconRes = R.drawable.ic_s09_card,
                        iconBg = if (isDark) Color(0xFF172C2F) else Color(0xFFEAF8F5),
                        iconTint = if (isDark) Color(0xFF8BE2E3) else Color(0xFF006B6D),
                        title = stringResource(R.string.g4_figma_s09_row3_title),
                        subtitle = stringResource(R.string.g4_figma_s09_row3_sub),
                        highlighted = false,
                        showUnreadDot = false,
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = stringResource(R.string.g4_figma_s09_yesterday),
                    style = GlueckTextStyles.label13SemiBold.scaledForEasyMode(),
                    color = extended.textMuted,
                    modifier = Modifier.padding(horizontal = 6.dp),
                )

                if (selectedTab != 1) {
                    S09FeedRow(
                        iconRes = R.drawable.ic_star,
                        iconBg = if (isDark) Color(0xFF3B2C1B) else Color(0xFFFEF3C7),
                        iconTint = if (isDark) Color(0xFFFDB022) else Color(0xFFD97706),
                        title = stringResource(R.string.g4_figma_s09_row4_title),
                        subtitle = stringResource(R.string.g4_figma_s09_row4_sub),
                        highlighted = false,
                        showUnreadDot = false,
                    )
                }

                if (selectedTab != 2) {
                    S09FeedRow(
                        iconRes = R.drawable.ic_shield_outline,
                        iconBg = if (isDark) Color(0xFF3A2222) else Color(0xFFFEE2E2),
                        iconTint = if (isDark) Color(0xFFFDA29B) else Color(0xFFDC2626),
                        title = stringResource(R.string.g4_figma_s09_row5_title),
                        subtitle = stringResource(R.string.g4_figma_s09_row5_sub),
                        highlighted = false,
                        showUnreadDot = false,
                    )
                }
            }
        }

        // ====================================================================
        // Below-the-fold #78 C09 Interactive Task Assignment & Append-Only Handoffs
        // ====================================================================
        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = stringResource(R.string.g4_figma_s09_actions_title),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )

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
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        if (selectedTab != 2) {
            Text(
                text = stringResource(R.string.g4_s09_tasks_section, state.tasks.size),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            state.tasks.forEach { task ->
                val tone = when (task.status) {
                    CareTaskStatus.PENDING -> GlueckBadgeTone.Warning
                    CareTaskStatus.CLAIMED, CareTaskStatus.IN_PROGRESS -> GlueckBadgeTone.Info
                    CareTaskStatus.DONE -> GlueckBadgeTone.Success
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
                            color = extended.textMuted,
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
        }

        if (selectedTab != 1) {
            Text(
                text = stringResource(R.string.g4_s09_handoff_section),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            GlueckCard(border = null) {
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
                        } else {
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

        // C10 Community & Care-Coordination Event Board (C02-scoped, append-only)
        Text(
            text = stringResource(R.string.g4_c10_events_section, state.supportEvents.size),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
        GlueckCard(border = null) {
            Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                GlueckTextField(
                    value = state.newEventTitle,
                    onValueChange = onNewEventTitleChanged,
                    label = stringResource(R.string.g4_c10_event_title_label),
                )
                GlueckTextField(
                    value = state.newEventDetail,
                    onValueChange = onNewEventDetailChanged,
                    label = stringResource(R.string.g4_c10_event_detail_label),
                    singleLine = false,
                )
                GlueckButton(
                    text = stringResource(R.string.g4_c10_btn_post_event),
                    onClick = onPostCommunityEvent,
                    variant = GlueckButtonVariant.Secondary,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        if (state.supportEvents.isEmpty()) {
            Text(
                text = stringResource(R.string.g4_c10_events_empty),
                style = MaterialTheme.typography.bodySmall,
                color = extended.textMuted,
            )
        } else {
            state.supportEvents.forEach { ev ->
                GlueckCard(border = null) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = ev.title,
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = ev.createdAtLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = extended.textMuted,
                            )
                        }
                        if (ev.detail.isNotBlank()) {
                            Text(
                                text = ev.detail,
                                style = MaterialTheme.typography.bodySmall,
                                color = extended.textMuted,
                            )
                        }
                        Text(
                            text = ev.actorName,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }

                Box(modifier = Modifier.height(1.dp).testTag("scroll_bottom_anchor"))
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

private fun previewS09State(): S09UiState = S09UiState(
    tasks = listOf(
        CareTaskItem("t-1", "p-1", "Chuẩn bị tài liệu cho buổi khám", "Chị Lan", "14:50", "C09", CareTaskStatus.PENDING),
    ),
    handoffs = listOf(
        CareHandoffItem(
            handoffId = "h-1",
            profileId = "p-1",
            authorName = "Nguyễn Minh Anh",
            summary = "Đã bàn giao hồ sơ cho Hà",
            sourceReference = "C09",
            status = HandoffStatus.SENT,
            addendums = listOf(HandoffAddendum("a-1", "Nguyễn Minh Anh", "Ông ăn sáng tốt.", "09:15")),
        ),
    ),
)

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
