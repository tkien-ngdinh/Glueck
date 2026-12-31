package com.glueck.app.features.g3_tracking_chat.ui

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.viewinterop.AndroidView
import android.widget.MediaController
import android.widget.VideoView
import android.net.Uri as AndroidUri
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.glueck.app.R
import com.glueck.app.core.contracts.CallMediaType
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.LocationShareCardRef
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.ui.GlueckBadgeTone
import com.glueck.app.core.ui.GlueckButton
import com.glueck.app.core.ui.GlueckButtonVariant
import com.glueck.app.core.ui.GlueckCard
import com.glueck.app.core.ui.GlueckCircleIconButton
import com.glueck.app.core.ui.GlueckStatusBadge
import com.glueck.app.core.ui.GlueckTextField
import com.glueck.app.core.ui.UiState
import com.glueck.app.core.ui.UiStateHost
import com.glueck.app.core.ui.glueckPageBackground
import com.glueck.app.features.g3_tracking_chat.data.ChannelType
import com.glueck.app.features.g3_tracking_chat.data.G3Target
import com.glueck.app.features.g3_tracking_chat.data.LiveChannelSummary
import com.glueck.app.features.g3_tracking_chat.data.LiveChatMessage
import com.glueck.app.features.g3_tracking_chat.data.LiveChatMessageType
import com.glueck.app.features.g3_tracking_chat.data.OutboxDeliveryStatus
import com.glueck.app.features.g3_tracking_chat.viewmodel.LiveChatViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Unified Figma S25 workspace for EMULATOR & FIREBASE modes (matching Figma section `3378:1210`).
 * Replaces the old 45-line raw `LiveChatRoute` with 3 channel types, Room outbox, reply/search,
 * media/video/voice via C01 Supabase, C24 location cards, C11 call cards, and revocation locking.
 */
@Composable
internal fun UnifiedLiveChatRoute(
    target: G3Target,
    initialChannelId: String?,
    back: () -> Unit,
    onOpenCallS11: () -> Unit,
    onOpenLocationS24: (String) -> Unit,
    vm: LiveChatViewModel = hiltViewModel(),
) {
    val channelsState by vm.channels.collectAsStateWithLifecycle()
    val pendingInvites by vm.pendingInvites.collectAsStateWithLifecycle()
    val activeChannelId by vm.activeChannelId.collectAsStateWithLifecycle()
    val messagesState by vm.messages.collectAsStateWithLifecycle()
    val readCursors by vm.readCursors.collectAsStateWithLifecycle()
    val replyTarget by vm.replyTarget.collectAsStateWithLifecycle()
    val searchQuery by vm.searchQuery.collectAsStateWithLifecycle()
    val searchResults by vm.searchResults.collectAsStateWithLifecycle()
    val locationStates by vm.locationStates.collectAsStateWithLifecycle()
    val stagedMedia by vm.stagedMedia.collectAsStateWithLifecycle()
    val mediaPreview by vm.mediaPreview.collectAsStateWithLifecycle()
    val voiceState by vm.voiceState.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val errorMsg by vm.errorMessage.collectAsStateWithLifecycle()

    LaunchedEffect(target.accountId) {
        vm.refreshChannels()
        if (!initialChannelId.isNullOrBlank() && initialChannelId != "list" && activeChannelId == null) {
            vm.openChannel(initialChannelId)
        }
    }
    DisposableEffect(Unit) {
        // Stop active audio/recording on navigation away, while keeping activeChannelId so returning from S11/S24 lands right back in this room.
        onDispose { vm.stopAudioPlayback() }
    }

    var showCreateDialog by rememberSaveable { mutableStateOf(false) }
    var showDocRefDialog by rememberSaveable { mutableStateOf(false) }
    var showMembersDialog by rememberSaveable { mutableStateOf(false) }

    val activeChannel = (channelsState as? UiState.Success)?.data?.firstOrNull { it.channelId == activeChannelId }

    if (activeChannelId == null || activeChannel == null) {
        ChannelListView(
            target = target,
            channelsState = channelsState,
            pendingInvites = pendingInvites,
            busy = busy,
            errorMsg = errorMsg,
            back = back,
            onRefresh = vm::refreshChannels,
            onOpenChannel = vm::openChannel,
            onCreateClick = { showCreateDialog = true },
            onRespondInvite = vm::respondInvite,
        )
    } else {
        ChatRoomView(
            channel = activeChannel,
            currentUid = target.accountId,
            messagesState = messagesState,
            readCursors = readCursors,
            replyTarget = replyTarget,
            searchQuery = searchQuery,
            searchResults = searchResults,
            locationStates = locationStates,
            stagedMedia = stagedMedia,
            voiceIsRecording = voiceState.isRecording,
            voicePlayingId = voiceState.playingId,
            busy = busy,
            errorMsg = errorMsg,
            onBackToList = { vm.closeChannel(wipeCache = false); vm.refreshChannels() },
            onLoadMore = vm::loadMoreHistory,
            onSearchChanged = vm::updateSearch,
            onReply = vm::setReplyTarget,
            onSendText = vm::sendText,
            onPickMedia = vm::stagePickedMedia,
            onStartVoice = vm::startVoiceRecording,
            onStopVoice = vm::stopVoiceRecording,
            onPreviewStagedVoice = vm::previewStagedVoice,
            onDiscardStaged = vm::discardStagedMedia,
            onSendStaged = vm::sendStagedMedia,
            onRetryOutbox = vm::retryOutbox,
            onOpenMedia = vm::openMediaMessage,
            onStopAudio = vm::stopAudioPlayback,
            onShareLocation = { vm.shareLocation(activeChannel) },
            onOpenLocation = onOpenLocationS24,
            onOpenDocRef = { showDocRefDialog = true },
            onStartCall = { callee, media -> vm.startCall(activeChannel, callee, media, onOpenCallS11) },
            onOpenMembers = { showMembersDialog = true },
            onToggleMute = { vm.toggleMute(activeChannel.channelId, activeChannel.muted) },
        )
    }

    if (showCreateDialog) {
        CreateChannelDialog(
            profileId = target.profileId,
            busy = busy,
            onDismiss = { showCreateDialog = false },
            onCreate = { type, title, engagementId, inviteCsv ->
                // Only bind profileId automatically for FAMILY/CARE_ENGAGEMENT; DIRECT_1ON1 omits it unless needed.
                val boundProfileId = if (type == ChannelType.DIRECT_1ON1) null else target.profileId
                vm.createChannel(type, title, boundProfileId, engagementId, inviteCsv)
                showCreateDialog = false
            },
        )
    }

    if (showDocRefDialog && activeChannel != null) {
        AttachDocRefDialog(
            busy = busy,
            onDismiss = { showDocRefDialog = false },
            onAttach = { docId, scope, label ->
                vm.attachDocumentRef(activeChannel, docId, scope, label)
                showDocRefDialog = false
            },
        )
    }

    if (showMembersDialog && activeChannel != null) {
        ChannelMembersDialog(
            channel = activeChannel,
            busy = busy,
            onDismiss = { showMembersDialog = false },
            onInvite = { uid -> vm.inviteMember(activeChannel.channelId, uid) },
            onToggleMute = { vm.toggleMute(activeChannel.channelId, activeChannel.muted) },
            onLeave = {
                showMembersDialog = false
                vm.leaveActiveChannel()
            },
        )
    }

    mediaPreview?.let { preview ->
        AlertDialog(
            onDismissRequest = vm::closeMediaPreview,
            title = { Text(preview.title) },
            text = {
                val videoPath = preview.tempFilePath
                if (preview.mimeType.startsWith("video/") && videoPath != null) {
                    AndroidView(
                        modifier = Modifier.fillMaxWidth().height(280.dp).clip(RoundedCornerShape(12.dp)),
                        factory = { ctx ->
                            VideoView(ctx).apply {
                                val controller = MediaController(ctx)
                                controller.setAnchorView(this)
                                setMediaController(controller)
                                setVideoURI(AndroidUri.fromFile(java.io.File(videoPath)))
                                start()
                            }
                        },
                    )
                } else {
                    val bmp = remember(preview.bytes) {
                        if (preview.mimeType.startsWith("image/")) {
                            BitmapFactory.decodeByteArray(preview.bytes, 0, preview.bytes.size)?.asImageBitmap()
                        } else null
                    }
                    if (bmp != null) {
                        Image(
                            bitmap = bmp,
                            contentDescription = preview.title,
                            contentScale = ContentScale.FillWidth,
                            modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp).clip(RoundedCornerShape(12.dp)),
                        )
                    } else {
                        G3Note("${preview.mimeType} · ${preview.bytes.size} bytes")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = vm::closeMediaPreview) { Text(stringResource(R.string.action_close)) }
            },
        )
    }
}

@Composable
private fun ChannelListView(
    target: G3Target,
    channelsState: UiState<List<LiveChannelSummary>>,
    pendingInvites: List<com.glueck.app.features.g3_tracking_chat.data.LiveChannelInvite>,
    busy: Boolean,
    errorMsg: Int?,
    back: () -> Unit,
    onRefresh: () -> Unit,
    onOpenChannel: (String) -> Unit,
    onCreateClick: () -> Unit,
    onRespondInvite: (String, Boolean) -> Unit,
) {
    var filter by rememberSaveable { mutableStateOf<ChannelType?>(null) }
    val spacing = GlueckTheme.spacing

    Column(
        Modifier
            .fillMaxSize()
            .glueckPageBackground(showBottomGlow = true)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GlueckCircleIconButton(R.drawable.ic_chevron_left, stringResource(R.string.nav_back), sizeDp = 48.dp, bordered = false, onClick = back)
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.g3_chat_list_title), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground)
                G3Note(stringResource(R.string.g3_chat_list_subtitle))
            }
            GlueckButton(
                text = stringResource(R.string.g3_chat_new_short),
                onClick = onCreateClick,
                enabled = !busy,
                variant = GlueckButtonVariant.Secondary,
            )
        }

        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(selected = filter == null, onClick = { filter = null }, label = { Text(stringResource(R.string.g3_chat_filter_all)) })
            FilterChip(selected = filter == ChannelType.FAMILY, onClick = { filter = ChannelType.FAMILY }, label = { Text(stringResource(R.string.g3_chat_type_family)) })
            FilterChip(selected = filter == ChannelType.DIRECT_1ON1, onClick = { filter = ChannelType.DIRECT_1ON1 }, label = { Text(stringResource(R.string.g3_chat_type_1on1)) })
            FilterChip(selected = filter == ChannelType.CARE_ENGAGEMENT, onClick = { filter = ChannelType.CARE_ENGAGEMENT }, label = { Text(stringResource(R.string.g3_chat_type_care)) })
        }

        errorMsg?.let {
            Text(stringResource(it), Modifier.padding(horizontal = 16.dp, vertical = 6.dp), color = MaterialTheme.colorScheme.error)
        }

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (pendingInvites.isNotEmpty()) {
                items(pendingInvites, key = { "inv-${it.channelId}" }) { inv ->
                    GlueckCard {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            GlueckStatusBadge(stringResource(R.string.g3_chat_invite_pending), tone = GlueckBadgeTone.Warning)
                            Text(inv.channelTitle, style = MaterialTheme.typography.titleSmall)
                            G3Note(stringResource(R.string.g3_chat_invite_hint))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                GlueckButton(stringResource(R.string.g3_chat_accept), { onRespondInvite(inv.channelId, true) }, enabled = !busy)
                                GlueckButton(stringResource(R.string.g3_chat_decline), { onRespondInvite(inv.channelId, false) }, variant = GlueckButtonVariant.Secondary, enabled = !busy)
                            }
                        }
                    }
                }
            }
            item {
                UiStateHost(channelsState, onRefresh) { list ->
                    val filtered = if (filter == null) list else list.filter { it.type == filter }
                    if (filtered.isEmpty()) {
                        G3Empty(stringResource(R.string.g3_chat_empty_channels))
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            filtered.forEach { ch ->
                                val tone = when (ch.type) {
                                    ChannelType.FAMILY -> GlueckBadgeTone.Success
                                    ChannelType.DIRECT_1ON1 -> GlueckBadgeTone.Info
                                    ChannelType.CARE_ENGAGEMENT -> GlueckBadgeTone.Warning
                                }
                                GlueckCard(modifier = Modifier.fillMaxWidth().clickable { onOpenChannel(ch.channelId) }) {
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                            GlueckStatusBadge(channelTypeLabel(ch.type), tone = tone)
                                            if (ch.unreadCount > 0) {
                                                GlueckStatusBadge("${ch.unreadCount}", tone = GlueckBadgeTone.Danger)
                                            }
                                        }
                                        Text(ch.title, style = MaterialTheme.typography.titleMedium)
                                        G3Note(ch.lastMessagePreview ?: stringResource(R.string.g3_chat_no_messages_yet))
                                    }
                                }
                            }
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(spacing.md)) }
        }

        Box(Modifier.fillMaxWidth().padding(16.dp)) {
            GlueckButton(
                text = stringResource(R.string.g3_chat_create_channel),
                onClick = onCreateClick,
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun ChatRoomView(
    channel: LiveChannelSummary,
    currentUid: String,
    messagesState: UiState<List<LiveChatMessage>>,
    readCursors: Map<String, Long>,
    replyTarget: LiveChatMessage?,
    searchQuery: String,
    searchResults: List<LiveChatMessage>,
    locationStates: Map<String, LocationShareCardRef?>,
    stagedMedia: com.glueck.app.features.g3_tracking_chat.data.ChatMediaDraft?,
    voiceIsRecording: Boolean,
    voicePlayingId: String?,
    busy: Boolean,
    errorMsg: Int?,
    onBackToList: () -> Unit,
    onLoadMore: () -> Unit,
    onSearchChanged: (String) -> Unit,
    onReply: (LiveChatMessage?) -> Unit,
    onSendText: (String) -> Unit,
    onPickMedia: (android.net.Uri) -> Unit,
    onStartVoice: () -> Unit,
    onStopVoice: () -> Unit,
    onPreviewStagedVoice: () -> Unit,
    onDiscardStaged: () -> Unit,
    onSendStaged: (String) -> Unit,
    onRetryOutbox: (String) -> Unit,
    onOpenMedia: (LiveChatMessage) -> Unit,
    onStopAudio: () -> Unit,
    onShareLocation: () -> Unit,
    onOpenLocation: (String) -> Unit,
    onOpenDocRef: () -> Unit,
    onStartCall: (String, CallMediaType) -> Unit,
    onOpenMembers: () -> Unit,
    onToggleMute: () -> Unit,
) {
    val context = LocalContext.current
    var draft by rememberSaveable(channel.channelId) { mutableStateOf("") }
    var showSearch by rememberSaveable { mutableStateOf(false) }
    var showAttachMenu by rememberSaveable { mutableStateOf(false) }
    var showCallMenu by rememberSaveable { mutableStateOf(false) }
    var pendingCallMedia by rememberSaveable { mutableStateOf<CallMediaType?>(null) }

    val mediaPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) onPickMedia(uri)
    }
    val micPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) onStartVoice()
    }

    val listState = rememberLazyListState()
    val peerUids = channel.memberAccountIds.filter { it != currentUid }

    Column(
        Modifier
            .fillMaxSize()
            .glueckPageBackground(showBottomGlow = true)
            .statusBarsPadding()
            .imePadding(),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GlueckCircleIconButton(R.drawable.ic_chevron_left, stringResource(R.string.nav_back), sizeDp = 48.dp, bordered = false, onClick = onBackToList)
            Column(Modifier.weight(1f).clickable { onOpenMembers() }) {
                Text(channel.title, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                G3Note("${channelTypeLabel(channel.type)} · ${channel.memberAccountIds.size}/6")
            }
            if (channel.muted) {
                Icon(Icons.Outlined.NotificationsOff, contentDescription = null, modifier = Modifier.size(18.dp).padding(end = 4.dp))
            }
            Surface(
                onClick = { showSearch = !showSearch },
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.size(44.dp).semantics { role = Role.Button },
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.Search, contentDescription = stringResource(R.string.g3_chat_search), modifier = Modifier.size(20.dp))
                }
            }
            Spacer(Modifier.width(4.dp))
            Box {
                Surface(
                    onClick = { showCallMenu = true },
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.size(44.dp).semantics { role = Role.Button },
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Outlined.Call, contentDescription = stringResource(R.string.g3_voice_call), modifier = Modifier.size(20.dp))
                    }
                }
                DropdownMenu(expanded = showCallMenu, onDismissRequest = { showCallMenu = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.g3_voice_call)) },
                        enabled = peerUids.isNotEmpty() && !busy,
                        onClick = {
                            showCallMenu = false
                            if (peerUids.size == 1) onStartCall(peerUids.first(), CallMediaType.AUDIO)
                            else pendingCallMedia = CallMediaType.AUDIO
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.g3_video_call)) },
                        enabled = peerUids.isNotEmpty() && !busy,
                        onClick = {
                            showCallMenu = false
                            if (peerUids.size == 1) onStartCall(peerUids.first(), CallMediaType.VIDEO)
                            else pendingCallMedia = CallMediaType.VIDEO
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(if (channel.muted) R.string.g3_chat_unmute else R.string.g3_chat_mute)) },
                        onClick = { showCallMenu = false; onToggleMute() },
                    )
                }
            }
        }
        pendingCallMedia?.let { media ->
            AlertDialog(
                onDismissRequest = { pendingCallMedia = null },
                title = { Text(stringResource(if (media == CallMediaType.VIDEO) R.string.g3_video_call else R.string.g3_voice_call)) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        peerUids.forEach { uid ->
                            GlueckButton(
                                text = uid.take(16),
                                onClick = {
                                    pendingCallMedia = null
                                    onStartCall(uid, media)
                                },
                                variant = GlueckButtonVariant.Secondary,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { pendingCallMedia = null }) { Text(stringResource(R.string.action_close)) }
                },
            )
        }

        if (showSearch) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                GlueckTextField(
                    value = searchQuery,
                    onValueChange = onSearchChanged,
                    label = stringResource(R.string.g3_chat_search_hint),
                )
                if (searchQuery.isNotBlank()) {
                    G3Note(stringResource(R.string.g3_chat_search_count, searchResults.size))
                }
            }
        }

        errorMsg?.let {
            Text(stringResource(it), Modifier.padding(horizontal = 16.dp, vertical = 4.dp), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }

        val successMessages = (messagesState as? UiState.Success)?.data
        val displayList = if (successMessages != null) {
            if (searchQuery.isNotBlank()) searchResults else successMessages
        } else {
            emptyList()
        }
        val byId = remember(successMessages) { successMessages.orEmpty().associateBy { it.messageId } }
        LaunchedEffect(channel.channelId, displayList.size) {
            if (displayList.isNotEmpty()) {
                listState.animateScrollToItem(displayList.lastIndex + 1)
            }
        }
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(vertical = 12.dp),
        ) {
            item(key = "load-older") {
                TextButton(onClick = onLoadMore, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.g3_chat_load_older))
                }
            }
            if (messagesState !is UiState.Success) {
                item(key = "state-host") {
                    UiStateHost(messagesState, onLoadMore) { }
                }
            } else if (displayList.isEmpty()) {
                item(key = "empty-messages") {
                    G3Empty(stringResource(R.string.g3_chat_no_messages_yet))
                }
            } else {
                items(displayList, key = { it.clientMessageId }) { msg ->
                    val outgoing = msg.senderAccountId == currentUid
                    val readCount = readCursors.count { (uid, ts) -> uid != currentUid && ts >= msg.sentAtEpochMillis }
                    LiveMessageBubble(
                        message = msg,
                        quotedMessage = msg.replyToMessageId?.let { byId[it] },
                        outgoing = outgoing,
                        readCount = readCount,
                        locationRef = msg.locationShareId?.let { locationStates[it] },
                        voicePlaying = voicePlayingId == msg.messageId,
                        onReply = { onReply(msg) },
                        onRetry = { onRetryOutbox(msg.clientMessageId) },
                        onOpenMedia = { onOpenMedia(msg) },
                        onStopAudio = onStopAudio,
                        onOpenLocation = { msg.locationShareId?.let(onOpenLocation) },
                    )
                }
            }
        }

        replyTarget?.let { rep ->
            Row(
                Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.g3_chat_replying_to, rep.text ?: rep.type.name), modifier = Modifier.weight(1f), maxLines = 1)
                Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(20.dp).clickable { onReply(null) })
            }
        }

        stagedMedia?.let { staged ->
            Surface(color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "${messageTypeLabel(staged.type)} · ${(staged.sizeBytes / 1024)} KB${staged.durationMs?.let { " · ${it / 1000}s" }.orEmpty()}",
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    if (staged.type == LiveChatMessageType.VOICE) {
                        TextButton(onClick = onPreviewStagedVoice) { Text(stringResource(R.string.g3_chat_play)) }
                    }
                    TextButton(onClick = onDiscardStaged) { Text(stringResource(R.string.g3_chat_cancel)) }
                    GlueckButton(stringResource(R.string.g3_send), { onSendStaged(draft); draft = "" }, enabled = !busy)
                }
            }
        }

        Row(
            Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box {
                Surface(
                    onClick = { showAttachMenu = true },
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.size(44.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.g3_chat_attach)) }
                }
                DropdownMenu(expanded = showAttachMenu, onDismissRequest = { showAttachMenu = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.g3_chat_pick_media)) },
                        onClick = {
                            showAttachMenu = false
                            mediaPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.g3_chat_attach_doc_ref)) },
                        onClick = { showAttachMenu = false; onOpenDocRef() },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.g3_share_location)) },
                        onClick = { showAttachMenu = false; onShareLocation() },
                    )
                }
            }
            Surface(
                onClick = {
                    if (voiceIsRecording) {
                        onStopVoice()
                    } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                        onStartVoice()
                    } else {
                        micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                },
                shape = CircleShape,
                color = if (voiceIsRecording) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(44.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        if (voiceIsRecording) Icons.Rounded.Stop else Icons.Outlined.Mic,
                        contentDescription = stringResource(R.string.g3_chat_voice_record),
                        tint = if (voiceIsRecording) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    )
                }
            }
            Box(Modifier.weight(1f)) {
                GlueckTextField(value = draft, onValueChange = { draft = it }, label = stringResource(R.string.g3_chat_hint))
            }
            Surface(
                onClick = {
                    if (draft.isNotBlank() && !busy) {
                        onSendText(draft)
                        draft = ""
                    }
                },
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(44.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.ArrowUpward, contentDescription = stringResource(R.string.g3_send), tint = MaterialTheme.colorScheme.onPrimary)
                }
            }
        }
    }
}

@Composable
private fun LiveMessageBubble(
    message: LiveChatMessage,
    quotedMessage: LiveChatMessage?,
    outgoing: Boolean,
    readCount: Int,
    locationRef: LocationShareCardRef?,
    voicePlaying: Boolean,
    onReply: () -> Unit,
    onRetry: () -> Unit,
    onOpenMedia: () -> Unit,
    onStopAudio: () -> Unit,
    onOpenLocation: () -> Unit,
) {
    val bg = when {
        message.deliveryStatus == OutboxDeliveryStatus.FAILED -> MaterialTheme.colorScheme.errorContainer
        outgoing -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.surface
    }
    val align = if (outgoing) Alignment.End else Alignment.Start
    val timeText = remember(message.sentAtEpochMillis) {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(message.sentAtEpochMillis))
    }

    Column(Modifier.fillMaxWidth(), horizontalAlignment = align) {
        Surface(
            color = bg,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth(0.84f).clickable { onReply() },
        ) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                quotedMessage?.let { quoted ->
                    Surface(
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.65f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = quoted.text?.takeIf { it.isNotBlank() } ?: messageTypeLabel(quoted.type),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
                when (message.type) {
                    LiveChatMessageType.MEDIA_IMAGE, LiveChatMessageType.MEDIA_VIDEO -> {
                        GlueckStatusBadge(
                            if (message.type == LiveChatMessageType.MEDIA_IMAGE) stringResource(R.string.g3_chat_media_image) else stringResource(R.string.g3_chat_media_video),
                            tone = GlueckBadgeTone.Info,
                        )
                        GlueckButton(stringResource(R.string.g3_chat_open_media), onOpenMedia, variant = GlueckButtonVariant.Secondary)
                    }
                    LiveChatMessageType.VOICE -> {
                        GlueckStatusBadge(stringResource(R.string.g3_chat_voice_label, (message.mediaDurationMs ?: 0L) / 1000L), tone = GlueckBadgeTone.Success)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(
                                if (voicePlaying) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(28.dp).clickable { if (voicePlaying) onStopAudio() else onOpenMedia() },
                            )
                            Text(stringResource(if (voicePlaying) R.string.g3_chat_stop else R.string.g3_chat_play))
                        }
                    }
                    LiveChatMessageType.LOCATION_CARD -> {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Rounded.LocationOn, contentDescription = null, modifier = Modifier.size(18.dp))
                            if (locationRef != null) {
                                Text(stringResource(R.string.g3_chat_loc_active), style = MaterialTheme.typography.titleSmall)
                            } else {
                                Text(stringResource(R.string.g3_chat_loc_hidden), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        if (locationRef != null) {
                            GlueckButton(stringResource(R.string.g3_chat_open_map), onOpenLocation, variant = GlueckButtonVariant.Secondary)
                        }
                    }
                    LiveChatMessageType.CALL_CARD -> {
                        val kindText = stringResource(
                            if (message.callMediaType == CallMediaType.VIDEO) R.string.g3_video_call else R.string.g3_voice_call,
                        )
                        val outcomeText = callOutcomeLabel(message.callEndReason, message.callStatus)
                        GlueckStatusBadge("$kindText · $outcomeText", tone = GlueckBadgeTone.Info)
                    }
                    LiveChatMessageType.DOCUMENT_REF, LiveChatMessageType.TASK_REF -> {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Rounded.Description, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text(message.text?.takeIf { it.isNotBlank() } ?: message.sourceId.orEmpty(), style = MaterialTheme.typography.titleSmall)
                        }
                    }
                    LiveChatMessageType.TEXT -> Unit
                }
                message.text?.takeIf { it.isNotBlank() }?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    val statusText = when (message.deliveryStatus) {
                        OutboxDeliveryStatus.QUEUED -> stringResource(R.string.g3_chat_status_queued)
                        OutboxDeliveryStatus.UPLOADING -> stringResource(R.string.g3_chat_status_uploading)
                        OutboxDeliveryStatus.FAILED -> stringResource(R.string.g3_chat_status_failed)
                        OutboxDeliveryStatus.SENT -> if (outgoing && readCount > 0) stringResource(R.string.g3_chat_read_by, readCount) else timeText
                    }
                    Text(statusText, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (message.deliveryStatus == OutboxDeliveryStatus.FAILED) {
                        TextButton(onClick = onRetry) { Text(stringResource(R.string.g3_chat_retry)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun messageTypeLabel(type: LiveChatMessageType): String = stringResource(
    when (type) {
        LiveChatMessageType.MEDIA_IMAGE -> R.string.g3_chat_media_image
        LiveChatMessageType.MEDIA_VIDEO -> R.string.g3_chat_media_video
        LiveChatMessageType.VOICE -> R.string.g3_chat_voice_record
        LiveChatMessageType.LOCATION_CARD -> R.string.g3_chat_loc_active
        LiveChatMessageType.CALL_CARD -> R.string.g3_voice_call
        LiveChatMessageType.DOCUMENT_REF, LiveChatMessageType.TASK_REF -> R.string.g3_chat_attach_doc_ref
        LiveChatMessageType.TEXT -> R.string.g3_message
    },
)

@Composable
private fun callOutcomeLabel(
    reason: com.glueck.app.core.contracts.CallEndReason?,
    status: com.glueck.app.core.contracts.CallStatus?,
): String = stringResource(
    when (reason) {
        com.glueck.app.core.contracts.CallEndReason.COMPLETED -> R.string.g3_call_status_completed
        com.glueck.app.core.contracts.CallEndReason.MISSED -> R.string.g3_call_status_missed
        com.glueck.app.core.contracts.CallEndReason.REJECTED -> R.string.g3_call_status_rejected
        com.glueck.app.core.contracts.CallEndReason.BUSY -> R.string.g3_call_status_busy
        com.glueck.app.core.contracts.CallEndReason.CANCELLED -> R.string.g3_call_status_cancelled
        com.glueck.app.core.contracts.CallEndReason.PERMISSION_REVOKED -> R.string.g3_call_status_revoked
        com.glueck.app.core.contracts.CallEndReason.FAILED -> R.string.g3_call_status_failed
        null -> if (status == com.glueck.app.core.contracts.CallStatus.IN_CALL) R.string.g3_call_status_active else R.string.g3_call_status_ringing
    },
)

@Composable
private fun channelTypeLabel(type: ChannelType): String = stringResource(
    when (type) {
        ChannelType.FAMILY -> R.string.g3_chat_type_family
        ChannelType.DIRECT_1ON1 -> R.string.g3_chat_type_1on1
        ChannelType.CARE_ENGAGEMENT -> R.string.g3_chat_type_care
    },
)

@Composable
private fun CreateChannelDialog(
    profileId: String,
    busy: Boolean,
    onDismiss: () -> Unit,
    onCreate: (ChannelType, String, String?, String) -> Unit,
) {
    var type by rememberSaveable { mutableStateOf(ChannelType.FAMILY) }
    var title by rememberSaveable { mutableStateOf("") }
    var engagementId by rememberSaveable { mutableStateOf("") }
    var inviteCsv by rememberSaveable { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.g3_chat_create_channel)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ChannelType.entries.forEach { t ->
                        FilterChip(selected = type == t, onClick = { type = t }, label = { Text(channelTypeLabel(t)) })
                    }
                }
                GlueckTextField(title, { title = it }, stringResource(R.string.g3_chat_channel_title))
                if (type == ChannelType.CARE_ENGAGEMENT) {
                    GlueckTextField(engagementId, { engagementId = it }, stringResource(R.string.g3_chat_engagement_id))
                }
                GlueckTextField(inviteCsv, { inviteCsv = it }, stringResource(R.string.g3_chat_invite_uids))
            }
        },
        confirmButton = {
            GlueckButton(
                stringResource(R.string.g3_visit_create),
                { onCreate(type, title, engagementId.takeIf { it.isNotBlank() }, inviteCsv) },
                enabled = title.isNotBlank() && !busy,
            )
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) }
        },
    )
}

@Composable
private fun AttachDocRefDialog(
    busy: Boolean,
    onDismiss: () -> Unit,
    onAttach: (String, CareScope, String) -> Unit,
) {
    var docId by rememberSaveable { mutableStateOf("") }
    var label by rememberSaveable { mutableStateOf("") }
    var scope by rememberSaveable { mutableStateOf(CareScope.MEDICATION) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.g3_chat_attach_doc_ref)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                GlueckTextField(docId, { docId = it }, stringResource(R.string.g3_chat_doc_id))
                GlueckTextField(label, { label = it }, stringResource(R.string.g3_chat_doc_label))
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        CareScope.MEDICATION to R.string.g3_scope_medications,
                        CareScope.VISITS_REPORTS to R.string.g3_visit,
                        CareScope.HEALTH_TRACKING to R.string.g3_scope_health_logs,
                    ).forEach { (s, labelRes) ->
                        FilterChip(selected = scope == s, onClick = { scope = s }, label = { Text(stringResource(labelRes)) })
                    }
                }
            }
        },
        confirmButton = {
            GlueckButton(
                stringResource(R.string.g3_send),
                { onAttach(docId, scope, label) },
                enabled = docId.isNotBlank() && !busy,
            )
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) } },
    )
}

@Composable
private fun ChannelMembersDialog(
    channel: LiveChannelSummary,
    busy: Boolean,
    onDismiss: () -> Unit,
    onInvite: (String) -> Unit,
    onToggleMute: () -> Unit,
    onLeave: () -> Unit,
) {
    var inviteUid by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${channel.title} (${channel.memberAccountIds.size}/6)") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                channel.memberAccountIds.forEach { uid -> Text("• $uid", style = MaterialTheme.typography.bodySmall) }
                if (channel.type != ChannelType.DIRECT_1ON1 && channel.memberAccountIds.size < 6) {
                    GlueckTextField(inviteUid, { inviteUid = it }, stringResource(R.string.g3_chat_invite_uids))
                    GlueckButton(stringResource(R.string.g3_chat_invite_send), { onInvite(inviteUid); inviteUid = "" }, enabled = inviteUid.isNotBlank() && !busy)
                }
                GlueckButton(stringResource(if (channel.muted) R.string.g3_chat_unmute else R.string.g3_chat_mute), onToggleMute, variant = GlueckButtonVariant.Secondary)
                GlueckButton(stringResource(R.string.g3_chat_leave), onLeave, variant = GlueckButtonVariant.Secondary)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) } },
    )
}
