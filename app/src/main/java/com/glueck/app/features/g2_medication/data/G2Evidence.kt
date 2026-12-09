package com.glueck.app.features.g2_medication.data

import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.DocumentContentSource
import com.glueck.app.core.contracts.DocumentQuery
import com.glueck.app.core.contracts.DocumentRepository
import com.glueck.app.core.contracts.DocumentType
import com.glueck.app.core.contracts.MedicalDocument
import com.glueck.app.core.contracts.NewDocument
import com.glueck.app.core.contracts.SourceRef
import javax.inject.Inject

internal data class EvidenceInput(
    val title: String,
    val mimeType: String,
    val content: DocumentContentSource,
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
        return documents.link(document.documentId, source).getOrThrow()
    }

    suspend fun linked(profileId: String, type: DocumentType, source: SourceRef): List<MedicalDocument> =
        documents.documents(DocumentQuery(profileId, setOf(type), linkedTo = source)).getOrThrow()
}
