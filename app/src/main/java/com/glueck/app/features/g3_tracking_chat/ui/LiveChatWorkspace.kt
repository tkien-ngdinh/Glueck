package com.glueck.app.features.g3_tracking_chat.ui

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.viewinterop.AndroidView
import com.glueck.app.core.designsystem.Amber700
import com.glueck.app.core.designsystem.CreamTintDark
import com.glueck.app.core.designsystem.CreamTintLight
import com.glueck.app.core.designsystem.Cyan700
import com.glueck.app.core.designsystem.MintTintDark
import com.glueck.app.core.designsystem.MintTintLight
import com.glueck.app.core.designsystem.Neutral0
import com.glueck.app.core.designsystem.Neutral100
import com.glueck.app.core.designsystem.Neutral200
import com.glueck.app.core.designsystem.Neutral500
import com.glueck.app.core.designsystem.Neutral800
import com.glueck.app.core.designsystem.Teal100
import com.glueck.app.core.designsystem.Teal250
import com.glueck.app.core.designsystem.Teal950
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
import androidx.compose.ui.semantics.contentDescription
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
        // Stop active playback and recording on navigation away, while keeping activeChannelId so returning from S11/S24 lands right back in this room.
        onDispose { vm.stopAllAudio() }
    }

    var showCreateDialog by rememberSaveable { mutableStateOf(false) }
    var showDocRefDialog by rememberSaveable { mutableStateOf(false) }
    var showMembersDialog by rememberSaveable { mutableStateOf(false) }

    val activeChannel = (channelsState as? UiState.Success)?.data?.firstOrNull { it.channelId == activeChannelId }

    BackHandler(enabled = activeChannel != null) {
        vm.closeChannel(wipeCache = false)
        vm.refreshChannels()
    }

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
    var channelSearch by rememberSaveable { mutableStateOf("") }
    val spacing = GlueckTheme.spacing
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val mintPillBg = if (isDark) Teal950 else Teal100
    val mintPillFg = if (isDark) Teal250 else Cyan700
    val inputBg = if (isDark) Neutral800 else Neutral0
    val chipUnselectedBg = if (isDark) Neutral800 else Neutral200.copy(alpha = 0.55f)
    val inviteCardBg = if (isDark) MintTintDark else MintTintLight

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
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            GlueckCircleIconButton(R.drawable.ic_chevron_left, stringResource(R.string.nav_back), sizeDp = 48.dp, bordered = false, onClick = back)
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.g3_chat_list_title), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.onBackground, maxLines = 1)
                G3Note(stringResource(R.string.g3_chat_list_subtitle))
            }
            Box(
                modifier = Modifier
                    .heightIn(min = spacing.minTouchTarget)
                    .clickable(enabled = !busy, role = Role.Button) { onCreateClick() },
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    shape = CircleShape,
                    color = mintPillBg,
                ) {
                    Text(
                        text = stringResource(R.string.g3_chat_new_short),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = mintPillFg,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                    )
                }
            }
        }

        // Rounded search input matching Figma 3378:1211
        Surface(
            color = inputBg,
            shape = RoundedCornerShape(16.dp),
            shadowElevation = if (isDark) 0.dp else 1.dp,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Icons.Outlined.Search, contentDescription = null, tint = Neutral500, modifier = Modifier.size(18.dp))
                Box(Modifier.weight(1f)) {
                    if (channelSearch.isEmpty()) {
                        Text(
                            stringResource(R.string.g3_chat_search_channels_hint),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                    BasicTextField(
                        value = channelSearch,
                        onValueChange = { channelSearch = it },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                        cursorBrush = SolidColor(Cyan700),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        // Borderless filled pill filter chips matching Figma 3378:1211
        val chipItems = listOf(
            null to R.string.g3_chat_filter_all,
            ChannelType.FAMILY to R.string.g3_chat_type_family,
            ChannelType.DIRECT_1ON1 to R.string.g3_chat_type_1on1,
            ChannelType.CARE_ENGAGEMENT to R.string.g3_chat_type_care,
        )
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            chipItems.forEach { (typeOpt, labelRes) ->
                val selected = filter == typeOpt
                Box(
                    modifier = Modifier
                        .heightIn(min = spacing.minTouchTarget)
                        .clickable(role = Role.Button) { filter = typeOpt },
                    contentAlignment = Alignment.Center,
                ) {
                    Surface(
                        shape = CircleShape,
                        color = if (selected) Cyan700 else chipUnselectedBg,
                    ) {
                        Text(
                            text = stringResource(labelRes),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = if (selected) Neutral0 else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                        )
                    }
                }
            }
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
                    Surface(
                        color = inviteCardBg,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                stringResource(R.string.g3_chat_invite_pending),
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = mintPillFg,
                            )
                            Text(inv.channelTitle, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold))
                            G3Note(stringResource(R.string.g3_chat_invite_hint))
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                GlueckButton(stringResource(R.string.g3_chat_accept), { onRespondInvite(inv.channelId, true) }, enabled = !busy, modifier = Modifier.weight(1f))
                                Surface(
                                    onClick = { if (!busy) onRespondInvite(inv.channelId, false) },
                                    shape = CircleShape,
                                    color = if (isDark) Neutral800 else Neutral0,
                                    modifier = Modifier.weight(1f).height(48.dp).semantics { role = Role.Button },
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(stringResource(R.string.g3_chat_decline), style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold), color = MaterialTheme.colorScheme.onSurface)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            item {
                UiStateHost(channelsState, onRefresh) { list ->
                    val q = channelSearch.trim().lowercase()
                    val filtered = list.filter { ch ->
                        (filter == null || ch.type == filter) &&
                            (q.isEmpty() || ch.title.lowercase().contains(q) || ch.lastMessagePreview.orEmpty().lowercase().contains(q))
                    }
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
                                Surface(
                                    color = if (isDark) Neutral800 else Neutral0,
                                    shape = RoundedCornerShape(20.dp),
                                    shadowElevation = if (isDark) 0.dp else 1.dp,
                                    modifier = Modifier.fillMaxWidth().clickable { onOpenChannel(ch.channelId) },
                                ) {
                                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                            GlueckStatusBadge(channelTypeLabel(ch.type), tone = tone)
                                            Text(
                                                text = if (ch.unreadCount > 0) stringResource(R.string.g3_chat_unread_count, ch.unreadCount) else stringResource(R.string.g3_chat_read_all),
                                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                                color = if (ch.unreadCount > 0) mintPillFg else MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        Text(ch.title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.onSurface)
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

    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val mintPillBg = if (isDark) Teal950 else Teal100
    val mintPillFg = if (isDark) Teal250 else Cyan700
    val composerPillBg = if (isDark) Neutral800 else Neutral100
    val voiceRecordCd = stringResource(R.string.g3_chat_voice_record)
    val sendCd = stringResource(R.string.g3_send)

    Column(
        Modifier
            .fillMaxSize()
            .glueckPageBackground(showBottomGlow = true)
            .statusBarsPadding()
            .imePadding(),
    ) {
        Surface(
            color = if (isDark) MaterialTheme.colorScheme.surface else Neutral0,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                GlueckCircleIconButton(R.drawable.ic_chevron_left, stringResource(R.string.nav_back), sizeDp = 48.dp, bordered = false, onClick = onBackToList)
                Column(Modifier.weight(1f).clickable { onOpenMembers() }) {
                    Text(channel.title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), maxLines = 1)
                    G3Note("${channelTypeLabel(channel.type)} · ${channel.memberAccountIds.size}/6")
                }
                if (channel.muted) {
                    Icon(Icons.Outlined.NotificationsOff, contentDescription = null, modifier = Modifier.size(18.dp))
                }
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clickable(role = Role.Button) { showSearch = !showSearch },
                    contentAlignment = Alignment.Center,
                ) {
                    Surface(
                        shape = CircleShape,
                        color = if (isDark) Neutral800 else Neutral100,
                        modifier = Modifier.size(38.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Outlined.Search, contentDescription = stringResource(R.string.g3_chat_search), modifier = Modifier.size(18.dp))
                        }
                    }
                }
                Box {
                    Box(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clickable(role = Role.Button) { showCallMenu = true },
                        contentAlignment = Alignment.Center,
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = mintPillBg,
                        ) {
                            Text(
                                text = stringResource(R.string.g3_chat_call_short),
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = mintPillFg,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            )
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

        Surface(
            color = if (isDark) MaterialTheme.colorScheme.surface else Neutral0,
            shadowElevation = if (isDark) 0.dp else 2.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clickable(role = Role.Button) { showAttachMenu = true },
                        contentAlignment = Alignment.Center,
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = composerPillBg,
                            modifier = Modifier.size(38.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.g3_chat_attach), modifier = Modifier.size(20.dp)) }
                        }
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
                Box(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .semantics { contentDescription = voiceRecordCd; role = Role.Button }
                        .clickable {
                            if (voiceIsRecording) {
                                onStopVoice()
                            } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                                onStartVoice()
                            } else {
                                micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Surface(
                        shape = CircleShape,
                        color = if (voiceIsRecording) MaterialTheme.colorScheme.errorContainer else mintPillBg,
                        modifier = Modifier.height(38.dp),
                    ) {
                        Row(
                            Modifier.padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            if (voiceIsRecording) {
                                Icon(Icons.Rounded.Stop, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                            } else {
                                Text(
                                    stringResource(R.string.g3_chat_mic_short),
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = mintPillFg,
                                )
                            }
                        }
                    }
                }
                // Sleek rounded pill input matching Figma 3378:1317 (no floating OutlinedTextField border)
                Surface(
                    color = composerPillBg,
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                ) {
                    Box(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), contentAlignment = Alignment.CenterStart) {
                        if (draft.isEmpty()) {
                            Text(
                                stringResource(R.string.g3_chat_composer_hint),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                        BasicTextField(
                            value = draft,
                            onValueChange = { draft = it },
                            maxLines = 4,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                            cursorBrush = SolidColor(Cyan700),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .semantics { contentDescription = sendCd; role = Role.Button }
                        .clickable {
                            if (draft.isNotBlank() && !busy) {
                                onSendText(draft)
                                draft = ""
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Surface(
                        shape = CircleShape,
                        color = Cyan700,
                        modifier = Modifier.height(38.dp),
                    ) {
                        Box(Modifier.padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
                            Text(
                                stringResource(R.string.g3_send),
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = Neutral0,
                            )
                        }
                    }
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
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val isFailed = message.deliveryStatus == OutboxDeliveryStatus.FAILED
    val bg = when {
        isFailed -> if (isDark) CreamTintDark else CreamTintLight
        outgoing -> if (isDark) Teal950 else Teal100
        else -> if (isDark) Neutral800 else Neutral0
    }
    val statusColor = when {
        isFailed -> Amber700
        outgoing -> if (isDark) Teal250 else Cyan700
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val quoteBg = if (isDark) MaterialTheme.colorScheme.background.copy(alpha = 0.55f) else Neutral0
    val align = if (outgoing) Alignment.End else Alignment.Start
    val timeText = remember(message.sentAtEpochMillis) {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(message.sentAtEpochMillis))
    }

    Column(Modifier.fillMaxWidth(), horizontalAlignment = align) {
        Surface(
            color = bg,
            shape = RoundedCornerShape(20.dp),
            shadowElevation = if (!isDark && !outgoing && !isFailed) 1.dp else 0.dp,
            modifier = Modifier.fillMaxWidth(0.86f).clickable { onReply() },
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                quotedMessage?.let { quoted ->
                    Surface(
                        color = quoteBg,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = quoted.text?.takeIf { it.isNotBlank() } ?: messageTypeLabel(quoted.type),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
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
                    Text(statusText, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold), color = statusColor)
                }
                if (isFailed) {
                    GlueckButton(
                        text = stringResource(R.string.g3_chat_retry),
                        onClick = onRetry,
                        modifier = Modifier.fillMaxWidth(),
                    )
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
