package com.glueck.app.features.g3_tracking_chat.data

import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.auth.SessionCleanupRegistry
import com.glueck.app.core.contracts.CallEndReason
import com.glueck.app.core.contracts.CallMediaType
import com.glueck.app.core.contracts.CallStatus
import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ChannelAccessChecker
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.DocumentContentSource
import com.glueck.app.core.contracts.DocumentRepository
import com.glueck.app.core.contracts.NewDocument
import com.glueck.app.core.contracts.SourceRef
import com.glueck.app.core.contracts.SourceType
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g4_care_coordination.data.G4FirebaseClients
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Full C25 repository backed by `care_chat_channels/{channelId}`, server routes (`/chat/...`),
 * Room outbox/cache (`G3TrackingDatabase` v5), and C01 `DocumentRepository(CARE_CHAT)` (#134).
 */
@Singleton
internal class LiveChatRepository @Inject constructor(
    private val firebase: G4FirebaseClients,
    private val auth: AuthRepository,
    private val cleanup: SessionCleanupRegistry,
    private val channelAccess: ChannelAccessChecker,
    private val api: ChatBackendApi,
    private val documents: DocumentRepository,
    private val database: G3TrackingDatabase,
    private val audio: ChatAudioController,
    @G3IoDispatcher private val io: CoroutineDispatcher,
) {
    init {
        cleanup.register("g3-live-chat") {
            withContext(io) {
                audio.clearTempFiles()
                database.chat().clearAllCachedMessages()
                database.chat().clearAllOutbox()
            }
        }
    }

    private fun requireAccountId(): String {
        val session = auth.currentSession.value
        if (cleanup.isTransitioning || !session.isSignedIn || session.uid.isBlank()) {
            throw ContractError.Unauthenticated()
        }
        return session.uid
    }

    suspend fun listChannels(): Result<LiveChannelListSnapshot> = g3Result {
        requireAccountId()
        val json = api.post("/chat/channels/list", emptyMap())
        val channelsArr = json.optJSONArray("channels") ?: JSONArray()
        val channels = buildList {
            for (i in 0 until channelsArr.length()) {
                val obj = channelsArr.optJSONObject(i) ?: continue
                add(obj.toChannelSummary())
            }
        }
        val invitesArr = json.optJSONArray("pendingInvites") ?: JSONArray()
        val invites = buildList {
            for (i in 0 until invitesArr.length()) {
                val obj = invitesArr.optJSONObject(i) ?: continue
                add(obj.toChannelInvite())
            }
        }
        LiveChannelListSnapshot(channels = channels, pendingInvites = invites)
    }

    suspend fun createChannel(
        type: ChannelType,
        title: String,
        profileId: String?,
        engagementId: String?,
        inviteAccountIds: List<String>,
    ): Result<LiveChannelSummary> = g3Result {
        requireAccountId()
        val json = api.post(
            "/chat/channels/create",
            mapOf(
                "type" to type.name,
                "title" to title.trim(),
                "profileId" to profileId,
                "engagementId" to engagementId,
                "inviteAccountIds" to inviteAccountIds.filter { it.isNotBlank() }.distinct(),
            ),
        )
        json.getJSONObject("channel").toChannelSummary()
    }

    suspend fun inviteMember(
        channelId: String,
        inviteeAccountId: String,
        role: ChannelMembershipRole = ChannelMembershipRole.MEMBER,
    ): Result<Unit> = g3Result {
        requireAccountId()
        api.post(
            "/chat/channels/invite",
            mapOf(
                "channelId" to channelId,
                "inviteeAccountId" to inviteeAccountId.trim(),
                "role" to role.name,
            ),
        )
    }

    suspend fun respondInvite(channelId: String, accept: Boolean): Result<Unit> = g3Result {
        requireAccountId()
        api.post(
            "/chat/channels/respondInvite",
            mapOf(
                "channelId" to channelId,
                "decision" to if (accept) "ACCEPT" else "DECLINE",
            ),
        )
    }

    suspend fun leaveChannel(channelId: String): Result<Unit> = g3Result {
        val uid = requireAccountId()
        api.post("/chat/channels/leave", mapOf("channelId" to channelId))
        withContext(io) {
            database.chat().clearCachedChannel(uid, channelId)
            database.chat().clearOutboxForChannel(uid, channelId)
        }
    }

    suspend fun setMuted(channelId: String, muted: Boolean): Result<Unit> = g3Result {
        requireAccountId()
        api.post("/chat/channels/mute", mapOf("channelId" to channelId, "muted" to muted))
    }

    suspend fun markRead(channelId: String, lastReadAtEpochMillis: Long): Result<Long> = g3Result {
        requireAccountId()
        val json = api.post(
            "/chat/channels/read",
            mapOf("channelId" to channelId, "lastReadAtEpochMillis" to lastReadAtEpochMillis),
        )
        json.optLong("lastReadAtEpochMillis", lastReadAtEpochMillis)
    }

    suspend fun clearChannelCache(channelId: String) = withContext(io) {
        val uid = auth.currentSession.value.uid.takeIf { it.isNotBlank() } ?: return@withContext
        database.chat().clearCachedChannel(uid, channelId)
        database.chat().clearOutboxForChannel(uid, channelId)
    }

    /**
     * Observes published messages for [channelId] combined with Room outbox items.
     * Re-checks [ChannelAccessChecker] before attaching; wipes local Room cache immediately on denial.
     */
    fun observeMessages(channelId: String, limit: Long = 100L): Flow<UiState<List<LiveChatMessage>>> {
        val remoteFlow = callbackFlow<UiState<List<LiveChatMessage>>> {
            val uid = runCatching { requireAccountId() }.getOrElse {
                trySend(UiState.Error(fallbackMessage = it.message ?: "Unauthenticated"))
                close()
                return@callbackFlow
            }
            trySend(UiState.Loading)

            val allowed = channelAccess.canAccess(channelId, uid, CareAction.READ, null)
            if (!allowed) {
                clearChannelCache(channelId)
                trySend(UiState.Error(fallbackMessage = "Forbidden"))
                close()
                return@callbackFlow
            }

            val memberDoc = runCatching {
                firebase.firestore.collection("care_chat_channels").document(channelId)
                    .collection("members").document(uid).get(Source.SERVER).await()
            }.getOrNull()
            val joinedAt = memberDoc?.getLong("joinedAtEpochMillis") ?: 0L
            val removedAt = memberDoc?.getLong("removedAtEpochMillis")
            if (memberDoc == null || !memberDoc.exists() || removedAt != null || joinedAt <= 0L) {
                clearChannelCache(channelId)
                trySend(UiState.Error(fallbackMessage = "Forbidden"))
                close()
                return@callbackFlow
            }

            val cached = withContext(io) { database.chat().cachedMessages(uid, channelId) }
            if (cached.isNotEmpty()) {
                trySend(UiState.Success(cached.map { it.toModel() }))
            }

            val query = firebase.firestore.collection("care_chat_channels").document(channelId)
                .collection("messages")
                .whereGreaterThanOrEqualTo("sentAtEpochMillis", joinedAt)
                .orderBy("sentAtEpochMillis", Query.Direction.ASCENDING)
                .limitToLast(limit)

            val listener = query.addSnapshotListener { snap, error ->
                if (error != null) {
                    launch {
                        if (error.code == com.google.firebase.firestore.FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                            clearChannelCache(channelId)
                            trySend(UiState.Error(fallbackMessage = "Forbidden"))
                        } else {
                            trySend(UiState.Error(fallbackMessage = error.message ?: "Chat sync error"))
                        }
                    }
                    return@addSnapshotListener
                }
                if (snap == null) return@addSnapshotListener
                launch {
                    val remote = snap.documents.mapNotNull { it.toLiveChatMessage(channelId) }
                    withContext(io) {
                        val dao = database.chat()
                        dao.upsertCachedMessages(remote.map { it.toCacheRow(uid) })
                        val serverClientIds = remote.map { it.clientMessageId }.toSet()
                        dao.outboxForChannel(uid, channelId)
                            .filter { it.clientMessageId in serverClientIds }
                            .forEach { dao.deleteOutbox(uid, it.clientMessageId) }
                    }
                    trySend(UiState.Success(remote))
                }
            }

            awaitClose { listener.remove() }
        }.flowOn(io)

        val uid = auth.currentSession.value.uid
        if (uid.isBlank()) return remoteFlow
        return combine(remoteFlow, database.chat().observeOutboxForChannel(uid, channelId)) { state, outboxRows ->
            when (state) {
                is UiState.Success -> UiState.Success(mergeMessages(state.data, outboxRows))
                is UiState.Loading -> if (outboxRows.isNotEmpty()) UiState.Success(outboxRows.map { it.toModel() }) else UiState.Loading
                else -> state
            }
        }.flowOn(io)
    }

    fun observeReadCursors(channelId: String): Flow<Map<String, Long>> = callbackFlow {
        val listener = firebase.firestore.collection("care_chat_channels").document(channelId)
            .collection("read_cursors")
            .addSnapshotListener { snap, error ->
                if (error != null) {
                    trySend(emptyMap())
                    return@addSnapshotListener
                }
                val map = snap?.documents?.associate { doc ->
                    doc.id to (doc.getLong("lastReadAtEpochMillis") ?: 0L)
                }.orEmpty()
                trySend(map)
            }
        awaitClose { listener.remove() }
    }

    suspend fun searchCachedMessages(channelId: String, keyword: String): List<LiveChatMessage> = withContext(io) {
        val uid = auth.currentSession.value.uid.takeIf { it.isNotBlank() } ?: return@withContext emptyList()
        val clean = keyword.trim().lowercase()
        if (clean.isEmpty()) return@withContext emptyList()
        database.chat().cachedMessages(uid, channelId)
            .filter { it.text?.lowercase()?.contains(clean) == true }
            .map { it.toModel() }
    }

    suspend fun sendText(
        channelId: String,
        clientMessageId: String,
        text: String,
        replyToMessageId: String? = null,
    ): Result<LiveChatMessage> = g3Result {
        val uid = requireAccountId()
        val clean = text.trim()
        if (clean.isEmpty() || clean.length > 800) {
            throw ContractError.Conflict(message = "Invalid chat text length")
        }
        val row = ChatOutboxRow(
            accountId = uid,
            clientMessageId = clientMessageId,
            channelId = channelId,
            type = LiveChatMessageType.TEXT.name,
            text = clean,
            replyToMessageId = replyToMessageId,
            localMediaPath = null,
            mediaMimeType = null,
            mediaSizeBytes = null,
            mediaDurationMs = null,
            mediaDocumentId = null,
            sourceType = null,
            sourceId = null,
            sourceScope = null,
            sourceProfileId = null,
            locationShareId = null,
            callId = null,
            callStatus = null,
            callEndReason = null,
            callMediaType = null,
            status = OutboxDeliveryStatus.QUEUED.name,
            retryCount = 0,
            errorHint = null,
            createdAt = System.currentTimeMillis(),
        )
        withContext(io) { database.chat().upsertOutbox(row) }
        dispatchOutboxRow(row)
    }

    suspend fun sendMediaOrVoice(
        channelId: String,
        clientMessageId: String,
        draft: ChatMediaDraft,
    ): Result<LiveChatMessage> = g3Result {
        val uid = requireAccountId()
        validateChatMediaLimits(draft.type, draft.sizeBytes, draft.durationMs)?.let {
            throw ContractError.Conflict(message = it)
        }
        val file = File(draft.localFilePath)
        if (!file.exists() || !file.canRead()) {
            throw ContractError.NotFound("Local media file missing")
        }
        val docId = "chat-${clientMessageId.take(40)}"
        val row = ChatOutboxRow(
            accountId = uid,
            clientMessageId = clientMessageId,
            channelId = channelId,
            type = draft.type.name,
            text = draft.caption?.trim()?.takeIf { it.isNotEmpty() },
            replyToMessageId = draft.replyToMessageId,
            localMediaPath = file.absolutePath,
            mediaMimeType = draft.mimeType,
            mediaSizeBytes = draft.sizeBytes,
            mediaDurationMs = draft.durationMs,
            mediaDocumentId = docId,
            sourceType = SourceType.DOCUMENT.name,
            sourceId = docId,
            sourceScope = CareScope.CARE_CHAT.name,
            sourceProfileId = null,
            locationShareId = null,
            callId = null,
            callStatus = null,
            callEndReason = null,
            callMediaType = null,
            status = OutboxDeliveryStatus.QUEUED.name,
            retryCount = 0,
            errorHint = null,
            createdAt = System.currentTimeMillis(),
        )
        withContext(io) { database.chat().upsertOutbox(row) }
        dispatchOutboxRow(row)
    }

    suspend fun sendLocationCard(
        channelId: String,
        clientMessageId: String,
        locationShareId: String,
    ): Result<LiveChatMessage> = g3Result {
        val uid = requireAccountId()
        val row = ChatOutboxRow(
            accountId = uid, clientMessageId = clientMessageId, channelId = channelId,
            type = LiveChatMessageType.LOCATION_CARD.name, text = null, replyToMessageId = null,
            localMediaPath = null, mediaMimeType = null, mediaSizeBytes = null, mediaDurationMs = null,
            mediaDocumentId = null, sourceType = null, sourceId = null, sourceScope = null, sourceProfileId = null,
            locationShareId = locationShareId, callId = null, callStatus = null, callEndReason = null, callMediaType = null,
            status = OutboxDeliveryStatus.QUEUED.name, retryCount = 0, errorHint = null, createdAt = System.currentTimeMillis(),
        )
        withContext(io) { database.chat().upsertOutbox(row) }
        dispatchOutboxRow(row)
    }

    suspend fun sendCallCard(
        channelId: String,
        clientMessageId: String,
        callId: String,
        status: CallStatus,
        endReason: CallEndReason?,
        mediaType: CallMediaType,
    ): Result<LiveChatMessage> = g3Result {
        val uid = requireAccountId()
        val row = ChatOutboxRow(
            accountId = uid, clientMessageId = clientMessageId, channelId = channelId,
            type = LiveChatMessageType.CALL_CARD.name, text = null, replyToMessageId = null,
            localMediaPath = null, mediaMimeType = null, mediaSizeBytes = null, mediaDurationMs = null,
            mediaDocumentId = null, sourceType = null, sourceId = null, sourceScope = null, sourceProfileId = null,
            locationShareId = null, callId = callId, callStatus = status.name,
            callEndReason = endReason?.name, callMediaType = mediaType.name,
            status = OutboxDeliveryStatus.QUEUED.name, retryCount = 0, errorHint = null, createdAt = System.currentTimeMillis(),
        )
        withContext(io) { database.chat().upsertOutbox(row) }
        dispatchOutboxRow(row)
    }

    suspend fun sendScopedReferenceCard(
        channelId: String,
        clientMessageId: String,
        type: LiveChatMessageType,
        sourceType: SourceType,
        sourceId: String,
        scope: CareScope,
        profileId: String?,
        label: String?,
    ): Result<LiveChatMessage> = g3Result {
        val uid = requireAccountId()
        val row = ChatOutboxRow(
            accountId = uid, clientMessageId = clientMessageId, channelId = channelId,
            type = type.name, text = label?.trim()?.takeIf { it.isNotEmpty() }, replyToMessageId = null,
            localMediaPath = null, mediaMimeType = null, mediaSizeBytes = null, mediaDurationMs = null,
            mediaDocumentId = null, sourceType = sourceType.name, sourceId = sourceId,
            sourceScope = scope.name, sourceProfileId = profileId,
            locationShareId = null, callId = null, callStatus = null, callEndReason = null, callMediaType = null,
            status = OutboxDeliveryStatus.QUEUED.name, retryCount = 0, errorHint = null, createdAt = System.currentTimeMillis(),
        )
        withContext(io) { database.chat().upsertOutbox(row) }
        dispatchOutboxRow(row)
    }

    suspend fun retryOutboxItem(channelId: String, clientMessageId: String): Result<LiveChatMessage> = g3Result {
        val uid = requireAccountId()
        val row = withContext(io) {
            database.chat().outboxForChannel(uid, channelId).firstOrNull { it.clientMessageId == clientMessageId }
        } ?: throw ContractError.NotFound("Outbox item not found")
        dispatchOutboxRow(row)
    }

    suspend fun openDocumentMeta(documentId: String): Result<com.glueck.app.core.contracts.MedicalDocument> = g3Result {
        requireAccountId()
        documents.document(documentId).getOrThrow()
    }

    /** Lists readable non-chat C01 documents for [profileId] so the picker avoids manual ID typing. */
    suspend fun listAttachableDocuments(profileId: String): Result<List<com.glueck.app.core.contracts.MedicalDocument>> = g3Result {
        requireAccountId()
        documents.documents(com.glueck.app.core.contracts.DocumentQuery(targetId = profileId))
            .getOrThrow()
            .filter { it.scope != CareScope.CARE_CHAT }
            .sortedByDescending { it.recordedAtEpochMillis }
    }

    /** Reads public display names from `user_directory/{uid}` (single `get` per ID per Firestore rules). */
    suspend fun resolveDisplayNames(accountIds: Collection<String>): Map<String, String> = withContext(io) {
        val result = mutableMapOf<String, String>()
        for (uid in accountIds.map { it.trim() }.filter { it.isNotEmpty() }.distinct()) {
            val name = runCatching {
                firebase.firestore.collection("user_directory").document(uid).get().await()
                    .getString("displayName")?.trim()?.takeIf { it.isNotEmpty() }
            }.getOrNull()
            if (name != null) result[uid] = name
        }
        result
    }

    suspend fun downloadMediaBytes(documentId: String): Result<ByteArray> = g3Result {
        requireAccountId()
        documents.openContent(documentId).getOrThrow().use { stream ->
            stream.readBytes()
        }
    }

    /** Streams media content directly to [destination] on IO to avoid buffering large videos (<= 20 MB) in RAM. */
    suspend fun downloadMediaToFile(documentId: String, destination: File): Result<File> = g3Result {
        requireAccountId()
        withContext(io) {
            documents.openContent(documentId).getOrThrow().use { input ->
                destination.outputStream().use { output -> input.copyTo(output) }
            }
            destination
        }
    }

    private suspend fun dispatchOutboxRow(row: ChatOutboxRow): LiveChatMessage {
        val uploading = row.copy(status = OutboxDeliveryStatus.UPLOADING.name, errorHint = null)
        withContext(io) { database.chat().upsertOutbox(uploading) }
        return try {
            // Re-check write access before committing queued draft (never silently send after revoke).
            if (!channelAccess.canAccess(row.channelId, row.accountId, CareAction.WRITE, null)) {
                clearChannelCache(row.channelId)
                throw ContractError.Forbidden("Channel permission revoked")
            }

            if (row.localMediaPath != null && row.mediaDocumentId != null && row.mediaMimeType != null) {
                // Skip re-upload on retry when the C01 document was already committed before a transient publish failure.
                val alreadyUploaded = documents.document(row.mediaDocumentId).isSuccess
                if (!alreadyUploaded) {
                    val file = File(row.localMediaPath)
                    if (!file.exists()) throw ContractError.NotFound("Attachment file missing")
                    val source = DocumentContentSource { FileInputStream(file) }
                    val newDoc = NewDocument(
                        documentId = row.mediaDocumentId,
                        targetId = row.channelId,
                        scope = CareScope.CARE_CHAT,
                        type = com.glueck.app.core.contracts.DocumentType.CHAT_MEDIA,
                        title = row.text?.take(48) ?: file.name,
                        mimeType = row.mediaMimeType,
                    )
                    documents.addDocument(newDoc, source).getOrThrow()
                }
            }

            val sourceRefMap = if (row.sourceType != null && row.sourceId != null) {
                mapOf(
                    "sourceType" to row.sourceType,
                    "sourceId" to row.sourceId,
                    "scope" to row.sourceScope,
                    "profileId" to row.sourceProfileId,
                )
            } else null

            val reply = api.post(
                "/chat/messages/publish",
                mapOf(
                    "channelId" to row.channelId,
                    "clientMessageId" to row.clientMessageId,
                    "type" to row.type,
                    "text" to row.text,
                    "replyToMessageId" to row.replyToMessageId,
                    "mediaDocumentId" to row.mediaDocumentId,
                    "mediaMimeType" to row.mediaMimeType,
                    "mediaSizeBytes" to row.mediaSizeBytes,
                    "mediaDurationMs" to row.mediaDurationMs,
                    "sourceRef" to sourceRefMap,
                    "locationShareId" to row.locationShareId,
                    "callId" to row.callId,
                    "callStatus" to row.callStatus,
                    "callEndReason" to row.callEndReason,
                    "callMediaType" to row.callMediaType,
                ),
            )
            val published = reply.getJSONObject("message").toLiveChatMessage(row.channelId)
            withContext(io) {
                database.chat().upsertCachedMessages(listOf(published.toCacheRow(row.accountId)))
                database.chat().deleteOutbox(row.accountId, row.clientMessageId)
                // Clean up staged temporary media/voice file once committed on server.
                if (row.localMediaPath != null) runCatching { File(row.localMediaPath).delete() }
            }
            published
        } catch (t: Throwable) {
            // Only wipe the channel cache & outbox on auth loss or verified channel membership revocation.
            // Message-level 403s (e.g. invalid DOCUMENT_REF/TASK_REF ID or missing source scope) must only fail that single row.
            val wipe = shouldWipeChannelOnFailure(t) {
                runCatching { channelAccess.canAccess(row.channelId, row.accountId, CareAction.READ, null) }
                    .getOrDefault(true)
            }
            withContext(io) {
                if (wipe) {
                    database.chat().clearCachedChannel(row.accountId, row.channelId)
                    database.chat().clearOutboxForChannel(row.accountId, row.channelId)
                    if (row.localMediaPath != null) runCatching { File(row.localMediaPath).delete() }
                } else {
                    database.chat().upsertOutbox(
                        row.copy(
                            status = OutboxDeliveryStatus.FAILED.name,
                            retryCount = row.retryCount + 1,
                            errorHint = t.message?.take(120),
                        ),
                    )
                }
            }
            throw t
        }
    }

    private fun mergeMessages(remote: List<LiveChatMessage>, outbox: List<ChatOutboxRow>): List<LiveChatMessage> {
        val serverIds = remote.map { it.clientMessageId }.toSet()
        val pending = outbox.filter { it.clientMessageId !in serverIds }.map { it.toModel() }
        return (remote + pending).sortedBy { it.sentAtEpochMillis }
    }
}

/**
 * Decides whether a failed outbox send requires wiping the entire channel cache & outbox.
 * Auth loss always wipes; `Forbidden` wipes only when the user actually lost channel READ access.
 */
internal inline fun shouldWipeChannelOnFailure(
    error: Throwable,
    hasChannelReadAccess: () -> Boolean,
): Boolean = when (error) {
    is ContractError.Unauthenticated, is ContractError.Expired -> true
    is ContractError.Forbidden -> !hasChannelReadAccess()
    else -> false
}

private fun JSONObject.toChannelSummary(): LiveChannelSummary {
    val members = optJSONArray("memberAccountIds") ?: JSONArray()
    return LiveChannelSummary(
        channelId = getString("channelId"),
        type = ChannelType.entries.firstOrNull { it.name == optString("type") } ?: ChannelType.FAMILY,
        title = optString("title", getString("channelId")),
        profileId = optString("profileId").takeIf { it.isNotBlank() && it != "null" },
        engagementId = optString("engagementId").takeIf { it.isNotBlank() && it != "null" },
        myRole = ChannelMembershipRole.entries.firstOrNull { it.name == optString("myRole") } ?: ChannelMembershipRole.MEMBER,
        memberAccountIds = (0 until members.length()).mapNotNull { members.optString(it).takeIf(String::isNotBlank) },
        joinedAtEpochMillis = optLong("joinedAtEpochMillis", 0L),
        expiresAtEpochMillis = if (isNull("expiresAtEpochMillis")) null else optLong("expiresAtEpochMillis"),
        muted = optBoolean("muted", false),
        lastReadAtEpochMillis = optLong("lastReadAtEpochMillis", 0L),
        unreadCount = optInt("unreadCount", 0),
        lastMessagePreview = optString("lastMessagePreview").takeIf { it.isNotBlank() && it != "null" },
        lastMessageAtEpochMillis = if (isNull("lastMessageAtEpochMillis")) null else optLong("lastMessageAtEpochMillis"),
    )
}

private fun JSONObject.toChannelInvite(): LiveChannelInvite = LiveChannelInvite(
    channelId = getString("channelId"),
    channelTitle = optString("channelTitle", getString("channelId")),
    channelType = ChannelType.entries.firstOrNull { it.name == optString("channelType") } ?: ChannelType.FAMILY,
    invitedByAccountId = optString("invitedByAccountId"),
    role = ChannelMembershipRole.entries.firstOrNull { it.name == optString("role") } ?: ChannelMembershipRole.MEMBER,
    createdAtEpochMillis = optLong("createdAtEpochMillis", 0L),
)

private fun DocumentSnapshot.toLiveChatMessage(channelId: String): LiveChatMessage? {
    val msgId = getString("messageId") ?: id
    val clientId = getString("clientMessageId") ?: return null
    val sender = getString("senderAccountId") ?: return null
    val type = LiveChatMessageType.entries.firstOrNull { it.name == getString("type") } ?: LiveChatMessageType.TEXT
    val sentAt = getLong("sentAtEpochMillis") ?: return null
    val src = get("sourceRef") as? Map<*, *>
    return LiveChatMessage(
        messageId = msgId,
        channelId = channelId,
        clientMessageId = clientId,
        senderAccountId = sender,
        type = type,
        text = getString("text"),
        replyToMessageId = getString("replyToMessageId"),
        mediaDocumentId = getString("mediaDocumentId"),
        mediaMimeType = getString("mediaMimeType"),
        mediaSizeBytes = getLong("mediaSizeBytes"),
        mediaDurationMs = getLong("mediaDurationMs"),
        sourceType = src?.get("sourceType") as? String,
        sourceId = src?.get("sourceId") as? String,
        sourceScope = src?.get("scope") as? String,
        sourceProfileId = src?.get("profileId") as? String,
        locationShareId = getString("locationShareId"),
        callId = getString("callId"),
        callStatus = CallStatus.entries.firstOrNull { it.name == getString("callStatus") },
        callEndReason = CallEndReason.entries.firstOrNull { it.name == getString("callEndReason") },
        callMediaType = CallMediaType.entries.firstOrNull { it.name == getString("callMediaType") },
        sentAtEpochMillis = sentAt,
        deliveryStatus = OutboxDeliveryStatus.SENT,
    )
}

private fun JSONObject.toLiveChatMessage(channelId: String): LiveChatMessage {
    val src = optJSONObject("sourceRef")
    return LiveChatMessage(
        messageId = getString("messageId"),
        channelId = channelId,
        clientMessageId = getString("clientMessageId"),
        senderAccountId = getString("senderAccountId"),
        type = LiveChatMessageType.entries.firstOrNull { it.name == optString("type") } ?: LiveChatMessageType.TEXT,
        text = optString("text").takeIf { it.isNotBlank() && it != "null" },
        replyToMessageId = optString("replyToMessageId").takeIf { it.isNotBlank() && it != "null" },
        mediaDocumentId = optString("mediaDocumentId").takeIf { it.isNotBlank() && it != "null" },
        mediaMimeType = optString("mediaMimeType").takeIf { it.isNotBlank() && it != "null" },
        mediaSizeBytes = if (isNull("mediaSizeBytes")) null else optLong("mediaSizeBytes"),
        mediaDurationMs = if (isNull("mediaDurationMs")) null else optLong("mediaDurationMs"),
        sourceType = src?.optString("sourceType")?.takeIf { it.isNotBlank() && it != "null" },
        sourceId = src?.optString("sourceId")?.takeIf { it.isNotBlank() && it != "null" },
        sourceScope = src?.optString("scope")?.takeIf { it.isNotBlank() && it != "null" },
        sourceProfileId = src?.optString("profileId")?.takeIf { it.isNotBlank() && it != "null" },
        locationShareId = optString("locationShareId").takeIf { it.isNotBlank() && it != "null" },
        callId = optString("callId").takeIf { it.isNotBlank() && it != "null" },
        callStatus = CallStatus.entries.firstOrNull { it.name == optString("callStatus") },
        callEndReason = CallEndReason.entries.firstOrNull { it.name == optString("callEndReason") },
        callMediaType = CallMediaType.entries.firstOrNull { it.name == optString("callMediaType") },
        sentAtEpochMillis = optLong("sentAtEpochMillis", System.currentTimeMillis()),
        deliveryStatus = OutboxDeliveryStatus.SENT,
    )
}

private fun LiveChatMessage.toCacheRow(accountId: String) = ChatCachedMessageRow(
    accountId = accountId, channelId = channelId, messageId = messageId,
    clientMessageId = clientMessageId, senderAccountId = senderAccountId, type = type.name,
    text = text, replyToMessageId = replyToMessageId, mediaDocumentId = mediaDocumentId,
    mediaMimeType = mediaMimeType, mediaSizeBytes = mediaSizeBytes, mediaDurationMs = mediaDurationMs,
    sourceType = sourceType, sourceId = sourceId, sourceScope = sourceScope, sourceProfileId = sourceProfileId,
    locationShareId = locationShareId, callId = callId, callStatus = callStatus?.name,
    callEndReason = callEndReason?.name, callMediaType = callMediaType?.name,
    sentAtEpochMillis = sentAtEpochMillis,
)

private fun ChatCachedMessageRow.toModel() = LiveChatMessage(
    messageId = messageId, channelId = channelId, clientMessageId = clientMessageId,
    senderAccountId = senderAccountId,
    type = LiveChatMessageType.entries.firstOrNull { it.name == type } ?: LiveChatMessageType.TEXT,
    text = text, replyToMessageId = replyToMessageId, mediaDocumentId = mediaDocumentId,
    mediaMimeType = mediaMimeType, mediaSizeBytes = mediaSizeBytes, mediaDurationMs = mediaDurationMs,
    sourceType = sourceType, sourceId = sourceId, sourceScope = sourceScope, sourceProfileId = sourceProfileId,
    locationShareId = locationShareId, callId = callId,
    callStatus = CallStatus.entries.firstOrNull { it.name == callStatus },
    callEndReason = CallEndReason.entries.firstOrNull { it.name == callEndReason },
    callMediaType = CallMediaType.entries.firstOrNull { it.name == callMediaType },
    sentAtEpochMillis = sentAtEpochMillis,
    deliveryStatus = OutboxDeliveryStatus.SENT,
)

private fun ChatOutboxRow.toModel() = LiveChatMessage(
    messageId = "outbox-$clientMessageId", channelId = channelId, clientMessageId = clientMessageId,
    senderAccountId = accountId,
    type = LiveChatMessageType.entries.firstOrNull { it.name == type } ?: LiveChatMessageType.TEXT,
    text = text, replyToMessageId = replyToMessageId, mediaDocumentId = mediaDocumentId,
    mediaMimeType = mediaMimeType, mediaSizeBytes = mediaSizeBytes, mediaDurationMs = mediaDurationMs,
    sourceType = sourceType, sourceId = sourceId, sourceScope = sourceScope, sourceProfileId = sourceProfileId,
    locationShareId = locationShareId, callId = callId,
    callStatus = CallStatus.entries.firstOrNull { it.name == callStatus },
    callEndReason = CallEndReason.entries.firstOrNull { it.name == callEndReason },
    callMediaType = CallMediaType.entries.firstOrNull { it.name == callMediaType },
    sentAtEpochMillis = createdAt,
    deliveryStatus = OutboxDeliveryStatus.entries.firstOrNull { it.name == status } ?: OutboxDeliveryStatus.QUEUED,
    errorHint = errorHint,
)
