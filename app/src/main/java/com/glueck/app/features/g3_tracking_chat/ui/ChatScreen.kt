package com.glueck.app.features.g3_tracking_chat.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.glueck.app.R
import com.glueck.app.core.contracts.CallEndReason
import com.glueck.app.core.contracts.CallMediaType
import com.glueck.app.core.contracts.CallSessionSummary
import com.glueck.app.core.contracts.CallStatus
import com.glueck.app.core.contracts.LocationShareCardRef
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.ui.GlueckButton
import com.glueck.app.core.ui.GlueckButtonVariant
import com.glueck.app.core.ui.GlueckCard
import com.glueck.app.core.ui.GlueckTextField
import com.glueck.app.core.ui.UiStateHost
import com.glueck.app.features.g3_tracking_chat.data.ChatItem
import com.glueck.app.features.g3_tracking_chat.data.DAY_MILLIS
import com.glueck.app.features.g3_tracking_chat.viewmodel.ChatViewModel
import java.util.UUID
import kotlinx.coroutines.delay

@Composable
internal fun ChatRoute(initialChannelId: String, back: () -> Unit, vm: ChatViewModel = hiltViewModel()) {
    var channelId by rememberSaveable(initialChannelId) { mutableStateOf(initialChannelId) }
    var draft by rememberSaveable(channelId) { mutableStateOf("") }
    var confirmingShare by rememberSaveable(channelId) { mutableStateOf(false) }
    var openedShare by remember(channelId) { mutableStateOf<LocationShareCardRef?>(null) }
    val allMessages by vm.messages.collectAsStateWithLifecycle()
    val call by vm.call.collectAsStateWithLifecycle()
    val working by vm.working.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val spacing = GlueckTheme.spacing
    val channel = vm.channels.firstOrNull { it.id == channelId }
    if (channel == null) {
        G3Page(stringResource(R.string.g3_chat), back) { G3Empty(stringResource(R.string.g3_no_channel)) }
        return
    }
    val messages = allMessages[channelId].orEmpty()
    val days = remember(messages) { messages.groupBy { it.at / DAY_MILLIS } }
    val listState = rememberLazyListState()
    val permissionFlow = remember(vm, channelId) { vm.callPermissions(channelId) }
    val permissions by permissionFlow.collectAsStateWithLifecycle(initialValue = null)
    val canStartCall = !working && (call == null || call?.status == CallStatus.ENDED)
    val target = Modifier.sizeIn(minWidth = spacing.minTouchTarget, minHeight = spacing.minTouchTarget)
    LaunchedEffect(channelId, messages.size) {
        if (messages.isNotEmpty()) listState.scrollToItem(messages.lastIndex + days.size)
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).imePadding()) {
        G3Header(stringResource(R.string.g3_chat), back)
        Column(
            Modifier.padding(horizontal = spacing.screenPadding, vertical = spacing.xs),
            verticalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
            G3Choices(vm.channels, { it.id == channelId }, { stringResource(it.name) }, { channelId = it.id })
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.g3_chat_contact), style = MaterialTheme.typography.titleMedium)
                    G3Note(stringResource(R.string.g3_demo_chat))
                }
                IconButton(
                    { vm.startCall(channelId, CallMediaType.AUDIO) },
                    target,
                    enabled = canStartCall && permissions?.allowedAudio == true,
                ) {
                    Icon(Icons.Rounded.Phone, stringResource(R.string.g3_voice_call))
                }
                IconButton(
                    { vm.startCall(channelId, CallMediaType.VIDEO) },
                    target,
                    enabled = canStartCall && permissions?.allowedVideo == true,
                ) {
                    Icon(Icons.Rounded.Videocam, stringResource(R.string.g3_video_call))
                }
            }
            error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = spacing.screenPadding),
            verticalArrangement = Arrangement.spacedBy(spacing.md, Alignment.Bottom),
            contentPadding = PaddingValues(vertical = spacing.lg),
        ) {
            days.forEach { (day, messages) ->
                item(key = "day-$day") {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        G3Note(G3Date(day * DAY_MILLIS, compact = true))
                    }
                }
                items(messages, key = { it.clientMessageId }) { message ->
                    when (message) {
                        is ChatItem.Text -> TextMessage(message)
                        is ChatItem.Call -> CallMessage(message, vm, working) { vm.endCall(channelId, message.callId) }
                        is ChatItem.Location -> LocationMessage(message) {
                            vm.checkLocation(channelId, message.share)
                            openedShare = message.share
                        }
                    }
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(
            Modifier.fillMaxWidth().padding(horizontal = spacing.sm, vertical = spacing.sm),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton({ confirmingShare = true }, target, enabled = !working) {
                Icon(Icons.Rounded.LocationOn, stringResource(R.string.g3_share_location))
            }
            GlueckTextField(
                draft, { if (it.length <= 800) draft = it }, stringResource(R.string.g3_message),
                modifier = Modifier.weight(1f),
            )
            FilledIconButton(
                onClick = {
                    // Read the state at click time so a second tap cannot resend a cleared draft.
                    val current = draft
                    if (current.isNotBlank()) {
                        vm.send(channelId, UUID.randomUUID().toString(), current)
                        draft = ""
                    }
                },
                modifier = target,
                enabled = draft.isNotBlank(),
            ) {
                Icon(Icons.AutoMirrored.Rounded.Send, stringResource(R.string.g3_send))
            }
        }
    }
    if (confirmingShare) {
        AlertDialog(
            onDismissRequest = { confirmingShare = false },
            title = { Text(stringResource(R.string.g3_share_location)) },
            text = { G3Note(stringResource(R.string.g3_share_confirmation, stringResource(channel.name))) },
            confirmButton = {
                GlueckButton(stringResource(R.string.g3_share), {
                    confirmingShare = false
                    vm.shareLocation(channelId)
                })
            },
            dismissButton = {
                TextButton({ confirmingShare = false }) { Text(stringResource(R.string.action_close)) }
            },
        )
    }
    openedShare?.let { share ->
        val state by vm.shareState.collectAsStateWithLifecycle()
        LaunchedEffect(channelId, share.shareId) {
            val remaining = share.expiresAtEpochMillis - System.currentTimeMillis()
            if (remaining > 0) {
                delay(remaining)
                vm.checkLocation(channelId, share)
            }
        }
        AlertDialog(
            onDismissRequest = { openedShare = null },
            title = { Text(stringResource(R.string.g3_location_card)) },
            text = {
                UiStateHost(state, { vm.checkLocation(channelId, share) }) {
                    G3Note(stringResource(R.string.g3_location_until, G3Time(it.expiresAtEpochMillis)))
                }
            },
            confirmButton = {
                GlueckButton(stringResource(R.string.action_close), { openedShare = null }, variant = GlueckButtonVariant.Secondary)
            },
        )
    }
}

@Composable
private fun CallMessage(message: ChatItem.Call, vm: ChatViewModel, working: Boolean, onEnd: () -> Unit) {
    val callFlow = remember(vm, message.callId) { vm.observeCall(message.callId) }
    val call by callFlow.collectAsStateWithLifecycle(initialValue = null)
    val summary = call
    val label = when (summary?.mediaType) {
        CallMediaType.AUDIO -> R.string.g3_voice_call_card
        CallMediaType.VIDEO -> R.string.g3_video_call_card
        null -> R.string.g3_call_card
    }
    GlueckCard {
        Text(stringResource(label), style = MaterialTheme.typography.titleSmall)
        if (summary != null) {
            CallStatusRow(summary, working, onEnd)
            val seconds = summary.durationMillis / 1_000
            if (seconds > 0) {
                G3Note(stringResource(R.string.g3_call_duration, seconds / 60, seconds % 60))
            }
        }
        G3Note(G3Time(message.at))
    }
}

@Composable
private fun CallStatusRow(call: CallSessionSummary, working: Boolean, onEnd: () -> Unit) {
    val status = when (call.status) {
        CallStatus.CREATED, CallStatus.RINGING -> R.string.g3_call_ringing
        CallStatus.CONNECTING, CallStatus.RECONNECTING -> R.string.g3_call_connecting
        CallStatus.IN_CALL -> R.string.g3_call_active
        CallStatus.ENDED -> when (call.endReason) {
            CallEndReason.BUSY -> R.string.g3_busy
            CallEndReason.PERMISSION_REVOKED -> R.string.g3_permission
            CallEndReason.MISSED -> R.string.g3_call_missed
            CallEndReason.REJECTED -> R.string.g3_call_rejected
            CallEndReason.FAILED -> R.string.g3_call_failed
            else -> R.string.g3_call_ended
        }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        G3Note(stringResource(status), Modifier.weight(1f))
        if (call.status != CallStatus.ENDED) {
            TextButton(onEnd, enabled = !working) { Text(stringResource(R.string.g3_end_call)) }
        }
    }
}

@Composable
private fun LocationMessage(message: ChatItem.Location, onOpen: () -> Unit) {
    val spacing = GlueckTheme.spacing
    Surface(onClick = onOpen, shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Row(
            Modifier.padding(spacing.md),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.LocationOn, null, tint = MaterialTheme.colorScheme.primary)
            Column {
                Text(stringResource(R.string.g3_location_card), style = MaterialTheme.typography.titleSmall)
                G3Note(stringResource(R.string.g3_location_until, G3Time(message.share.expiresAtEpochMillis)))
            }
        }
    }
}

@Composable
internal fun TextMessage(message: ChatItem.Text, showDemoContact: Boolean = true) {
    val spacing = GlueckTheme.spacing
    val colors = MaterialTheme.colorScheme
    val color = if (message.outgoing) colors.primaryContainer else colors.surfaceContainer
    val ink = if (message.outgoing) colors.onPrimaryContainer else colors.onSurface
    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = if (message.outgoing) Alignment.End else Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(spacing.xs),
    ) {
        if (!message.outgoing && showDemoContact) G3Note(stringResource(R.string.g3_chat_contact))
        Box(Modifier.widthIn(max = 300.dp).background(color, MaterialTheme.shapes.medium).padding(spacing.md)) {
            Text(
                message.sampleText?.let { stringResource(it) } ?: message.text,
                style = MaterialTheme.typography.bodyLarge,
                color = ink,
            )
        }
        Text(G3Time(message.at), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
    }
}
