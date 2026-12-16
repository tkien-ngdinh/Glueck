package com.glueck.app.features.g4_care_coordination.ui

import android.content.res.Configuration
import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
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
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
import com.glueck.app.core.ui.GlueckAvatar
import com.glueck.app.core.ui.GlueckBadgeTone
import com.glueck.app.core.ui.GlueckButton
import com.glueck.app.core.ui.GlueckButtonVariant
import com.glueck.app.core.ui.GlueckCard
import com.glueck.app.core.ui.GlueckCircleIconButton
import com.glueck.app.core.ui.GlueckStatusBadge
import com.glueck.app.core.ui.glueckBrandMarkMesh
import com.glueck.app.core.ui.glueckPageBackground
import com.glueck.app.features.g4_care_coordination.data.ReplacementCandidate
import com.glueck.app.features.g4_care_coordination.data.ReplacementStatus
import com.glueck.app.features.g4_care_coordination.data.ShiftReplacementItem

/**
 * S23 · Chuyển giao ca hỗ trợ (Figma 2062:8771 Light / 2062:8902 Dark).
 * Keeps full OPEN -> OFFER_RECEIVED -> REPLACED / UNFILLED / CANCELED state-machine controls.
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
    val extended = GlueckTheme.colors
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.2f

    var selectedTopMode by rememberSaveable { mutableIntStateOf(1) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedCandidateIdx by rememberSaveable { mutableIntStateOf(0) }
    var handoffNote by rememberSaveable { mutableStateOf("") }

    val receiverNames = listOf("Nguyễn Thu Hà", "Mẹ", "Trần Khánh Linh", "Nguyễn An")
    val activeReceiverName = receiverNames.getOrElse(selectedCandidateIdx) { receiverNames.first() }
    val req = state.replacement

    Column(
        modifier = modifier
            .fillMaxSize()
            .glueckPageBackground(showBottomGlow = true)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(start = spacing.screenPadding, end = spacing.screenPadding, top = 11.dp, bottom = spacing.md),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Top bar: Back circle + 3 mode pills (Ca trực | Thay ca | Lịch sử)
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
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    listOf(
                        R.string.g4_figma_s23_pill_duty,
                        R.string.g4_figma_s23_pill_replace,
                        R.string.g4_figma_s23_pill_history,
                    ).forEachIndexed { idx, labelRes ->
                        val isSelected = selectedTopMode == idx
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (isSelected) extended.inverseCta else MaterialTheme.colorScheme.surface,
                            border = if (!isSelected && isDark) BorderStroke(1.dp, extended.cardBorder) else null,
                            onClick = { selectedTopMode = idx },
                            modifier = Modifier.heightIn(min = 38.dp),
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            ) {
                                Text(
                                    text = stringResource(labelRes),
                                    style = GlueckTextStyles.label13SemiBold.scaledForEasyMode(),
                                    color = if (isSelected) extended.onInverseCta else MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }
            }

            // Title matching Figma 2062:8771
            Text(
                text = stringResource(R.string.g4_figma_s23_title),
                style = MaterialTheme.typography.displaySmall.copy(letterSpacing = (-0.96).sp),
                color = MaterialTheme.colorScheme.onBackground,
            )

            G4FeedbackBanner(state.feedback)

            // Search + Helper Avatars Card
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = MaterialTheme.colorScheme.surface,
                border = null,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = extended.raisedSurface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_search),
                                contentDescription = null,
                                tint = extended.textMuted,
                                modifier = Modifier.size(18.dp),
                            )
                            Box(modifier = Modifier.weight(1f)) {
                                if (searchQuery.isEmpty()) {
                                    Text(
                                        text = stringResource(R.string.g4_figma_s23_search_hint),
                                        style = GlueckTextStyles.body15Regular.scaledForEasyMode(),
                                        color = extended.textMuted,
                                    )
                                }
                                BasicTextField(
                                    value = searchQuery,
                                    onValueChange = { searchQuery = it },
                                    singleLine = true,
                                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                    textStyle = GlueckTextStyles.body15Regular.scaledForEasyMode().copy(
                                        color = MaterialTheme.colorScheme.onSurface,
                                    ),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top,
                    ) {
                        S23HelperAvatar(
                            label = stringResource(R.string.g4_figma_s02_avatar_ha),
                            avatarRes = R.drawable.avatar_ha,
                            selected = selectedCandidateIdx == 0,
                            onClick = { selectedCandidateIdx = 0 },
                        )
                        S23HelperAvatar(
                            label = stringResource(R.string.g4_figma_s02_avatar_me),
                            avatarRes = R.drawable.avatar_me,
                            selected = selectedCandidateIdx == 1,
                            onClick = { selectedCandidateIdx = 1 },
                        )
                        S23HelperAvatar(
                            label = stringResource(R.string.g4_figma_s02_avatar_linh),
                            avatarRes = R.drawable.avatar_minh_anh,
                            selected = selectedCandidateIdx == 2,
                            onClick = { selectedCandidateIdx = 2 },
                        )
                        S23HelperAvatar(
                            label = "An",
                            initials = "AN",
                            selected = selectedCandidateIdx == 3,
                            onClick = { selectedCandidateIdx = 3 },
                        )
                        S23AddHelperAvatar(
                            label = stringResource(R.string.g4_figma_s02_avatar_add),
                            onClick = { selectedCandidateIdx = 0 },
                        )
                    }
                }
            }

            // Shift #18 Summary + Handoff Note Card matching Figma
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = MaterialTheme.colorScheme.surface,
                border = null,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = stringResource(R.string.g4_figma_s23_receiver_prefix, activeReceiverName),
                        style = GlueckTextStyles.body13Regular.scaledForEasyMode(),
                        color = extended.textMuted,
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "#",
                            style = MaterialTheme.typography.headlineMedium.copy(fontSize = 28.sp),
                            color = extended.textMuted,
                        )
                        Text(
                            text = "18",
                            style = MaterialTheme.typography.displayLarge.copy(
                                fontSize = 52.sp,
                                lineHeight = 58.sp,
                                fontWeight = FontWeight.Bold,
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.g4_figma_s23_handoff_time_label),
                            style = GlueckTextStyles.body13Regular.scaledForEasyMode(),
                            color = extended.textMuted,
                        )
                        Text(
                            text = "18:00",
                            style = GlueckTextStyles.label13SemiBold.scaledForEasyMode(),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(R.string.g4_figma_s23_handoff_day),
                            style = GlueckTextStyles.body13Regular.scaledForEasyMode(),
                            color = extended.textMuted,
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = Color.Transparent,
                        border = BorderStroke(1.dp, extended.cardBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                        ) {
                            if (handoffNote.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.g4_figma_s23_note_placeholder),
                                    style = GlueckTextStyles.body15Regular.scaledForEasyMode(),
                                    color = extended.textSecondary,
                                    textAlign = TextAlign.Center,
                                )
                            }
                            BasicTextField(
                                value = handoffNote,
                                onValueChange = { handoffNote = it },
                                singleLine = true,
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                textStyle = GlueckTextStyles.body15Regular.scaledForEasyMode().copy(
                                    color = MaterialTheme.colorScheme.onSurface,
                                    textAlign = TextAlign.Center,
                                ),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }

            // Profile Confirmation Info Banner matching Figma
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = if (isDark) Color(0xFF131D1E) else MaterialTheme.colorScheme.surface,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (isDark) Color(0xFF214A4A) else Color(0xFFD0ECE8),
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .glueckBrandMarkMesh(cornerRadius = 20.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_sparkle),
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.g4_figma_s23_info_title),
                            style = GlueckTextStyles.title15SemiBold.scaledForEasyMode(),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(R.string.g4_figma_s23_info_sub),
                            style = GlueckTextStyles.body13Regular.scaledForEasyMode(),
                            color = extended.textSecondary,
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, extended.cardBorder),
                        onClick = { selectedTopMode = 0 },
                        modifier = Modifier.heightIn(min = 36.dp),
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.g4_figma_s23_view_shift),
                                style = GlueckTextStyles.label13SemiBold.scaledForEasyMode(),
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }

            // Below-the-fold candidate offer / commit / cancel controls from #52
            if (req != null) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.g4_s23_candidates_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                req.candidates.forEach { cand ->
                    val badgeText = when {
                        cand.hasOverlapConflict -> stringResource(R.string.g4_s23_candidate_overlap)
                        cand.offered -> stringResource(R.string.g4_s23_candidate_offered)
                        else -> stringResource(R.string.g4_s23_candidate_available)
                    }
                    GlueckCard(border = null) {
                        Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = cand.displayName,
                                    style = MaterialTheme.typography.titleSmall,
                                    modifier = Modifier.weight(1f),
                                )
                                GlueckStatusBadge(
                                    text = badgeText,
                                    tone = when {
                                        cand.hasOverlapConflict -> GlueckBadgeTone.Danger
                                        cand.offered -> GlueckBadgeTone.Success
                                        else -> GlueckBadgeTone.Neutral
                                    },
                                )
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

            Box(modifier = Modifier.height(1.dp).testTag("scroll_bottom_anchor"))
        }

        // Bottom pinned CTA matching Figma ("Gửi yêu cầu thay ca")
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = spacing.screenPadding, end = spacing.screenPadding, top = spacing.sm, bottom = 24.dp),
        ) {
            Button(
                onClick = {
                    val primaryCand = req?.candidates?.firstOrNull { !it.hasOverlapConflict }
                    if (req != null && primaryCand != null) {
                        if (!primaryCand.offered) {
                            onRecordOffer(primaryCand.candidateId)
                        } else {
                            onConfirmReplace(primaryCand.candidateId, req.revision)
                        }
                    }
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
                    text = stringResource(R.string.g4_figma_s23_cta),
                    style = MaterialTheme.typography.titleMedium,
                    color = extended.onSaveCta,
                )
            }
        }
    }
}

@Composable
private fun S23HelperAvatar(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    @DrawableRes avatarRes: Int? = null,
    initials: String = "",
) {
    val extended = GlueckTheme.colors
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(2.dp),
    ) {
        GlueckAvatar(
            initials = initials,
            avatarRes = avatarRes,
            sizeDp = 50.dp,
            borderWidth = if (selected) 2.dp else 0.dp,
            borderColor = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
        )
        Text(
            text = label,
            style = (if (selected) GlueckTextStyles.label12Medium.copy(fontWeight = FontWeight.Bold) else GlueckTextStyles.body12Regular).scaledForEasyMode(),
            color = if (selected) MaterialTheme.colorScheme.onSurface else extended.textMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun S23AddHelperAvatar(
    label: String,
    onClick: () -> Unit,
) {
    val extended = GlueckTheme.colors
    val strokeColor = extended.borderStrong
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(2.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(50.dp),
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawCircle(
                    color = strokeColor,
                    style = Stroke(
                        width = 1.5.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f),
                    ),
                )
            }
            Text(
                text = "+",
                style = MaterialTheme.typography.titleLarge,
                color = extended.textSecondary,
            )
        }
        Text(
            text = label,
            style = GlueckTextStyles.body12Regular.scaledForEasyMode(),
            color = extended.textMuted,
        )
    }
}

private const val S23_PREVIEW_DEVICE = "spec:width=412dp,height=915dp,dpi=420"

private fun previewS23State(): S23UiState = S23UiState(
    replacement = ShiftReplacementItem(
        requestId = "shift-req-01",
        shiftId = "shift-01",
        shiftTimeLabel = "2026-12-16 · 18:00",
        originalHelperName = "Cô Mai",
        reason = "Bận việc gia đình",
        scopePreview = "MEDICATION + CARE_TASKS_HANDOFF",
        pendingTasksCount = 2,
        revision = 1L,
        status = ReplacementStatus.OPEN,
        candidates = listOf(
            ReplacementCandidate("c-1", "Chị Hoa", hasOverlapConflict = false, offered = false),
            ReplacementCandidate("c-2", "Anh Tuấn", hasOverlapConflict = true),
        ),
    ),
)

@Preview(name = "S23 Light VI", showBackground = true, device = S23_PREVIEW_DEVICE)
@Composable
private fun PreviewS23Light() {
    GlueckTheme(darkTheme = false, easyMode = false) {
        S23ShiftReplacementContent(previewS23State(), {}, {}, { _, _ -> }, {}, {})
    }
}

@Preview(name = "S23 Dark Normal", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES, device = S23_PREVIEW_DEVICE)
@Composable
private fun PreviewS23Dark() {
    GlueckTheme(darkTheme = true, easyMode = false) {
        S23ShiftReplacementContent(previewS23State(), {}, {}, { _, _ -> }, {}, {})
    }
}

@Preview(name = "S23 Light EasyMode", showBackground = true, device = S23_PREVIEW_DEVICE)
@Composable
private fun PreviewS23Easy() {
    GlueckTheme(darkTheme = false, easyMode = true) {
        S23ShiftReplacementContent(previewS23State(), {}, {}, { _, _ -> }, {}, {})
    }
}
