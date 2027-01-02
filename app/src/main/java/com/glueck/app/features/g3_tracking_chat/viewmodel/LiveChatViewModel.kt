package com.glueck.app.features.g3_tracking_chat.viewmodel

import android.annotation.SuppressLint
import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.Settings
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.glueck.app.R
import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.contracts.AccessChecker
import com.glueck.app.core.contracts.CallContextRef
import com.glueck.app.core.contracts.CallLauncher
import com.glueck.app.core.contracts.CallMediaType
import com.glueck.app.core.contracts.CallSessionSummary
import com.glueck.app.core.contracts.CallStatus
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.CreateCallRequest
import com.glueck.app.core.contracts.CreateLocationShareRequest
import com.glueck.app.core.contracts.CurrentLocationProvider
import com.glueck.app.core.contracts.LocationShareCardRef
import com.glueck.app.core.contracts.LocationShareContract
import com.glueck.app.core.contracts.LocationShareMode
import com.glueck.app.core.contracts.LocationShareStatus
import com.glueck.app.core.contracts.LocationShareTtl
import com.glueck.app.core.contracts.SourceType
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g3_tracking_chat.data.CHAT_MAX_IMAGE_BYTES
import com.glueck.app.features.g3_tracking_chat.data.CHAT_MAX_VIDEO_BYTES
import com.glueck.app.features.g3_tracking_chat.data.CHAT_MAX_VIDEO_DURATION_MS
import com.glueck.app.features.g3_tracking_chat.data.ChannelMembershipRole
import com.glueck.app.features.g3_tracking_chat.data.ChannelType
import com.glueck.app.features.g3_tracking_chat.data.ChatAudioController
import com.glueck.app.features.g3_tracking_chat.data.ChatMediaDraft
import com.glueck.app.features.g3_tracking_chat.data.ChatRecipientMissingScopeException
import com.glueck.app.features.g3_tracking_chat.data.LiveChannelInvite
import com.glueck.app.features.g3_tracking_chat.data.LiveChannelSummary
import com.glueck.app.features.g3_tracking_chat.data.LiveChatMessage
import com.glueck.app.features.g3_tracking_chat.data.LiveChatMessageType
import com.glueck.app.features.g3_tracking_chat.data.LiveChatRepository
import com.glueck.app.features.g3_tracking_chat.data.VoiceRecordingState
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class MediaPreviewState(
    val documentId: String,
    val title: String,
    val mimeType: String,
    val bytes: ByteArray,
    val tempFilePath: String? = null,
) {
    override fun equals(other: Any?): Boolean =
        this === other || (other is MediaPreviewState && documentId == other.documentId && tempFilePath == other.tempFilePath && bytes.contentEquals(other.bytes))
    override fun hashCode(): Int = 31 * documentId.hashCode() + bytes.contentHashCode()
}

@HiltViewModel
class LiveChatViewModel @Inject internal constructor(
    @param:ApplicationContext private val context: Context,
    private val auth: AuthRepository,
    private val access: AccessChecker,
    private val repository: LiveChatRepository,
    private val calls: CallLauncher,
    private val locations: LocationShareContract,
    private val currentLocation: CurrentLocationProvider,
    private val audio: ChatAudioController,
) : ViewModel() {

    private val _channels = MutableStateFlow<UiState<List<LiveChannelSummary>>>(UiState.Loading)
    internal val channels: StateFlow<UiState<List<LiveChannelSummary>>> = _channels.asStateFlow()

    private val _pendingInvites = MutableStateFlow<List<LiveChannelInvite>>(emptyList())
    internal val pendingInvites: StateFlow<List<LiveChannelInvite>> = _pendingInvites.asStateFlow()

    private val _activeChannelId = MutableStateFlow<String?>(null)
    internal val activeChannelId: StateFlow<String?> = _activeChannelId.asStateFlow()

    private val _messages = MutableStateFlow<UiState<List<LiveChatMessage>>>(UiState.Loading)
    internal val messages: StateFlow<UiState<List<LiveChatMessage>>> = _messages.asStateFlow()

    private val _readCursors = MutableStateFlow<Map<String, Long>>(emptyMap())
    internal val readCursors: StateFlow<Map<String, Long>> = _readCursors.asStateFlow()

    private val _replyTarget = MutableStateFlow<LiveChatMessage?>(null)
    internal val replyTarget: StateFlow<LiveChatMessage?> = _replyTarget.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    internal val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _searchResults = MutableStateFlow<List<LiveChatMessage>>(emptyList())
    internal val searchResults: StateFlow<List<LiveChatMessage>> = _searchResults.asStateFlow()

    private val _busy = MutableStateFlow(false)
    internal val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _errorMessage = MutableStateFlow<Int?>(null)
    internal val errorMessage: StateFlow<Int?> = _errorMessage.asStateFlow()

    private val _locationStates = MutableStateFlow<Map<String, LocationShareCardRef?>>(emptyMap())
    internal val locationStates: StateFlow<Map<String, LocationShareCardRef?>> = _locationStates.asStateFlow()

    private val _activeCall = MutableStateFlow<CallSessionSummary?>(null)
    internal val activeCall: StateFlow<CallSessionSummary?> = _activeCall.asStateFlow()

    private val _mediaPreview = MutableStateFlow<MediaPreviewState?>(null)
    internal val mediaPreview: StateFlow<MediaPreviewState?> = _mediaPreview.asStateFlow()

    private val _stagedMedia = MutableStateFlow<ChatMediaDraft?>(null)
    internal val stagedMedia: StateFlow<ChatMediaDraft?> = _stagedMedia.asStateFlow()

    private val _displayNames = MutableStateFlow<Map<String, String>>(emptyMap())
    internal val displayNames: StateFlow<Map<String, String>> = _displayNames.asStateFlow()

    private val _attachableDocs = MutableStateFlow<List<com.glueck.app.core.contracts.MedicalDocument>>(emptyList())
    internal val attachableDocs: StateFlow<List<com.glueck.app.core.contracts.MedicalDocument>> = _attachableDocs.asStateFlow()

    internal val voiceState: StateFlow<VoiceRecordingState> = audio.state

    private var messageJob: Job? = null
    private var cursorJob: Job? = null
    private var accessWatchJob: Job? = null
    private var callJob: Job? = null
    private val _loadedLimit = MutableStateFlow(100L)
    internal val loadedLimit: StateFlow<Long> = _loadedLimit.asStateFlow()
    private val lastReportedReadTs = mutableMapOf<String, Long>()

    val currentAccountId: String
        get() = auth.currentSession.value.uid

    fun refreshChannels() {
        viewModelScope.launch {
            _errorMessage.value = null
            repository.listChannels()
                .onSuccess { snap ->
                    _pendingInvites.value = snap.pendingInvites
                    _channels.value = UiState.Success(snap.channels)
                    val allUids = snap.channels.flatMap { it.memberAccountIds } +
                        snap.pendingInvites.map { it.invitedByAccountId }
                    refreshDisplayNames(allUids)
                    val active = _activeChannelId.value
                    if (active != null && snap.channels.none { it.channelId == active }) {
                        // Channel was revoked or closed; wipe cache and close listener immediately.
                        closeChannel(wipeCache = true)
                    }
                }
                .onFailure { _channels.value = UiState.Error(fallbackMessage = it.message ?: "Failed to load channels") }
        }
    }

    fun openChannel(channelId: String) {
        if (channelId.isBlank()) return
        audio.stopAll()
        _activeChannelId.value = channelId
        _replyTarget.value = null
        _searchQuery.value = ""
        _searchResults.value = emptyList()
        _errorMessage.value = null
        _loadedLimit.value = 100L
        subscribeChannel(channelId)
    }

    fun loadMoreHistory() {
        val channelId = _activeChannelId.value ?: return
        _loadedLimit.value += 100L
        subscribeChannel(channelId)
    }

    fun closeChannel(wipeCache: Boolean = false) {
        val current = _activeChannelId.value
        audio.stopAll()
        messageJob?.cancel()
        cursorJob?.cancel()
        accessWatchJob?.cancel()
        _activeChannelId.value = null
        _replyTarget.value = null
        _searchQuery.value = ""
        _searchResults.value = emptyList()
        if (wipeCache && current != null) {
            viewModelScope.launch { repository.clearChannelCache(current) }
        }
    }

    private fun subscribeChannel(channelId: String) {
        messageJob?.cancel()
        cursorJob?.cancel()
        accessWatchJob?.cancel()
        messageJob = viewModelScope.launch {
            repository.observeMessages(channelId, _loadedLimit.value).collect { state ->
                _messages.value = state
                if (state is UiState.Success) {
                    val sentMessages = state.data.filter { it.deliveryStatus == com.glueck.app.features.g3_tracking_chat.data.OutboxDeliveryStatus.SENT }
                    val lastSentTs = sentMessages.maxOfOrNull { it.sentAtEpochMillis }
                    val prevReported = lastReportedReadTs[channelId] ?: 0L
                    if (lastSentTs != null && lastSentTs > prevReported) {
                        lastReportedReadTs[channelId] = lastSentTs
                        repository.markRead(channelId, lastSentTs)
                    }
                    val shareIds = sentMessages
                        .filter { it.type == LiveChatMessageType.LOCATION_CARD && it.locationShareId != null }
                        .mapNotNull { it.locationShareId }
                        .distinct()
                    if (shareIds.isNotEmpty()) {
                        refreshLocationCards(shareIds, channelProfileId(channelId))
                    }
                }
            }
        }
        cursorJob = viewModelScope.launch {
            repository.observeReadCursors(channelId).collect { _readCursors.value = it }
        }
        val uid = currentAccountId
        if (uid.isNotBlank()) {
            accessWatchJob = viewModelScope.launch {
                access.observeAccessChanged(uid)
                    .catch { }
                    .collect {
                        refreshChannels()
                        if (_activeChannelId.value == channelId) {
                            subscribeChannel(channelId)
                        }
                    }
            }
        }
    }

    internal fun createChannel(
        type: ChannelType,
        title: String,
        profileId: String?,
        engagementId: String?,
        inviteAccountIdsCsv: String,
    ) {
        if (_busy.value || title.isBlank()) return
        val invitees = inviteAccountIdsCsv.split(",", " ", "\n")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
        viewModelScope.launch {
            _busy.value = true
            _errorMessage.value = null
            repository.createChannel(type, title, profileId, engagementId, invitees)
                .onSuccess { created ->
                    refreshChannels()
                    openChannel(created.channelId)
                }
                .onFailure { _errorMessage.value = mapChatError(it) }
            _busy.value = false
        }
    }

    fun respondInvite(channelId: String, accept: Boolean) {
        if (_busy.value) return
        viewModelScope.launch {
            _busy.value = true
            _errorMessage.value = null
            repository.respondInvite(channelId, accept)
                .onSuccess {
                    refreshChannels()
                    if (accept) openChannel(channelId)
                }
                .onFailure { _errorMessage.value = mapChatError(it) }
            _busy.value = false
        }
    }

    fun inviteMember(channelId: String, inviteeUid: String) {
        if (_busy.value || inviteeUid.isBlank()) return
        viewModelScope.launch {
            _busy.value = true
            _errorMessage.value = null
            repository.inviteMember(channelId, inviteeUid, ChannelMembershipRole.MEMBER)
                .onSuccess { refreshChannels() }
                .onFailure { _errorMessage.value = mapChatError(it) }
            _busy.value = false
        }
    }

    fun leaveActiveChannel() {
        val channelId = _activeChannelId.value ?: return
        if (_busy.value) return
        viewModelScope.launch {
            _busy.value = true
            _errorMessage.value = null
            repository.leaveChannel(channelId)
                .onSuccess {
                    closeChannel(wipeCache = true)
                    refreshChannels()
                }
                .onFailure { _errorMessage.value = mapChatError(it) }
            _busy.value = false
        }
    }

    fun toggleMute(channelId: String, currentMuted: Boolean) {
        viewModelScope.launch {
            repository.setMuted(channelId, !currentMuted)
                .onSuccess { refreshChannels() }
                .onFailure { _errorMessage.value = mapChatError(it) }
        }
    }

    internal fun setReplyTarget(msg: LiveChatMessage?) {
        _replyTarget.value = msg
    }

    fun updateSearch(query: String) {
        _searchQuery.value = query
        val channelId = _activeChannelId.value ?: return
        viewModelScope.launch {
            _searchResults.value = repository.searchCachedMessages(channelId, query)
        }
    }

    fun sendText(text: String) {
        val channelId = _activeChannelId.value ?: return
        if (text.isBlank() || _busy.value) return
        val replyId = _replyTarget.value?.messageId
        viewModelScope.launch {
            _busy.value = true
            _errorMessage.value = null
            repository.sendText(channelId, "msg-${UUID.randomUUID()}", text, replyId)
                .onSuccess { _replyTarget.value = null }
                .onFailure { _errorMessage.value = mapChatError(it) }
            _busy.value = false
        }
    }

    fun stagePickedMedia(uri: Uri) {
        val channelId = _activeChannelId.value ?: return
        viewModelScope.launch {
            _errorMessage.value = null
            val mime = context.contentResolver.getType(uri)?.lowercase().orEmpty()
            val isVideo = mime.startsWith("video/")
            val ext = if (isVideo) "mp4" else "jpg"
            val copyResult = withContext(Dispatchers.IO) {
                val outFile = File(context.cacheDir, "chat_stage_${UUID.randomUUID()}.$ext")
                val copied = runCatching {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        outFile.outputStream().use { output -> input.copyTo(output) }
                    } ?: error("Cannot read file")
                    outFile
                }
                copied.map { file ->
                    val dur = if (isVideo) readMediaDurationMs(file) else null
                    Triple(file, file.length(), dur)
                }.onFailure { runCatching { outFile.delete() } }
            }
            val (outFile, size, durationMs) = copyResult.getOrElse {
                _errorMessage.value = R.string.g3_chat_media_error
                return@launch
            }
            val type = if (isVideo) LiveChatMessageType.MEDIA_VIDEO else LiveChatMessageType.MEDIA_IMAGE
            if (isVideo && (size > CHAT_MAX_VIDEO_BYTES || (durationMs != null && durationMs > CHAT_MAX_VIDEO_DURATION_MS))) {
                withContext(Dispatchers.IO) { runCatching { outFile.delete() } }
                _errorMessage.value = R.string.g3_chat_video_limit
                return@launch
            }
            if (!isVideo && size > CHAT_MAX_IMAGE_BYTES) {
                withContext(Dispatchers.IO) { runCatching { outFile.delete() } }
                _errorMessage.value = R.string.g3_chat_image_limit
                return@launch
            }
            if (channelId.isNotBlank()) {
                _stagedMedia.value = ChatMediaDraft(
                    type = type,
                    localFilePath = outFile.absolutePath,
                    mimeType = if (isVideo) "video/mp4" else mime.ifBlank { "image/jpeg" },
                    sizeBytes = size,
                    durationMs = durationMs,
                    replyToMessageId = _replyTarget.value?.messageId,
                )
            }
        }
    }

    fun startVoiceRecording() {
        _errorMessage.value = null
        audio.startRecording().onFailure { _errorMessage.value = R.string.g3_chat_voice_error }
    }

    fun stopVoiceRecording() {
        val rec = audio.stopRecording()
        val path = rec.filePath ?: return
        val file = File(path)
        if (!file.exists() || file.length() <= 0L) return
        _stagedMedia.value = ChatMediaDraft(
            type = LiveChatMessageType.VOICE,
            localFilePath = file.absolutePath,
            mimeType = "audio/mp4",
            sizeBytes = file.length(),
            durationMs = rec.durationMs.coerceAtLeast(500L),
            replyToMessageId = _replyTarget.value?.messageId,
        )
    }

    fun discardStagedMedia() {
        val draft = _stagedMedia.value
        if (draft != null) runCatching { File(draft.localFilePath).delete() }
        audio.discardRecording()
        _stagedMedia.value = null
    }

    fun previewStagedVoice() {
        val draft = _stagedMedia.value ?: return
        if (draft.type != LiveChatMessageType.VOICE) return
        audio.playFile("staged-voice", File(draft.localFilePath))
    }

    fun sendStagedMedia(caption: String = "") {
        val channelId = _activeChannelId.value ?: return
        val draft = _stagedMedia.value ?: return
        if (_busy.value) return
        audio.stopAll()
        viewModelScope.launch {
            _busy.value = true
            _errorMessage.value = null
            repository.sendMediaOrVoice(
                channelId = channelId,
                clientMessageId = "med-${UUID.randomUUID()}",
                draft = draft.copy(caption = caption.takeIf { it.isNotBlank() }),
            ).onSuccess {
                _stagedMedia.value = null
                _replyTarget.value = null
            }.onFailure {
                _errorMessage.value = mapChatError(it)
            }
            _busy.value = false
        }
    }

    fun retryOutbox(clientMessageId: String) {
        val channelId = _activeChannelId.value ?: return
        if (_busy.value) return
        viewModelScope.launch {
            _busy.value = true
            _errorMessage.value = null
            repository.retryOutboxItem(channelId, clientMessageId)
                .onFailure { _errorMessage.value = mapChatError(it) }
            _busy.value = false
        }
    }

    internal fun openMediaMessage(msg: LiveChatMessage) {
        val docId = msg.mediaDocumentId ?: return
        viewModelScope.launch {
            _busy.value = true
            _errorMessage.value = null
            if (msg.type == LiveChatMessageType.MEDIA_VIDEO) {
                val targetFile = File(context.cacheDir, "chat_video_${docId.hashCode()}_${System.currentTimeMillis()}.mp4")
                repository.downloadMediaToFile(docId, targetFile)
                    .onSuccess { videoFile ->
                        _mediaPreview.value = MediaPreviewState(
                            documentId = docId,
                            title = msg.text ?: docId,
                            mimeType = msg.mediaMimeType ?: "video/mp4",
                            bytes = ByteArray(0),
                            tempFilePath = videoFile.absolutePath,
                        )
                    }
                    .onFailure {
                        runCatching { targetFile.delete() }
                        _errorMessage.value = mapChatError(it)
                    }
            } else {
                repository.downloadMediaBytes(docId)
                    .onSuccess { bytes ->
                        if (msg.type == LiveChatMessageType.VOICE) {
                            audio.playBytes(msg.messageId, bytes)
                                .onFailure { _errorMessage.value = R.string.g3_chat_voice_error }
                        } else {
                            _mediaPreview.value = MediaPreviewState(
                                documentId = docId,
                                title = msg.text ?: docId,
                                mimeType = msg.mediaMimeType ?: "image/jpeg",
                                bytes = bytes,
                            )
                        }
                    }
                    .onFailure { _errorMessage.value = mapChatError(it) }
            }
            _busy.value = false
        }
    }

    internal fun openDocumentRef(msg: LiveChatMessage) {
        val docId = msg.sourceId?.takeIf { it.isNotBlank() } ?: return
        viewModelScope.launch {
            _busy.value = true
            _errorMessage.value = null
            val meta = repository.openDocumentMeta(docId).getOrElse {
                _errorMessage.value = mapChatError(it)
                _busy.value = false
                return@launch
            }
            repository.downloadMediaBytes(docId)
                .onSuccess { bytes ->
                    _mediaPreview.value = MediaPreviewState(
                        documentId = docId,
                        title = msg.text?.takeIf { it.isNotBlank() } ?: meta.title,
                        mimeType = meta.mimeType,
                        bytes = bytes,
                    )
                }
                .onFailure { _errorMessage.value = mapChatError(it) }
            _busy.value = false
        }
    }

    fun stopAudioPlayback() = audio.stopPlayback()
    fun stopAllAudio() = audio.stopAll()
    fun closeMediaPreview() {
        val oldPath = _mediaPreview.value?.tempFilePath
        _mediaPreview.value = null
        if (oldPath != null) runCatching { File(oldPath).delete() }
    }

    fun reportLocationUnavailable() {
        _errorMessage.value = R.string.g3_chat_location_unavailable
    }

    @SuppressLint("HardwareIds")
    private fun deviceShareId(): String =
        Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
            ?.takeIf { it.isNotBlank() } ?: "android-${currentAccountId.take(12).ifBlank { "device" }}"

    private fun refreshDisplayNames(accountIds: Collection<String>) {
        val missing = accountIds.filter { it.isNotBlank() && it !in _displayNames.value }.distinct()
        if (missing.isEmpty()) return
        viewModelScope.launch {
            val resolved = repository.resolveDisplayNames(missing)
            if (resolved.isNotEmpty()) {
                _displayNames.value = _displayNames.value + resolved
            }
        }
    }

    fun loadAttachableDocuments(profileId: String?) {
        if (profileId.isNullOrBlank()) {
            _attachableDocs.value = emptyList()
            return
        }
        viewModelScope.launch {
            _attachableDocs.value = repository.listAttachableDocuments(profileId).getOrDefault(emptyList())
        }
    }

    internal fun shareLocation(channel: LiveChannelSummary, selectedViewerIds: Set<String>? = null) {
        val profileId = channel.profileId
        if (profileId.isNullOrBlank()) {
            _errorMessage.value = R.string.g3_chat_no_profile_for_location
            return
        }
        val viewers = capLocationViewers(channel.memberAccountIds, currentAccountId, selectedViewerIds)
        if (viewers.isEmpty()) {
            _errorMessage.value = R.string.g3_chat_no_recipient
            return
        }
        viewModelScope.launch {
            _busy.value = true
            _errorMessage.value = null
            val point = currentLocation.currentPoint()
            if (point == null) {
                _errorMessage.value = R.string.g3_chat_location_unavailable
                _busy.value = false
                return@launch
            }
            locations.createSession(
                buildChatLocationShareRequest(
                    actorId = currentAccountId,
                    profileId = profileId,
                    deviceId = deviceShareId(),
                    channelId = channel.channelId,
                    viewerAccountIds = viewers,
                    initialPoint = point,
                    requestId = "loc-${UUID.randomUUID()}",
                ),
            ).onSuccess { session ->
                repository.sendLocationCard(channel.channelId, "loc-${UUID.randomUUID()}", session.shareId)
                    .onSuccess { refreshLocationCards(listOf(session.shareId), profileId) }
                    .onFailure { _errorMessage.value = mapChatError(it) }
            }.onFailure { _errorMessage.value = mapChatError(it) }
            _busy.value = false
        }
    }

    private fun channelProfileId(channelId: String?): String? {
        if (channelId.isNullOrBlank()) return null
        val list = (_channels.value as? UiState.Success)?.data ?: return null
        return list.firstOrNull { it.channelId == channelId }?.profileId
    }

    private fun refreshLocationCards(shareIds: List<String>, profileId: String? = null) {
        viewModelScope.launch {
            val uid = currentAccountId
            if (uid.isBlank()) return@launch
            val now = System.currentTimeMillis()
            val resolvedProfileId = profileId ?: channelProfileId(_activeChannelId.value)
            val visible = locations.getVisibleSessions(
                actorId = uid,
                profileId = resolvedProfileId,
                nowEpochMillis = now,
            )
                .getOrNull()
                .orEmpty()
                .filter { it.status == LocationShareStatus.ACTIVE && it.expiresAtEpochMillis > now }
                .associate { it.shareId to it.toCardRef() }
            val updates = shareIds.associateWith { visible[it] }
            _locationStates.value = _locationStates.value + updates
        }
    }

    /**
     * Stops any playing voice note or recording immediately BEFORE invoking C11 CallLauncher,
     * then records a call card message once created or ended.
     */
    internal fun startCall(channel: LiveChannelSummary, calleeUid: String, mediaType: CallMediaType, onOpenS11: () -> Unit) {
        if (_busy.value || calleeUid.isBlank()) return
        audio.stopAll()
        viewModelScope.launch {
            _busy.value = true
            _errorMessage.value = null
            val request = CreateCallRequest(
                requestId = "call-${UUID.randomUUID()}",
                calleeAccountId = calleeUid,
                mediaType = mediaType,
                context = CallContextRef(
                    channelId = channel.channelId,
                    profileId = channel.profileId,
                    engagementId = channel.engagementId,
                ),
            )
            calls.createCall(request).onSuccess { summary ->
                _activeCall.value = summary
                repository.sendCallCard(
                    channelId = channel.channelId,
                    clientMessageId = "callcard-${summary.callId}",
                    callId = summary.callId,
                    status = summary.status,
                    endReason = summary.endReason,
                    mediaType = summary.mediaType,
                )
                observeCallLifecycle(channel.channelId, summary.callId)
                onOpenS11()
            }.onFailure {
                _errorMessage.value = mapChatError(it)
            }
            _busy.value = false
        }
    }

    private fun observeCallLifecycle(channelId: String, callId: String) {
        callJob?.cancel()
        callJob = viewModelScope.launch {
            calls.observeCallState(callId).catch { }.collect { summary ->
                _activeCall.value = summary
                if (summary.status == CallStatus.ENDED) {
                    repository.sendCallCard(
                        channelId = channelId,
                        clientMessageId = "callend-${summary.callId}",
                        callId = summary.callId,
                        status = summary.status,
                        endReason = summary.endReason,
                        mediaType = summary.mediaType,
                    )
                }
            }
        }
    }

    internal fun attachDocumentRef(channel: LiveChannelSummary, documentId: String, scope: CareScope, label: String) {
        if (documentId.isBlank() || _busy.value) return
        viewModelScope.launch {
            _busy.value = true
            _errorMessage.value = null
            repository.sendScopedReferenceCard(
                channelId = channel.channelId,
                clientMessageId = "docref-${UUID.randomUUID()}",
                type = LiveChatMessageType.DOCUMENT_REF,
                sourceType = SourceType.DOCUMENT,
                sourceId = documentId.trim(),
                scope = scope,
                profileId = channel.profileId,
                label = label,
            ).onFailure { _errorMessage.value = mapChatError(it) }
            _busy.value = false
        }
    }

    fun dismissError() {
        _errorMessage.value = null
    }

    override fun onCleared() {
        audio.stopAll()
        super.onCleared()
    }

    private fun readMediaDurationMs(file: File): Long? = runCatching {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(file.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
        } finally {
            retriever.release()
        }
    }.getOrNull()

    private fun mapChatError(error: Throwable): Int = when (error) {
        is ChatRecipientMissingScopeException -> R.string.g3_chat_recipient_missing_scope
        else -> g3ErrorMessage(error)
    }
}

internal const val MAX_C24_VIEWERS = 3

/** Caps C24 location viewers to at most [MAX_C24_VIEWERS] active peers, excluding [currentUid]. */
internal fun capLocationViewers(
    memberAccountIds: List<String>,
    currentUid: String,
    selectedViewerIds: Set<String>? = null,
): Set<String> {
    val eligible = memberAccountIds.filter { it.isNotBlank() && it != currentUid }.distinct()
    val pool = if (!selectedViewerIds.isNullOrEmpty()) {
        eligible.filter { it in selectedViewerIds }
    } else {
        eligible
    }
    return pool.take(MAX_C24_VIEWERS).toSet()
}

internal fun resolveMemberLabel(
    uid: String,
    displayNames: Map<String, String>,
    fallbackFormat: (String) -> String,
): String = displayNames[uid]?.takeIf { it.isNotBlank() } ?: fallbackFormat(uid.take(6))

internal fun buildChatLocationShareRequest(
    actorId: String,
    profileId: String,
    deviceId: String,
    channelId: String,
    viewerAccountIds: Set<String>,
    initialPoint: com.glueck.app.core.contracts.LocationPoint,
    requestId: String,
): CreateLocationShareRequest = CreateLocationShareRequest(
    actorId = actorId,
    profileId = profileId,
    deviceId = deviceId.takeIf { it.isNotBlank() } ?: "android-${actorId.take(12).ifBlank { "device" }}",
    mode = LocationShareMode.SNAPSHOT,
    ttl = LocationShareTtl.MINUTES_15,
    channelId = channelId,
    viewerAccountIds = viewerAccountIds,
    initialPoint = initialPoint,
    requestId = requestId,
    restrictViewers = true,
)
