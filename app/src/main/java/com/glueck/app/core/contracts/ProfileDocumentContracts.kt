package com.glueck.app.core.contracts

import java.io.InputStream

/*
 * C01 Profile, Document and Timeline API, owned by G1. Spec: docs/contracts/C01_profile_document.md
 *
 * - The actor always comes from the T01 session, never from a parameter.
 * - Calls are authorized through C02 [AccessChecker] on (targetId, CareScope, CareAction, engagementId),
 *   except CARE_CHAT, which is authorized per channel, action and item through [ChannelAccessChecker].
 * - targetId is a profile ID, a household ID for HOUSEHOLD_INVENTORY / SHARED_ASSETS,
 *   or a channel ID for CARE_CHAT.
 * - engagementId ties a record to a C10 support engagement; null means it is not tied to one.
 * - Times are UTC epoch milliseconds. Failures use [ContractError].
 */

/** C25 channel policy, to be implemented by G3. Must reflect the current state on every call. */
fun interface ChannelAccessChecker {
    /**
     * False for unknown channels, outsiders, and members who left or were removed.
     *
     * With [item] = null the question is about the channel itself: READ to list it, WRITE to add
     * something new. With an [item], the policy must also apply:
     * - READ: only history the member may see (by default from the time they joined, based on when
     *   the message carrying the item was sent); an item not sent yet is visible to its creator only.
     * - WRITE: change or remove that item; its creator or a channel administrator with write access.
     */
    suspend fun canAccess(channelId: String, accountId: String, action: CareAction, item: ChannelItemRef?): Boolean
}

/** A stored thing inside a channel: an uploaded document or a published timeline source. */
data class ChannelItemRef(
    val source: SourceRef,
    val createdByAccountId: String,
)

/** Declared profile data. All calls require PROFILE_CORE. */
interface ProfileRepository {
    /** Returns the signed-in account's primary profile, creating it if needed. */
    suspend fun ensurePrimaryProfile(displayName: String): Result<Profile> =
        Result.failure(ContractError.Forbidden())

    /** Profiles the signed-in account may currently read. */
    suspend fun visibleProfiles(): Result<List<Profile>>

    suspend fun profile(profileId: String): Result<Profile>

    /** Fails with [ContractError.Conflict] when [baseRevision] is not the current revision. */
    suspend fun updateProfile(profileId: String, baseRevision: Long, update: ProfileUpdate): Result<Profile>

    /** Latest revision of each entry, including inactive ones. */
    suspend fun healthHistory(profileId: String): Result<List<HealthHistoryEntry>>

    /** Creates ([baseRevision] = null) or revises an entry; earlier revisions are kept. */
    suspend fun saveHealthHistory(
        profileId: String,
        draft: HealthHistoryDraft,
        baseRevision: Long?,
    ): Result<HealthHistoryEntry>

    /** All revisions of one entry, oldest first. */
    suspend fun healthHistoryRevisions(profileId: String, entryId: String): Result<List<HealthHistoryEntry>>
}

/**
 * One shared document store. Permission follows [MedicalDocument.scope].
 * No URL or storage path is ever exposed: bytes are read through [openContent], which re-checks access.
 */
interface DocumentRepository {
    /**
     * Stores a new document. [NewDocument.documentId] is a caller-generated stable ID:
     * retrying the same request returns the stored document, different content is a Conflict.
     */
    suspend fun addDocument(request: NewDocument, content: DocumentContentSource): Result<MedicalDocument>

    /** Adds a new content revision; earlier revisions stay readable. */
    suspend fun replaceContent(
        documentId: String,
        baseRevision: Long,
        mimeType: String,
        content: DocumentContentSource,
    ): Result<MedicalDocument>

    /** Unknown and forbidden IDs both return [ContractError.Forbidden]. */
    suspend fun document(documentId: String): Result<MedicalDocument>

    /** Only documents in scopes the actor may read. */
    suspend fun documents(query: DocumentQuery): Result<List<MedicalDocument>>

    /** All revisions of one document, oldest first. */
    suspend fun revisions(documentId: String): Result<List<MedicalDocument>>

    /** The caller closes the stream. [revision] = null reads the latest one. */
    suspend fun openContent(documentId: String, revision: Long? = null): Result<InputStream>

    /** Attaches a document to a prescription, visit, event... Idempotent; grants no access. */
    suspend fun link(documentId: String, source: SourceRef): Result<MedicalDocument>

    /** Removes the link only. The file and its other links are kept. Idempotent. */
    suspend fun unlink(documentId: String, source: SourceRef): Result<MedicalDocument>
}

/** Timeline of references owned by other domains. G1 never copies the source record. */
interface TimelineAdapter {
    /**
     * Upserts one item per (targetId, source). A higher [TimelineEvent.sourceRevision] replaces
     * the item, an identical retry is a no-op, anything older or different is a Conflict.
     */
    suspend fun publish(event: TimelineEvent): Result<TimelineItem>

    /**
     * Removes the item of a deleted or cancelled source and remembers the revision, so a late
     * [publish] at that revision or older is a Conflict. A withdrawal older than the published
     * item is a Conflict and removes nothing. Idempotent.
     */
    suspend fun withdraw(withdrawal: TimelineWithdrawal): Result<Unit>

    /** Newest first, filtered to scopes the actor may read. */
    suspend fun timeline(query: TimelineQuery): Result<TimelinePage>
}

data class Profile(
    val profileId: String,
    val householdId: String?,
    val displayName: String,
    val birthYear: Int?,
    val revision: Long,
    val updatedByAccountId: String,
    val updatedAtEpochMillis: Long,
)

data class ProfileUpdate(
    val displayName: String,
    val birthYear: Int?,
)

enum class HealthHistoryKind { ALLERGY, CONDITION, SURGERY, FAMILY_HISTORY, OTHER }

/** Where a declared fact came from. Neither value means a clinician verified it. */
enum class RecordSourceKind { USER_DECLARED, FROM_DOCUMENT }

data class HealthHistoryDraft(
    /** Caller-generated stable ID. */
    val entryId: String,
    val kind: HealthHistoryKind,
    val text: String,
    val sourceKind: RecordSourceKind,
    /**
     * Exact evidence revision. Required for FROM_DOCUMENT and null otherwise; must belong to
     * the same profile and be readable by the actor.
     */
    val sourceDocument: DocumentRevisionRef? = null,
    /** False marks the entry as no longer applicable without erasing it. */
    val isActive: Boolean = true,
)

data class HealthHistoryEntry(
    val profileId: String,
    val draft: HealthHistoryDraft,
    val revision: Long,
    val recordedByAccountId: String,
    val recordedAtEpochMillis: Long,
)

data class DocumentRevisionRef(
    val documentId: String,
    val revision: Long,
)

enum class DocumentType(val allowedScopes: Set<CareScope>) {
    PRESCRIPTION(setOf(CareScope.MEDICATION)),
    PURCHASE_RECEIPT(setOf(CareScope.MEDICATION, CareScope.HOUSEHOLD_INVENTORY)),
    VACCINATION_CERTIFICATE(setOf(CareScope.VACCINATION)),
    VISIT_NOTE(setOf(CareScope.VISITS_REPORTS)),
    VISIT_REPORT_PDF(setOf(CareScope.VISITS_REPORTS)),
    CHAT_MEDIA(setOf(CareScope.CARE_CHAT)),
    ASSET_CONDITION_PHOTO(setOf(CareScope.SHARED_ASSETS)),
    OTHER(setOf(CareScope.PROFILE_CORE)),
}

enum class DocumentStatus { PENDING_UPLOAD, UPLOADING, FAILED, AVAILABLE }

fun interface DocumentContentSource {
    /** Must return a fresh stream on each call so uploads can retry. */
    fun open(): InputStream
}

data class NewDocument(
    val documentId: String,
    val targetId: String,
    val scope: CareScope,
    val type: DocumentType,
    val title: String,
    val mimeType: String,
    val engagementId: String? = null,
)

data class MedicalDocument(
    val documentId: String,
    val targetId: String,
    val scope: CareScope,
    val type: DocumentType,
    val title: String,
    val mimeType: String,
    val sizeBytes: Long,
    val checksumSha256: String,
    val status: DocumentStatus,
    /** Content revision; linking does not change it. */
    val revision: Long,
    val recordedByAccountId: String,
    val recordedAtEpochMillis: Long,
    val links: Set<SourceRef> = emptySet(),
    val engagementId: String? = null,
)

data class DocumentQuery(
    val targetId: String,
    /** Empty means every type. */
    val types: Set<DocumentType> = emptySet(),
    val linkedTo: SourceRef? = null,
)

/** Owner-domain record kind. [allowedScopes] limits how a timeline item can be labelled. */
enum class SourceType(val allowedScopes: Set<CareScope>) {
    HEALTH_HISTORY(setOf(CareScope.PROFILE_CORE)),
    DOCUMENT(DocumentType.entries.flatMap { it.allowedScopes }.toSet()),
    PRESCRIPTION(setOf(CareScope.MEDICATION)),
    MEDICATION_INTAKE(setOf(CareScope.MEDICATION)),
    STOCK_RECEIPT(setOf(CareScope.HOUSEHOLD_INVENTORY)),
    VACCINATION(setOf(CareScope.VACCINATION)),
    VISIT(setOf(CareScope.VISITS_REPORTS)),
    HEALTH_LOG(setOf(CareScope.HEALTH_TRACKING)),
    MATERNAL_CHILD_EVENT(setOf(CareScope.MATERNAL_CHILD)),
    CHAT_MESSAGE(setOf(CareScope.CARE_CHAT)),
    CARE_TASK(setOf(CareScope.CARE_TASKS_HANDOFF)),
    ASSET_HANDOVER(setOf(CareScope.SHARED_ASSETS)),
}

/** [sourceId] is opaque to G1. */
data class SourceRef(
    val sourceType: SourceType,
    val sourceId: String,
)

data class TimelineEvent(
    val targetId: String,
    val scope: CareScope,
    val source: SourceRef,
    val sourceRevision: Long,
    val timestampUtcEpochMillis: Long,
    /** Short preview, visible to anyone who can read [scope]. Null shows the reference only. */
    val summary: String? = null,
    val engagementId: String? = null,
)

data class TimelineWithdrawal(
    val targetId: String,
    val scope: CareScope,
    val source: SourceRef,
    /** Source revision at which it was deleted or cancelled. */
    val sourceRevision: Long,
    val engagementId: String? = null,
)

data class TimelineItem(
    val itemId: String,
    val event: TimelineEvent,
    /** Who published the current revision. */
    val publishedByAccountId: String,
    /** Who first published this source; unchanged by later revisions, withdrawal and republishing. */
    val createdByAccountId: String,
)

data class TimelineQuery(
    val targetId: String,
    val fromInclusiveEpochMillis: Long? = null,
    val untilExclusiveEpochMillis: Long? = null,
    /** Empty means every source type. */
    val sourceTypes: Set<SourceType> = emptySet(),
    val after: TimelineCursor? = null,
    val limit: Int = 50,
)

data class TimelineCursor(
    val timestampUtcEpochMillis: Long,
    val itemId: String,
)

data class TimelinePage(
    val items: List<TimelineItem>,
    /** Null when there are no more items. */
    val nextCursor: TimelineCursor?,
)
