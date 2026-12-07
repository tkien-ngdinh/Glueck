package com.glueck.app.features.g1_profile_comms.data

import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.DocumentContentSource
import com.glueck.app.core.contracts.DocumentQuery
import com.glueck.app.core.contracts.DocumentRepository
import com.glueck.app.core.contracts.HealthHistoryDraft
import com.glueck.app.core.contracts.NewDocument
import com.glueck.app.core.contracts.ProfileRepository
import com.glueck.app.core.contracts.ProfileUpdate
import com.glueck.app.core.contracts.SourceRef
import com.glueck.app.core.contracts.TimelineAdapter
import com.glueck.app.core.contracts.TimelineEvent
import com.glueck.app.core.contracts.TimelineQuery
import com.glueck.app.core.contracts.TimelineWithdrawal

/** Used in EMULATOR/FIREBASE until the real C01 source exists (#55); never falls back to fake data. */
internal object UnavailableProfileDocumentSource : ProfileRepository, DocumentRepository, TimelineAdapter {
    private fun <T> unavailable(): Result<T> =
        Result.failure(ContractError.NotFound("G1 profile/document source is not configured"))

    override suspend fun visibleProfiles() = unavailable<Nothing>()
    override suspend fun profile(profileId: String) = unavailable<Nothing>()
    override suspend fun updateProfile(profileId: String, baseRevision: Long, update: ProfileUpdate) =
        unavailable<Nothing>()
    override suspend fun healthHistory(profileId: String) = unavailable<Nothing>()
    override suspend fun saveHealthHistory(profileId: String, draft: HealthHistoryDraft, baseRevision: Long?) =
        unavailable<Nothing>()
    override suspend fun healthHistoryRevisions(profileId: String, entryId: String) = unavailable<Nothing>()

    override suspend fun addDocument(request: NewDocument, content: DocumentContentSource) = unavailable<Nothing>()
    override suspend fun replaceContent(
        documentId: String,
        baseRevision: Long,
        mimeType: String,
        content: DocumentContentSource,
    ) = unavailable<Nothing>()
    override suspend fun document(documentId: String) = unavailable<Nothing>()
    override suspend fun documents(query: DocumentQuery) = unavailable<Nothing>()
    override suspend fun revisions(documentId: String) = unavailable<Nothing>()
    override suspend fun openContent(documentId: String, revision: Long?) = unavailable<Nothing>()
    override suspend fun link(documentId: String, source: SourceRef) = unavailable<Nothing>()
    override suspend fun unlink(documentId: String, source: SourceRef) = unavailable<Nothing>()

    override suspend fun publish(event: TimelineEvent) = unavailable<Nothing>()
    override suspend fun withdraw(withdrawal: TimelineWithdrawal) = unavailable<Nothing>()
    override suspend fun timeline(query: TimelineQuery) = unavailable<Nothing>()
}
