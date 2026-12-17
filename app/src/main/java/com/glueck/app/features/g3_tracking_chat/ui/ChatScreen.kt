package com.glueck.app.features.g3_tracking_chat.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.border
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.EventNote
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.NorthEast
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
    var showChannels by rememberSaveable { mutableStateOf(false) }
    var showCallMenu by rememberSaveable { mutableStateOf(false) }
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
    val isFamilyChannel = channelId == vm.channels.firstOrNull()?.id
    LaunchedEffect(channelId, messages.size) {
        if (messages.isNotEmpty()) listState.scrollToItem(messages.lastIndex + days.size + if (isFamilyChannel) 2 else 0)
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).imePadding()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(onClick = back, shape = CircleShape, color = MaterialTheme.colorScheme.surface, modifier = Modifier.size(42.dp)) {
                Box(contentAlignment = Alignment.Center) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.nav_back)) }
            }
            Row(Modifier.weight(1f).clickable { showChannels = true }, verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.width(68.dp)) {
                    listOf(R.drawable.avatar_minh_anh, R.drawable.avatar_ha, R.drawable.avatar_me).forEachIndexed { index, avatar ->
                        Image(
                            painterResource(avatar), null,
                            Modifier.size(31.dp).offset(x = (index * -9).dp).clip(CircleShape).border(1.dp, MaterialTheme.colorScheme.background, CircleShape),
                        )
                    }
                }
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.g3_family_name), style = MaterialTheme.typography.titleSmall, maxLines = 1)
                    G3Note(stringResource(R.string.g3_family_status))
                }
            }
            Box {
                IconButton(
                    onClick = { showCallMenu = true },
                    modifier = Modifier.size(42.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surface),
                ) { Icon(Icons.Rounded.Phone, stringResource(R.string.g3_voice_call)) }
                DropdownMenu(expanded = showCallMenu, onDismissRequest = { showCallMenu = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.g3_voice_call)) },
                        onClick = { showCallMenu = false; vm.startCall(channelId, CallMediaType.AUDIO) },
                        enabled = canStartCall && permissions?.allowedAudio == true,
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.g3_video_call)) },
                        onClick = { showCallMenu = false; vm.startCall(channelId, CallMediaType.VIDEO) },
                        enabled = canStartCall && permissions?.allowedVideo == true,
                    )
                }
            }
            DropdownMenu(expanded = showChannels, onDismissRequest = { showChannels = false }) {
                vm.channels.forEach { item ->
                    DropdownMenuItem(
                        text = { Text(stringResource(item.name)) },
                        onClick = { channelId = item.id; showChannels = false },
                    )
                }
            }
        }
        error?.let { Text(stringResource(it), Modifier.padding(horizontal = spacing.screenPadding), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(vertical = 12.dp),
        ) {
            days.forEach { (day, messages) ->
                item(key = "day-$day") {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text(
                            stringResource(R.string.g3_chat_today),
                            Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 12.dp, vertical = 5.dp),
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
                messages.forEachIndexed { index, message ->
                    item(key = message.clientMessageId) {
                        when (message) {
                            is ChatItem.Text -> TextMessage(message, showDemoContact = false, showAvatar = isFamilyChannel)
                            is ChatItem.Call -> CallMessage(message, vm, working) { vm.endCall(channelId, message.callId) }
                            is ChatItem.Location -> LocationMessage(message) {
                                vm.checkLocation(channelId, message.share)
                                openedShare = message.share
                            }
                        }
                    }
                    if (isFamilyChannel && index == 0) {
                        item(key = "visit-card") { G3VisitMessageCard() }
                        item(key = "care-card") { G3CareTaskMessageCard() }
                    }
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        if (isFamilyChannel) {
            val sendFileLabel = stringResource(R.string.g3_suggestion_send_file)
            val reminderLabel = stringResource(R.string.g3_suggestion_reminder)
            val shareLocationLabel = stringResource(R.string.g3_suggestion_share_location)
            val visitTitle = stringResource(R.string.g3_visit_card_title)
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                G3SuggestionChip(sendFileLabel, Icons.Rounded.AttachFile) { draft = visitTitle }
                G3SuggestionChip(reminderLabel, Icons.Rounded.EventNote) { draft = reminderLabel }
                G3SuggestionChip(shareLocationLabel, Icons.Rounded.NorthEast) { confirmingShare = true }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ confirmingShare = true }, enabled = !working) {
                        Icon(Icons.Rounded.Add, stringResource(R.string.g3_share_location))
                    }
                    GlueckTextField(
                        draft, { if (it.length <= 800) draft = it }, stringResource(R.string.g3_message),
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            FilledIconButton(
                onClick = {
                    val current = draft
                    if (current.isNotBlank()) {
                        vm.send(channelId, UUID.randomUUID().toString(), current)
                        draft = ""
                    }
                },
                modifier = Modifier.size(52.dp),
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
internal fun TextMessage(message: ChatItem.Text, showDemoContact: Boolean = true, showAvatar: Boolean = false) {
    val spacing = GlueckTheme.spacing
    val colors = MaterialTheme.colorScheme
    val color = if (message.outgoing) colors.primaryContainer else colors.surfaceContainer
    val ink = if (message.outgoing) colors.onPrimaryContainer else colors.onSurface
    val bubble = @Composable {
        Column(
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
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom, horizontalArrangement = if (message.outgoing) Arrangement.End else Arrangement.Start) {
        if (showAvatar && !message.outgoing) {
            val avatar = when (message.sampleText) {
                R.string.g3_chat_family_followup -> R.drawable.avatar_ha
                R.string.g3_chat_care_intro -> R.drawable.avatar_me
                else -> R.drawable.avatar_minh_anh
            }
            Image(
                painterResource(avatar), null,
                Modifier.padding(end = 8.dp).size(28.dp).clip(CircleShape),
            )
        }
        Box(Modifier.widthIn(max = 320.dp)) { bubble() }
    }
}

@Composable
private fun G3VisitMessageCard() {
    var showDetails by rememberSaveable { mutableStateOf(false) }
    Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                Modifier.fillMaxWidth().height(100.dp).clip(RoundedCornerShape(18.dp))
                    .background(Brush.horizontalGradient(listOf(Color(0xFFDFF7F1), Color(0xFFB3E7DD)))),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.EventNote, null, tint = Color(0xFF006B6D), modifier = Modifier.size(34.dp))
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.g3_visit_card_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    G3Note(stringResource(R.string.g3_appointment_on, G3Date(System.currentTimeMillis())))
                }
                TextButton(onClick = { showDetails = true }) { Text(stringResource(R.string.g3_chat_open_visit)) }
            }
        }
    }
    if (showDetails) {
        AlertDialog(
            onDismissRequest = { showDetails = false },
            title = { Text(stringResource(R.string.g3_visit_card_title)) },
            text = { G3Note(stringResource(R.string.g3_chat_open_visit)) },
            confirmButton = { TextButton(onClick = { showDetails = false }) { Text(stringResource(R.string.action_close)) } },
        )
    }
}

@Composable
private fun G3CareTaskMessageCard() {
    Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.FavoriteBorder, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                Text(stringResource(R.string.g3_care_today), Modifier.padding(start = 8.dp).weight(1f), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.g3_care_prepare_file), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                G3Note(stringResource(R.string.g3_task_done))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.g3_care_drive_mom), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                G3Note(stringResource(R.string.g3_task_waiting))
            }
        }
    }
}

@Composable
private fun G3SuggestionChip(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(icon, null, modifier = Modifier.size(15.dp))
            Text(label, style = MaterialTheme.typography.labelMedium)
        }
    }
}
