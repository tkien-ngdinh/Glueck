package com.glueck.app.features.g2_medication.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.glueck.app.R
import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.DocumentRevisionRef
import com.glueck.app.core.contracts.DocumentType
import com.glueck.app.core.contracts.LocalReminderScheduler
import com.glueck.app.core.contracts.MedicalDocument
import com.glueck.app.core.contracts.MedicationProduct
import com.glueck.app.core.contracts.SourceRef
import com.glueck.app.core.contracts.SourceType
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g2_medication.data.DEMO_CHANGE_SET_ID
import com.glueck.app.features.g2_medication.data.DEMO_PROFILE_ID
import com.glueck.app.features.g2_medication.data.DavCatalogDrug
import com.glueck.app.features.g2_medication.data.DavCatalogRepository
import com.glueck.app.features.g2_medication.data.DavCatalogSample
import com.glueck.app.features.g2_medication.data.DayIntake
import com.glueck.app.features.g2_medication.data.EvidenceInput
import com.glueck.app.features.g2_medication.data.FakeG2DataSource
import com.glueck.app.features.g2_medication.data.FakeG2MedicationReadApi
import com.glueck.app.features.g2_medication.data.G2Access
import com.glueck.app.features.g2_medication.data.G2Evidence
import com.glueck.app.features.g2_medication.data.ImportKind
import com.glueck.app.features.g2_medication.data.MedicationImport
import com.glueck.app.features.g2_medication.data.StockLot
import com.glueck.app.features.g2_medication.data.VaccinationLog
import com.glueck.app.features.g2_medication.data.demoChangeSet
import com.glueck.app.features.g2_medication.data.demoVaccinations
import com.glueck.app.features.g2_medication.data.g2Result
import com.glueck.app.features.g2_medication.data.toMedicationProduct
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal abstract class G2ScreenViewModel(private val access: G2Access) : ViewModel() {
    private val reloads = MutableStateFlow(0L)

    fun reload() = reloads.update { it + 1 }

    @OptIn(ExperimentalCoroutinesApi::class)
    protected fun <T> load(
        changes: Flow<Unit> = flowOf(Unit),
        read: suspend () -> T?,
    ): StateFlow<UiState<T>> = combine(access.updates, reloads, changes) { _, _, _ -> Unit }
        .mapLatest {
            g2Result { read() }.fold(
                onSuccess = { if (it == null) UiState.Empty else UiState.Success(it) },
                onFailure = { UiState.Error(messageResId = it.g2ErrorRes()) },
            )
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, UiState.Loading)
}

internal fun Throwable.g2ErrorRes(): Int = when (this) {
    is ContractError.Unauthenticated -> R.string.g2_sign_in
    is ContractError.Forbidden, is ContractError.Expired -> R.string.g2_access_denied
    is ContractError.Conflict -> R.string.g2_conflict
    is ContractError.NotFound -> R.string.g2_unavailable
    else -> R.string.state_error_generic
}

internal const val DAV_SEARCH_DEBOUNCE_MILLIS = 200L

internal data class ImportForm(
    val kind: ImportKind = ImportKind.PRESCRIPTION,
    val name: String = "",
    val strength: String = "",
    val form: String = "",
    val ingredient: String = "",
    val query: String = "",
    val catalog: UiState<Unit> = UiState.Loading,
    val lookup: UiState<List<DavCatalogDrug>>? = null,
    val selected: DavCatalogDrug? = null,
    val simulatedOcr: Boolean = false,
    val attachmentTitle: String? = null,
    val saving: Boolean = false,
    val saved: MedicationImport? = null,
    val errorRes: Int? = null,
) {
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
    savedState: SavedStateHandle,
    private val access: G2Access,
    private val source: FakeG2DataSource,
    private val evidence: G2Evidence,
    private val prepareDav: suspend () -> Unit,
    private val searchDav: suspend (String) -> List<DavCatalogDrug>,
) : G2ScreenViewModel(access) {
    @Inject
    constructor(
        savedState: SavedStateHandle,
        access: G2Access,
        source: FakeG2DataSource,
        evidence: G2Evidence,
        catalog: DavCatalogRepository,
    ) : this(savedState, access, source, evidence, catalog::prepare, catalog::searchTopFive)

    private val profileId = savedState.get<String>("profileId").orEmpty()
    val screen = load {
        access.require(profileId, CareScope.MEDICATION, CareAction.READ)
        Unit
    }
    private val draft = MutableStateFlow(ImportForm())
    val form = draft.asStateFlow()
    private var draftId = newId()
    private var lastAttemptedDraftId: String? = null
    private var attachment: EvidenceInput? = null
    private var saveJob: Job? = null
    private var preparationJob: Job? = null
    private var searchJob: Job? = null

    init {
        viewModelScope.launch {
            screen.collect { if (it is UiState.Success && draft.value.catalog == UiState.Loading) prepareCatalog() }
        }
        viewModelScope.launch {
            val initial = access.session.value.let { it.uid to it.activeProfileId }
            var previous = initial
            access.session.map { it.uid to it.activeProfileId }.distinctUntilChanged().collect { current ->
                if (current != previous) {
                    saveJob?.cancel()
                    reset()
                    previous = current
                }
            }
        }
    }

    fun setKind(kind: ImportKind) = edit {
        // A C01 retry uses the same ID. A different document type starts a different request.
        if (it.kind != kind) draftId = newId()
        it.copy(kind = kind)
    }
    fun setName(value: String) = edit { it.copy(name = value) }
    fun setStrength(value: String) = edit { it.copy(strength = value) }
    fun setForm(value: String) = edit { it.copy(form = value) }
    fun setIngredient(value: String) = edit { it.copy(ingredient = value) }
    private fun prepareCatalog() {
        if (preparationJob?.isActive == true || draft.value.catalog is UiState.Success) return
        draft.update { it.copy(catalog = UiState.Loading) }
        preparationJob = viewModelScope.launch {
            val result = g2Result { prepareDav() }
            draft.update {
                it.copy(catalog = if (result.isSuccess) UiState.Success(Unit) else UiState.Error(R.string.g2_dav_source_error))
            }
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
            val lookup = g2Result { searchDav(value) }.fold(
                onSuccess = { if (it.isEmpty()) UiState.Empty else UiState.Success(it) },
                onFailure = { UiState.Error(R.string.g2_dav_source_error) },
            )
            ensureActive()
            draft.update { if (it.query == value) it.copy(lookup = lookup) else it }
        }
    }

    fun retryDav() {
        val current = draft.value
        if (current.catalog is UiState.Error) prepareCatalog() else search(current.query)
    }

    fun select(drug: DavCatalogDrug) = edit {
        if (drug in (it.lookup as? UiState.Success)?.data.orEmpty()) it.copy(selected = drug) else it
    }

    fun clearMatch() = edit { it.copy(selected = null) }

    fun simulateOcr() = edit {
        searchJob?.cancel()
        it.copy(
            name = DavCatalogSample.entries.first().medicineName,
            strength = "", form = "", ingredient = "", selected = null,
            simulatedOcr = true, query = "", lookup = null,
        )
    }
    fun pickAttachment(input: EvidenceInput?) = edit {
        attachment = input
        draftId = newId()
        it.copy(attachmentTitle = input?.title)
    }

    fun reset() {
        attachment = null
        draftId = newId()
        searchJob?.cancel()
        draft.value = ImportForm(catalog = draft.value.catalog)
    }

    fun save() {
        val form = draft.value
        val product = form.product()
        if (form.saving || form.saved != null || product.displayName.isBlank()) return
        val id = draftId
        lastAttemptedDraftId = id
        val input = attachment
        val uid = access.session.value.uid
        draft.value = form.copy(saving = true, errorRes = null)
        saveJob = viewModelScope.launch {
            val result = g2Result {
                access.require(profileId, CareScope.MEDICATION, CareAction.WRITE)
                val receipt = form.kind == ImportKind.RECEIPT
                val document = input?.let {
                    evidence.attach(
                        profileId = profileId,
                        attachmentId = "g2-evidence-$id",
                        source = SourceRef(if (receipt) SourceType.STOCK_RECEIPT else SourceType.PRESCRIPTION, id),
                        scope = CareScope.MEDICATION,
                        type = if (receipt) DocumentType.PURCHASE_RECEIPT else DocumentType.PRESCRIPTION,
                        input = it,
                    )
                }
                access.requireSameSession(uid, profileId)
                source.saveImport(
                    MedicationImport(
                        id, profileId, form.kind, product,
                        document?.let { DocumentRevisionRef(it.documentId, it.revision) },
                        form.selected, form.simulatedOcr,
                    ),
                )
            }
            draft.update { it.copy(saving = false, saved = result.getOrNull(), errorRes = result.exceptionOrNull()?.g2ErrorRes()) }
        }
    }

    private fun edit(change: (ImportForm) -> ImportForm) {
        val current = draft.value
        if (current.saving || current.saved != null) return
        val updated = change(current)
        if (draftId == lastAttemptedDraftId && (
                updated.product() != current.product() || updated.selected != current.selected ||
                    updated.simulatedOcr != current.simulatedOcr
                )
        ) {
            // Retrying the same data keeps its ID. An edited payload is a new request.
            draftId = newId()
        }
        draft.value = updated.copy(errorRes = null)
    }
}

internal data class DaySchedule(val rows: List<DayIntake>, val mayConfirm: Boolean)
internal data class G2ActionState(val busyId: String? = null, val errorRes: Int? = null)

@HiltViewModel
internal class MedicationTodayViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val access: G2Access,
    private val source: FakeG2MedicationReadApi,
    private val scheduler: LocalReminderScheduler,
) : G2ScreenViewModel(access) {
    private val profileId = savedState.get<String>("profileId").orEmpty()
    private val actionState = MutableStateFlow(G2ActionState())
    val action = actionState.asStateFlow()
    val registrations = scheduler.scheduledReminders
    val screen = load(source.changes.map { Unit }) {
        access.require(profileId, CareScope.MEDICATION, CareAction.READ)
        val rows = source.today(profileId, scheduler)
        val mayConfirm = g2Result { access.require(profileId, CareScope.MEDICATION, CareAction.CONFIRM_INTAKE) }.isSuccess
        rows.takeIf { it.isNotEmpty() }?.let { DaySchedule(it, mayConfirm) }
    }

    fun confirm(occurrenceId: String, version: Long) = act(occurrenceId) {
        source.confirm(profileId, occurrenceId, version, scheduler)
    }

    fun snooze(occurrenceId: String, version: Long) = act(occurrenceId) {
        source.snooze(profileId, occurrenceId, version, scheduler)
    }

    private fun act(occurrenceId: String, execute: suspend () -> Unit) {
        if (actionState.value.busyId != null) return
        actionState.value = G2ActionState(busyId = occurrenceId)
        viewModelScope.launch {
            val result = g2Result {
                access.require(profileId, CareScope.MEDICATION, CareAction.CONFIRM_INTAKE)
                execute()
            }
            actionState.value = G2ActionState(errorRes = result.exceptionOrNull()?.g2ErrorRes())
        }
    }
}

@HiltViewModel
internal class HouseholdInventoryViewModel @Inject constructor(
    savedState: SavedStateHandle,
    access: G2Access,
    source: FakeG2MedicationReadApi,
) : G2ScreenViewModel(access) {
    private val householdId = savedState.get<String>("householdId").orEmpty()
    val screen: StateFlow<UiState<List<StockLot>>> = load(source.changes.map { Unit }) {
        access.require(householdId, CareScope.HOUSEHOLD_INVENTORY, CareAction.READ)
        source.lots(householdId).getOrThrow().takeIf { it.isNotEmpty() }
    }
}

@HiltViewModel
internal class PrescriptionTransitionViewModel @Inject constructor(
    savedState: SavedStateHandle,
    access: G2Access,
) : G2ScreenViewModel(access) {
    private val changeSetId = savedState.get<String>("changeSetId").orEmpty()
    val screen = load {
        val profileId = access.session.value.activeProfileId.orEmpty()
        access.require(profileId, CareScope.MEDICATION, CareAction.READ)
        // The FAKE change set belongs to the demo profile.
        if (profileId == DEMO_PROFILE_ID) demoChangeSet().takeIf { it.id == changeSetId } else null
    }
}

internal data class VaccinationScreenData(
    val log: VaccinationLog,
    val certificates: Map<String, List<MedicalDocument>> = emptyMap(),
    val mayAttach: Boolean = true,
)

internal class G2Clock(private val read: () -> Long) {
    @Inject constructor() : this(System::currentTimeMillis)

    fun now() = read()
}

@HiltViewModel
internal class VaccinationLogViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val access: G2Access,
    private val evidence: G2Evidence,
    clock: G2Clock = G2Clock(),
) : G2ScreenViewModel(access) {
    private val profileId = savedState.get<String>("profileId").orEmpty()
    private val sample = demoVaccinations(clock.now())
    private val actionState = MutableStateFlow(G2ActionState())
    val action = actionState.asStateFlow()
    private var pending: PendingCertificate? = null

    val screen = load {
        access.require(profileId, CareScope.VACCINATION, CareAction.READ)
        if (profileId != DEMO_PROFILE_ID) null else VaccinationScreenData(
            log = sample,
            certificates = sample.records.associate {
                it.id to evidence.linked(profileId, DocumentType.VACCINATION_CERTIFICATE, vaccinationSource(it.id))
            },
            mayAttach = g2Result { access.require(profileId, CareScope.VACCINATION, CareAction.WRITE) }.isSuccess,
        )
    }

    fun attach(recordId: String, input: EvidenceInput) {
        if (actionState.value.busyId != null || sample.records.none { it.id == recordId }) return
        pending = PendingCertificate(newId(), recordId, input, access.session.value.uid)
        retryAttachment()
    }

    fun retryAttachment() {
        val certificate = pending ?: return
        if (actionState.value.busyId != null) return
        actionState.value = G2ActionState(busyId = certificate.recordId)
        viewModelScope.launch {
            val result = g2Result {
                access.requireSameSession(certificate.uid, profileId)
                access.require(profileId, CareScope.VACCINATION, CareAction.WRITE)
                if (profileId != DEMO_PROFILE_ID) throw ContractError.NotFound()
                evidence.attach(
                    profileId, "g2-evidence-${certificate.id}", vaccinationSource(certificate.recordId),
                    CareScope.VACCINATION, DocumentType.VACCINATION_CERTIFICATE, certificate.input,
                )
            }
            if (result.isSuccess) {
                pending = null
                reload()
            }
            actionState.value = G2ActionState(errorRes = result.exceptionOrNull()?.g2ErrorRes())
        }
    }

    private fun vaccinationSource(id: String) = SourceRef(SourceType.VACCINATION, id)

    private data class PendingCertificate(val id: String, val recordId: String, val input: EvidenceInput, val uid: String)
}

@HiltViewModel
internal class G2HomeViewModel @Inject constructor(access: G2Access) : ViewModel() {
    val session = access.session
}

private fun newId() = UUID.randomUUID().toString()
