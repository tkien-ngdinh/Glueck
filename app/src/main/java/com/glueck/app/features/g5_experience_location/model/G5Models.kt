package com.glueck.app.features.g5_experience_location.model

import com.glueck.app.core.navigation.ScreenId

data class EmergencyContact(
    val name: String,
    val relation: String,
    val phone: String,
)

data class EmergencyCardSnapshot(
    val profileId: String,
    val displayName: String,
    val bloodType: String,
    val allergies: List<String>,
    val conditions: List<String>,
    val activeMedications: List<String>,
    val latestVitalsSummary: String?,
    val contacts: List<EmergencyContact>,
    val sourceUpdatedAtEpochMillis: Long,
    val isStaleSource: Boolean,
    val lockScreenShareEnabled: Boolean = false,
)

data class EmergencyCardUpdate(
    val profileId: String,
    val displayName: String,
    val bloodType: String,
    val allergies: List<String>,
    val conditions: List<String>,
    val contacts: List<EmergencyContact>,
    val lockScreenShareEnabled: Boolean,
)

data class ShortEmergencyCard(
    val profileId: String,
    val title: String,
    val subtitle: String,
    val summaryLines: List<String>,
    val isStaleSource: Boolean,
    val sourceUpdatedAtEpochMillis: Long,
)

enum class QueueCategory {
    MEDICATION,
    HEALTH,
    SYNC,
    LOCATION,
}

data class FamilyQueueItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val category: QueueCategory,
    val urgent: Boolean,
    val targetScreen: ScreenId,
    val priorityReason: String? = null,
    val priorityOrder: Int = 100,
    val timeLabel: String? = null,
)

data class HomeProfileOption(
    val profileId: String,
    val displayName: String,
)

data class WidgetPreviewData(
    val profileName: String,
    val nextMedicationTitle: String?,
    val nextMedicationTime: String?,
    val pendingSyncCount: Int,
    val conflictCount: Int,
    val activeLocationShareCount: Int,
)

data class FamilyHomeSnapshot(
    val profileId: String,
    val profileName: String,
    val queue: List<FamilyQueueItem>,
    val widget: WidgetPreviewData,
    val availableProfiles: List<HomeProfileOption> = emptyList(),
)

enum class AssistantActionKind {
    CREATE_MEDICATION_REMINDER,
    LOG_VITAL_NOTE,
    OPEN_EMERGENCY_CARD,
    CHECK_CABINET_STOCK,
    VIEW_TODAY_SCHEDULE,
    OPEN_TRUSTED_READING,
}

data class AssistantActionItem(
    val title: String,
    val subtitle: String,
    val trailing: String,
)

data class AssistantPendingAction(
    val actionId: String,
    val kind: AssistantActionKind,
    val title: String,
    val summary: String,
    val detail: String,
    val targetScreen: ScreenId? = null,
    val items: List<AssistantActionItem> = emptyList(),
    val requestId: String = "",
    val profileId: String = "",
    val targetId: String = "",
    val expiresAtEpochMillis: Long? = null,
    val requiresConfirmation: Boolean = true,
)

data class AssistantMessage(
    val messageId: String,
    val isFromUser: Boolean,
    val text: String,
    val timestampEpochMillis: Long,
    val pendingAction: AssistantPendingAction? = null,
    /** Null while awaiting user decision; true when confirmed, false when cancelled. */
    val actionConfirmed: Boolean? = null,
    val isAiGenerated: Boolean = false,
    val isSimulated: Boolean = false,
    val safetyFiltered: Boolean = false,
)

class AiConsentRequiredException(
    message: String = "AI consent is disabled in C16",
) : Exception(message)

data class ArticleAiSummary(
    val articleId: String,
    val version: String,
    val language: String,
    val contentHash: String,
    val summaryText: String,
    val fromCache: Boolean,
    val model: String,
    val generatedAtEpochMs: Long,
)

enum class ReadingTopic {
    ALL,
    ELDERLY_CARE,
    MEDICATION_SAFETY,
    CHRONIC_CARE,
    FALL_PREVENTION,
}

data class TrustedArticle(
    val articleId: String,
    val title: String,
    val summary: String,
    val body: String,
    val topic: ReadingTopic,
    val sourceOrganization: String,
    val verifiedBy: String,
    val publishedDateLabel: String,
    val referenceCode: String,
    val readMinutes: Int,
    val sourceUrl: String = "",
    val targetAgeGroup: String = "ALL",
    val isRead: Boolean = false,
)

interface EmergencyCardRepository {
    suspend fun loadEmergencyCard(
        actorId: String,
        profileId: String,
        simulateStale: Boolean = false,
    ): Result<EmergencyCardSnapshot>

    suspend fun saveEmergencyCard(
        actorId: String,
        update: EmergencyCardUpdate,
    ): Result<EmergencyCardSnapshot>

    suspend fun setLockScreenShareEnabled(
        actorId: String,
        profileId: String,
        enabled: Boolean,
    ): Result<EmergencyCardSnapshot>
}

interface FamilyHomeRepository {
    suspend fun loadHomeSnapshot(
        actorId: String,
        profileId: String,
        pendingSyncCount: Int,
        conflictCount: Int,
    ): Result<FamilyHomeSnapshot>
}

interface VietnameseAssistantRepository {
    suspend fun ask(
        actorId: String,
        profileId: String,
        query: String,
    ): Result<AssistantMessage>

    suspend fun confirmAction(
        actorId: String,
        profileId: String,
        action: AssistantPendingAction,
    ): Result<String>
}

data class ArticleReadingState(
    val articleId: String,
    val isBookmarked: Boolean = false,
    val scrollItemIndex: Int = 0,
    val scrollOffsetPx: Int = 0,
)

data class TopicPreference(
    val topic: ReadingTopic,
    val hidden: Boolean = false,
    val reducedFrequency: Boolean = false,
    val reasonLabel: String = "",
)

interface TrustedReadingRepository {
    suspend fun listArticles(
        topic: ReadingTopic = ReadingTopic.ALL,
        ageGroup: String? = null,
    ): Result<List<TrustedArticle>>

    suspend fun markArticleRead(articleId: String): Result<Unit> = Result.success(Unit)

    suspend fun getReadingStates(): Map<String, ArticleReadingState> = emptyMap()

    suspend fun setBookmarked(articleId: String, bookmarked: Boolean): Result<Unit> = Result.success(Unit)

    suspend fun saveScrollPosition(articleId: String, itemIndex: Int, offsetPx: Int): Result<Unit> = Result.success(Unit)

    suspend fun getTopicPreferences(): Map<ReadingTopic, TopicPreference> = emptyMap()

    suspend fun setTopicPreference(preference: TopicPreference): Result<Unit> = Result.success(Unit)

    suspend fun clearTopicPreference(topic: ReadingTopic): Result<Unit> = Result.success(Unit)

    suspend fun getCachedSummary(
        article: TrustedArticle,
        language: String = "vi",
    ): ArticleAiSummary? = null

    suspend fun summarizeArticle(
        article: TrustedArticle,
        language: String = "vi",
        forceRefresh: Boolean = false,
    ): Result<ArticleAiSummary> =
        Result.failure(com.glueck.app.core.contracts.ContractError.NotFound("AI summary not configured"))
}
