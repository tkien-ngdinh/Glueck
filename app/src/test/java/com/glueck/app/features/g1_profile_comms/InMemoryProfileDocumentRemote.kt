package com.glueck.app.features.g1_profile_comms

import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.HealthHistoryEntry
import com.glueck.app.core.contracts.MedicalDocument
import com.glueck.app.core.contracts.Profile
import com.glueck.app.features.g1_profile_comms.data.DocumentListFilter
import com.glueck.app.features.g1_profile_comms.data.ProfileDocumentRemote
import com.glueck.app.features.g1_profile_comms.data.StoredDocument

/** Stands in for Firestore and Storage: no rules, so every permission check is the repository's. */
internal class InMemoryProfileDocumentRemote : ProfileDocumentRemote {
    val profiles = linkedMapOf<String, Profile>()
    val health = linkedMapOf<Pair<String, String>, List<HealthHistoryEntry>>()
    val documents = linkedMapOf<String, StoredDocument>()
    val blobs = linkedMapOf<Pair<String, Long>, ByteArray>()

    /** Makes the next [putContent] fail, like a dropped connection. */
    var failNextUpload = false
    var contentWrites = 0

    /** Makes the next [updateDocument] fail, like an app that dies after the bytes were stored. */
    var failNextUpdate = false

    /** Runs inside [putContent], to change the session while a remote call is in flight. */
    var duringPut: (suspend () -> Unit)? = null
    val statusWrites = mutableListOf<com.glueck.app.core.contracts.DocumentStatus>()

    var refusedMime: String? = null

    override fun acceptsMime(mimeType: String) = mimeType != refusedMime

    var profileReads = 0

    override suspend fun readProfile(profileId: String): Profile? {
        profileReads++
        return profiles[profileId]
    }

    override suspend fun updateProfile(profileId: String, change: (Profile) -> Profile): Profile {
        val current = profiles[profileId] ?: throw ContractError.NotFound()
        return change(current).also { profiles[profileId] = it }
    }

    override suspend fun readHealth(profileId: String) =
        health.filterKeys { it.first == profileId }.values.toList()

    override suspend fun readHealthEntry(profileId: String, entryId: String) = health[profileId to entryId]

    override suspend fun updateHealthEntry(
        profileId: String,
        entryId: String,
        change: (List<HealthHistoryEntry>?) -> List<HealthHistoryEntry>,
    ) = change(health[profileId to entryId]).also { health[profileId to entryId] = it }

    override suspend fun readDocument(documentId: String) = documents[documentId]

    /** Every filter that was asked, so a test can check what the repository sent. */
    val listFilters = mutableListOf<Set<DocumentListFilter>>()

    override suspend fun listDocuments(targetId: String, filters: Set<DocumentListFilter>): List<StoredDocument> {
        listFilters += filters
        return documents.values.filter { doc ->
            doc.first.targetId == targetId && filters.any {
                it.scope == doc.first.scope && (it.anyEngagement || it.engagementId == doc.first.engagementId) &&
                    (it.createdByAccountId == null || it.createdByAccountId == doc.first.recordedByAccountId)
            }
        }
    }

    /** Runs just before a write is applied, like a session change racing the commit. */
    var beforeCommit: (suspend () -> Unit)? = null

    /** Runs after the guard has passed: the commit has left the device but is not acknowledged yet. */
    var afterGuard: (suspend () -> Unit)? = null

    override suspend fun createDocument(document: StoredDocument, guard: () -> Unit) {
        beforeCommit?.invoke()
        guard()
        afterGuard?.invoke()
        if (document.first.documentId in documents) throw ContractError.Conflict()
        documents[document.first.documentId] = document
    }

    override suspend fun updateDocument(documentId: String, change: (StoredDocument) -> StoredDocument): StoredDocument {
        if (failNextUpdate) {
            failNextUpdate = false
            throw ContractError.Network()
        }
        beforeCommit?.invoke()
        val current = documents[documentId] ?: throw ContractError.Forbidden()
        return change(current).also {
            documents[documentId] = it
            statusWrites += it.latest.status
        }
    }

    override suspend fun putContent(document: MedicalDocument, bytes: ByteArray) {
        if (failNextUpload) {
            failNextUpload = false
            throw ContractError.Network()
        }
        duringPut?.invoke()
        contentWrites++
        blobs[document.documentId to document.revision] = bytes
    }

    override suspend fun readContent(document: MedicalDocument) =
        blobs[document.documentId to document.revision] ?: throw ContractError.NotFound()
}
