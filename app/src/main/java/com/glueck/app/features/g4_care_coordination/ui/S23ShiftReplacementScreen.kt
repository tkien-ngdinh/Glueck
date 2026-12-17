package com.glueck.app.features.g4_care_coordination.ui

import android.content.res.Configuration
import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.SolidColor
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
 * Binds helper selection strictly to real [ReplacementCandidate.candidateId] values,
 * keeps offer submission separate from final replacement confirmation, and disables the CTA
 * whenever no eligible candidate is selected.
 */
@Composable
fun S23ShiftReplacementScreen(
    onNavigateBack: () -> Unit,
    onOpenInviteHelper: () -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: S23ShiftReplacementViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    S23ShiftReplacementContent(
        state = state,
        onNavigateBack = onNavigateBack,
        onOpenInviteHelper = onOpenInviteHelper,
        onSelectCandidate = viewModel::selectCandidate,
        onHandoffNoteChanged = viewModel::onHandoffNoteChanged,
        onSendOfferForSelected = viewModel::sendReplacementOfferForSelected,
        onRecordOffer = { candidateId -> viewModel.recordCandidateOffer(candidateId, state.handoffNoteInput) },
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
    onOpenInviteHelper: () -> Unit,
    onSelectCandidate: (String) -> Unit,
    onHandoffNoteChanged: (String) -> Unit,
    onSendOfferForSelected: () -> Unit,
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

    val req = state.replacement
    val allCandidates = req?.candidates.orEmpty()
    val filteredCandidates = if (searchQuery.isBlank()) {
        allCandidates
    } else {
        allCandidates.filter { it.displayName.contains(searchQuery.trim(), ignoreCase = true) }
    }
    val selectedCandidate = state.selectedCandidate
    val activeReceiverName = selectedCandidate?.displayName ?: "—"

    Column(
        modifier = modifier
            .fillMaxSize()
            .glueckPageBackground(showBottomGlow = true)
            .statusBarsPadding()
            .imePadding(),
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(start = spacing.screenPadding, end = spacing.screenPadding, top = 0.dp, bottom = spacing.md),
            verticalArrangement = Arrangement.spacedBy(12.dp),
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

            // Search + Real Candidate Avatars Card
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

                    if (filteredCandidates.isEmpty()) {
                        Text(
                            text = stringResource(R.string.g4_s23_no_matching_candidates),
                            style = GlueckTextStyles.body13Regular.scaledForEasyMode(),
                            color = extended.textMuted,
                            modifier = Modifier.fillMaxWidth(),
                            textAlign = TextAlign.Center,
                        )
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            filteredCandidates.forEachIndexed { idx, candidate ->
                                val avatarRes = when (idx % 3) {
                                    0 -> R.drawable.avatar_ha
                                    1 -> R.drawable.avatar_me
                                    else -> R.drawable.avatar_minh_anh
                                }
                                S23HelperAvatar(
                                    label = candidate.displayName,
                                    avatarRes = avatarRes,
                                    initials = initialsOf(candidate.displayName),
                                    selected = candidate.candidateId == state.selectedCandidateId,
                                    hasConflict = candidate.hasOverlapConflict,
                                    onClick = { onSelectCandidate(candidate.candidateId) },
                                )
                            }
                            S23AddHelperAvatar(
                                label = stringResource(R.string.g4_figma_s02_avatar_add),
                                onClick = onOpenInviteHelper,
                            )
                        }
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
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = stringResource(R.string.g4_figma_s23_receiver_prefix, activeReceiverName),
                        style = GlueckTextStyles.body13Regular.scaledForEasyMode(),
                        color = extended.textMuted,
                    )

                    if (selectedCandidate?.hasOverlapConflict == true) {
                        GlueckStatusBadge(
                            text = stringResource(R.string.g4_s23_candidate_overlap),
                            tone = GlueckBadgeTone.Danger,
                        )
                    } else if (selectedCandidate?.offered == true) {
                        GlueckStatusBadge(
                            text = stringResource(R.string.g4_s23_candidate_offered),
                            tone = GlueckBadgeTone.Success,
                        )
                    }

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
                                fontSize = 48.sp,
                                lineHeight = 50.sp,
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

                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = Color.Transparent,
                        border = BorderStroke(1.dp, extended.cardBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 42.dp),
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                        ) {
                            if (state.handoffNoteInput.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.g4_figma_s23_note_placeholder),
                                    style = GlueckTextStyles.body15Regular.scaledForEasyMode(),
                                    color = extended.textSecondary,
                                    textAlign = TextAlign.Center,
                                )
                            }
                            BasicTextField(
                                value = state.handoffNoteInput,
                                onValueChange = onHandoffNoteChanged,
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
                color = if (isDark) extended.statTintPrimary else MaterialTheme.colorScheme.surface,
                border = BorderStroke(
                    width = 1.dp,
                    color = extended.navPillBorder.copy(alpha = if (isDark) 0.45f else 0.85f),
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
                            text = when {
                                selectedCandidate?.hasOverlapConflict == true ->
                                    stringResource(R.string.g4_s23_selected_conflict_hint)
                                selectedCandidate?.offered == true ->
                                    stringResource(R.string.g4_s23_selected_offered_hint)
                                else -> stringResource(R.string.g4_figma_s23_info_sub)
                            },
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

            // Candidate offer, explicit confirmation & cancel controls shown on "Ca trực" / "Lịch sử" tabs or via "Xem ca"
            if (selectedTopMode != 1 && req != null) {
                Spacer(modifier = Modifier.height(4.dp))
                if (req.handoffNote.isNotBlank()) {
                    GlueckCard(border = null) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = stringResource(R.string.g4_figma_s23_note_placeholder),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = req.handoffNote,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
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
                    val isFinalized = req.status == ReplacementStatus.REPLACED || req.status == ReplacementStatus.CANCELED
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
                            if (!isFinalized) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                                ) {
                                    GlueckButton(
                                        text = stringResource(R.string.g4_s23_btn_record_offer),
                                        onClick = { onRecordOffer(cand.candidateId) },
                                        enabled = !cand.hasOverlapConflict && !cand.offered,
                                        variant = GlueckButtonVariant.Secondary,
                                        modifier = Modifier.weight(1f),
                                    )
                                    GlueckButton(
                                        text = stringResource(R.string.g4_s23_btn_confirm_replace),
                                        onClick = { onConfirmReplace(cand.candidateId, req.revision) },
                                        enabled = !cand.hasOverlapConflict && cand.offered,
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

        // Bottom pinned CTA: sends offer strictly for the selected eligible candidate (never auto-confirms)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = spacing.screenPadding, end = spacing.screenPadding, top = spacing.sm, bottom = 30.dp),
        ) {
            Button(
                onClick = onSendOfferForSelected,
                enabled = state.canSubmitReplacementOffer,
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
    hasConflict: Boolean,
    onClick: () -> Unit,
    @DrawableRes avatarRes: Int? = null,
    initials: String = "",
) {
    val extended = GlueckTheme.colors
    val borderColor = when {
        selected && hasConflict -> extended.danger
        selected -> MaterialTheme.colorScheme.primary
        hasConflict -> extended.danger.copy(alpha = 0.45f)
        else -> Color.Transparent
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .widthIn(min = 56.dp, max = 80.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(2.dp),
    ) {
        GlueckAvatar(
            initials = initials,
            avatarRes = avatarRes,
            sizeDp = 50.dp,
            borderWidth = if (selected || hasConflict) 2.dp else 0.dp,
            borderColor = borderColor,
        )
        Text(
            text = label,
            style = (if (selected) GlueckTextStyles.label12Medium.copy(fontWeight = FontWeight.Bold) else GlueckTextStyles.body12Regular).scaledForEasyMode(),
            color = when {
                hasConflict -> extended.danger
                selected -> MaterialTheme.colorScheme.onSurface
                else -> extended.textMuted
            },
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
            .widthIn(min = 56.dp, max = 80.dp)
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
            maxLines = 1,
        )
    }
}

private fun initialsOf(name: String): String =
    name.trim().split(" ").filter { it.isNotEmpty() }.takeLast(2).map { it.first().uppercaseChar() }.joinToString("")

private const val S23_PREVIEW_DEVICE = "spec:width=412dp,height=915dp,dpi=420"

private fun previewS23State(): S23UiState = S23UiState(
    selectedCandidateId = "cand-01",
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
            ReplacementCandidate("cand-01", "Chị Hoa", hasOverlapConflict = false, offered = false),
            ReplacementCandidate("cand-02", "Anh Tuấn", hasOverlapConflict = true),
            ReplacementCandidate("cand-03", "Nguyễn Thu Hà", hasOverlapConflict = false, offered = false),
        ),
    ),
)

@Preview(name = "S23 Light VI", showBackground = true, device = S23_PREVIEW_DEVICE)
@Composable
private fun PreviewS23Light() {
    GlueckTheme(darkTheme = false, easyMode = false) {
        S23ShiftReplacementContent(previewS23State(), {}, {}, {}, {}, {}, {}, { _, _ -> }, {}, {})
    }
}

@Preview(name = "S23 Dark Normal", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES, device = S23_PREVIEW_DEVICE)
@Composable
private fun PreviewS23Dark() {
    GlueckTheme(darkTheme = true, easyMode = false) {
        S23ShiftReplacementContent(previewS23State(), {}, {}, {}, {}, {}, {}, { _, _ -> }, {}, {})
    }
}

@Preview(name = "S23 Light EasyMode", showBackground = true, device = S23_PREVIEW_DEVICE)
@Composable
private fun PreviewS23Easy() {
    GlueckTheme(darkTheme = false, easyMode = true) {
        S23ShiftReplacementContent(previewS23State(), {}, {}, {}, {}, {}, {}, { _, _ -> }, {}, {})
    }
}
