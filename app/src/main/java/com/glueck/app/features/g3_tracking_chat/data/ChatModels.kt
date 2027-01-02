package com.glueck.app.features.g3_tracking_chat.data

import com.glueck.app.core.contracts.CallEndReason
import com.glueck.app.core.contracts.CallMediaType
import com.glueck.app.core.contracts.CallStatus

internal const val CHAT_MAX_IMAGE_BYTES = 5L * 1024L * 1024L
internal const val CHAT_MAX_VIDEO_BYTES = 20L * 1024L * 1024L
internal const val CHAT_MAX_VIDEO_DURATION_MS = 30_000L
internal const val CHAT_MAX_VOICE_BYTES = 5L * 1024L * 1024L
internal const val CHAT_MAX_VOICE_DURATION_MS = 60_000L
internal const val CHAT_MAX_MEMBERS = 6

internal enum class LiveChatMessageType {
    TEXT,
    MEDIA_IMAGE,
    MEDIA_VIDEO,
    VOICE,
    DOCUMENT_REF,
    TASK_REF,
    LOCATION_CARD,
    CALL_CARD,
}

internal enum class OutboxDeliveryStatus {
    QUEUED,
    UPLOADING,
    FAILED,
    SENT,
}

internal data class LiveChannelSummary(
    val channelId: String,
    val type: ChannelType,
    val title: String,
    val profileId: String?,
    val engagementId: String?,
    val myRole: ChannelMembershipRole,
    val memberAccountIds: List<String>,
    val joinedAtEpochMillis: Long,
    val expiresAtEpochMillis: Long?,
    val muted: Boolean,
    val lastReadAtEpochMillis: Long,
    val unreadCount: Int,
    val lastMessagePreview: String?,
    val lastMessageAtEpochMillis: Long?,
)

internal data class LiveChannelInvite(
    val channelId: String,
    val channelTitle: String,
    val channelType: ChannelType,
    val invitedByAccountId: String,
    val role: ChannelMembershipRole,
    val createdAtEpochMillis: Long,
)

internal data class LiveChannelListSnapshot(
    val channels: List<LiveChannelSummary>,
    val pendingInvites: List<LiveChannelInvite>,
)

internal data class LiveChatMessage(
    val messageId: String,
    val channelId: String,
    val clientMessageId: String,
    val senderAccountId: String,
    val type: LiveChatMessageType,
    val text: String?,
    val replyToMessageId: String?,
    val mediaDocumentId: String?,
    val mediaMimeType: String?,
    val mediaSizeBytes: Long?,
    val mediaDurationMs: Long?,
    val sourceType: String?,
    val sourceId: String?,
    val sourceScope: String?,
    val sourceProfileId: String?,
    val locationShareId: String?,
    val callId: String?,
    val callStatus: CallStatus?,
    val callEndReason: CallEndReason?,
    val callMediaType: CallMediaType?,
    val sentAtEpochMillis: Long,
    val deliveryStatus: OutboxDeliveryStatus = OutboxDeliveryStatus.SENT,
    val errorHint: String? = null,
)

internal data class ChatMediaDraft(
    val type: LiveChatMessageType,
    val localFilePath: String,
    val mimeType: String,
    val sizeBytes: Long,
    val durationMs: Long? = null,
    val caption: String? = null,
    val replyToMessageId: String? = null,
)

internal fun validateChatMediaLimits(
    type: LiveChatMessageType,
    sizeBytes: Long,
    durationMs: Long?,
): String? = when (type) {
    LiveChatMessageType.MEDIA_IMAGE -> when {
        sizeBytes <= 0L -> "Empty image file"
        sizeBytes > CHAT_MAX_IMAGE_BYTES -> "Image exceeds 5 MB limit"
        else -> null
    }
    LiveChatMessageType.MEDIA_VIDEO -> when {
        sizeBytes <= 0L -> "Empty video file"
        sizeBytes > CHAT_MAX_VIDEO_BYTES -> "Video exceeds 20 MB limit"
        durationMs != null && (durationMs <= 0L || durationMs > CHAT_MAX_VIDEO_DURATION_MS) -> "Video exceeds 30s limit"
        else -> null
    }
    LiveChatMessageType.VOICE -> when {
        sizeBytes <= 0L -> "Empty voice recording"
        sizeBytes > CHAT_MAX_VOICE_BYTES -> "Voice note exceeds 5 MB limit"
        durationMs != null && (durationMs <= 0L || durationMs > CHAT_MAX_VOICE_DURATION_MS) -> "Voice note exceeds 60s limit"
        else -> null
    }
    else -> null
}
