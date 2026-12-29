package com.glueck.app.features.g4_care_coordination.ui

import android.content.res.Configuration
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.rounded.WarningAmber
import com.glueck.app.features.g4_care_coordination.data.EngagementClosureMode
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.glueck.app.core.designsystem.Cyan100
import com.glueck.app.core.designsystem.Charcoal800
import com.glueck.app.core.designsystem.Cyan600
import com.glueck.app.core.designsystem.Cyan700
import com.glueck.app.core.designsystem.Cyan800
import com.glueck.app.core.designsystem.MintTintDark
import com.glueck.app.core.designsystem.Slate100
import com.glueck.app.core.designsystem.Teal300
import com.glueck.app.core.designsystem.Teal50
import com.glueck.app.core.designsystem.Zinc150
import com.glueck.app.core.designsystem.Gold300
import com.glueck.app.core.designsystem.Slate600
import com.glueck.app.core.designsystem.Slate900
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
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
import com.glueck.app.core.ui.GlueckStatusBadge
import com.glueck.app.core.ui.GlueckSwitch
import com.glueck.app.core.ui.GlueckTextField
import com.glueck.app.core.ui.glueckPageBackground
import com.glueck.app.core.ui.glueckProfileHeroMesh
import com.glueck.app.features.g4_care_coordination.data.EngagementStatus
import com.glueck.app.features.g4_care_coordination.data.ShiftStatus
import com.glueck.app.features.g4_care_coordination.data.SupportEngagementItem
import com.glueck.app.features.g4_care_coordination.data.SupportShiftItem

/**
 * S10 · Phân ca hỗ trợ (Figma 2062:5347 Light / 2062:5475 Dark).
 * Connects day, start time, and weekday-repeat selections directly to [S10SupportShiftsViewModel]
 * so submitted proposals reflect the user's schedule choices.
 */
@Composable
fun S10SupportShiftsScreen(
    onNavigateBack: () -> Unit,
    onOpenShiftReplacement: (String) -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: S10SupportShiftsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    S10SupportShiftsContent(
        state = state,
        onNavigateBack = onNavigateBack,
        onSelectDay = viewModel::onSelectDay,
        onSelectTime = viewModel::onSelectTime,
        onToggleRepeatWeekdays = viewModel::onToggleRepeatWeekdays,
        onCounterChanged = viewModel::onCounterProposalChanged,
        onAcceptProposal = viewModel::acceptProposal,
        onSubmitScheduledProposal = viewModel::submitScheduledProposal,
        onSubmitCounter = viewModel::submitCounterProposal,
        onCloseEngagement = { viewModel.closeEngagement(EngagementClosureMode.COMPLETED) },
        onConfirmClosure = viewModel::closeEngagement,
        onRetryCallDisconnect = viewModel::retryCallDisconnect,
        onClaimShift = viewModel::claimShift,
        onNewHelperNameChanged = viewModel::onNewHelperNameChanged,
        onNewScopeSummaryChanged = viewModel::onNewScopeSummaryChanged,
        onNewPeriodLabelChanged = viewModel::onNewPeriodLabelChanged,
        onCreateEngagement = viewModel::createEngagement,
        onCreateShift = viewModel::createShiftFromSelectedSchedule,
        onNewEventTitleChanged = viewModel::onNewEventTitleChanged,
        onNewEventDetailChanged = viewModel::onNewEventDetailChanged,
        onPostCommunityEvent = viewModel::postCommunityEvent,
        onRequestReplacement = { shift -> viewModel.requestShiftReplacement(shift, onOpenShiftReplacement) },
        onSelectEngagement = viewModel::selectEngagement,
        onSetShowCreateEngagementForm = viewModel::setShowCreateEngagementForm,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun S10SupportShiftsContent(
    state: S10UiState,
    onNavigateBack: () -> Unit,
    onSelectDay: (Int) -> Unit,
    onSelectTime: (Int) -> Unit,
    onToggleRepeatWeekdays: (Boolean) -> Unit,
    onCounterChanged: (String) -> Unit,
    onAcceptProposal: (Long) -> Unit,
    onSubmitScheduledProposal: () -> Unit,
    onSubmitCounter: () -> Unit,
    onCloseEngagement: () -> Unit,
    onClaimShift: (String) -> Unit,
    modifier: Modifier = Modifier,
    onConfirmClosure: (EngagementClosureMode) -> Unit = { onCloseEngagement() },
    onRetryCallDisconnect: () -> Unit = {},
    onNewHelperNameChanged: (String) -> Unit = {},
    onNewScopeSummaryChanged: (String) -> Unit = {},
    onNewPeriodLabelChanged: (String) -> Unit = {},
    onCreateEngagement: () -> Unit = {},
    onCreateShift: () -> Unit = {},
    onNewEventTitleChanged: (String) -> Unit = {},
    onNewEventDetailChanged: (String) -> Unit = {},
    onRequestReplacement: (SupportShiftItem) -> Unit = {},
    onPostCommunityEvent: () -> Unit = {},
    onSelectEngagement: (String) -> Unit = {},
    onSetShowCreateEngagementForm: (Boolean) -> Unit = {},
) {
    val spacing = GlueckTheme.spacing
    val extended = GlueckTheme.colors
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.2f
    var showDetailsSheet by rememberSaveable { mutableStateOf(false) }
    var showClosureSheet by rememberSaveable { mutableStateOf(false) }
    var closureMode by rememberSaveable { mutableStateOf(EngagementClosureMode.COMPLETED) }

    val selectedTime = state.selectedTime
    val caregiverName = state.engagement?.helperName?.takeIf { it.isNotBlank() } ?: stringResource(R.string.g4_figma_s10_caregiver_default)
    val canSubmitProposal = state.engagement != null && state.engagement.status != EngagementStatus.CLOSED

    Column(
        modifier = modifier
            .fillMaxSize()
            .glueckPageBackground(showBottomGlow = true)
            .statusBarsPadding(),
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(start = spacing.screenPadding, end = spacing.screenPadding, top = 0.dp, bottom = spacing.md),
            verticalArrangement = Arrangement.spacedBy(13.dp),
        ) {
            // Top bar: Back circle + "Ca chiều" pill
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
                    onClick = { showDetailsSheet = true },
                    modifier = Modifier.heightIn(min = 44.dp),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.g4_figma_s10_pill_shift),
                            style = GlueckTextStyles.label14Medium.copy(fontWeight = FontWeight.SemiBold).scaledForEasyMode(),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }

            // Title matching Figma 2062:5347
            Text(
                text = stringResource(R.string.g4_figma_s10_title),
                style = MaterialTheme.typography.displaySmall.copy(letterSpacing = (-0.96).sp),
                color = MaterialTheme.colorScheme.onBackground,
            )

            G4FeedbackBanner(state.feedback)

            if (state.callDisconnectFailed) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = extended.dangerContainer,
                    border = BorderStroke(1.dp, extended.danger.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("s10_call_disconnect_error_banner"),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.g4_s10_err_call_disconnect),
                            style = GlueckTextStyles.body12Regular.scaledForEasyMode(),
                            color = extended.onDangerContainer,
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 8.dp),
                        )
                        GlueckButton(
                            text = stringResource(R.string.g4_s02_audit_retry_btn),
                            onClick = onRetryCallDisconnect,
                            enabled = !state.callDisconnectPending,
                            variant = GlueckButtonVariant.Danger,
                            modifier = Modifier.testTag("s10_retry_call_disconnect_btn"),
                        )
                    }
                }
            }

            // Hero Gradient Shift Proposal Card
            val heroShape = RoundedCornerShape(26.dp)
            Surface(
                shape = heroShape,
                color = Color.Transparent,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(heroShape)
                    .glueckProfileHeroMesh(cornerRadius = 26.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(11.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(20.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.24f)),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(if (isDark) Slate900 else extended.onHeroGradient),
                            )
                        }
                        Column {
                            Text(
                                text = stringResource(R.string.g4_figma_s10_caregiver_label),
                                style = GlueckTextStyles.body12Regular.scaledForEasyMode(),
                                color = Cyan100,
                            )
                            Text(
                                text = caregiverName,
                                style = GlueckTextStyles.title15SemiBold.scaledForEasyMode(),
                                color = Color.White,
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .padding(horizontal = 4.dp)
                                .size(12.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(if (isDark) Cyan800 else Gold300),
                        )
                        Column {
                            Text(
                                text = stringResource(R.string.g4_figma_s10_profile_label),
                                style = GlueckTextStyles.body12Regular.scaledForEasyMode(),
                                color = Cyan100,
                            )
                            Text(
                                text = stringResource(R.string.g4_figma_s10_profile_default),
                                style = GlueckTextStyles.title15SemiBold.scaledForEasyMode(),
                                color = Color.White,
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color.White.copy(alpha = 0.08f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column {
                                Text(
                                    text = stringResource(R.string.g4_figma_s10_expected_shift),
                                    style = GlueckTextStyles.body12Regular.scaledForEasyMode(),
                                    color = Cyan100,
                                )
                                Text(
                                    text = selectedTime,
                                    style = MaterialTheme.typography.displaySmall.copy(fontSize = 30.sp),
                                    color = Color.White,
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_sparkle),
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = stringResource(R.string.g4_figma_s10_pending_confirm),
                                    style = GlueckTextStyles.body12Regular.scaledForEasyMode(),
                                    color = Color.White,
                                )
                            }
                        }
                    }
                }
            }

            // 5-Day Selector Row matching Figma
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                state.dayOptions.forEachIndexed { idx, option ->
                    val isSelected = state.selectedDayIndex == idx
                    val bgColor = when {
                        isSelected && isDark -> Color.White
                        isSelected -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.surface
                    }
                    val dowColor = when {
                        isSelected && isDark -> Slate600
                        isSelected -> Color.White.copy(alpha = 0.85f)
                        else -> extended.textMuted
                    }
                    val numColor = when {
                        isSelected && isDark -> Slate900
                        isSelected -> Color.White
                        else -> MaterialTheme.colorScheme.onSurface
                    }

                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = bgColor,
                        border = if (!isSelected && isDark) BorderStroke(1.dp, extended.cardBorder) else null,
                        onClick = { onSelectDay(idx) },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 72.dp),
                    ) {
                        Column(
                            modifier = Modifier.padding(vertical = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
                        ) {
                            Text(
                                text = option.dowLabel,
                                style = GlueckTextStyles.body12Regular.scaledForEasyMode(),
                                color = dowColor,
                            )
                            Text(
                                text = option.dayNumber,
                                style = MaterialTheme.typography.titleLarge,
                                color = numColor,
                            )
                        }
                    }
                }
            }

            // Time Selector Wheel Card matching Figma
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = MaterialTheme.colorScheme.surface,
                border = null,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    S10ScheduleDefaults.timeSlots.forEachIndexed { index, slot ->
                        val isSelected = state.selectedTimeIndex == index
                        if (isSelected) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = if (isDark) extended.cardBorder else extended.statTintPrimary,
                                border = BorderStroke(1.dp, extended.navPillBorder),
                                onClick = { onSelectTime(index) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                                    modifier = Modifier.padding(vertical = 12.dp),
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_clock),
                                        contentDescription = null,
                                        tint = if (isDark) Color.White else MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Text(
                                        text = slot,
                                        style = MaterialTheme.typography.titleLarge,
                                        color = if (isDark) Color.White else MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                        } else {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onSelectTime(index) }
                                    .padding(vertical = 6.dp),
                            ) {
                                Text(
                                    text = slot,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = extended.textMuted,
                                )
                            }
                        }
                    }
                }
            }

            // Repeat Weekdays Toggle Card
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = MaterialTheme.colorScheme.surface,
                border = null,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 16.dp),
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
                                painter = painterResource(R.drawable.ic_repeat),
                                contentDescription = null,
                                tint = extended.onBrandSoft,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.g4_figma_s10_repeat_title),
                            style = GlueckTextStyles.title15SemiBold.scaledForEasyMode(),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(R.string.g4_figma_s10_repeat_sub),
                            style = GlueckTextStyles.body13Regular.scaledForEasyMode(),
                            color = extended.textMuted,
                        )
                    }
                    GlueckSwitch(
                        checked = state.repeatWeekdays,
                        onCheckedChange = onToggleRepeatWeekdays,
                    )
                }
            }

            Box(modifier = Modifier.height(1.dp).testTag("scroll_bottom_anchor"))
        }

        // Bottom pinned CTA matching Figma ("Gửi đề xuất ca 18:00") — sends selected schedule via proposal contract
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = spacing.screenPadding, end = spacing.screenPadding, top = spacing.sm, bottom = 30.dp),
        ) {
            Button(
                onClick = onSubmitScheduledProposal,
                enabled = canSubmitProposal,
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
                    text = stringResource(R.string.g4_figma_s10_cta, selectedTime),
                    style = MaterialTheme.typography.titleMedium,
                    color = extended.onSaveCta,
                )
            }
        }
    }

    if (showDetailsSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val eng = state.engagement
        val isShowingCreateForm = state.showCreateEngagementForm || (eng == null && state.loadError == null)
        val chipSelectedBg = if (isDark) Cyan600 else Cyan700
        val chipIdleBg = if (isDark) Charcoal800 else Slate100
        val chipIdleText = if (isDark) Zinc150 else Slate900
        val headerPillBg = if (isDark) MintTintDark else Teal50
        val headerPillText = if (isDark) Teal300 else Cyan700

        ModalBottomSheet(
            onDismissRequest = { showDetailsSheet = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = spacing.screenPadding, vertical = spacing.xs),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Sheet Header: Title + "Hủy" / "Tạo đợt mới" pill
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.g4_figma_s10_details_title),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    if (state.loadError == null) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = headerPillBg,
                            onClick = {
                                if (isShowingCreateForm && eng == null) {
                                    showDetailsSheet = false
                                } else {
                                    onSetShowCreateEngagementForm(!isShowingCreateForm)
                                }
                            },
                            modifier = Modifier.heightIn(min = 36.dp),
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp),
                            ) {
                                Text(
                                    text = stringResource(
                                        if (isShowingCreateForm) R.string.g4_s10_btn_cancel_create
                                        else R.string.g4_s10_btn_new_engagement,
                                    ),
                                    style = GlueckTextStyles.label13SemiBold.scaledForEasyMode(),
                                    color = headerPillText,
                                )
                            }
                        }
                    }
                }

                // Multi-engagement switcher ("Các đợt hỗ trợ (n)")
                if (state.engagements.size > 1) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = stringResource(R.string.g4_s10_select_engagement_title, state.engagements.size),
                            style = GlueckTextStyles.body12Regular.scaledForEasyMode(),
                            color = extended.textMuted,
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            state.engagements.forEach { item ->
                                val isCurrent = item.engagementId == state.engagementId
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = if (isCurrent) chipSelectedBg else chipIdleBg,
                                    onClick = { onSelectEngagement(item.engagementId) },
                                    modifier = Modifier.heightIn(min = 36.dp),
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                    ) {
                                        Text(
                                            text = "${item.helperName} · ${engagementStatusLabel(item.status)}",
                                            style = GlueckTextStyles.label12Medium.copy(
                                                fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Medium,
                                            ).scaledForEasyMode(),
                                            color = if (isCurrent) Color.White else chipIdleText,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (state.loadError != null && eng == null) {
                    G4FeedbackBanner(state.loadError)
                } else if (isShowingCreateForm) {
                    // Create Support Engagement Form matching Figma S10 · SHEET · C10 (2929:2546 / 2929:2674)
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = stringResource(R.string.g4_s10_create_eng_title),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        G4FilledInputBox(
                            value = state.newHelperNameInput,
                            onValueChange = onNewHelperNameChanged,
                            insideLabel = stringResource(R.string.g4_s10_helper_name_label),
                            placeholder = "Cô Mai",
                        )
                        G4FilledInputBox(
                            value = state.newScopeSummaryInput,
                            onValueChange = onNewScopeSummaryChanged,
                            insideLabel = stringResource(R.string.g4_s10_scope_label),
                            placeholder = stringResource(R.string.g4_s10_default_scope),
                        )
                        G4FilledInputBox(
                            value = state.newPeriodLabelInput,
                            onValueChange = onNewPeriodLabelChanged,
                            insideLabel = stringResource(R.string.g4_s10_period_label),
                            placeholder = S10ScheduleDefaults.buildDefaultPeriodLabel(),
                        )
                        G4TealPrimaryPillButton(
                            text = stringResource(R.string.g4_s10_btn_create_eng),
                            onClick = onCreateEngagement,
                        )
                        Text(
                            text = stringResource(R.string.g4_s10_waiting_counterparty),
                            style = GlueckTextStyles.body12Regular.scaledForEasyMode(),
                            color = extended.textMuted,
                        )
                    }
                } else if (eng != null) {
                    // Existing Engagement Detail & Actions
                    GlueckCard(border = BorderStroke(1.dp, extended.cardBorder)) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = eng.helperName,
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    modifier = Modifier.weight(1f),
                                )
                                GlueckStatusBadge(
                                    text = engagementStatusLabel(eng.status),
                                    tone = when (eng.status) {
                                        EngagementStatus.PROPOSED -> GlueckBadgeTone.Warning
                                        EngagementStatus.AGREED, EngagementStatus.ACTIVE -> GlueckBadgeTone.Success
                                        EngagementStatus.CLOSED -> GlueckBadgeTone.Danger
                                    },
                                )
                            }
                            Text(
                                text = stringResource(R.string.g4_s10_proposal_rev, eng.proposalRevision, eng.periodLabel),
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isDark) Teal300 else Cyan700,
                            )
                            Text(
                                text = eng.scopeSummary,
                                style = MaterialTheme.typography.bodySmall,
                                color = extended.textMuted,
                            )
                            if (eng.status != EngagementStatus.CLOSED) {
                                if (!eng.pendingScopeSummary.isNullOrBlank()) {
                                    Text(
                                        text = stringResource(R.string.g4_s10_pending_proposal, eng.pendingScopeSummary),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (isDark) Teal300 else Cyan700,
                                    )
                                }
                                val hasPendingProposal = eng.status == EngagementStatus.PROPOSED ||
                                    !eng.pendingScopeSummary.isNullOrBlank()
                                if (hasPendingProposal) {
                                    if (state.canCurrentActorAcceptProposal) {
                                        G4TealPrimaryPillButton(
                                            text = stringResource(R.string.g4_s10_btn_accept_proposal),
                                            onClick = { onAcceptProposal(eng.proposalRevision) },
                                            leadingIcon = Icons.Rounded.Check,
                                        )
                                    } else {
                                        Text(
                                            text = stringResource(R.string.g4_s10_waiting_counterparty),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = extended.textMuted,
                                        )
                                    }
                                }
                                G4FilledInputBox(
                                    value = state.counterProposalInput,
                                    onValueChange = onCounterChanged,
                                    placeholder = stringResource(R.string.g4_s10_counter_label),
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                                ) {
                                    G4TealOutlinedPillButton(
                                        text = stringResource(R.string.g4_s10_btn_counter),
                                        onClick = onSubmitCounter,
                                        leadingIcon = Icons.Rounded.EditNote,
                                        modifier = Modifier.weight(1f),
                                    )
                                    GlueckButton(
                                        text = stringResource(R.string.g4_s10_btn_close),
                                        onClick = {
                                            showDetailsSheet = false
                                            closureMode = EngagementClosureMode.COMPLETED
                                            showClosureSheet = true
                                        },
                                        variant = GlueckButtonVariant.Danger,
                                        leadingIcon = Icons.Rounded.Close,
                                        shape = RoundedCornerShape(999.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("s10_open_closure_btn"),
                                    )
                                }
                            }
                        }
                    }

                    state.shifts.forEach { shift ->
                        GlueckCard(border = BorderStroke(1.dp, extended.cardBorder)) {
                            Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "${shift.dayLabel} · ${shift.timeWindowLabel()}",
                                        style = MaterialTheme.typography.titleSmall,
                                        modifier = Modifier.weight(1f),
                                    )
                                    GlueckStatusBadge(
                                        text = shiftStatusLabel(shift.status),
                                        tone = when (shift.status) {
                                            ShiftStatus.OPEN -> GlueckBadgeTone.Warning
                                            ShiftStatus.CLAIMED -> GlueckBadgeTone.Success
                                            ShiftStatus.CANCELED -> GlueckBadgeTone.Danger
                                        },
                                    )
                                }
                                Text(
                                    text = if (shift.assignedHelperName != null) {
                                        stringResource(R.string.g4_s10_shift_assignee, shift.assignedHelperName)
                                    } else {
                                        stringResource(R.string.g4_s10_shift_unassigned)
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = extended.textMuted,
                                )
                                if (shift.status == ShiftStatus.OPEN) {
                                    G4TealOutlinedPillButton(
                                        text = stringResource(R.string.g4_s10_btn_claim_shift),
                                        onClick = { onClaimShift(shift.shiftId) },
                                    )
                                } else if (state.canRequestReplacementFor(shift)) {
                                    G4TealOutlinedPillButton(
                                        text = stringResource(R.string.g4_s10_btn_request_replacement),
                                        onClick = { onRequestReplacement(shift) },
                                    )
                                }
                            }
                        }
                    }

                    if (eng.status != EngagementStatus.CLOSED) {
                        G4TealOutlinedPillButton(
                            text = stringResource(
                                R.string.g4_s10_btn_add_shift,
                                state.selectedDay.isoDate,
                                state.selectedTime,
                            ),
                            onClick = onCreateShift,
                        )
                    }
                }

                HorizontalDivider(color = extended.cardBorder)

                // Shared Community & Coordination Events Board (matches Figma S10 · SHEET · C10)
                G4CommunityEventsBoard(
                    events = state.supportEvents,
                    titleInput = state.newEventTitleInput,
                    detailInput = state.newEventDetailInput,
                    onTitleChanged = onNewEventTitleChanged,
                    onDetailChanged = onNewEventDetailChanged,
                    onPostEvent = onPostCommunityEvent,
                    wrapInCard = false,
                )

                Spacer(modifier = Modifier.height(spacing.lg))
            }
        }
    }

    if (showClosureSheet) {
        val activeEng = state.engagement
        S10ClosureConfirmSheet(
            helperName = activeEng?.helperName?.ifBlank { caregiverName } ?: caregiverName,
            periodLabel = activeEng?.periodLabel.orEmpty(),
            mode = closureMode,
            isDark = isDark,
            onModeSelected = { closureMode = it },
            onDismiss = { showClosureSheet = false },
            onConfirm = {
                showClosureSheet = false
                onConfirmClosure(closureMode)
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun S10ClosureConfirmSheet(
    helperName: String,
    periodLabel: String,
    mode: EngagementClosureMode,
    isDark: Boolean,
    onModeSelected: (EngagementClosureMode) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val spacing = GlueckTheme.spacing
    val extended = GlueckTheme.colors
    val scheme = MaterialTheme.colorScheme
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val trackBg = scheme.surfaceVariant
    val selectedTabBg = if (isDark) extended.borderStrong else scheme.surface
    val cardBg = extended.raisedSurface
    val cardBorder = extended.cardBorder
    val warningColor = extended.warning
    val dangerAccent = extended.danger
    val dangerCtaContainer = if (isDark) scheme.errorContainer else extended.danger
    val dangerCtaContent = if (isDark) scheme.onErrorContainer else extended.onDanger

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
                .verticalScroll(rememberScrollState())
                .padding(horizontal = spacing.screenPadding)
                .padding(top = 14.dp, bottom = 38.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .size(width = 36.dp, height = 4.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(scheme.onSurfaceVariant.copy(alpha = 0.35f)),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = CircleShape,
                    color = extended.dangerContainer,
                    border = BorderStroke(1.dp, dangerAccent.copy(alpha = 0.28f)),
                    modifier = Modifier.size(46.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = dangerAccent,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(
                            if (mode == EngagementClosureMode.CANCELED) R.string.g4_s10_closure_title_cancel
                            else R.string.g4_s10_closure_title_end,
                        ),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = scheme.onSurface,
                    )
                    Text(
                        text = if (periodLabel.isNotBlank()) {
                            stringResource(R.string.g4_s10_closure_subtitle, helperName, periodLabel)
                        } else {
                            helperName
                        },
                        style = GlueckTextStyles.body13Regular.scaledForEasyMode(),
                        color = extended.textMuted,
                    )
                }
            }

            // Segmented toggle ("Kết thúc đợt" | "Hủy đợt") — white selected pill in Light mode matching Figma
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = trackBg,
                border = BorderStroke(1.dp, cardBorder),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    listOf(
                        EngagementClosureMode.COMPLETED to R.string.g4_s10_closure_tab_end,
                        EngagementClosureMode.CANCELED to R.string.g4_s10_closure_tab_cancel,
                    ).forEach { (tabMode, labelRes) ->
                        val selected = mode == tabMode
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (selected) selectedTabBg else Color.Transparent,
                            shadowElevation = if (selected && !isDark) 1.dp else 0.dp,
                            onClick = { onModeSelected(tabMode) },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 44.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = stringResource(labelRes),
                                    style = GlueckTextStyles.label13SemiBold.scaledForEasyMode(),
                                    color = if (selected) scheme.onSurface else extended.textMuted,
                                )
                            }
                        }
                    }
                }
            }

            // 3-item Impact Summary Card matching Figma
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = cardBg,
                border = BorderStroke(1.dp, cardBorder),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Text(
                        text = stringResource(R.string.g4_s10_closure_impact_header),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = warningColor,
                    )
                    S10ClosureImpactRow(
                        dotColor = warningColor,
                        title = stringResource(R.string.g4_s10_closure_impact_c02_title),
                        subtitle = stringResource(R.string.g4_s10_closure_impact_c02_sub),
                    )
                    HorizontalDivider(color = cardBorder)
                    S10ClosureImpactRow(
                        dotColor = warningColor,
                        title = stringResource(R.string.g4_s10_closure_impact_shifts_title),
                        subtitle = stringResource(R.string.g4_s10_closure_impact_shifts_sub),
                    )
                    HorizontalDivider(color = cardBorder)
                    S10ClosureImpactRow(
                        dotColor = dangerAccent,
                        title = stringResource(R.string.g4_s10_closure_impact_c11_title),
                        subtitle = stringResource(R.string.g4_s10_closure_impact_c11_sub),
                    )
                }
            }

            Text(
                text = stringResource(R.string.g4_s10_closure_disclaimer),
                style = GlueckTextStyles.body12Regular.scaledForEasyMode(),
                color = extended.textMuted,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (isDark) extended.raisedSurface else scheme.surface,
                    border = BorderStroke(1.dp, cardBorder),
                    onClick = onDismiss,
                    modifier = Modifier
                        .weight(0.45f)
                        .heightIn(min = 52.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = stringResource(R.string.g4_s10_closure_btn_back),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = scheme.onSurface,
                        )
                    }
                }
                Button(
                    onClick = onConfirm,
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = dangerCtaContainer,
                        contentColor = dangerCtaContent,
                    ),
                    modifier = Modifier
                        .weight(0.55f)
                        .heightIn(min = 52.dp)
                        .testTag("s10_confirm_closure_btn"),
                ) {
                    Text(
                        text = stringResource(
                            if (mode == EngagementClosureMode.CANCELED) R.string.g4_s10_closure_btn_confirm_cancel
                            else R.string.g4_s10_closure_btn_confirm_end,
                        ),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = dangerCtaContent,
                    )
                }
            }
        }
    }
}

@Composable
private fun S10ClosureImpactRow(
    dotColor: Color,
    title: String,
    subtitle: String,
) {
    val extended = GlueckTheme.colors
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .padding(top = 5.dp)
                .size(10.dp)
                .clip(CircleShape)
                .background(dotColor),
        )
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = GlueckTextStyles.label13SemiBold.scaledForEasyMode(),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = GlueckTextStyles.body12Regular.scaledForEasyMode(),
                color = extended.textMuted,
            )
        }
    }
}

private const val S10_PREVIEW_DEVICE = "spec:width=412dp,height=915dp,dpi=420"

private fun previewS10State(): S10UiState = S10UiState(
    engagement = SupportEngagementItem(
        engagementId = "engagement-01",
        helperName = "Nguyễn Thu Hà",
        scopeSummary = "MEDICATION (READ, CONFIRM_INTAKE) · CARE_TASKS_HANDOFF",
        periodLabel = "08/12 - 15/12/2026",
        proposalRevision = 2L,
        status = EngagementStatus.PROPOSED,
    ),
    shifts = listOf(
        SupportShiftItem("s-1", "engagement-01", "2026-12-16", 14, 18, "Cô Mai", ShiftStatus.CLAIMED),
    ),
)

@Preview(name = "S10 Light VI", showBackground = true, device = S10_PREVIEW_DEVICE)
@Composable
private fun PreviewS10Light() {
    GlueckTheme(darkTheme = false, easyMode = false) {
        S10SupportShiftsContent(previewS10State(), {}, {}, {}, {}, {}, {}, {}, {}, {}, {})
    }
}

@Preview(name = "S10 Dark Normal", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES, device = S10_PREVIEW_DEVICE)
@Composable
private fun PreviewS10Dark() {
    GlueckTheme(darkTheme = true, easyMode = false) {
        S10SupportShiftsContent(previewS10State(), {}, {}, {}, {}, {}, {}, {}, {}, {}, {})
    }
}

@Preview(name = "S10 Light EasyMode", showBackground = true, device = S10_PREVIEW_DEVICE)
@Composable
private fun PreviewS10Easy() {
    GlueckTheme(darkTheme = false, easyMode = true) {
        S10SupportShiftsContent(previewS10State(), {}, {}, {}, {}, {}, {}, {}, {}, {}, {})
    }
}
