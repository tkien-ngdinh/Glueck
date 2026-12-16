package com.glueck.app.features.g5_experience_location.ui.assistant

import android.content.res.Configuration
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.LocalCafe
import androidx.compose.material.icons.rounded.Add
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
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
import com.glueck.app.core.ui.GlueckStatusBadge
import com.glueck.app.core.ui.UiState
import com.glueck.app.core.ui.glueckAssistantBannerMesh
import com.glueck.app.core.ui.glueckAssistantOrbMesh
import com.glueck.app.core.ui.glueckMicOrbMesh
import com.glueck.app.core.ui.glueckPageBackground
import com.glueck.app.features.g5_experience_location.model.AssistantActionItem
import com.glueck.app.features.g5_experience_location.model.AssistantActionKind
import com.glueck.app.features.g5_experience_location.model.AssistantMessage
import com.glueck.app.features.g5_experience_location.model.AssistantPendingAction
import com.glueck.app.features.g5_experience_location.ui.common.G5Notice
import com.glueck.app.features.g5_experience_location.ui.common.G5StateHost

@Composable
fun AssistantRoute(
    onBack: () -> Unit,
    viewModel: AssistantViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val input by viewModel.inputText.collectAsStateWithLifecycle()
    val sending by viewModel.sending.collectAsStateWithLifecycle()
    val errorRes by viewModel.errorRes.collectAsStateWithLifecycle()

    AssistantScreen(
        state = state,
        inputText = input,
        sending = sending,
        errorRes = errorRes,
        onBack = onBack,
        onRetry = viewModel::retry,
        onUpdateInput = viewModel::updateInput,
        onSendQuery = { viewModel.sendQuery(it) },
        onConfirmAction = viewModel::confirmAction,
        onCancelAction = viewModel::cancelAction,
    )
}

@Composable
fun AssistantScreen(
    state: UiState<List<AssistantMessage>>,
    inputText: String,
    sending: Boolean,
    errorRes: Int?,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onUpdateInput: (String) -> Unit,
    onSendQuery: (String) -> Unit,
    onConfirmAction: (String) -> Unit,
    onCancelAction: (String) -> Unit,
) {
    val extended = GlueckTheme.colors
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.2f
    val isEasy = GlueckTheme.isEasyMode
    val screenBg = if (isDark) Color(0xFF111112) else Color(0xFFF4F4F5)
    val cardBg = if (isDark) Color(0xFF1C1C1E) else Color.White
    val onScreenBg = if (isDark) Color(0xFFF5F5F7) else Color(0xFF101828)
    val statusColor = if (isDark) Color(0xFF32D583) else Color(0xFF12B76A)
    val demoPrompt = stringResource(R.string.g5_s14_prompt_figma_demo)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .then(
                if (isDark) {
                    Modifier.glueckPageBackground(showBottomGlow = true)
                } else {
                    Modifier.background(screenBg)
                },
            )
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        // Header matching Figma S14 (2062:5867 / 2062:6018, y=52..100)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                shape = CircleShape,
                color = cardBg,
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onBack),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        painter = painterResource(R.drawable.ic_chevron_left),
                        contentDescription = stringResource(R.string.nav_back),
                        tint = onScreenBg,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.size(10.dp))
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .glueckAssistantOrbMesh(),
            )
            Spacer(modifier = Modifier.size(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.g5_s14_header_title),
                    style = GlueckTextStyles.title16Medium.copy(
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.45).sp,
                    ).scaledForEasyMode(),
                    color = onScreenBg,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { heading() },
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(statusColor),
                    )
                    Text(
                        text = stringResource(R.string.g5_s14_header_status),
                        style = GlueckTextStyles.body13Regular.scaledForEasyMode().copy(
                            letterSpacing = (-0.25).sp,
                        ),
                        color = statusColor,
                    )
                }
            }
            Surface(
                shape = CircleShape,
                color = cardBg,
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable { onRetry() },
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Outlined.Edit,
                        contentDescription = null,
                        tint = onScreenBg,
                        modifier = Modifier.size(19.dp),
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            Spacer(modifier = Modifier.height(18.dp))
            G5Notice(errorRes, isError = true)

            G5StateHost(state = state, onRetry = onRetry, emptyRes = R.string.g5_s14_intro) { messages ->
                Column {
                messages.forEachIndexed { idx, msg ->
                    if (msg.isFromUser) {
                        if (idx > 0) Spacer(modifier = Modifier.height(14.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            Surface(
                                shape = RoundedCornerShape(
                                    topStart = 20.dp,
                                    topEnd = 20.dp,
                                    bottomStart = 20.dp,
                                    bottomEnd = 4.dp,
                                ),
                                color = if (isDark) Color(0xFFF5F5F7) else Color(0xFF101828),
                                modifier = if (isEasy) {
                                    Modifier.widthIn(max = 312.dp)
                                } else {
                                    Modifier
                                        .widthIn(min = 296.dp, max = 300.dp)
                                        .heightIn(min = 90.dp)
                                },
                            ) {
                                Text(
                                    text = msg.text,
                                    style = GlueckTextStyles.body15Regular.scaledForEasyMode().copy(
                                        fontSize = if (isEasy) 18.sp else 15.5.sp,
                                        lineHeight = if (isEasy) 25.sp else 21.sp,
                                        letterSpacing = (-0.2).sp,
                                    ),
                                    color = if (isDark) Color(0xFF101828) else Color.White,
                                    modifier = Modifier.padding(
                                        start = 18.dp,
                                        end = if (isEasy) 18.dp else 36.dp,
                                        top = 12.dp,
                                        bottom = 12.dp,
                                    ),
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                    } else {
                        AssistantReplyBlock(
                            message = msg,
                            cardBg = cardBg,
                            onSurface = onScreenBg,
                            isDark = isDark,
                            isEasy = isEasy,
                            onConfirm = { onConfirmAction(msg.messageId) },
                            onCancel = { onCancelAction(msg.messageId) },
                        )
                        if (idx < messages.lastIndex) {
                            Spacer(modifier = Modifier.height(16.dp))
                        }
                    }
                }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // 3 Figma S14 Suggestion Pills
            val chips = listOf(
                stringResource(R.string.g5_s14_chip_change_time) to stringResource(R.string.g5_s14_prompt_meds),
                stringResource(R.string.g5_s14_chip_pick_person) to stringResource(R.string.g5_s14_prompt_cabinet),
                stringResource(R.string.g5_s14_chip_scan_doc) to stringResource(R.string.g5_s14_prompt_vitals),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                chips.forEach { (label, query) ->
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = cardBg,
                        border = BorderStroke(1.dp, if (isDark) Color(0xFF28282B) else Color(0xFFE4E7EC)),
                        modifier = Modifier
                            .heightIn(min = 36.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .clickable(enabled = !sending) { onSendQuery(query) },
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 22.dp, vertical = 9.dp),
                        ) {
                            Text(
                                text = label,
                                style = GlueckTextStyles.label14Medium.scaledForEasyMode(),
                                color = onScreenBg,
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
        }

        // Floating Bottom Composer (64dp pill matching Figma y=821..885)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 6.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(32.dp),
                color = cardBg,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Surface(
                        shape = CircleShape,
                        color = if (isDark) Color(0xFF28282B) else Color(0xFFF2F4F7),
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .clickable(enabled = !sending) { onSendQuery(demoPrompt) },
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = null,
                                tint = onScreenBg,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }

                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (inputText.isEmpty()) {
                            Text(
                                text = stringResource(R.string.g5_s14_input_hint),
                                style = GlueckTextStyles.body15Regular.scaledForEasyMode().copy(
                                    fontSize = 16.sp,
                                ),
                                color = extended.textMuted,
                            )
                        }
                        BasicTextField(
                            value = inputText,
                            onValueChange = onUpdateInput,
                            enabled = !sending,
                            textStyle = GlueckTextStyles.body15Regular.scaledForEasyMode().copy(
                                fontSize = 16.sp,
                                color = onScreenBg,
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .glueckMicOrbMesh()
                            .clickable(enabled = !sending) {
                                val targetQuery = if (inputText.isNotBlank()) inputText else demoPrompt
                                onSendQuery(targetQuery)
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (inputText.isNotBlank()) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Send,
                                contentDescription = stringResource(R.string.g5_s14_send),
                                tint = Color.White,
                                modifier = Modifier.size(21.dp),
                            )
                        } else {
                            Icon(
                                painter = painterResource(R.drawable.ic_mic),
                                contentDescription = stringResource(R.string.g5_s14_send),
                                tint = Color.White,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AssistantReplyBlock(
    message: AssistantMessage,
    cardBg: Color,
    onSurface: Color,
    isDark: Boolean,
    isEasy: Boolean,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    val extended = GlueckTheme.colors

    Column {
        Text(
            text = message.text,
            style = GlueckTextStyles.body15Regular.scaledForEasyMode().copy(
                fontSize = if (isEasy) 18.sp else 15.5.sp,
                lineHeight = if (isEasy) 25.sp else 22.sp,
            ),
            color = if (isDark) Color(0xFFE4E4E7) else Color(0xFF344054),
        )

        val action = message.pendingAction
        if (action != null) {
            Spacer(modifier = Modifier.height(13.dp))
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = cardBg,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(bottom = 13.dp),
                ) {
                    val statusRes = when (message.actionConfirmed) {
                        null -> R.string.g5_s14_proposed_pending
                        true -> R.string.g5_s14_proposed_confirmed
                        false -> R.string.g5_s14_proposed_cancelled
                    }

                    Box(
                        modifier = Modifier
                            .padding(8.dp)
                            .fillMaxWidth()
                            .then(
                                if (isEasy) {
                                    Modifier.heightIn(min = 78.dp)
                                } else {
                                    Modifier.height(78.dp)
                                },
                            )
                            .clip(RoundedCornerShape(20.dp))
                            .glueckAssistantBannerMesh(cornerRadius = 20.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        val subtitleStyle = GlueckTextStyles.body13Regular.copy(
                            fontSize = if (isEasy) 15.sp else 13.sp,
                        )
                        val titleStyle = MaterialTheme.typography.titleLarge.copy(
                            fontSize = 23.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.6).sp,
                        )
                        val pillTextStyle = GlueckTextStyles.label13Medium.copy(
                            fontSize = if (isEasy) 14.sp else 13.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        if (isEasy) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(end = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.g5_s14_proposed_title),
                                        style = subtitleStyle,
                                        color = Color(0xFFCAF0E9),
                                    )
                                    Text(
                                        text = action.title,
                                        style = titleStyle,
                                        color = Color.White,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = Color.White.copy(alpha = 0.16f),
                                    modifier = Modifier.heightIn(min = 32.dp),
                                ) {
                                    Text(
                                        text = stringResource(statusRes),
                                        style = pillTextStyle,
                                        color = Color.White,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                                    )
                                }
                            }
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                            ) {
                                Column(
                                    modifier = Modifier.align(Alignment.CenterStart),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.g5_s14_proposed_title),
                                        style = subtitleStyle,
                                        color = Color(0xFFCAF0E9),
                                    )
                                    Text(
                                        text = action.title,
                                        style = titleStyle,
                                        color = Color.White,
                                        maxLines = 1,
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = Color.White.copy(alpha = 0.16f),
                                    modifier = Modifier
                                        .align(Alignment.CenterEnd)
                                        .heightIn(min = 32.dp),
                                ) {
                                    Text(
                                        text = stringResource(statusRes),
                                        style = pillTextStyle,
                                        color = Color.White,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                                    )
                                }
                            }
                        }
                    }

                    val rows = action.items.ifEmpty {
                        listOf(
                            AssistantActionItem(
                                title = action.summary,
                                subtitle = action.detail,
                                trailing = "",
                            ),
                        )
                    }

                    Column(
                        modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp),
                    ) {
                        rows.forEachIndexed { idx, item ->
                            val iconBg = when (idx % 3) {
                                0 -> if (isDark) Color(0xFF183435) else Color(0xFFCAF0E9)
                                1 -> if (isDark) Color(0xFF3B2C1B) else Color(0xFFFEF6EE)
                                else -> if (isDark) Color(0xFF172D2F) else Color(0xFFEAF8F5)
                            }
                            val iconTint = when (idx % 3) {
                                0 -> if (isDark) Color(0xFF8BE2E3) else Color(0xFF006B6D)
                                1 -> if (isDark) Color(0xFFFDBA74) else Color(0xFFB54708)
                                else -> if (isDark) Color(0xFFA5B4FC) else Color(0xFF4F46E5)
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(iconBg),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    when (idx % 3) {
                                        0 -> Icon(
                                            imageVector = Icons.Outlined.DirectionsCar,
                                            contentDescription = null,
                                            tint = iconTint,
                                            modifier = Modifier.size(20.dp),
                                        )
                                        1 -> Icon(
                                            imageVector = Icons.Outlined.LocalCafe,
                                            contentDescription = null,
                                            tint = iconTint,
                                            modifier = Modifier.size(20.dp),
                                        )
                                        else -> Icon(
                                            imageVector = Icons.Outlined.Inventory2,
                                            contentDescription = null,
                                            tint = iconTint,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.size(12.dp))
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = item.title,
                                        style = GlueckTextStyles.label14Bold.scaledForEasyMode().copy(
                                            fontSize = if (isEasy) 18.sp else 15.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            letterSpacing = (-0.3).sp,
                                        ),
                                        color = onSurface,
                                    )
                                    Text(
                                        text = item.subtitle,
                                        style = GlueckTextStyles.body12Regular.scaledForEasyMode().copy(
                                            fontSize = if (isEasy) 15.sp else 13.sp,
                                        ),
                                        color = extended.textMuted,
                                    )
                                }
                                if (item.trailing.isNotBlank()) {
                                    Text(
                                        text = item.trailing,
                                        style = GlueckTextStyles.label14Medium.scaledForEasyMode().copy(
                                            fontSize = if (isEasy) 17.sp else 15.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        ),
                                        color = onSurface,
                                        modifier = Modifier.padding(end = 6.dp),
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    when (message.actionConfirmed) {
                        null -> Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = if (isDark) Color(0xFFF5F5F7) else Color(0xFF101828),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 50.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable(onClick = onConfirm),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = stringResource(R.string.g5_s14_confirm_short),
                                        style = GlueckTextStyles.title15SemiBold.scaledForEasyMode().copy(
                                            fontSize = if (isEasy) 18.sp else 16.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        ),
                                        color = if (isDark) Color(0xFF101828) else Color.White,
                                    )
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = cardBg,
                                border = BorderStroke(1.dp, extended.cardBorder),
                                modifier = Modifier
                                    .widthIn(min = 74.dp)
                                    .heightIn(min = 50.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable(onClick = onCancel),
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = 18.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.g5_s14_edit_short),
                                        style = GlueckTextStyles.label14Medium.scaledForEasyMode().copy(
                                            fontSize = if (isEasy) 17.sp else 15.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        ),
                                        color = onSurface,
                                    )
                                }
                            }
                        }

                        true -> Box(modifier = Modifier.padding(horizontal = 12.dp)) {
                            GlueckStatusBadge(
                                text = stringResource(R.string.g5_s14_status_confirmed),
                                tone = GlueckBadgeTone.Success,
                            )
                        }

                        false -> Box(modifier = Modifier.padding(horizontal = 12.dp)) {
                            GlueckStatusBadge(
                                text = stringResource(R.string.g5_s14_status_cancelled),
                                tone = GlueckBadgeTone.Neutral,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Preview(showBackground = true, locale = "vi")
@Preview(showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES, locale = "vi")
@Composable
private fun AssistantScreenPreview() {
    GlueckTheme {
        AssistantScreen(
            state = UiState.Success(
                listOf(
                    AssistantMessage(
                        messageId = "u1",
                        isFromUser = true,
                        text = "Nhắc mình chuẩn bị hồ sơ khám cho mẹ lúc 4 giờ chiều, rồi gửi nhắc việc cho Hà nhé.",
                        timestampEpochMillis = 1_760_000_000_000L,
                    ),
                    AssistantMessage(
                        messageId = "b1",
                        isFromUser = false,
                        text = "Mình đã chuẩn bị các hành động.\nHãy kiểm tra trước khi xác nhận.",
                        timestampEpochMillis = 1_760_000_001_000L,
                        pendingAction = AssistantPendingAction(
                            actionId = "a1",
                            kind = AssistantActionKind.CREATE_MEDICATION_REMINDER,
                            title = "3 mục · cần xác nhận",
                            summary = "Chuẩn bị hồ sơ · Nhắc lúc 16:00 · Nhắn cho Hà",
                            detail = "Dữ liệu chỉ được áp dụng khi bạn bấm Xác nhận.",
                            items = listOf(
                                AssistantActionItem("Chuẩn bị hồ sơ", "Mẹ · lịch khám hôm nay", "1 việc"),
                                AssistantActionItem("Nhắc lúc 16:00", "Nhắc trên thiết bị này", "16:00"),
                                AssistantActionItem("Nhắn cho Hà", "Kênh chăm sóc gia đình", "1 tin"),
                            ),
                        ),
                    ),
                ),
            ),
            inputText = "",
            sending = false,
            errorRes = null,
            onBack = {},
            onRetry = {},
            onUpdateInput = {},
            onSendQuery = {},
            onConfirmAction = {},
            onCancelAction = {},
        )
    }
}
