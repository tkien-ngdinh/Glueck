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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EditNote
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
import com.glueck.app.core.ui.glueckHeroMesh
import com.glueck.app.core.ui.glueckPageBackground
import com.glueck.app.features.g4_care_coordination.data.EngagementStatus
import com.glueck.app.features.g4_care_coordination.data.ShiftStatus
import com.glueck.app.features.g4_care_coordination.data.SupportEngagementItem
import com.glueck.app.features.g4_care_coordination.data.SupportShiftItem

/**
 * S10 · Phân ca hỗ trợ (Figma 2062:5347 Light / 2062:5475 Dark).
 * Supports shift scheduling UI alongside versioned engagement proposals and overlap-checked claims.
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
    val extended = GlueckTheme.colors
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.2f

    var selectedDayIdx by rememberSaveable { mutableIntStateOf(0) }
    var selectedTimeIdx by rememberSaveable { mutableIntStateOf(1) }
    var repeatWeekdays by rememberSaveable { mutableStateOf(true) }

    val days = listOf("T4" to "16", "T5" to "17", "T6" to "18", "T7" to "19", "CN" to "20")
    val timeSlots = listOf("17:30", "18:00", "18:30")
    val selectedTime = timeSlots[selectedTimeIdx]
    val caregiverName = stringResource(R.string.g4_figma_s10_caregiver_default)

    Column(
        modifier = modifier
            .fillMaxSize()
            .glueckPageBackground(showBottomGlow = true)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(start = spacing.screenPadding, end = spacing.screenPadding, top = 11.dp, bottom = spacing.md),
            verticalArrangement = Arrangement.spacedBy(16.dp),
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
                    modifier = Modifier.heightIn(min = 40.dp),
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

            // Hero Gradient Shift Proposal Card
            val heroShape = RoundedCornerShape(26.dp)
            Surface(
                shape = heroShape,
                color = Color.Transparent,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(heroShape)
                    .glueckHeroMesh(cornerRadius = 26.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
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
                                    .background(if (isDark) Color(0xFF101828) else Color.White),
                            )
                        }
                        Column {
                            Text(
                                text = stringResource(R.string.g4_figma_s10_caregiver_label),
                                style = GlueckTextStyles.body12Regular.scaledForEasyMode(),
                                color = Color(0xFFCAF0E9),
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
                                .background(if (isDark) Color(0xFF3E6363) else Color(0xFFFDE68A)),
                        )
                        Column {
                            Text(
                                text = stringResource(R.string.g4_figma_s10_profile_label),
                                style = GlueckTextStyles.body12Regular.scaledForEasyMode(),
                                color = Color(0xFFCAF0E9),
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
                                    color = Color(0xFFCAF0E9),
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
                days.forEachIndexed { idx, (dow, dayNum) ->
                    val isSelected = selectedDayIdx == idx
                    val bgColor = when {
                        isSelected && isDark -> Color.White
                        isSelected -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.surface
                    }
                    val dowColor = when {
                        isSelected && isDark -> Color(0xFF475467)
                        isSelected -> Color.White.copy(alpha = 0.85f)
                        else -> extended.textMuted
                    }
                    val numColor = when {
                        isSelected && isDark -> Color(0xFF101828)
                        isSelected -> Color.White
                        else -> MaterialTheme.colorScheme.onSurface
                    }

                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = bgColor,
                        border = if (!isSelected && isDark) BorderStroke(1.dp, extended.cardBorder) else null,
                        onClick = { selectedDayIdx = idx },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 74.dp),
                    ) {
                        Column(
                            modifier = Modifier.padding(vertical = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
                        ) {
                            Text(
                                text = dow,
                                style = GlueckTextStyles.body12Regular.scaledForEasyMode(),
                                color = dowColor,
                            )
                            Text(
                                text = dayNum,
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
                        .padding(horizontal = 16.dp, vertical = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    timeSlots.forEachIndexed { index, slot ->
                        val isSelected = selectedTimeIdx == index
                        if (isSelected) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = if (isDark) Color(0xFF1D2426) else Color(0xFFEAF8F5),
                                border = BorderStroke(1.dp, if (isDark) Color(0xFF49C8C3) else Color(0xFFC5EFEF)),
                                onClick = { selectedTimeIdx = index },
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
                                    .clickable { selectedTimeIdx = index }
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
                        color = if (isDark) Color(0xFF172C2F) else Color(0xFFEAF8F5),
                        modifier = Modifier.size(44.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                painter = painterResource(R.drawable.ic_repeat),
                                contentDescription = null,
                                tint = if (isDark) Color(0xFF8BE2E3) else Color(0xFF006B6D),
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
                        checked = repeatWeekdays,
                        onCheckedChange = { repeatWeekdays = it },
                    )
                }
            }

            // Below-the-fold engagement & shift controls from #52
            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = stringResource(R.string.g4_figma_s10_details_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )

            val eng = state.engagement
            if (eng != null) {
                GlueckCard(border = null) {
                    Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = eng.helperName,
                                style = MaterialTheme.typography.titleMedium,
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
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = eng.scopeSummary,
                            style = MaterialTheme.typography.bodySmall,
                            color = extended.textMuted,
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

            state.shifts.forEach { shift ->
                GlueckCard(border = null) {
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

            Box(modifier = Modifier.height(1.dp).testTag("scroll_bottom_anchor"))
        }

        // Bottom pinned CTA matching Figma ("Gửi đề xuất ca 18:00")
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = spacing.screenPadding, end = spacing.screenPadding, top = spacing.sm, bottom = 24.dp),
        ) {
            Button(
                onClick = {
                    val rev = state.engagement?.proposalRevision
                    if (rev != null) onAcceptProposal(rev)
                },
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
        S10SupportShiftsContent(previewS10State(), {}, {}, {}, {}, {}, {})
    }
}

@Preview(name = "S10 Dark Normal", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES, device = S10_PREVIEW_DEVICE)
@Composable
private fun PreviewS10Dark() {
    GlueckTheme(darkTheme = true, easyMode = false) {
        S10SupportShiftsContent(previewS10State(), {}, {}, {}, {}, {}, {})
    }
}

@Preview(name = "S10 Light EasyMode", showBackground = true, device = S10_PREVIEW_DEVICE)
@Composable
private fun PreviewS10Easy() {
    GlueckTheme(darkTheme = false, easyMode = true) {
        S10SupportShiftsContent(previewS10State(), {}, {}, {}, {}, {}, {})
    }
}
