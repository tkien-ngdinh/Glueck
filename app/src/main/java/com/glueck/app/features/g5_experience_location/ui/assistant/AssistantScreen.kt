package com.glueck.app.features.g5_experience_location.ui.assistant

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SmartToy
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
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.glueck.app.R
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.navigation.GlueckScreen
import com.glueck.app.core.ui.GlueckBadgeTone
import com.glueck.app.core.ui.GlueckButton
import com.glueck.app.core.ui.GlueckButtonVariant
import com.glueck.app.core.ui.GlueckCard
import com.glueck.app.core.ui.GlueckStatusBadge
import com.glueck.app.core.ui.GlueckTextField
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g5_experience_location.model.AssistantActionKind
import com.glueck.app.features.g5_experience_location.model.AssistantMessage
import com.glueck.app.features.g5_experience_location.model.AssistantPendingAction
import com.glueck.app.features.g5_experience_location.ui.common.G5ActionRow
import com.glueck.app.features.g5_experience_location.ui.common.G5BodyText
import com.glueck.app.features.g5_experience_location.ui.common.G5CardColumn
import com.glueck.app.features.g5_experience_location.ui.common.G5ChoiceChip
import com.glueck.app.features.g5_experience_location.ui.common.G5HeroCard
import com.glueck.app.features.g5_experience_location.ui.common.G5Notice
import com.glueck.app.features.g5_experience_location.ui.common.G5Screen
import com.glueck.app.features.g5_experience_location.ui.common.G5SectionTitle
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
    G5Screen(titleRes = GlueckScreen.S14VietnameseAssistant.titleRes, onBack = onBack) {
        G5HeroCard {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(GlueckTheme.spacing.sm),
            ) {
                Icon(imageVector = Icons.Rounded.SmartToy, contentDescription = null)
                Text(
                    text = stringResource(R.string.g5_s14_intro),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }

        G5Notice(errorRes, isError = true)

        G5StateHost(state = state, onRetry = onRetry, emptyRes = R.string.g5_s14_intro) { messages ->
            G5CardColumn {
                G5SectionTitle(R.string.g5_s14_quick_prompts)
                val prompts = listOf(
                    stringResource(R.string.g5_s14_prompt_meds),
                    stringResource(R.string.g5_s14_prompt_vitals),
                    stringResource(R.string.g5_s14_prompt_cabinet),
                    stringResource(R.string.g5_s14_prompt_ice),
                )
                G5ActionRow {
                    prompts.forEach { prompt ->
                        G5ChoiceChip(
                            label = prompt,
                            selected = false,
                            enabled = !sending,
                            onClick = { onSendQuery(prompt) },
                        )
                    }
                }
                GlueckTextField(
                    value = inputText,
                    onValueChange = onUpdateInput,
                    label = stringResource(R.string.g5_s14_input_label),
                    enabled = !sending,
                )
                GlueckButton(
                    text = stringResource(R.string.g5_s14_send),
                    onClick = { onSendQuery(inputText) },
                    enabled = inputText.isNotBlank(),
                    loading = sending,
                    leadingIcon = Icons.AutoMirrored.Rounded.Send,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            messages.forEach { msg ->
                if (msg.isFromUser) {
                    GlueckCard(containerColor = MaterialTheme.colorScheme.secondaryContainer) {
                        Text(
                            text = msg.text,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                } else {
                    AssistantReplyCard(
                        message = msg,
                        onConfirm = { onConfirmAction(msg.messageId) },
                        onCancel = { onCancelAction(msg.messageId) },
                    )
                }
            }
        }
    }
}

@Composable
private fun AssistantReplyCard(
    message: AssistantMessage,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    G5CardColumn {
        G5BodyText(message.text)

        message.pendingAction?.let { action ->
            HorizontalDivider()
            Text(text = action.title, style = MaterialTheme.typography.titleSmall)
            G5BodyText(action.summary)
            G5BodyText(action.detail, muted = true)

            when (message.actionConfirmed) {
                null -> {
                    GlueckStatusBadge(
                        text = stringResource(R.string.g5_s14_status_awaiting),
                        tone = GlueckBadgeTone.Warning,
                        icon = Icons.Rounded.Schedule,
                    )
                    G5ActionRow {
                        GlueckButton(
                            text = stringResource(R.string.g5_s14_confirm_action),
                            onClick = onConfirm,
                            leadingIcon = Icons.Rounded.Check,
                        )
                        GlueckButton(
                            text = stringResource(R.string.g5_s14_cancel_action),
                            onClick = onCancel,
                            variant = GlueckButtonVariant.Secondary,
                            leadingIcon = Icons.Rounded.Close,
                        )
                    }
                }
                true -> {
                    GlueckStatusBadge(
                        text = stringResource(R.string.g5_s14_status_confirmed),
                        tone = GlueckBadgeTone.Success,
                        icon = Icons.Rounded.CheckCircle,
                    )
                }
                false -> {
                    GlueckStatusBadge(
                        text = stringResource(R.string.g5_s14_status_cancelled),
                        tone = GlueckBadgeTone.Neutral,
                        icon = Icons.Rounded.Close,
                    )
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Preview(showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AssistantScreenPreview() {
    GlueckTheme {
        AssistantScreen(
            state = UiState.Success(
                listOf(
                    AssistantMessage(
                        messageId = "u1",
                        isFromUser = true,
                        text = "Hôm nay cần uống thuốc gì?",
                        timestampEpochMillis = 0L,
                    ),
                    AssistantMessage(
                        messageId = "b1",
                        isFromUser = false,
                        text = "Tôi đã chuẩn bị đề xuất nhắc uống lúc 19:00. Vui lòng xác nhận.",
                        timestampEpochMillis = 0L,
                        pendingAction = AssistantPendingAction(
                            actionId = "a1",
                            kind = AssistantActionKind.CREATE_MEDICATION_REMINDER,
                            title = "Xác nhận đặt nhắc uống thuốc",
                            summary = "Tạo nhắc lịch 19:00 cho Metformin 500mg.",
                            detail = "Trợ lý không tự ý thay đổi nếu chưa có xác nhận.",
                        ),
                        actionConfirmed = null,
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
