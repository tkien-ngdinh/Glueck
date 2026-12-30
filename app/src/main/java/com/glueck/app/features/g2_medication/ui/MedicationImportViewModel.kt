package com.glueck.app.features.g2_medication.ui

import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.glueck.app.R
import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.MedicationProduct
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g2_medication.data.C03CameraFiles
import com.glueck.app.features.g2_medication.data.C03Image
import com.glueck.app.features.g2_medication.data.DavCatalogDrug
import com.glueck.app.features.g2_medication.data.DavCatalogSample
import com.glueck.app.features.g2_medication.data.DavScope
import com.glueck.app.features.g2_medication.data.DavCatalogRepository
import com.glueck.app.features.g2_medication.data.EvidenceInput
import com.glueck.app.features.g2_medication.data.EvidenceViewer
import com.glueck.app.features.g2_medication.data.G2Access
import com.glueck.app.features.g2_medication.data.G2PendingWrites
import com.glueck.app.features.g2_medication.data.G2WriteCommand
import com.glueck.app.features.g2_medication.data.G2WriteKind
import com.glueck.app.features.g2_medication.data.ImportKind
import com.glueck.app.features.g2_medication.data.MedicationImport
import com.glueck.app.features.g2_medication.data.MedicationOcr
import com.glueck.app.features.g2_medication.data.PendingEvidence
import com.glueck.app.features.g2_medication.data.g2Result
import com.glueck.app.features.g2_medication.data.toMedicationProduct
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal const val DAV_SEARCH_DEBOUNCE_MILLIS = 200L
private const val CAMERA_TOKEN = "c03-camera-token"

internal data class ImportForm(
    val kind: ImportKind = ImportKind.PRESCRIPTION,
    val name: String = "",
    val strength: String = "",
    val form: String = "",
    val ingredient: String = "",
    val query: String = "",
    val scope: DavScope = DavScope.ALL,
    val catalog: UiState<Unit> = UiState.Loading,
    val lookup: UiState<List<DavCatalogDrug>>? = null,
    val selected: DavCatalogDrug? = null,
    val attachmentTitle: String? = null,
    val keepEvidence: Boolean = true,
    val preview: Bitmap? = null,
    val ocr: UiState<Unit>? = null,
    val lines: List<C03Line> = emptyList(),
    val moreLinesThanLimit: Boolean = false,
    val activeLine: Int? = null,
    val householdId: String = "",
    val demo: Boolean = true,
    val saving: Boolean = false,
    val saved: MedicationImport? = null,
    val errorRes: Int? = null,
) {
    val scanning get() = ocr == UiState.Loading
    val currentLine get() = lines.find { it.number == activeLine }
    val canConfirm get() = !saving && !scanning && saved == null &&
        (lines.isEmpty() || currentLine?.status == C03ReviewStatus.REVIEW) &&
        product().displayName.isNotBlank() &&
        (demo || kind != ImportKind.RECEIPT || householdId.isNotBlank())

    fun product() = selected?.toMedicationProduct() ?: MedicationProduct(
        displayName = name.trim(),
        strengthText = strength.trim().ifBlank { null },
        dosageForm = form.trim().ifBlank { null },
        dav = null,
        activeIngredientText = ingredient.trim().ifBlank { null },
    )
}

@HiltViewModel
internal class MedicationImportViewModel(
    private val savedState: SavedStateHandle,
    private val access: G2Access,
    private val writes: G2PendingWrites,
    private val prepareDav: suspend () -> Unit,
    private val searchDav: suspend (String) -> List<DavCatalogDrug>,
    private val prepareImage: (suspend (PendingEvidence) -> C03Image)? = null,
    private val scanImage: (suspend (C03Image) -> List<String>)? = null,
    private val cameraFiles: C03CameraFiles? = null,
    private val searchScoped: (suspend (String, DavScope) -> List<DavCatalogDrug>)? = null,
    viewer: EvidenceViewer,
) : G2ScreenViewModel(access) {
    @Inject
    constructor(
        savedState: SavedStateHandle,
        access: G2Access,
        writes: G2PendingWrites,
        catalog: DavCatalogRepository,
        ocr: MedicationOcr,
        cameraFiles: C03CameraFiles,
        viewer: EvidenceViewer,
    ) : this(savedState, access, writes, catalog::prepare, { catalog.searchTopFive(it) },
        ocr::prepare, ocr::read, cameraFiles, { query, scope -> catalog.searchTopFive(query, scope) }, viewer)

    private val profileId = savedState.get<String>("profileId").orEmpty()
    val screen = load {
        access.require(profileId, CareScope.MEDICATION, CareAction.READ)
        when (val error = g2Result { access.require(profileId, CareScope.MEDICATION, CareAction.WRITE) }.exceptionOrNull()) {
            null -> true
            is ContractError.Forbidden, is ContractError.Expired -> false
            else -> throw error
        }
    }
    private val draft = MutableStateFlow(ImportForm(demo = access.demo))
    val form = draft.asStateFlow()
    /** The stored photo of the line that was just saved, read back through C01. */
    val paper = viewer.session(viewModelScope) { error -> draft.update { it.copy(errorRes = error.g2ErrorRes()) } }
    private val kinds = setOf(G2WriteKind.IMPORT)
    val pending = load(writes.updates) { writes.pending(profileId, kinds) }

    private var draftId = UUID.randomUUID().toString()
    private var lastAttemptedDraftId: String? = null
    private var input: EvidenceInput? = null
    private var image: C03Image? = null
    private var saveJob: Job? = null
    private var preparationJob: Job? = null
    private var searchJob: Job? = null
    private var ocrJob: Job? = null

    init {
        viewModelScope.launch {
            screen.collect {
                if (it is UiState.Success && it.data && draft.value.catalog == UiState.Loading) prepareCatalog()
                if (it is UiState.Error || (it is UiState.Success && !it.data)) clearSensitiveDraft()
            }
        }
        viewModelScope.launch {
            var previous = access.session.value
            access.session.collect { session ->
                if (session !== previous) {
                    clearSensitiveDraft()
                    previous = session
                }
            }
        }
    }

    fun setKind(kind: ImportKind) = edit { current ->
        if (current.kind == kind || current.lines.any { it.status == C03ReviewStatus.CONFIRMED }) current
        else current.copy(kind = kind)
    }

    fun setHousehold(value: String) = edit { it.copy(householdId = value) }
    fun setName(value: String) = edit { it.copy(name = value) }
    fun setStrength(value: String) = edit { it.copy(strength = value) }
    fun setForm(value: String) = edit { it.copy(form = value) }
    fun setIngredient(value: String) = edit { it.copy(ingredient = value) }
    fun keepEvidence(value: Boolean) = edit { it.copy(keepEvidence = value) }

    private fun prepareCatalog() {
        if (preparationJob?.isActive == true || draft.value.catalog is UiState.Success) return
        draft.update { it.copy(catalog = UiState.Loading) }
        preparationJob = viewModelScope.launch {
            val result = g2Result { prepareDav() }
            ensureActive()
            draft.update { it.copy(catalog = if (result.isSuccess) UiState.Success(Unit)
                else UiState.Error(R.string.g2_dav_source_error)) }
            if (result.isSuccess && draft.value.query.isNotBlank()) search(draft.value.query)
        }
    }

    fun search(value: String) {
        val current = draft.value
        if (current.saving || current.saved != null || current.catalog !is UiState.Success) return
        searchJob?.cancel()
        edit { it.copy(query = value, lookup = if (value.isBlank()) null else UiState.Loading, selected = null) }
        if (value.isBlank()) return
        searchJob = viewModelScope.launch {
            delay(DAV_SEARCH_DEBOUNCE_MILLIS)
            val lookup = g2Result { (searchScoped?.invoke(value, draft.value.scope) ?: searchDav(value)).take(5) }.fold(
                onSuccess = { if (it.isEmpty()) UiState.Empty else UiState.Success(it) },
                onFailure = { UiState.Error(R.string.g2_dav_source_error) },
            )
            ensureActive()
            draft.update { if (it.query == value) it.copy(lookup = lookup) else it }
        }
    }

    fun setScope(scope: DavScope) {
        val current = draft.value
        if (current.saving || current.saved != null || current.scope == scope) return
        draft.update { it.copy(scope = scope) }
        if (current.query.isNotBlank() && current.selected == null) search(current.query)
    }

    fun retryDav() {
        val current = draft.value
        if (current.catalog is UiState.Error) prepareCatalog() else search(current.query)
    }

    fun select(drug: DavCatalogDrug) = edit {
        val offered = (it.lookup as? UiState.Success)?.data.orEmpty() +
            if (it.demo && it.query.isBlank()) DavCatalogSample.frameEntries else emptyList()
        if (drug in offered) it.copy(selected = drug) else it
    }

    fun clearMatch() = edit { it.copy(selected = null) }

    fun startCamera(): Uri? {
        if ((screen.value as? UiState.Success)?.data != true || draft.value.saving) return null
        return g2Result {
            discardCamera()
            val (token, uri) = requireNotNull(cameraFiles).create()
            savedState[CAMERA_TOKEN] = token
            uri
        }.getOrElse { cameraFailed(); null }
    }

    fun cameraResult(success: Boolean, title: String) {
        val token = savedState.get<String>(CAMERA_TOKEN) ?: return
        val captured = if (success) cameraFiles?.input(token, title) else null
        if (captured == null) discardCamera()
        else pick(captured) {
            cameraFiles?.discard(token)
            if (savedState.get<String>(CAMERA_TOKEN) == token) savedState.remove<String>(CAMERA_TOKEN)
        }
    }

    fun cameraFailed() {
        discardCamera()
        draft.update { it.copy(errorRes = R.string.g2_camera_unavailable) }
    }

    fun pickerFailed() = draft.update { it.copy(errorRes = R.string.g2_photo_denied) }

    fun pickAttachment(source: EvidenceInput?) = pick(source)

    private fun pick(source: EvidenceInput?, onCopied: () -> Unit = {}) {
        if (draft.value.saving || draft.value.saved != null) {
            onCopied()
            return
        }
        ocrJob?.cancel()
        searchJob?.cancel()
        input = if (prepareImage == null) source else null
        image = null
        draftId = UUID.randomUUID().toString()
        draft.update { form ->
            val next = if (form.attachmentTitle != null || form.lines.isNotEmpty()) form.clearProduct() else form
            next.copy(attachmentTitle = source?.title, preview = null, lines = emptyList(), activeLine = null,
                ocr = null, keepEvidence = true, moreLinesThanLimit = false, errorRes = null)
        }
        if (source != null && prepareImage != null) scan(source, onCopied)
        else onCopied()
    }

    fun retryOcr() {
        if (!draft.value.scanning && draft.value.lines.none { it.status == C03ReviewStatus.CONFIRMED }) scan()
    }

    private fun scan(source: EvidenceInput? = null, onCopied: () -> Unit = {}) {
        if (source == null && image == null) return
        val session = access.session.value
        draft.update { it.copy(ocr = UiState.Loading) }
        // The cache file is deleted when the camera bytes are in memory.
        ocrJob = viewModelScope.launch {
            val result = g2Result {
                access.require(profileId, CareScope.MEDICATION, CareAction.WRITE)
                val prepared = if (source == null) requireNotNull(image) else {
                    val bytes = try {
                        requireNotNull(writes.capture(source))
                    } finally {
                        onCopied()
                    }
                    requireNotNull(prepareImage).invoke(bytes)
                }
                access.requireCurrentSession(session)
                ensureActive()
                image = prepared
                draft.update { it.copy(preview = prepared.preview) }
                val readings = requireNotNull(scanImage).invoke(prepared)
                access.require(profileId, CareScope.MEDICATION, CareAction.WRITE)
                access.requireCurrentSession(session)
                readings.count { it.isNotBlank() } to c03Lines(readings)
            }
            ensureActive()
            if (access.session.value !== session) return@launch
            val (count, lines) = result.getOrNull() ?: (0 to emptyList())
            val error = result.exceptionOrNull()
            val state = when {
                error is ContractError.Forbidden || error is ContractError.Expired ||
                    error is ContractError.Unauthenticated -> UiState.Error(error.g2ErrorRes())
                error is SecurityException -> UiState.Error(R.string.g2_photo_denied)
                error != null -> UiState.Error(if (image == null) R.string.g2_photo_invalid else R.string.g2_ocr_failed)
                lines.isEmpty() -> UiState.Empty
                else -> UiState.Success(Unit)
            }
            if (image == null) onCopied()
            draft.update { it.copy(ocr = state, lines = lines, moreLinesThanLimit = count > lines.size, activeLine = null) }
        }
    }

    fun useOcrLine(number: Int) {
        val current = draft.value
        val line = current.lines.find { it.number == number } ?: return
        if (current.saving || current.scanning || line.status == C03ReviewStatus.CONFIRMED) return
        searchJob?.cancel()
        val reviewed = line.copy(status = C03ReviewStatus.REVIEW)
        val query = c03Query(reviewed.text)
        draft.value = current.clearProduct().copy(activeLine = number, name = query, query = query,
            strength = c03Fields(reviewed.text).strength.orEmpty(),
            lines = current.lines.map { if (it.number == number) reviewed else it }, saved = null)
        search(query)
    }

    fun editOcrLine(text: String) {
        val line = draft.value.currentLine ?: return
        if (line.status != C03ReviewStatus.REVIEW) return
        val query = c03Query(text)
        edit { current ->
            current.copy(name = query, query = query, selected = null, lookup = null,
                lines = current.lines.map { if (it.number == line.number) it.copy(text = text) else it })
        }
        search(query)
    }

    fun skipOcrLine() {
        val current = draft.value
        val line = current.currentLine ?: return
        if (current.saving || line.status != C03ReviewStatus.REVIEW) return
        searchJob?.cancel()
        draft.value = current.clearProduct().copy(activeLine = null,
            lines = current.lines.map { if (it.number == line.number) it.copy(status = C03ReviewStatus.SKIPPED) else it })
    }

    fun reset() {
        paper.close()
        discardCamera()
        ocrJob?.cancel()
        searchJob?.cancel()
        input = null
        image = null
        draftId = UUID.randomUUID().toString()
        draft.value = ImportForm(catalog = draft.value.catalog, demo = access.demo)
    }

    private fun clearSensitiveDraft() {
        saveJob?.cancel()
        preparationJob?.cancel()
        reset()
    }

    private fun discardCamera() {
        savedState.remove<String>(CAMERA_TOKEN)?.let { cameraFiles?.discard(it) }
    }

    override fun onCleared() = discardCamera()

    fun save() {
        val form = draft.value
        if (!form.canConfirm) return
        val prepared = image
        val photoRequest = prepared?.let { c03PhotoRequest(profileId, form.kind, it.fingerprint) }
        val lineId = form.currentLine?.id ?: "line-1"
        val request = photoRequest?.let { "$it-$lineId" } ?: draftId
        lastAttemptedDraftId = request
        val source = input
        saveAction {
            val evidence = if (!form.keepEvidence) null else if (prepared != null && photoRequest != null) {
                prepared.evidence.copy(title = "C03-${photoRequest.takeLast(12)}")
            } else writes.capture(source)
            val command = G2WriteCommand.Import(form.kind, form.product(),
                form.householdId.trim().takeIf { form.kind == ImportKind.RECEIPT && !access.demo },
                evidence, simulatedOcr = false, lineId = lineId, evidenceRequestId = photoRequest.takeIf { evidence != null })
            writes.submit(profileId, command, request)?.copy(davMatch = form.selected)
        }
    }

    fun retryPending() = saveAction { writes.retry(profileId, kinds) }

    private fun saveAction(work: suspend () -> MedicationImport?) {
        if (draft.value.saving) return
        val session = access.session.value
        draft.update { it.copy(saving = true, errorRes = null) }
        saveJob = viewModelScope.launch {
            try {
                val result = g2Result {
                    access.requireCurrentSession(session)
                    work()
                }
                if (access.session.value === session) {
                    draft.update { current ->
                        val saved = result.getOrNull()
                        val belongsToPhoto = image?.let {
                            saved?.id?.startsWith(c03PhotoRequest(profileId, current.kind, it.fingerprint) + "-")
                        } == true
                        current.copy(saving = false, saved = saved,
                            lines = if (belongsToPhoto) current.lines.map {
                                if (it.id == saved?.lineId) it.copy(status = C03ReviewStatus.CONFIRMED) else it
                            } else current.lines,
                            errorRes = result.exceptionOrNull()?.g2ErrorRes())
                    }
                    reload()
                }
            } finally {
                if (access.session.value === session) draft.update { it.copy(saving = false) }
            }
        }
    }

    private fun edit(change: (ImportForm) -> ImportForm) {
        val current = draft.value
        if (current.saving || current.saved != null) return
        val changed = change(current)
        if (draftId == lastAttemptedDraftId && (changed.product() != current.product() ||
                changed.kind != current.kind || changed.householdId != current.householdId ||
                changed.keepEvidence != current.keepEvidence)) {
            draftId = UUID.randomUUID().toString()
        }
        draft.value = changed.copy(errorRes = null)
    }

    private fun ImportForm.clearProduct() =
        copy(name = "", strength = "", form = "", ingredient = "", query = "", lookup = null, selected = null, errorRes = null)
}
