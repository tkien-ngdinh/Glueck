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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.MedicalServices
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.NorthEast
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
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
import com.glueck.app.core.ui.GlueckCircleIconButton
import com.glueck.app.core.ui.UiStateHost
import com.glueck.app.core.ui.glueckPageBackground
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

    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.2f
    val iconTint = if (isDark) Color(0xFFD4D4D8) else Color(0xFF344054)
    val typingColor = if (isDark) Color(0xFF75E0A7) else Color(0xFF067647)
    val todayBg = if (isDark) Color(0xFF2C2C2F) else Color(0xFFEAECF0)
    val todayText = if (isDark) Color(0xFFB4B4BB) else Color(0xFF475467)

    Column(
        Modifier
            .fillMaxSize()
            .glueckPageBackground(showBottomGlow = true)
            .statusBarsPadding()
            .padding(top = 11.dp)
            .imePadding(),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(48.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GlueckCircleIconButton(
                iconRes = R.drawable.ic_chevron_left,
                contentDescription = stringResource(R.string.nav_back),
                sizeDp = 48.dp,
                bordered = false,
                onClick = back,
            )
            Spacer(Modifier.width(10.dp))
            Row(Modifier.weight(1f).clickable { showChannels = true }, verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(84.dp).height(36.dp)) {
                    listOf(R.drawable.avatar_minh_anh, R.drawable.avatar_ha, R.drawable.avatar_me).forEachIndexed { index, avatar ->
                        Image(
                            painter = painterResource(avatar),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .offset(x = (index * 24).dp)
                                .zIndex(index.toFloat())
                                .size(36.dp)
                                .clip(CircleShape)
                                .border(2.dp, MaterialTheme.colorScheme.background, CircleShape),
                        )
                    }
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(R.string.g3_family_name),
                        style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.33).sp),
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                    )
                    Text(
                        text = stringResource(R.string.g3_family_status),
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, letterSpacing = (-0.49).sp),
                        color = typingColor,
                        maxLines = 1,
                    )
                }
            }
            Box {
                Surface(
                    onClick = { showCallMenu = true },
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.size(48.dp).semantics { role = Role.Button },
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.Call,
                            contentDescription = stringResource(R.string.g3_voice_call),
                            tint = iconTint,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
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
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(top = 12.dp, bottom = 12.dp),
        ) {
            days.forEach { (day, dayMessages) ->
                item(key = "day-$day") {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .height(28.dp)
                                .clip(CircleShape)
                                .background(todayBg)
                                .padding(horizontal = 14.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.g3_chat_today),
                                color = todayText,
                                style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.62).sp),
                            )
                        }
                    }
                }
                dayMessages.forEachIndexed { index, message ->
                    item(key = message.clientMessageId) {
                        when (message) {
                            is ChatItem.Text -> TextMessage(
                                message = message,
                                showDemoContact = false,
                                showAvatar = isFamilyChannel,
                                showTimestamp = !isFamilyChannel,
                            )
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
                if (isFamilyChannel) {
                    item(key = "typing-indicator") { G3TypingIndicatorRow() }
                }
            }
        }
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 30.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (isFamilyChannel) {
                val sendFileLabel = stringResource(R.string.g3_suggestion_send_file)
                val reminderLabel = stringResource(R.string.g3_suggestion_reminder)
                val shareLocationLabel = stringResource(R.string.g3_suggestion_share_location)
                val visitTitle = stringResource(R.string.g3_visit_card_title)
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    G3SuggestionChip(sendFileLabel, Icons.Rounded.NorthEast) { draft = visitTitle }
                    G3SuggestionChip(reminderLabel, null) { draft = reminderLabel }
                    G3SuggestionChip(shareLocationLabel, null) { confirmingShare = true }
                }
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    modifier = Modifier.weight(1f).height(54.dp),
                    shape = RoundedCornerShape(27.dp),
                    color = MaterialTheme.colorScheme.surface,
                ) {
                    Row(
                        Modifier.fillMaxSize().padding(start = 20.dp, end = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                            if (draft.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.g3_chat_input_placeholder),
                                    color = Color(0xFF8C8C96),
                                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp),
                                )
                            }
                            BasicTextField(
                                value = draft,
                                onValueChange = { if (it.length <= 800) draft = it },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                    fontSize = 15.sp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                ),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Surface(
                            onClick = { confirmingShare = true },
                            enabled = !working,
                            shape = CircleShape,
                            color = if (isDark) Color(0xFF28282B) else Color(0xFFF2F4F7),
                            modifier = Modifier.size(40.dp).semantics { role = Role.Button },
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = stringResource(R.string.g3_share_location),
                                    tint = iconTint,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
                Surface(
                    onClick = {
                        val current = draft
                        if (current.isNotBlank()) {
                            vm.send(channelId, UUID.randomUUID().toString(), current)
                            draft = ""
                        }
                    },
                    shape = CircleShape,
                    color = GlueckTheme.colors.saveCtaSurface,
                    modifier = Modifier.size(54.dp).semantics { role = Role.Button },
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.ArrowUpward,
                            contentDescription = stringResource(R.string.g3_send),
                            tint = Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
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
internal fun TextMessage(
    message: ChatItem.Text,
    showDemoContact: Boolean = true,
    showAvatar: Boolean = false,
    showTimestamp: Boolean = true,
) {
    val spacing = GlueckTheme.spacing
    val colors = MaterialTheme.colorScheme
    val isDark = colors.background.luminance() < 0.2f
    val color = if (message.outgoing) {
        if (isDark) Color(0xFFF5F5F7) else Color(0xFF101828)
    } else {
        colors.surface
    }
    val ink = if (message.outgoing) {
        if (isDark) Color(0xFF111112) else Color.White
    } else {
        colors.onSurface
    }
    val bubble = @Composable {
        Column(
            horizontalAlignment = if (message.outgoing) Alignment.End else Alignment.Start,
            verticalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
            if (!message.outgoing && showDemoContact) G3Note(stringResource(R.string.g3_chat_contact))
            Box(
                Modifier
                    .widthIn(max = if (message.outgoing) 216.dp else 270.dp)
                    .background(color, RoundedCornerShape(20.dp))
                    .padding(horizontal = 15.dp, vertical = 12.dp),
            ) {
                Text(
                    message.sampleText?.let { stringResource(it) } ?: message.text,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = (-0.42).sp),
                    color = ink,
                )
            }
            if (showTimestamp) {
                Text(G3Time(message.at), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
        }
    }
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = if (message.outgoing) Arrangement.End else Arrangement.Start,
    ) {
        if (showAvatar && !message.outgoing) {
            val avatar = when (message.sampleText) {
                R.string.g3_chat_family_intro -> R.drawable.avatar_minh_anh
                R.string.g3_chat_family_followup -> R.drawable.avatar_ha
                else -> R.drawable.avatar_me
            }
            Image(
                painter = painterResource(avatar),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.padding(end = 8.dp).size(36.dp).clip(CircleShape),
            )
        }
        Box(Modifier.widthIn(max = 280.dp)) { bubble() }
    }
}

@Composable
private fun G3VisitMessageCard() {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.2f
    var showDetails by rememberSaveable { mutableStateOf(false) }
    val heroBrush = Brush.linearGradient(
        if (isDark) listOf(Color(0xFF0E373C), Color(0xFF172A34)) else listOf(Color(0xFFE7F6F3), Color(0xFFB5E6DD)),
    )
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.width(270.dp),
        ) {
            Column(Modifier.padding(6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(96.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(heroBrush),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.MedicalServices,
                        contentDescription = null,
                        tint = if (isDark) Color(0xFFB4EFE3) else Color(0xFF005556),
                        modifier = Modifier.align(Alignment.Center).size(36.dp),
                    )
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(10.dp)
                            .height(28.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surface)
                            .padding(horizontal = 12.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.g3_chat_today),
                            color = if (isDark) Color(0xFFFEC84B) else Color(0xFFB54708),
                            style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.35).sp),
                        )
                    }
                }
                Row(
                    Modifier.fillMaxWidth().padding(start = 8.dp, end = 6.dp, top = 2.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = stringResource(R.string.g3_visit_card_title),
                            style = MaterialTheme.typography.titleSmall.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.44).sp),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "18/12 · 15:30",
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, letterSpacing = (-0.42).sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Surface(
                        onClick = { showDetails = true },
                        shape = CircleShape,
                        color = if (isDark) Color(0xFFF5F5F7) else Color(0xFF101828),
                        modifier = Modifier.defaultMinSize(minWidth = 64.dp).height(32.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 14.dp)) {
                            Text(
                                text = stringResource(R.string.g3_chat_open_visit),
                                color = if (isDark) Color(0xFF111112) else Color.White,
                                style = MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.72).sp),
                            )
                        }
                    }
                }
            }
        }
    }
    if (showDetails) {
        AlertDialog(
            onDismissRequest = { showDetails = false },
            title = { Text(stringResource(R.string.g3_visit_card_title)) },
            text = { G3Note(stringResource(R.string.g3_appointment_on, "18/12 · 15:30")) },
            confirmButton = { TextButton(onClick = { showDetails = false }) { Text(stringResource(R.string.action_close)) } },
        )
    }
}

@Composable
private fun G3CareTaskMessageCard() {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.2f
    val borderColor = if (isDark) Color(0xFF007678).copy(alpha = 0.35f) else Color(0xFFE0E7FF)
    val accentColor = if (isDark) Color(0xFF8BE2E3) else Color(0xFF444CE7)
    val doneBg = if (isDark) Color(0xFF17B26A).copy(alpha = 0.16f) else Color(0xFFECFDF3)
    val doneText = if (isDark) Color(0xFF75E0A7) else Color(0xFF067647)
    val waitBg = if (isDark) Color(0xFFF79009).copy(alpha = 0.18f) else Color(0xFFFEF0C7)
    val waitText = if (isDark) Color(0xFFFEC84B) else Color(0xFFB54708)

    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, borderColor),
            modifier = Modifier.width(270.dp),
        ) {
            Column(Modifier.fillMaxWidth().padding(15.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(R.drawable.ic_sparkle), null, tint = accentColor, modifier = Modifier.size(16.dp))
                    Text(
                        text = stringResource(R.string.g3_care_today),
                        modifier = Modifier.padding(start = 8.dp).weight(1f),
                        style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.52).sp),
                        color = accentColor,
                    )
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.g3_care_prepare_file),
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, letterSpacing = (-0.12).sp),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.height(28.dp).clip(CircleShape).background(doneBg).padding(horizontal = 10.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.g3_task_done),
                            color = doneText,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.75).sp),
                        )
                    }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.g3_care_drive_mom),
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, letterSpacing = (-0.40).sp),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.height(28.dp).clip(CircleShape).background(waitBg).padding(horizontal = 12.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.g3_task_waiting),
                            color = waitText,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.76).sp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun G3TypingIndicatorRow() {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Image(
            painter = painterResource(R.drawable.avatar_me),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.padding(end = 8.dp).size(36.dp).clip(CircleShape),
        )
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.size(width = 58.dp, height = 36.dp),
        ) {
            Row(
                Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                repeat(3) {
                    Box(Modifier.size(6.dp).clip(CircleShape).background(Color(0xFF98A2B3)))
                }
            }
        }
    }
}

@Composable
private fun G3SuggestionChip(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector?, onClick: () -> Unit) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.2f
    val borderColor = if (isDark) Color(0xFF2E2E32) else Color(0xFFEAECF0)
    val inkColor = if (isDark) Color(0xFFD4D4D8) else Color(0xFF344054)
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier.height(36.dp),
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (icon != null) {
                Icon(icon, null, tint = inkColor, modifier = Modifier.size(14.dp))
            }
            Text(
                text = label,
                color = inkColor,
                style = MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.55).sp),
            )
        }
    }
}
