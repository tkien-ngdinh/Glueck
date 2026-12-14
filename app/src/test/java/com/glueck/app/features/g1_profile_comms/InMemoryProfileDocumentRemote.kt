package com.glueck.app.features.g1_profile_comms

import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.HealthHistoryEntry
import com.glueck.app.core.contracts.MedicalDocument
import com.glueck.app.core.contracts.Profile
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

    override suspend fun readProfile(profileId: String) = profiles[profileId]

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

    override suspend fun listDocuments(targetId: String, scopes: Set<CareScope>) =
        documents.values.filter { it.first.targetId == targetId && it.first.scope in scopes }

    override suspend fun createDocument(document: StoredDocument) {
        if (document.first.documentId in documents) throw ContractError.Conflict()
        documents[document.first.documentId] = document
    }

    override suspend fun updateDocument(documentId: String, change: (StoredDocument) -> StoredDocument): StoredDocument {
        if (failNextUpdate) {
            failNextUpdate = false
            throw ContractError.Network()
        }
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
