package com.glueck.app.features.g2_medication.data

import com.glueck.app.core.auth.UserSession
import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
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
        requireRead(source)
        val rendered = renderer.render(evidence.open(source), page)
        // Access may have ended while the bytes were on their way.
        requireRead(source)
        access.requireCurrentSession(session)
        return rendered
    }

    suspend fun requireRead(source: EvidenceSource) {
        access.require(source.targetId, source.scope, CareAction.READ)
    }

    /** The view model side: one open paper at a time, closed as soon as the session or the right to read it ends. */
    fun session(scope: CoroutineScope) = EvidenceSession(scope, access, this)
}

/**
 * The paper being read. [image] is null until the first page arrives; [error] says why the last page did not. Both are
 * set when another page could not be fetched: the page already read stays.
 */
internal data class OpenPaper(
    val source: EvidenceSource,
    val image: CertificatePreview? = null,
    val loading: Boolean = true,
    val error: Throwable? = null,
)

internal class EvidenceSession(
    private val scope: CoroutineScope,
    private val access: G2Access,
    private val viewer: EvidenceViewer,
) {
    private val paper = MutableStateFlow<OpenPaper?>(null)
    val state = paper.asStateFlow()
    private var job: Job? = null
    private var openedIn: UserSession? = null

    init {
        scope.launch { access.updates.collectLatest { recheck() } }
    }

    /**
     * The signal covers every grant of the account and repeats while C02 is unreachable, so it only closes the paper
     * when this one may no longer be read. Without an answer the page on screen stays; the next one needs C02 anyway.
     */
    private suspend fun recheck() {
        val source = paper.value?.source ?: return
        if (access.session.value !== openedIn) return close()
        val error = g2Result { viewer.requireRead(source) }.exceptionOrNull() ?: return
        if (!error.isTemporary() && paper.value?.source == source) close()
    }

    fun open(source: EvidenceSource) {
        openedIn = access.session.value
        load(OpenPaper(source), 0)
    }

    /** Another page of the open paper. The current one stays until the new one is read. */
    fun page(index: Int) {
        val current = paper.value ?: return
        if (index in 0 until (current.image?.pageCount ?: 0)) load(current.copy(loading = true, error = null), index)
    }

    private fun load(next: OpenPaper, page: Int) {
        job?.cancel()
        paper.value = next
        job = scope.launch {
            val result = g2Result { viewer.open(next.source, page) }
            val error = result.exceptionOrNull()
            // Only a passing fault keeps the page already read. A refusal or a deleted paper takes it away.
            val image = result.getOrNull() ?: next.image.takeIf { error?.isTemporary() == true }
            paper.value = OpenPaper(next.source, image, loading = false, error = error)
        }
    }

    fun close() {
        job?.cancel()
        paper.value = null
    }

    private fun Throwable.isTemporary() = this is ContractError && retryable
}
