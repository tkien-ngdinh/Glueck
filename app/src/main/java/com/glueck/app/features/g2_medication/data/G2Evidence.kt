package com.glueck.app.features.g2_medication.data

import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.DocumentRevisionRef
import com.glueck.app.core.contracts.DocumentContentSource
import com.glueck.app.core.contracts.DocumentQuery
import com.glueck.app.core.contracts.DocumentRepository
import com.glueck.app.core.contracts.DocumentStatus
import com.glueck.app.core.contracts.DocumentType
import com.glueck.app.core.contracts.MedicalDocument
import com.glueck.app.core.contracts.NewDocument
import com.glueck.app.core.contracts.SourceRef
import com.glueck.app.core.contracts.SourceType
import javax.inject.Inject

internal data class EvidenceInput(
    val title: String,
    val mimeType: String,
    val content: DocumentContentSource,
    val uri: android.net.Uri? = null,
)

internal class G2Evidence @Inject constructor(private val documents: DocumentRepository) {
    suspend fun attach(
        profileId: String,
        attachmentId: String,
        source: SourceRef,
        scope: CareScope,
        type: DocumentType,
        input: EvidenceInput,
    ): MedicalDocument {
        val document = documents.addDocument(
            NewDocument(attachmentId, profileId, scope, type, input.title, input.mimeType),
            input.content,
        ).getOrThrow()
        val linked = if (source in document.links) document else documents.link(document.documentId, source).getOrThrow()
        if (linked.revision == 1L) return linked
        // The request uploaded revision 1. C01 may return newer metadata on replay.
        return documents.revisions(linked.documentId).getOrThrow()
            .firstOrNull { it.revision == 1L && it.status == DocumentStatus.AVAILABLE }
            ?.copy(links = linked.links) ?: throw ContractError.NotFound()
    }

    suspend fun certificate(profileId: String, source: SourceRef, ref: DocumentRevisionRef): EvidenceInput =
        open(EvidenceSource(profileId, CareScope.VACCINATION, DocumentType.VACCINATION_CERTIFICATE, source, ref))

    /** The bytes at the pinned revision, once the document proves to be the paper [paper] describes. */
    suspend fun open(paper: EvidenceSource): EvidenceInput {
        val ref = paper.ref
        val document = documents.document(ref.documentId).getOrThrow()
        if (document.targetId != paper.targetId || document.scope != paper.scope ||
            document.type != paper.type || paper.source !in document.links
        ) throw ContractError.Forbidden()
        val revision = documents.revisions(ref.documentId).getOrThrow().find { it.revision == ref.revision }
            ?: throw ContractError.NotFound()
        // Fetch through C01 at the pinned revision, which rechecks read access itself.
        val bytes = documents.openContent(ref.documentId, ref.revision).getOrThrow().use { it.readBytes() }
        return EvidenceInput(revision.title, revision.mimeType, DocumentContentSource { bytes.inputStream() })
    }

    /**
     * C05 bill photos by purchase ID. The household copy comes first, since every member of the cabinet may open it.
     * Bills without one (saved before #131, or whose copy is still owed) fall back to the original of [profileId].
     */
    suspend fun receipts(householdId: String, profileId: String?): Map<String, EvidenceSource> {
        val household = receiptsOf(householdId, CareScope.HOUSEHOLD_INVENTORY)
        val profile = profileId?.let { g2Result { receiptsOf(it, CareScope.MEDICATION) }.getOrNull() }.orEmpty()
        return profile + household
    }

    suspend fun hasHouseholdReceipt(householdId: String, purchaseId: String): Boolean =
        purchaseId in receiptsOf(householdId, CareScope.HOUSEHOLD_INVENTORY)

    private suspend fun receiptsOf(targetId: String, scope: CareScope): Map<String, EvidenceSource> =
        documents.documents(DocumentQuery(targetId, setOf(DocumentType.PURCHASE_RECEIPT))).getOrThrow()
            .filter { it.scope == scope && it.status == DocumentStatus.AVAILABLE }
            .flatMap { document ->
                document.links.filter { it.sourceType == SourceType.STOCK_RECEIPT }.map { link ->
                    // The bill was confirmed against the first revision, like every G2 attachment.
                    link.sourceId to EvidenceSource(targetId, scope, document.type, link, DocumentRevisionRef(document.documentId, 1L))
                }
            }.toMap()

    suspend fun linked(profileId: String, type: DocumentType, source: SourceRef): List<MedicalDocument> =
        documents.documents(DocumentQuery(profileId, setOf(type), linkedTo = source)).getOrThrow()
}
