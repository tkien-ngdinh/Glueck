package com.glueck.app.features.g5_experience_location.ui.assistant

import android.Manifest
import android.content.pm.PackageManager
import android.content.res.Configuration
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Medication
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.glueck.app.R
import com.glueck.app.core.designsystem.GlueckTextStyles
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.designsystem.scaledForEasyMode
import com.glueck.app.core.navigation.GlueckScreen
import com.glueck.app.core.navigation.ScreenId
import com.glueck.app.core.ui.GlueckBadgeTone
import com.glueck.app.core.ui.GlueckButton
import com.glueck.app.core.ui.GlueckButtonVariant
import com.glueck.app.core.ui.GlueckCard
import com.glueck.app.core.ui.GlueckStatusBadge
import com.glueck.app.core.ui.UiState
import com.glueck.app.core.ui.glueckAssistantBannerMesh
import com.glueck.app.core.ui.glueckAssistantOrbMesh
import com.glueck.app.core.ui.glueckMicOrbMesh
import com.glueck.app.core.ui.glueckPageBackground
import com.glueck.app.core.ui.glueckProfileHeroMesh
import com.glueck.app.features.g5_experience_location.model.AssistantActionItem
import com.glueck.app.features.g5_experience_location.model.AssistantActionKind
import com.glueck.app.features.g5_experience_location.model.AssistantMessage
import com.glueck.app.features.g5_experience_location.model.AssistantPendingAction
import com.glueck.app.features.g5_experience_location.ui.common.G5Notice
import com.glueck.app.features.g5_experience_location.ui.common.G5StateHost
import com.glueck.app.features.g5_experience_location.ui.common.G5TtsSpeaker
import java.util.Locale

@Composable
fun AssistantRoute(
    onBack: () -> Unit,
    onOpenScreen: (GlueckScreen, String?) -> Unit = { _, _ -> },
    viewModel: AssistantViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val input by viewModel.inputText.collectAsStateWithLifecycle()
    val sending by viewModel.sending.collectAsStateWithLifecycle()
    val errorRes by viewModel.errorRes.collectAsStateWithLifecycle()
    val aiConsentEnabled by viewModel.aiConsentEnabled.collectAsStateWithLifecycle()
    val speakingMessageId by viewModel.speakingMessageId.collectAsStateWithLifecycle()
    val activeProfileId by viewModel.activeProfileId.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val voiceLanguageTag = remember(configuration) {
        val locale = AppCompatDelegate.getApplicationLocales().get(0) ?: Locale.getDefault()
        if (locale.language.equals("en", ignoreCase = true)) "en-US" else "vi-VN"
    }

    val ttsSpeaker = remember(context) {
        G5TtsSpeaker(context) { utteranceId -> viewModel.stopSpeaking(utteranceId) }
    }
    val voiceController = remember(context) {
        AssistantVoiceController(context) { transcript -> viewModel.updateInput(transcript) }
    }
    val voiceState by voiceController.state.collectAsStateWithLifecycle()

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            viewModel.stopSpeaking()
            ttsSpeaker.stop()
            voiceController.startListening(voiceLanguageTag)
        } else {
            voiceController.reportPermissionDenied()
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshConsent()
            } else if (event == Lifecycle.Event.ON_STOP) {
                voiceController.stopListening()
                ttsSpeaker.stop()
                viewModel.stopSpeaking()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            voiceController.destroy()
            ttsSpeaker.shutdown()
            viewModel.stopSpeaking()
        }
    }

    LaunchedEffect(activeProfileId) {
        voiceController.stopListening()
        ttsSpeaker.stop()
        viewModel.stopSpeaking()
    }

    val latestState by rememberUpdatedState(state)
    val latestVoiceLanguageTag by rememberUpdatedState(voiceLanguageTag)
    LaunchedEffect(speakingMessageId) {
        val targetId = speakingMessageId
        if (targetId == null) {
            ttsSpeaker.stop()
        } else {
            val messages = (latestState as? UiState.Success)?.data.orEmpty()
            val msg = messages.firstOrNull { it.messageId == targetId }
            if (msg != null) {
                val started = ttsSpeaker.speak(msg.text, targetId, latestVoiceLanguageTag)
                if (!started) {
                    viewModel.stopSpeaking(targetId)
                    viewModel.reportTtsUnavailable()
                }
            } else {
                viewModel.stopSpeaking(targetId)
            }
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.navigationEvents.collect { (screenId, profileId) ->
            val screen = GlueckScreen.byScreenId(screenId)
            val arg = if (screen.argName == "profileId") profileId else screen.defaultSampleArg
            onOpenScreen(screen, arg)
        }
    }

    val openShortcut: (ScreenId) -> Unit = { screenId ->
        val screen = GlueckScreen.byScreenId(screenId)
        val arg = if (screen.argName == "profileId") activeProfileId else screen.defaultSampleArg
        onOpenScreen(screen, arg)
    }

    AssistantScreen(
        state = state,
        inputText = input,
        sending = sending,
        errorRes = errorRes,
        aiConsentEnabled = aiConsentEnabled,
        speakingMessageId = speakingMessageId,
        voiceState = voiceState,
        onBack = onBack,
        onRetry = viewModel::retry,
        onClearHistory = viewModel::clearHistory,
        onCancelRequest = viewModel::cancelPendingQuery,
        onUpdateInput = viewModel::updateInput,
        onSendQuery = { query ->
            voiceController.stopListening()
            viewModel.sendQuery(query)
        },
        onToggleMic = {
            if (voiceState is VoiceListenState.Listening) {
                voiceController.stopListening()
            } else {
                val hasPermission = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.RECORD_AUDIO,
                ) == PackageManager.PERMISSION_GRANTED
                if (hasPermission) {
                    viewModel.stopSpeaking()
                    ttsSpeaker.stop()
                    voiceController.startListening(voiceLanguageTag)
                } else {
                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            }
        },
        onToggleSpeak = viewModel::toggleSpeak,
        onConfirmAction = viewModel::confirmAction,
        onCancelAction = viewModel::cancelAction,
        onOpenShortcut = openShortcut,
    )
}

@Composable
fun AssistantScreen(
    state: UiState<List<AssistantMessage>>,
    inputText: String,
    sending: Boolean,
    errorRes: Int?,
    aiConsentEnabled: Boolean = true,
    speakingMessageId: String? = null,
    voiceState: VoiceListenState = VoiceListenState.Idle,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onClearHistory: () -> Unit = {},
    onCancelRequest: () -> Unit = {},
    onUpdateInput: (String) -> Unit,
    onSendQuery: (String) -> Unit,
    onToggleMic: () -> Unit = {},
    onToggleSpeak: (String) -> Unit = {},
    onConfirmAction: (String) -> Unit,
    onCancelAction: (String) -> Unit,
    onOpenShortcut: (ScreenId) -> Unit = {},
) {
    val extended = GlueckTheme.colors
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.2f
    val isEasy = GlueckTheme.isEasyMode
    val cardBg = MaterialTheme.colorScheme.surface
    val onScreenBg = MaterialTheme.colorScheme.onBackground
    val statusColor = when {
        !aiConsentEnabled -> extended.warning
        else -> extended.success
    }
    val statusLabel = stringResource(
        if (aiConsentEnabled) R.string.g5_s14_header_status else R.string.g5_s14_consent_off_status,
    )
    val demoPrompt = stringResource(R.string.g5_s14_prompt_figma_demo)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .then(
                if (isDark) {
                    Modifier.glueckPageBackground(showBottomGlow = true)
                } else {
                    Modifier.background(MaterialTheme.colorScheme.background)
                },
            )
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        // Header matching Figma V2 S14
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
                        text = statusLabel,
                        style = GlueckTextStyles.body13Regular.scaledForEasyMode(),
                        color = statusColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (aiConsentEnabled) {
                Surface(
                    shape = CircleShape,
                    color = cardBg,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onClearHistory),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = stringResource(R.string.g5_s14_clear_history),
                            tint = onScreenBg,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }

        if (!aiConsentEnabled) {
            ConsentOffContent(
                onOpenPrivacy = { onOpenShortcut(ScreenId.S16) },
                onOpenShortcut = onOpenShortcut,
                modifier = Modifier.weight(1f),
            )
        } else {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
            ) {
                Spacer(modifier = Modifier.height(16.dp))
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
                                        modifier = Modifier.widthIn(max = if (isEasy) 312.dp else 300.dp),
                                    ) {
                                        Text(
                                            text = msg.text,
                                            style = GlueckTextStyles.body15Regular.scaledForEasyMode().copy(
                                                fontSize = if (isEasy) 18.sp else 15.sp,
                                                lineHeight = if (isEasy) 25.sp else 21.sp,
                                            ),
                                            color = if (isDark) Color(0xFF101828) else Color.White,
                                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(12.dp))
                            } else if (msg.safetyFiltered) {
                                MedicalRefusalCard(
                                    bodyText = msg.text,
                                    onOpenEmergency = { onOpenShortcut(ScreenId.S12) },
                                    onBackToSchedule = { onOpenShortcut(ScreenId.S04) },
                                )
                                if (idx < messages.lastIndex) Spacer(modifier = Modifier.height(16.dp))
                            } else {
                                AssistantReplyBlock(
                                    message = msg,
                                    cardBg = cardBg,
                                    onSurface = onScreenBg,
                                    isDark = isDark,
                                    isEasy = isEasy,
                                    isSpeaking = speakingMessageId == msg.messageId,
                                    onToggleSpeak = { onToggleSpeak(msg.messageId) },
                                    onConfirm = { onConfirmAction(msg.messageId) },
                                    onCancel = { onCancelAction(msg.messageId) },
                                )
                                if (idx < messages.lastIndex) Spacer(modifier = Modifier.height(16.dp))
                            }
                        }
                    }
                }

                if (sending) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = extended.brandSoft,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            CircularProgressIndicator(
                                color = extended.onBrandSoft,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = stringResource(R.string.g5_s14_sending_request),
                                style = MaterialTheme.typography.bodyMedium,
                                color = extended.onBrandSoft,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = onCancelRequest) {
                                Text(
                                    text = stringResource(R.string.g5_s14_cancel_request),
                                    color = extended.onBrandSoft,
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // 4 Offline manual shortcuts (always usable without AI/network)
                Text(
                    text = stringResource(R.string.g5_s14_offline_shortcuts_label),
                    style = GlueckTextStyles.label13SemiBold.scaledForEasyMode(),
                    color = extended.textMuted,
                    modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
                )
                val shortcuts = listOf(
                    Triple(stringResource(R.string.g5_s14_shortcut_today), ScreenId.S04, false),
                    Triple(stringResource(R.string.g5_s14_shortcut_vitals), ScreenId.S07, false),
                    Triple(stringResource(R.string.g5_s14_shortcut_cabinet), ScreenId.S05, false),
                    Triple(stringResource(R.string.g5_s14_shortcut_emergency), ScreenId.S12, true),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    shortcuts.forEach { (label, dest, isDanger) ->
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (isDanger) extended.dangerContainer else cardBg,
                            border = if (isDanger) null else BorderStroke(1.dp, extended.cardBorder),
                            modifier = Modifier
                                .heightIn(min = 40.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .clickable { onOpenShortcut(dest) },
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            ) {
                                Text(
                                    text = label,
                                    style = GlueckTextStyles.label13SemiBold.scaledForEasyMode(),
                                    color = if (isDanger) extended.onDangerContainer else onScreenBg,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
            }

            // Voice status / review caption above floating composer
            val voiceNoticeText = when (voiceState) {
                is VoiceListenState.Listening -> stringResource(R.string.g5_s14_voice_listening)
                is VoiceListenState.Error -> stringResource(
                    when (voiceState.reason) {
                        VoiceErrorReason.ENGINE_UNAVAILABLE -> R.string.g5_s14_voice_unavailable
                        VoiceErrorReason.PERMISSION_DENIED -> R.string.g5_s14_voice_permission_denied
                        VoiceErrorReason.NO_MATCH -> R.string.g5_s14_voice_no_match
                        VoiceErrorReason.NETWORK_OR_AUDIO,
                        VoiceErrorReason.BUSY,
                        -> R.string.g5_s14_voice_error
                    },
                )
                VoiceListenState.Idle -> stringResource(R.string.g5_s14_voice_review_hint)
            }
            val voiceNoticeColor = when (voiceState) {
                is VoiceListenState.Listening -> extended.onBrandSoft
                is VoiceListenState.Error -> extended.danger
                VoiceListenState.Idle -> extended.textMuted
            }
            Text(
                text = voiceNoticeText,
                style = GlueckTextStyles.body12Regular.scaledForEasyMode(),
                color = voiceNoticeColor,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 4.dp),
            )

            // Floating Bottom Composer (64dp pill matching Figma V2 S14)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 8.dp),
            ) {
                val listening = voiceState is VoiceListenState.Listening
                Surface(
                    shape = RoundedCornerShape(32.dp),
                    color = cardBg,
                    border = BorderStroke(
                        1.dp,
                        if (listening) MaterialTheme.colorScheme.primary else extended.cardBorder,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 64.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = extended.raisedSurface,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .clickable(enabled = !sending) { onUpdateInput(demoPrompt) },
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = stringResource(R.string.g5_s14_quick_prompts),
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
                                    style = GlueckTextStyles.body15Regular.scaledForEasyMode(),
                                    color = extended.textMuted,
                                )
                            }
                            BasicTextField(
                                value = inputText,
                                onValueChange = onUpdateInput,
                                enabled = !sending,
                                textStyle = GlueckTextStyles.body15Regular.scaledForEasyMode().copy(
                                    color = onScreenBg,
                                ),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }

                        // Dedicated send button when text is ready for review/edit
                        if (inputText.isNotBlank() && !listening) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .clickable(enabled = !sending) { onSendQuery(inputText) },
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.Send,
                                        contentDescription = stringResource(R.string.g5_s14_send),
                                        tint = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(19.dp),
                                    )
                                }
                            }
                        }

                        // Voice STT orb (never auto-sends)
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .glueckMicOrbMesh()
                                .clickable(enabled = !sending, onClick = onToggleMic),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (listening) {
                                Icon(
                                    imageVector = Icons.Rounded.Stop,
                                    contentDescription = stringResource(R.string.g5_s14_voice_stop),
                                    tint = Color.White,
                                    modifier = Modifier.size(22.dp),
                                )
                            } else {
                                Icon(
                                    painter = painterResource(R.drawable.ic_mic),
                                    contentDescription = stringResource(R.string.g5_s14_voice_start),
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
}

@Composable
private fun ConsentOffContent(
    onOpenPrivacy: () -> Unit,
    onOpenShortcut: (ScreenId) -> Unit,
    modifier: Modifier = Modifier,
) {
    val extended = GlueckTheme.colors
    val spacing = GlueckTheme.spacing
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = spacing.screenPadding, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        // High-contrast Amber Consent Card (Figma V2 S14-CONSENT-OFF)
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = extended.warningContainer,
            border = BorderStroke(1.dp, extended.warning.copy(alpha = 0.38f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(extended.warning.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.WarningAmber,
                            contentDescription = null,
                            tint = extended.onWarningContainer,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.g5_s14_consent_off_title),
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = extended.onWarningContainer,
                        )
                        Text(
                            text = stringResource(R.string.g5_s14_consent_off_sub),
                            style = MaterialTheme.typography.bodySmall,
                            color = extended.onWarningContainer.copy(alpha = 0.9f),
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.g5_s14_consent_off_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = extended.onWarningContainer,
                )
                GlueckButton(
                    text = stringResource(R.string.g5_s14_open_privacy),
                    onClick = onOpenPrivacy,
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp),
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(R.string.g5_s14_offline_section_title),
                style = GlueckTextStyles.label13SemiBold.scaledForEasyMode(),
                color = extended.textSecondary,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            val rows = listOf(
                Triple(
                    stringResource(R.string.g5_s14_shortcut_today),
                    stringResource(R.string.g5_s14_shortcut_today_sub),
                    ScreenId.S04,
                ),
                Triple(
                    stringResource(R.string.g5_s14_shortcut_cabinet),
                    stringResource(R.string.g5_s14_shortcut_cabinet_sub),
                    ScreenId.S05,
                ),
                Triple(
                    stringResource(R.string.g5_s14_shortcut_vitals),
                    stringResource(R.string.g5_s14_shortcut_vitals_sub),
                    ScreenId.S07,
                ),
                Triple(
                    stringResource(R.string.g5_s14_shortcut_emergency_full),
                    stringResource(R.string.g5_s14_shortcut_emergency_sub),
                    ScreenId.S12,
                ),
            )
            GlueckCard(border = null) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    rows.forEachIndexed { idx, (title, sub, dest) ->
                        val isEmergency = dest == ScreenId.S12
                        val bg = if (isEmergency) extended.dangerContainer else extended.brandSoft
                        val fg = if (isEmergency) extended.onDangerContainer else extended.onBrandSoft
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onOpenShortcut(dest) }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(bg),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = when (dest) {
                                        ScreenId.S04 -> Icons.Outlined.CalendarToday
                                        ScreenId.S05 -> Icons.Outlined.Medication
                                        ScreenId.S07 -> Icons.Outlined.Description
                                        else -> Icons.Outlined.Shield
                                    },
                                    contentDescription = null,
                                    tint = fg,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = sub,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = extended.textMuted,
                                )
                            }
                            Icon(
                                painter = painterResource(R.drawable.ic_chevron_right),
                                contentDescription = null,
                                tint = extended.textMuted,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        if (idx < rows.lastIndex) HorizontalDivider(color = extended.cardBorder)
                    }
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, extended.cardBorder),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .glueckProfileHeroMesh(cornerRadius = 18.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_sparkle),
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(16.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.g5_s14_privacy_callout_title),
                        style = GlueckTextStyles.label13SemiBold.scaledForEasyMode(),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.g5_s14_privacy_callout_sub),
                        style = GlueckTextStyles.body12Regular.scaledForEasyMode(),
                        color = extended.textSecondary,
                    )
                }
            }
        }
    }
}

@Composable
private fun MedicalRefusalCard(
    bodyText: String,
    onOpenEmergency: () -> Unit,
    onBackToSchedule: () -> Unit,
) {
    val extended = GlueckTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // S12 ICE-styled coral-bordered refusal card (NO automated action button!)
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, extended.danger.copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(58.dp)
                            .clip(CircleShape)
                            .background(extended.danger)
                            .border(3.dp, extended.dangerContainer, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Shield,
                            contentDescription = null,
                            tint = extended.onDanger,
                            modifier = Modifier.size(26.dp),
                        )
                    }
                    Text(
                        text = stringResource(R.string.g5_s14_safety_title),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = extended.onDangerContainer,
                        modifier = Modifier.weight(1f),
                    )
                }
                Text(
                    text = bodyText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                GlueckButton(
                    text = stringResource(R.string.g5_s14_safety_open_ice),
                    onClick = onOpenEmergency,
                    variant = GlueckButtonVariant.Danger,
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp),
                )
                GlueckButton(
                    text = stringResource(R.string.g5_s14_safety_back_schedule),
                    onClick = onBackToSchedule,
                    variant = GlueckButtonVariant.Secondary,
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 46.dp),
                )
            }
        }
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, extended.cardBorder),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .glueckProfileHeroMesh(cornerRadius = 17.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(16.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.g5_s14_safety_callout_title),
                        style = GlueckTextStyles.label13SemiBold.scaledForEasyMode(),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.g5_s14_safety_callout_sub),
                        style = GlueckTextStyles.body12Regular.scaledForEasyMode(),
                        color = extended.textSecondary,
                    )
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
    isSpeaking: Boolean,
    onToggleSpeak: () -> Unit,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    val extended = GlueckTheme.colors

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // AI / Sample provenance badge + TTS toggle pill
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (message.isAiGenerated) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = extended.brandSoft,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.AutoAwesome,
                            contentDescription = null,
                            tint = extended.onBrandSoft,
                            modifier = Modifier.size(13.dp),
                        )
                        Text(
                            text = stringResource(R.string.g5_s14_badge_ai),
                            style = GlueckTextStyles.badge11SemiBold.scaledForEasyMode(),
                            color = extended.onBrandSoft,
                        )
                    }
                }
            } else if (message.isSimulated) {
                GlueckStatusBadge(
                    text = stringResource(R.string.g5_s14_badge_sample),
                    tone = GlueckBadgeTone.Warning,
                )
            }
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = if (isSpeaking) extended.brandSoft else cardBg,
                border = BorderStroke(
                    1.dp,
                    if (isSpeaking) MaterialTheme.colorScheme.primary else extended.cardBorder,
                ),
                modifier = Modifier
                    .heightIn(min = 32.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .clickable(onClick = onToggleSpeak),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = if (isSpeaking) Icons.Rounded.Stop else Icons.AutoMirrored.Outlined.VolumeUp,
                        contentDescription = null,
                        tint = if (isSpeaking) extended.onBrandSoft else onSurface,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = stringResource(
                            if (isSpeaking) R.string.g5_s14_stop_listen else R.string.g5_s14_listen,
                        ),
                        style = GlueckTextStyles.badge11SemiBold.scaledForEasyMode(),
                        color = if (isSpeaking) extended.onBrandSoft else onSurface,
                    )
                }
            }
        }

        Text(
            text = message.text,
            style = GlueckTextStyles.body15Regular.scaledForEasyMode().copy(
                fontSize = if (isEasy) 18.sp else 15.sp,
                lineHeight = if (isEasy) 25.sp else 22.sp,
            ),
            color = extended.textSecondary,
        )

        val action = message.pendingAction
        if (action != null) {
            Spacer(modifier = Modifier.height(4.dp))
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = cardBg,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(bottom = 14.dp)) {
                    val statusRes = when (message.actionConfirmed) {
                        null -> R.string.g5_s14_proposed_pending
                        true -> R.string.g5_s14_proposed_confirmed
                        false -> R.string.g5_s14_proposed_cancelled
                    }

                    // Inset mesh banner (8dp padding inside card matching Figma V2 S14-VOICE)
                    Box(
                        modifier = Modifier
                            .padding(8.dp)
                            .fillMaxWidth()
                            .heightIn(min = 76.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .glueckAssistantBannerMesh(cornerRadius = 20.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.g5_s14_proposed_title),
                                    style = GlueckTextStyles.body12Regular.scaledForEasyMode(),
                                    color = Color.White.copy(alpha = 0.9f),
                                )
                                Text(
                                    text = action.title,
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontSize = if (isEasy) 21.sp else 19.sp,
                                        fontWeight = FontWeight.Bold,
                                    ),
                                    color = Color.White,
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = Color.White,
                            ) {
                                Text(
                                    text = stringResource(statusRes),
                                    style = GlueckTextStyles.badge11SemiBold.scaledForEasyMode(),
                                    color = extended.heroBadgeText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                )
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
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        rows.forEachIndexed { idx, item ->
                            val iconBg = if (idx % 2 == 0) extended.brandSoft else extended.warningContainer
                            val iconTint = if (idx % 2 == 0) extended.onBrandSoft else extended.onWarningContainer
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(iconBg),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = if (idx % 2 == 0) {
                                            Icons.Outlined.NotificationsNone
                                        } else {
                                            Icons.Outlined.Person
                                        },
                                        contentDescription = null,
                                        tint = iconTint,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.title,
                                        style = MaterialTheme.typography.titleMedium.scaledForEasyMode(),
                                        color = onSurface,
                                    )
                                    Text(
                                        text = item.subtitle,
                                        style = MaterialTheme.typography.bodySmall.scaledForEasyMode(),
                                        color = extended.textMuted,
                                    )
                                }
                                if (item.trailing.isNotBlank()) {
                                    Text(
                                        text = item.trailing,
                                        style = GlueckTextStyles.label14Bold.scaledForEasyMode(),
                                        color = onSurface,
                                    )
                                }
                            }
                            if (idx < rows.lastIndex) HorizontalDivider(color = extended.cardBorder)
                        }
                    }

                    when (message.actionConfirmed) {
                        null -> Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            GlueckButton(
                                text = stringResource(R.string.g5_s14_confirm_short),
                                onClick = onConfirm,
                                shape = RoundedCornerShape(999.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 50.dp),
                            )
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = if (isDark) extended.raisedSurface else cardBg,
                                border = BorderStroke(1.dp, extended.cardBorder),
                                modifier = Modifier
                                    .widthIn(min = 84.dp)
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
                                            fontWeight = FontWeight.SemiBold,
                                        ),
                                        color = onSurface,
                                    )
                                }
                            }
                        }

                        true -> Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                            GlueckStatusBadge(
                                text = stringResource(R.string.g5_s14_status_confirmed),
                                tone = GlueckBadgeTone.Success,
                            )
                        }

                        false -> Box(modifier = Modifier.padding(horizontal = 16.dp)) {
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
                        text = "Nhắc mình uống thuốc huyết áp lúc 4 giờ chiều cho hồ sơ của tôi nhé.",
                        timestampEpochMillis = 1_760_000_000_000L,
                    ),
                    AssistantMessage(
                        messageId = "b1",
                        isFromUser = false,
                        text = "Mình đã chuẩn bị đề xuất nhắc lịch. Hãy kiểm tra trước khi xác nhận.",
                        timestampEpochMillis = 1_760_000_001_000L,
                        isAiGenerated = true,
                        pendingAction = AssistantPendingAction(
                            actionId = "a1",
                            kind = AssistantActionKind.CREATE_MEDICATION_REMINDER,
                            title = "Nhắc uống thuốc",
                            summary = "Nhắc lúc 16:00 hằng ngày",
                            detail = "Chưa lưu vào lịch cho tới khi bạn xác nhận.",
                            items = listOf(
                                AssistantActionItem("Nhắc lúc 16:00 hằng ngày", "Thông báo trên thiết bị này", "16:00"),
                                AssistantActionItem("Hồ sơ của tôi", "Chưa lưu vào lịch", ""),
                            ),
                        ),
                    ),
                ),
            ),
            inputText = "",
            sending = false,
            errorRes = null,
            aiConsentEnabled = true,
            onBack = {},
            onRetry = {},
            onUpdateInput = {},
            onSendQuery = {},
            onConfirmAction = {},
            onCancelAction = {},
        )
    }
}
