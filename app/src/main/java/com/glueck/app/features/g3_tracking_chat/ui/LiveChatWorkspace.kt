package com.glueck.app.features.g3_tracking_chat.ui

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri as AndroidUri
import android.widget.MediaController
import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.MedicalServices
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.NorthEast
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.glueck.app.R
import com.glueck.app.core.contracts.CallEndReason
import com.glueck.app.core.contracts.CallMediaType
import com.glueck.app.core.contracts.CallSessionSummary
import com.glueck.app.core.contracts.CallStatus
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.LocationShareCardRef
import com.glueck.app.core.designsystem.Amber700
import com.glueck.app.core.designsystem.CreamTintDark
import com.glueck.app.core.designsystem.CreamTintLight
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.ui.GlueckBadgeTone
import com.glueck.app.core.ui.GlueckButton
import com.glueck.app.core.ui.GlueckButtonVariant
import com.glueck.app.core.ui.GlueckCircleIconButton
import com.glueck.app.core.ui.GlueckStatusBadge
import com.glueck.app.core.ui.GlueckTextField
import com.glueck.app.core.ui.UiState
import com.glueck.app.core.ui.UiStateHost
import com.glueck.app.core.ui.glueckPageBackground
import com.glueck.app.features.g3_tracking_chat.data.ChannelType
import com.glueck.app.features.g3_tracking_chat.data.ChatMediaDraft
import com.glueck.app.features.g3_tracking_chat.data.G3Target
import com.glueck.app.features.g3_tracking_chat.data.LiveChannelInvite
import com.glueck.app.features.g3_tracking_chat.data.LiveChannelSummary
import com.glueck.app.features.g3_tracking_chat.data.LiveChatMessage
import com.glueck.app.features.g3_tracking_chat.data.LiveChatMessageType
import com.glueck.app.features.g3_tracking_chat.data.OutboxDeliveryStatus
import com.glueck.app.features.g3_tracking_chat.viewmodel.LiveChatViewModel
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Unified Figma S25 workspace for EMULATOR & FIREBASE modes, following the team's approved
 * Loopra/Glueck design language (`2062:2413` Light / `2062:2596` Dark & `ChatScreen.kt`).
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
    val loadedLimit by vm.loadedLimit.collectAsStateWithLifecycle()
    val readCursors by vm.readCursors.collectAsStateWithLifecycle()
    val replyTarget by vm.replyTarget.collectAsStateWithLifecycle()
    val searchQuery by vm.searchQuery.collectAsStateWithLifecycle()
    val searchResults by vm.searchResults.collectAsStateWithLifecycle()
    val locationStates by vm.locationStates.collectAsStateWithLifecycle()
    val stagedMedia by vm.stagedMedia.collectAsStateWithLifecycle()
    val mediaPreview by vm.mediaPreview.collectAsStateWithLifecycle()
    val displayNames by vm.displayNames.collectAsStateWithLifecycle()
    val attachableDocs by vm.attachableDocs.collectAsStateWithLifecycle()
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
        // Stop active playback and recording on navigation away, keeping activeChannelId so returning from S11/S24 lands back in this room.
        onDispose { vm.stopAllAudio() }
    }

    var showCreateDialog by rememberSaveable { mutableStateOf(false) }
    var showDocRefDialog by rememberSaveable { mutableStateOf(false) }
    var showMembersDialog by rememberSaveable { mutableStateOf(false) }
    var showLocationViewerPicker by rememberSaveable { mutableStateOf(false) }

    val activeChannel = (channelsState as? UiState.Success)?.data?.firstOrNull { it.channelId == activeChannelId }
    val knownPeerUids = remember(channelsState, target.accountId) {
        (channelsState as? UiState.Success)?.data.orEmpty()
            .flatMap { it.memberAccountIds }
            .filter { it.isNotBlank() && it != target.accountId }
            .distinct()
    }

    BackHandler(enabled = activeChannel != null) {
        vm.closeChannel(wipeCache = false)
        vm.refreshChannels()
    }

    if (activeChannelId == null || activeChannel == null) {
        ChannelListView(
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
            displayNames = displayNames,
            messagesState = messagesState,
            loadedLimit = loadedLimit,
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
            onOpenDocumentRef = vm::openDocumentRef,
            onStopAudio = vm::stopAudioPlayback,
            onShareLocation = {
                val peers = activeChannel.memberAccountIds.filter { it != target.accountId }
                if (peers.size > com.glueck.app.features.g3_tracking_chat.viewmodel.MAX_C24_VIEWERS) {
                    showLocationViewerPicker = true
                } else {
                    vm.shareLocation(activeChannel)
                }
            },
            onLocationDenied = vm::reportLocationUnavailable,
            onOpenLocation = onOpenLocationS24,
            onOpenDocRef = {
                vm.loadAttachableDocuments(activeChannel.profileId ?: target.profileId)
                showDocRefDialog = true
            },
            onStartCall = { callee, media -> vm.startCall(activeChannel, callee, media, onOpenCallS11) },
            onOpenMembers = { showMembersDialog = true },
            onToggleMute = { vm.toggleMute(activeChannel.channelId, activeChannel.muted) },
        )
    }

    if (showCreateDialog) {
        CreateChannelDialog(
            knownPeerUids = knownPeerUids,
            displayNames = displayNames,
            busy = busy,
            onDismiss = { showCreateDialog = false },
            onCreate = { type, title, engagementId, inviteCsv ->
                val boundProfileId = if (type == ChannelType.DIRECT_1ON1) null else target.profileId
                vm.createChannel(type, title, boundProfileId, engagementId, inviteCsv)
                showCreateDialog = false
            },
        )
    }

    if (showDocRefDialog && activeChannel != null) {
        AttachDocRefDialog(
            documents = attachableDocs,
            busy = busy,
            onDismiss = { showDocRefDialog = false },
            onAttach = { docId, scope, label ->
                vm.attachDocumentRef(activeChannel, docId, scope, label)
                showDocRefDialog = false
            },
        )
    }

    if (showLocationViewerPicker && activeChannel != null) {
        SelectLocationViewersDialog(
            peerUids = activeChannel.memberAccountIds.filter { it != target.accountId },
            displayNames = displayNames,
            busy = busy,
            onDismiss = { showLocationViewerPicker = false },
            onConfirm = { chosen ->
                showLocationViewerPicker = false
                vm.shareLocation(activeChannel, chosen)
            },
        )
    }

    if (showMembersDialog && activeChannel != null) {
        ChannelMembersDialog(
            channel = activeChannel,
            knownPeerUids = knownPeerUids.filter { it !in activeChannel.memberAccountIds },
            displayNames = displayNames,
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
        if (preview.mimeType.equals("application/pdf", ignoreCase = true) && preview.bytes.isNotEmpty()) {
            PdfViewerDialog(
                pdf = com.glueck.app.features.g3_tracking_chat.viewmodel.OpenedPdfPreview(
                    title = preview.title,
                    documentId = preview.documentId,
                    revision = 1L,
                    pdfBytes = preview.bytes,
                ),
                onClose = vm::closeMediaPreview,
            )
        } else {
        AlertDialog(
            onDismissRequest = vm::closeMediaPreview,
            containerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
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
                                setVideoURI(AndroidUri.fromFile(File(videoPath)))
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
}

@Composable
private fun ChannelListView(
    channelsState: UiState<List<LiveChannelSummary>>,
    pendingInvites: List<LiveChannelInvite>,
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
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.2f
    val surfaceColor = MaterialTheme.colorScheme.surface
    val ctaSurface = GlueckTheme.colors.saveCtaSurface
    val ctaInk = GlueckTheme.colors.onSaveCta
    val accentFg = if (isDark) Color(0xFF75E0A7) else Color(0xFF067647)
    val inviteCardBg = if (isDark) Color(0xFF15292A) else Color(0xFFEAF8F5)
    val inviteCardBorder = if (isDark) Color(0xFF006B6D).copy(alpha = 0.45f) else Color(0xFFAEE8DE)

    Column(
        Modifier
            .fillMaxSize()
            .glueckPageBackground(showBottomGlow = true)
            .statusBarsPadding()
            .padding(top = 11.dp),
    ) {
        // Floating header — single clear bottom CTA (no duplicate "+ Tạo" button in header)
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp).heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            GlueckCircleIconButton(
                iconRes = R.drawable.ic_chevron_left,
                contentDescription = stringResource(R.string.nav_back),
                sizeDp = 48.dp,
                bordered = false,
                onClick = back,
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.g3_chat_list_title),
                    modifier = Modifier.semantics { heading() },
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.5).sp,
                    ),
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(R.string.g3_chat_list_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        // Rounded floating search bar on Loopra neutral surface
        Surface(
            color = surfaceColor,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Search,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
                Box(Modifier.weight(1f)) {
                    if (channelSearch.isEmpty()) {
                        Text(
                            text = stringResource(R.string.g3_chat_search_channels_hint),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    BasicTextField(
                        value = channelSearch,
                        onValueChange = { channelSearch = it },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))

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
                        .clip(CircleShape)
                        .clickable(role = Role.Button) { filter = typeOpt },
                    contentAlignment = Alignment.Center,
                ) {
                    Surface(
                        shape = CircleShape,
                        color = if (selected) ctaSurface else surfaceColor,
                        border = if (selected) null else BorderStroke(
                            1.dp,
                            if (isDark) Color(0xFF2E2E32) else Color(0xFFEAECF0),
                        ),
                    ) {
                        Text(
                            text = stringResource(labelRes),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = if (selected) ctaInk else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                        )
                    }
                }
            }
        }

        errorMsg?.let {
            Text(
                text = stringResource(it),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
        }

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (pendingInvites.isNotEmpty()) {
                items(pendingInvites, key = { "inv-${it.channelId}" }) { inv ->
                    Surface(
                        color = inviteCardBg,
                        shape = RoundedCornerShape(22.dp),
                        border = BorderStroke(1.dp, inviteCardBorder),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            GlueckStatusBadge(
                                text = stringResource(R.string.g3_chat_invite_pending),
                                tone = GlueckBadgeTone.Teal,
                            )
                            Text(
                                text = inv.channelTitle,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            G3Note(stringResource(R.string.g3_chat_invite_hint))
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(
                                    onClick = { onRespondInvite(inv.channelId, true) },
                                    enabled = !busy,
                                    shape = RoundedCornerShape(999.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = ctaSurface, contentColor = ctaInk),
                                    modifier = Modifier.weight(1f).height(48.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.g3_chat_accept),
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                        maxLines = 1,
                                    )
                                }
                                Surface(
                                    onClick = { if (!busy) onRespondInvite(inv.channelId, false) },
                                    shape = CircleShape,
                                    color = surfaceColor,
                                    border = BorderStroke(1.dp, if (isDark) Color(0xFF2E2E32) else Color(0xFFEAECF0)),
                                    modifier = Modifier.weight(1f).height(48.dp).semantics { role = Role.Button },
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = stringResource(R.string.g3_chat_decline),
                                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                        )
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
                        ChannelEmptyStateCard(isDark = isDark)
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            filtered.forEach { ch ->
                                ChannelListCard(
                                    channel = ch,
                                    isDark = isDark,
                                    accentFg = accentFg,
                                    onClick = { onOpenChannel(ch.channelId) },
                                )
                            }
                        }
                    }
                }
            }
        }

        // Single primary pill CTA matching S06 "Xuất PDF" (Obsidian Light / Deep Teal Dark)
        Box(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 30.dp),
        ) {
            Button(
                onClick = onCreateClick,
                enabled = !busy,
                shape = RoundedCornerShape(999.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = ctaSurface,
                    contentColor = ctaInk,
                    disabledContainerColor = ctaSurface.copy(alpha = 0.5f),
                    disabledContentColor = ctaInk.copy(alpha = 0.7f),
                ),
                modifier = Modifier.fillMaxWidth().height(54.dp),
            ) {
                Text(
                    text = stringResource(R.string.g3_chat_create_channel),
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.30).sp,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun ChannelEmptyStateCard(isDark: Boolean) {
    val iconBg = if (isDark) Color(0xFF182D2F) else Color(0xFFEAF8F5)
    val iconTint = if (isDark) Color(0xFF8BE2E3) else Color(0xFF006B6D)
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth().padding(top = 24.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier.size(56.dp).clip(CircleShape).background(iconBg),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Outlined.ChatBubbleOutline,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(26.dp),
                )
            }
            Text(
                text = stringResource(R.string.g3_chat_empty_channels),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            Text(
                text = stringResource(R.string.g3_chat_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun ChannelListCard(
    channel: LiveChannelSummary,
    isDark: Boolean,
    accentFg: Color,
    onClick: () -> Unit,
) {
    val (tone, icon, avatarBg, avatarTint) = when (channel.type) {
        ChannelType.FAMILY -> listOf(
            GlueckBadgeTone.Success,
            Icons.Outlined.Groups,
            if (isDark) Color(0xFF1B332A) else Color(0xFFECFDF3),
            if (isDark) Color(0xFF75E0A7) else Color(0xFF067647),
        )
        ChannelType.DIRECT_1ON1 -> listOf(
            GlueckBadgeTone.Info,
            Icons.Outlined.Person,
            if (isDark) Color(0xFF19283D) else Color(0xFFEFF8FF),
            if (isDark) Color(0xFF84CAFF) else Color(0xFF175CD3),
        )
        ChannelType.CARE_ENGAGEMENT -> listOf(
            GlueckBadgeTone.Warning,
            Icons.Outlined.MedicalServices,
            if (isDark) Color(0xFF3B2C1B) else Color(0xFFFFF7E6),
            if (isDark) Color(0xFFFDB022) else Color(0xFFB54708),
        )
    }
    Surface(
        onClick = onClick,
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(22.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier.size(46.dp).clip(CircleShape).background(avatarBg as Color),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon as ImageVector,
                    contentDescription = null,
                    tint = avatarTint as Color,
                    modifier = Modifier.size(22.dp),
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = channel.title,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    GlueckStatusBadge(
                        text = channelTypeLabel(channel.type),
                        tone = tone as GlueckBadgeTone,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        textStyle = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = channel.lastMessagePreview ?: stringResource(R.string.g3_chat_no_messages_yet),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = if (channel.unreadCount > 0) {
                            stringResource(R.string.g3_chat_unread_count, channel.unreadCount)
                        } else {
                            stringResource(R.string.g3_chat_read_all)
                        },
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = if (channel.unreadCount > 0) accentFg else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun ChatRoomView(
    channel: LiveChannelSummary,
    currentUid: String,
    displayNames: Map<String, String>,
    messagesState: UiState<List<LiveChatMessage>>,
    loadedLimit: Long,
    readCursors: Map<String, Long>,
    replyTarget: LiveChatMessage?,
    searchQuery: String,
    searchResults: List<LiveChatMessage>,
    locationStates: Map<String, LocationShareCardRef?>,
    stagedMedia: ChatMediaDraft?,
    voiceIsRecording: Boolean,
    voicePlayingId: String?,
    busy: Boolean,
    errorMsg: Int?,
    onBackToList: () -> Unit,
    onLoadMore: () -> Unit,
    onSearchChanged: (String) -> Unit,
    onReply: (LiveChatMessage?) -> Unit,
    onSendText: (String) -> Unit,
    onPickMedia: (AndroidUri) -> Unit,
    onStartVoice: () -> Unit,
    onStopVoice: () -> Unit,
    onPreviewStagedVoice: () -> Unit,
    onDiscardStaged: () -> Unit,
    onSendStaged: (String) -> Unit,
    onRetryOutbox: (String) -> Unit,
    onOpenMedia: (LiveChatMessage) -> Unit,
    onOpenDocumentRef: (LiveChatMessage) -> Unit,
    onStopAudio: () -> Unit,
    onShareLocation: () -> Unit,
    onLocationDenied: () -> Unit,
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
    val locationPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { results ->
        if (results.values.any { it }) onShareLocation() else onLocationDenied()
    }
    val requestShareLocation: () -> Unit = {
        val hasFine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (hasFine || hasCoarse) {
            onShareLocation()
        } else {
            locationPermLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
        }
    }

    val listState = rememberLazyListState()
    val peerUids = channel.memberAccountIds.filter { it != currentUid }

    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.2f
    val iconTint = if (isDark) Color(0xFFD4D4D8) else Color(0xFF344054)
    val subtitleColor = if (isDark) Color(0xFF75E0A7) else Color(0xFF067647)
    val dayPillBg = if (isDark) Color(0xFF2C2C2F) else Color(0xFFEAECF0)
    val dayPillText = if (isDark) Color(0xFFB4B4BB) else Color(0xFF475467)
    val innerIconBg = if (isDark) Color(0xFF28282B) else Color(0xFFF2F4F7)
    val voiceRecordCd = stringResource(R.string.g3_chat_voice_record)
    val sendCd = stringResource(R.string.g3_send)
    val attachCd = stringResource(R.string.g3_chat_attach)
    val searchCd = stringResource(R.string.g3_chat_search)
    val callCd = stringResource(R.string.g3_chat_call_short)

    val successMessages = (messagesState as? UiState.Success)?.data
    val displayList = if (successMessages != null) {
        if (searchQuery.isNotBlank()) searchResults else successMessages
    } else {
        emptyList()
    }
    val dayGroups = remember(displayList) {
        displayList.groupBy { localDayKey(it.sentAtEpochMillis) }
    }
    val byId = remember(successMessages) { successMessages.orEmpty().associateBy { it.messageId } }
    val showLoadOlder = successMessages != null && successMessages.size >= loadedLimit && searchQuery.isBlank()

    LaunchedEffect(channel.channelId, displayList.size) {
        if (displayList.isNotEmpty()) {
            listState.scrollToItem(displayList.lastIndex + dayGroups.size + if (showLoadOlder) 1 else 0)
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .glueckPageBackground(showBottomGlow = true)
            .statusBarsPadding()
            .padding(top = 11.dp)
            .imePadding(),
    ) {
        // Floating Header matching ChatScreen.kt / Figma 2062:2413 & 2062:2596
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(48.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GlueckCircleIconButton(
                iconRes = R.drawable.ic_chevron_left,
                contentDescription = stringResource(R.string.nav_back),
                sizeDp = 48.dp,
                bordered = false,
                onClick = onBackToList,
            )
            Spacer(Modifier.width(10.dp))
            Row(
                Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .clickable(onClick = onOpenMembers),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ChannelAvatarCluster(channel = channel, isDark = isDark)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = channel.title,
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = (-0.33).sp,
                            ),
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (channel.muted) {
                            Icon(
                                imageVector = Icons.Outlined.NotificationsOff,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                    Text(
                        text = "${channelTypeLabel(channel.type)} · ${channel.memberAccountIds.size}/6",
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, letterSpacing = (-0.3).sp),
                        color = if (channel.muted) MaterialTheme.colorScheme.onSurfaceVariant else subtitleColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.width(6.dp))
            Surface(
                onClick = { showSearch = !showSearch },
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.size(48.dp).semantics { role = Role.Button },
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Outlined.Search,
                        contentDescription = searchCd,
                        tint = iconTint,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Spacer(Modifier.width(6.dp))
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
                            contentDescription = callCd,
                            tint = iconTint,
                            modifier = Modifier.size(20.dp),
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

        pendingCallMedia?.let { media ->
            AlertDialog(
                onDismissRequest = { pendingCallMedia = null },
                containerColor = MaterialTheme.colorScheme.surface,
                titleContentColor = MaterialTheme.colorScheme.onSurface,
                textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                title = { Text(stringResource(if (media == CallMediaType.VIDEO) R.string.g3_video_call else R.string.g3_voice_call)) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        peerUids.forEach { uid ->
                            val fallbackLabel = stringResource(R.string.g3_chat_member_fallback, uid.take(6))
                            GlueckButton(
                                text = displayNames[uid]?.takeIf { it.isNotBlank() } ?: fallbackLabel,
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
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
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
            Text(
                text = stringResource(it),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(top = 12.dp, bottom = 12.dp),
        ) {
            if (showLoadOlder) {
                item(key = "load-older") {
                    TextButton(onClick = onLoadMore, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.g3_chat_load_older))
                    }
                }
            }
            if (messagesState !is UiState.Success) {
                item(key = "state-host") {
                    UiStateHost(messagesState, onLoadMore) { }
                }
            } else if (displayList.isEmpty()) {
                item(key = "empty-messages") {
                    Box(Modifier.fillMaxWidth().padding(top = 24.dp), contentAlignment = Alignment.Center) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .height(30.dp)
                                .clip(CircleShape)
                                .background(dayPillBg)
                                .padding(horizontal = 14.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.g3_chat_no_messages_yet),
                                color = dayPillText,
                                style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                            )
                        }
                    }
                }
            } else {
                dayGroups.forEach { (dayKey, dayMessages) ->
                    item(key = "day-$dayKey") {
                        val todayKey = localDayKey(System.currentTimeMillis())
                        val sampleTs = dayMessages.first().sentAtEpochMillis
                        val label = if (dayKey == todayKey) {
                            stringResource(R.string.g3_chat_today)
                        } else {
                            remember(dayKey, sampleTs) {
                                SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(Date(sampleTs))
                            }
                        }
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .height(28.dp)
                                    .clip(CircleShape)
                                    .background(dayPillBg)
                                    .padding(horizontal = 14.dp),
                            ) {
                                Text(
                                    text = label,
                                    color = dayPillText,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        letterSpacing = (-0.3).sp,
                                    ),
                                )
                            }
                        }
                    }
                    items(dayMessages, key = { it.clientMessageId }) { msg ->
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
                            onOpenDocumentRef = { onOpenDocumentRef(msg) },
                            onStopAudio = onStopAudio,
                            onOpenLocation = { msg.locationShareId?.let(onOpenLocation) },
                        )
                    }
                }
            }
        }

        // Floating quick-action suggestion pills + pill composer matching ChatScreen.kt / Figma 2062:2413 & 2062:2596
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            replyTarget?.let { rep ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, if (isDark) Color(0xFF2E2E32) else Color(0xFFEAECF0)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        Modifier.padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.g3_chat_replying_to, rep.text ?: messageTypeLabel(rep.type)),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .clickable { onReply(null) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(18.dp), tint = iconTint)
                        }
                    }
                }
            }

            stagedMedia?.let { staged ->
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, if (isDark) Color(0xFF2E2E32) else Color(0xFFEAECF0)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            "${messageTypeLabel(staged.type)} · ${(staged.sizeBytes / 1024)} KB${staged.durationMs?.let { " · ${it / 1000}s" }.orEmpty()}",
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (staged.type == LiveChatMessageType.VOICE) {
                            TextButton(onClick = onPreviewStagedVoice) { Text(stringResource(R.string.g3_chat_play)) }
                        }
                        TextButton(onClick = onDiscardStaged) { Text(stringResource(R.string.g3_chat_cancel)) }
                        Button(
                            onClick = { onSendStaged(draft); draft = "" },
                            enabled = !busy,
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = GlueckTheme.colors.saveCtaSurface,
                                contentColor = GlueckTheme.colors.onSaveCta,
                            ),
                        ) {
                            Text(stringResource(R.string.g3_send))
                        }
                    }
                }
            }

            val sendFileLabel = stringResource(R.string.g3_suggestion_send_file)
            val shareLocationLabel = stringResource(R.string.g3_suggestion_share_location)
            val pickMediaLabel = stringResource(R.string.g3_chat_pick_media)
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LiveSuggestionChip(sendFileLabel, Icons.Rounded.NorthEast, onOpenDocRef)
                LiveSuggestionChip(shareLocationLabel, Icons.Rounded.LocationOn, requestShareLocation)
                LiveSuggestionChip(pickMediaLabel, Icons.Rounded.Image) {
                    mediaPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                }
            }

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    modifier = Modifier.weight(1f).heightIn(min = 54.dp),
                    shape = RoundedCornerShape(27.dp),
                    color = MaterialTheme.colorScheme.surface,
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 18.dp, end = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier.weight(1f).padding(vertical = 14.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            if (draft.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.g3_chat_composer_hint),
                                    color = Color(0xFF8C8C96),
                                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            BasicTextField(
                                value = draft,
                                onValueChange = { draft = it },
                                maxLines = 4,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                    fontSize = 15.sp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                ),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        // Inline Mic icon button (48dp touch target, circular ripple, NO text "Mic")
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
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
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(if (voiceIsRecording) MaterialTheme.colorScheme.errorContainer else Color.Transparent),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = if (voiceIsRecording) Icons.Rounded.Stop else Icons.Outlined.Mic,
                                    contentDescription = null,
                                    tint = if (voiceIsRecording) MaterialTheme.colorScheme.error else iconTint,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                        // Inline Attach "+" icon button (48dp touch target, circular ripple)
                        Box {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .semantics { contentDescription = attachCd; role = Role.Button }
                                    .clickable { showAttachMenu = true },
                                contentAlignment = Alignment.Center,
                            ) {
                                Box(
                                    modifier = Modifier.size(38.dp).clip(CircleShape).background(innerIconBg),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Add,
                                        contentDescription = null,
                                        tint = iconTint,
                                        modifier = Modifier.size(19.dp),
                                    )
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
                                    text = { Text(stringResource(R.string.g3_suggestion_share_location)) },
                                    onClick = { showAttachMenu = false; requestShareLocation() },
                                )
                            }
                        }
                    }
                }
                // Circular 54dp Send "↑" button matching ChatScreen.kt (Obsidian Light / Deep Teal Dark)
                Surface(
                    onClick = {
                        if (draft.isNotBlank() && !busy) {
                            onSendText(draft)
                            draft = ""
                        }
                    },
                    shape = CircleShape,
                    color = GlueckTheme.colors.saveCtaSurface,
                    modifier = Modifier
                        .size(54.dp)
                        .clip(CircleShape)
                        .semantics { contentDescription = sendCd; role = Role.Button },
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.ArrowUpward,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ChannelAvatarCluster(channel: LiveChannelSummary, isDark: Boolean) {
    val count = channel.memberAccountIds.size.coerceIn(1, 3)
    val palette = listOf(
        if (isDark) Color(0xFF1B332A) to Color(0xFF75E0A7) else Color(0xFFECFDF3) to Color(0xFF067647),
        if (isDark) Color(0xFF19283D) to Color(0xFF84CAFF) else Color(0xFFEFF8FF) to Color(0xFF175CD3),
        if (isDark) Color(0xFF3B2C1B) to Color(0xFFFDB022) else Color(0xFFFFF7E6) to Color(0xFFB54708),
    )
    val headerIcon = when (channel.type) {
        ChannelType.FAMILY -> Icons.Outlined.Groups
        ChannelType.DIRECT_1ON1 -> Icons.Outlined.Person
        ChannelType.CARE_ENGAGEMENT -> Icons.Outlined.MedicalServices
    }
    if (count == 1) {
        val (bg, fg) = when (channel.type) {
            ChannelType.FAMILY -> palette[0]
            ChannelType.DIRECT_1ON1 -> palette[1]
            ChannelType.CARE_ENGAGEMENT -> palette[2]
        }
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(bg)
                .border(2.dp, MaterialTheme.colorScheme.background, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(imageVector = headerIcon, contentDescription = null, tint = fg, modifier = Modifier.size(18.dp))
        }
    } else {
        val widthDp = (36 + (count - 1) * 20).dp
        Box(Modifier.width(widthDp).height(36.dp)) {
            channel.memberAccountIds.take(count).forEachIndexed { index, _ ->
                val (bg, fg) = palette[index % palette.size]
                Box(
                    modifier = Modifier
                        .offset(x = (index * 20).dp)
                        .zIndex(index.toFloat())
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(bg)
                        .border(2.dp, MaterialTheme.colorScheme.background, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Person,
                        contentDescription = null,
                        tint = fg,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun LiveSuggestionChip(label: String, icon: ImageVector, onClick: () -> Unit) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.2f
    val borderColor = if (isDark) Color(0xFF2E2E32) else Color(0xFFEAECF0)
    val inkColor = if (isDark) Color(0xFFD4D4D8) else Color(0xFF344054)
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier.heightIn(min = 38.dp),
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(icon, null, tint = inkColor, modifier = Modifier.size(14.dp))
            Text(
                text = label,
                color = inkColor,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.3).sp,
                ),
                maxLines = 1,
            )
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
    onOpenDocumentRef: () -> Unit,
    onStopAudio: () -> Unit,
    onOpenLocation: () -> Unit,
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.2f
    val isFailed = message.deliveryStatus == OutboxDeliveryStatus.FAILED
    val bubbleBg = when {
        isFailed -> if (isDark) CreamTintDark else CreamTintLight
        outgoing -> if (isDark) Color(0xFFF5F5F7) else Color(0xFF101828)
        else -> if (isDark) Color(0xFF1C1C1F) else MaterialTheme.colorScheme.surface
    }
    val bubbleInk = when {
        isFailed -> MaterialTheme.colorScheme.onSurface
        outgoing -> if (isDark) Color(0xFF111112) else Color.White
        else -> MaterialTheme.colorScheme.onSurface
    }
    val metaInk = when {
        isFailed -> Amber700
        outgoing -> if (isDark) Color(0xFF475467) else Color.White.copy(alpha = 0.72f)
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val quoteBg = when {
        outgoing -> if (isDark) Color(0xFFE4E4E7) else Color.White.copy(alpha = 0.14f)
        else -> if (isDark) Color(0xFF28282B) else Color(0xFFF2F4F7)
    }
    val quoteInk = when {
        outgoing -> if (isDark) Color(0xFF344054) else Color.White.copy(alpha = 0.86f)
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val bubbleShape = if (outgoing) {
        RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 6.dp)
    } else {
        RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 6.dp, bottomEnd = 20.dp)
    }
    val timeText = remember(message.sentAtEpochMillis) {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(message.sentAtEpochMillis))
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = if (outgoing) Arrangement.End else Arrangement.Start,
    ) {
        if (!outgoing) {
            Box(
                modifier = Modifier
                    .padding(end = 8.dp)
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(if (isDark) Color(0xFF1B332A) else Color(0xFFECFDF3)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Outlined.Person,
                    contentDescription = null,
                    tint = if (isDark) Color(0xFF75E0A7) else Color(0xFF067647),
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        Surface(
            color = bubbleBg,
            shape = bubbleShape,
            modifier = Modifier
                .widthIn(min = 68.dp, max = 276.dp)
                .clip(bubbleShape)
                .clickable { onReply() },
        ) {
            Column(
                Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                quotedMessage?.let { quoted ->
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(quoteBg)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = quoted.text?.takeIf { it.isNotBlank() } ?: messageTypeLabel(quoted.type),
                            style = MaterialTheme.typography.labelSmall,
                            color = quoteInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                when (message.type) {
                    LiveChatMessageType.MEDIA_IMAGE, LiveChatMessageType.MEDIA_VIDEO -> {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(
                                imageVector = if (message.type == LiveChatMessageType.MEDIA_IMAGE) Icons.Rounded.Image else Icons.Outlined.Videocam,
                                contentDescription = null,
                                tint = bubbleInk,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = messageTypeLabel(message.type),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = bubbleInk,
                            )
                        }
                        Surface(
                            onClick = onOpenMedia,
                            shape = CircleShape,
                            color = quoteBg,
                        ) {
                            Text(
                                text = stringResource(R.string.g3_chat_open_media),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = bubbleInk,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                    }
                    LiveChatMessageType.VOICE -> {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Surface(
                                onClick = { if (voicePlaying) onStopAudio() else onOpenMedia() },
                                shape = CircleShape,
                                color = quoteBg,
                                modifier = Modifier.size(34.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (voicePlaying) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                                        contentDescription = null,
                                        tint = bubbleInk,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                            Text(
                                text = stringResource(R.string.g3_chat_voice_label, (message.mediaDurationMs ?: 0L) / 1000L),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = bubbleInk,
                            )
                        }
                    }
                    LiveChatMessageType.LOCATION_CARD -> {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Rounded.LocationOn, contentDescription = null, tint = bubbleInk, modifier = Modifier.size(18.dp))
                            Text(
                                text = stringResource(if (locationRef != null) R.string.g3_chat_loc_active else R.string.g3_chat_loc_hidden),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = bubbleInk,
                            )
                        }
                        if (locationRef != null) {
                            Surface(
                                onClick = onOpenLocation,
                                shape = CircleShape,
                                color = quoteBg,
                            ) {
                                Text(
                                    text = stringResource(R.string.g3_chat_open_map),
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = bubbleInk,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                )
                            }
                        }
                    }
                    LiveChatMessageType.CALL_CARD -> {
                        val kindText = stringResource(
                            if (message.callMediaType == CallMediaType.VIDEO) R.string.g3_video_call_card else R.string.g3_voice_call_card,
                        )
                        val outcomeText = callOutcomeLabel(message.callEndReason, message.callStatus)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(
                                imageVector = if (message.callMediaType == CallMediaType.VIDEO) Icons.Outlined.Videocam else Icons.Outlined.Call,
                                contentDescription = null,
                                tint = bubbleInk,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = "$kindText · $outcomeText",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = bubbleInk,
                            )
                        }
                    }
                    LiveChatMessageType.DOCUMENT_REF, LiveChatMessageType.TASK_REF -> {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Rounded.Description, contentDescription = null, tint = bubbleInk, modifier = Modifier.size(18.dp))
                            Text(
                                text = message.text?.takeIf { it.isNotBlank() } ?: message.sourceId.orEmpty(),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = bubbleInk,
                            )
                        }
                        if (message.type == LiveChatMessageType.DOCUMENT_REF && !message.sourceId.isNullOrBlank()) {
                            Surface(
                                onClick = onOpenDocumentRef,
                                shape = CircleShape,
                                color = quoteBg,
                            ) {
                                Text(
                                    text = stringResource(R.string.g3_chat_doc_open),
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = bubbleInk,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                )
                            }
                        }
                    }
                    LiveChatMessageType.TEXT -> Unit
                }
                if (message.type != LiveChatMessageType.DOCUMENT_REF && message.type != LiveChatMessageType.TASK_REF) {
                    message.text?.takeIf { it.isNotBlank() }?.let {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontSize = 14.sp,
                                lineHeight = 20.sp,
                                letterSpacing = (-0.25).sp,
                            ),
                            color = bubbleInk,
                        )
                    }
                }
                val statusText = when (message.deliveryStatus) {
                    OutboxDeliveryStatus.QUEUED -> stringResource(R.string.g3_chat_status_queued)
                    OutboxDeliveryStatus.UPLOADING -> stringResource(R.string.g3_chat_status_uploading)
                    OutboxDeliveryStatus.FAILED -> stringResource(R.string.g3_chat_status_failed)
                    OutboxDeliveryStatus.SENT -> if (outgoing && readCount > 0) stringResource(R.string.g3_chat_read_by, readCount) else timeText
                }
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, fontWeight = FontWeight.Medium),
                    color = metaInk,
                )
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
        LiveChatMessageType.CALL_CARD -> R.string.g3_voice_call_card
        LiveChatMessageType.DOCUMENT_REF, LiveChatMessageType.TASK_REF -> R.string.g3_chat_attach_doc_ref
        LiveChatMessageType.TEXT -> R.string.g3_message
    },
)

@Composable
private fun callOutcomeLabel(reason: CallEndReason?, status: CallStatus?): String = stringResource(
    when (reason) {
        CallEndReason.COMPLETED -> R.string.g3_call_status_completed
        CallEndReason.MISSED -> R.string.g3_call_status_missed
        CallEndReason.REJECTED -> R.string.g3_call_status_rejected
        CallEndReason.BUSY -> R.string.g3_call_status_busy
        CallEndReason.CANCELLED -> R.string.g3_call_status_cancelled
        CallEndReason.PERMISSION_REVOKED -> R.string.g3_call_status_revoked
        CallEndReason.FAILED -> R.string.g3_call_status_failed
        null -> if (status == CallStatus.IN_CALL) R.string.g3_call_status_active else R.string.g3_call_status_ringing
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
    knownPeerUids: List<String>,
    displayNames: Map<String, String>,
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
        containerColor = MaterialTheme.colorScheme.surface,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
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
                if (knownPeerUids.isNotEmpty()) {
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        knownPeerUids.forEach { uid ->
                            val selected = inviteCsv.split(",", " ").map { it.trim() }.contains(uid)
                            val fallbackLabel = stringResource(R.string.g3_chat_member_fallback, uid.take(6))
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    val items = inviteCsv.split(",", " ").map { it.trim() }.filter { it.isNotEmpty() }.toMutableList()
                                    if (uid in items) items.remove(uid) else items.add(uid)
                                    inviteCsv = items.joinToString(", ")
                                },
                                label = { Text(displayNames[uid]?.takeIf { it.isNotBlank() } ?: fallbackLabel) },
                            )
                        }
                    }
                }
                GlueckTextField(inviteCsv, { inviteCsv = it }, stringResource(R.string.g3_chat_invite_uids))
            }
        },
        confirmButton = {
            GlueckButton(
                stringResource(R.string.g3_chat_create_confirm),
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
    documents: List<com.glueck.app.core.contracts.MedicalDocument>,
    busy: Boolean,
    onDismiss: () -> Unit,
    onAttach: (String, CareScope, String) -> Unit,
) {
    var docId by rememberSaveable { mutableStateOf("") }
    var label by rememberSaveable { mutableStateOf("") }
    var scope by rememberSaveable { mutableStateOf(CareScope.MEDICATION) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        title = { Text(stringResource(R.string.g3_chat_attach_doc_ref)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (documents.isEmpty()) {
                    G3Note(stringResource(R.string.g3_chat_pick_doc_empty))
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 180.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        documents.take(8).forEach { doc ->
                            val selected = docId == doc.documentId
                            Surface(
                                onClick = {
                                    docId = doc.documentId
                                    label = doc.title
                                    scope = doc.scope
                                },
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(Icons.Rounded.Description, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(doc.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("${doc.type.name} · ${doc.scope.name}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                                    }
                                }
                            }
                        }
                    }
                }
                G3Note(stringResource(R.string.g3_chat_pick_doc_manual))
                GlueckTextField(docId, { docId = it }, stringResource(R.string.g3_chat_doc_id))
                GlueckTextField(label, { label = it }, stringResource(R.string.g3_chat_doc_label))
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        CareScope.MEDICATION to R.string.g3_scope_medications,
                        CareScope.VISITS_REPORTS to R.string.g3_visit,
                        CareScope.HEALTH_TRACKING to R.string.g3_scope_health_logs,
                        CareScope.VACCINATION to R.string.g3_scope_vaccination,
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
private fun SelectLocationViewersDialog(
    peerUids: List<String>,
    displayNames: Map<String, String>,
    busy: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (Set<String>) -> Unit,
) {
    val maxViewers = com.glueck.app.features.g3_tracking_chat.viewmodel.MAX_C24_VIEWERS
    var selected by rememberSaveable { mutableStateOf(peerUids.take(maxViewers)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        title = { Text(stringResource(R.string.g3_chat_select_viewers_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                G3Note(stringResource(R.string.g3_chat_select_viewers_hint))
                peerUids.forEach { uid ->
                    val checked = uid in selected
                    val fallbackLabel = stringResource(R.string.g3_chat_member_fallback, uid.take(6))
                    FilterChip(
                        selected = checked,
                        onClick = {
                            selected = when {
                                checked -> selected - uid
                                selected.size < maxViewers -> selected + uid
                                else -> selected
                            }
                        },
                        label = { Text(displayNames[uid]?.takeIf { it.isNotBlank() } ?: fallbackLabel) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
        confirmButton = {
            GlueckButton(
                stringResource(R.string.g3_share),
                { onConfirm(selected.toSet()) },
                enabled = selected.isNotEmpty() && selected.size <= maxViewers && !busy,
            )
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) } },
    )
}

@Composable
private fun ChannelMembersDialog(
    channel: LiveChannelSummary,
    knownPeerUids: List<String>,
    displayNames: Map<String, String>,
    busy: Boolean,
    onDismiss: () -> Unit,
    onInvite: (String) -> Unit,
    onToggleMute: () -> Unit,
    onLeave: () -> Unit,
) {
    var inviteUid by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        title = { Text("${channel.title} (${channel.memberAccountIds.size}/6)") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                channel.memberAccountIds.forEach { uid ->
                    val fallbackLabel = stringResource(R.string.g3_chat_member_fallback, uid.take(6))
                    Text("• ${displayNames[uid]?.takeIf { it.isNotBlank() } ?: fallbackLabel}", style = MaterialTheme.typography.bodySmall)
                }
                if (channel.type != ChannelType.DIRECT_1ON1 && channel.memberAccountIds.size < 6) {
                    if (knownPeerUids.isNotEmpty()) {
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            knownPeerUids.forEach { uid ->
                                val fallbackLabel = stringResource(R.string.g3_chat_member_fallback, uid.take(6))
                                FilterChip(
                                    selected = inviteUid == uid,
                                    onClick = { inviteUid = uid },
                                    label = { Text(displayNames[uid]?.takeIf { it.isNotBlank() } ?: fallbackLabel) },
                                )
                            }
                        }
                    }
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

internal fun localDayKey(epochMillis: Long): Int {
    val cal = Calendar.getInstance()
    cal.timeInMillis = epochMillis
    return cal.get(Calendar.YEAR) * 1000 + cal.get(Calendar.DAY_OF_YEAR)
}
