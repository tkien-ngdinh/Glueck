package com.glueck.app.features.g2_medication.data

import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.DocumentRevisionRef
import com.glueck.app.core.contracts.DocumentType
import com.glueck.app.core.contracts.SourceRef
import com.glueck.app.core.contracts.SourceType
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/** The stored paper behind a G2 record: which document revision, and what it must be for the record to vouch for it. */
internal data class EvidenceSource(
    val targetId: String,
    val scope: CareScope,
    val type: DocumentType,
    val source: SourceRef,
    val ref: DocumentRevisionRef,
)

/** The prescription photo of S17, and of S03 right after saving. Null when it was typed in by hand. */
internal fun SavedPrescription.evidenceSource(profileId: String): EvidenceSource? = evidence?.let {
    EvidenceSource(profileId, CareScope.MEDICATION, DocumentType.PRESCRIPTION, SourceRef(SourceType.PRESCRIPTION, id), it)
}

/** The photo kept with a line that S03 just saved. */
internal fun MedicationImport.evidenceSource(): EvidenceSource? = evidence?.let {
    val receipt = kind == ImportKind.RECEIPT
    EvidenceSource(
        profileId, CareScope.MEDICATION, if (receipt) DocumentType.PURCHASE_RECEIPT else DocumentType.PRESCRIPTION,
        SourceRef(if (receipt) SourceType.STOCK_RECEIPT else SourceType.PRESCRIPTION, id), it,
    )
}

internal fun vaccinationEvidence(profileId: String, id: String, ref: DocumentRevisionRef) =
    EvidenceSource(profileId, CareScope.VACCINATION, DocumentType.VACCINATION_CERTIFICATE, vaccinationSource(id), ref)

/** Opens a page of a stored paper. Every page asks C02 again; nothing is kept between two calls. */
internal class EvidenceViewer @Inject constructor(
    private val access: G2Access,
    private val evidence: G2Evidence,
    private val renderer: CertificateRenderer,
) {
    suspend fun open(source: EvidenceSource, page: Int): CertificatePreview {
        val session = access.session.value
        access.require(source.targetId, source.scope, CareAction.READ)
        val rendered = renderer.render(evidence.open(source), page)
        // Access may have ended while the bytes were on their way.
        access.require(source.targetId, source.scope, CareAction.READ)
        access.requireCurrentSession(session)
        return rendered
    }

    /** The view model side: one open paper at a time, closed as soon as the session or any grant changes. */
    fun session(scope: CoroutineScope, onError: (Throwable) -> Unit) = EvidenceSession(scope, access, this, onError)
}

internal class EvidenceSession(
    private val scope: CoroutineScope,
    access: G2Access,
    private val viewer: EvidenceViewer,
    private val onError: (Throwable) -> Unit,
) {
    private val image = MutableStateFlow<CertificatePreview?>(null)
    val preview = image.asStateFlow()
    private var source: EvidenceSource? = null
    private var job: Job? = null

    init {
        scope.launch { access.updates.collectLatest { close() } }
    }

    fun open(source: EvidenceSource, page: Int = 0) {
        close()
        this.source = source
        job = scope.launch {
            val result = g2Result { viewer.open(source, page) }
            image.value = result.getOrNull()
            result.exceptionOrNull()?.let(onError)
        }
    }

    /** Another page of the open paper. */
    fun page(index: Int) {
        source?.let { open(it, index) }
    }

    fun close() {
        job?.cancel()
        source = null
        image.value = null
    }
}
