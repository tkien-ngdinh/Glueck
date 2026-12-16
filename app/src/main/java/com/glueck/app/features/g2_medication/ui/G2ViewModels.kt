package com.glueck.app.features.g2_medication.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.glueck.app.R
import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.DocumentRevisionRef
import com.glueck.app.core.contracts.LocalReminderScheduler
import com.glueck.app.core.contracts.MedicalDocument
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g2_medication.data.DEMO_CHANGE_SET_ID
import com.glueck.app.features.g2_medication.data.DEMO_PROFILE_ID
import com.glueck.app.features.g2_medication.data.DayIntake
import com.glueck.app.features.g2_medication.data.EvidenceInput
import com.glueck.app.features.g2_medication.data.G2Access
import com.glueck.app.features.g2_medication.data.G2Repository
import com.glueck.app.features.g2_medication.data.G2PendingWrites
import com.glueck.app.features.g2_medication.data.G2WriteCommand
import com.glueck.app.features.g2_medication.data.G2WriteKind
import com.glueck.app.features.g2_medication.data.vaccinationSource
import com.glueck.app.features.g2_medication.data.SavedPrescription
import com.glueck.app.features.g2_medication.data.StockLot
import com.glueck.app.features.g2_medication.data.VaccinationLog
import com.glueck.app.features.g2_medication.data.PurchaseDraft
import com.glueck.app.features.g2_medication.data.IntakeAllocation
import com.glueck.app.features.g2_medication.data.parseG2Quantity
import com.glueck.app.features.g2_medication.data.G2Evidence
import com.glueck.app.features.g2_medication.data.VaccinationDraft
import com.glueck.app.features.g2_medication.data.SavedVaccination
import com.glueck.app.features.g2_medication.data.CertificatePreview
import com.glueck.app.features.g2_medication.data.CertificateRenderer
import com.glueck.app.features.g2_medication.data.demoChangeSet
import com.glueck.app.features.g2_medication.data.g2Result
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transformLatest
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
        .transformLatest {
            emit(UiState.Loading)
            emit(g2Result { read() }.fold(
                onSuccess = { if (it == null) UiState.Empty else UiState.Success(it) },
                onFailure = { UiState.Error(messageResId = it.g2ErrorRes()) },
            ))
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

internal data class DaySchedule(
    val rows: List<DayIntake>,
    val mayConfirm: Boolean,
    val prescriptions: List<SavedPrescription> = emptyList(),
    val maySchedule: Boolean = false,
    val reminderError: Boolean = false,
    val demo: Boolean = true,
)
internal data class G2ActionState(val busyId: String? = null, val errorRes: Int? = null)

internal abstract class G2WritingViewModel(
    private val access: G2Access,
    private val writes: G2PendingWrites,
    private val target: String,
    private val kinds: Set<G2WriteKind>,
) : G2ScreenViewModel(access) {
    private val actionState = MutableStateFlow(G2ActionState())
    val action = actionState.asStateFlow()
    val pending = load(writes.updates) { writes.pending(target, kinds) }
    private var actionJob: Job? = null

    init {
        viewModelScope.launch {
            var owningSession = access.session.value
            access.session.collect { current ->
                if (current !== owningSession) {
                    actionJob?.cancel()
                    actionState.value = G2ActionState()
                    owningSession = current
                }
            }
        }
    }

    fun retryPending() = execute("retry") { writes.retry(target, kinds) }

    protected fun submit(command: G2WriteCommand) {
        execute(command.kind.name) { writes.submit(target, command) }
    }

    protected fun execute(id: String, work: suspend () -> Unit) {
        if (actionState.value.busyId != null) return
        val session = access.session.value
        actionState.value = G2ActionState(busyId = id)
        actionJob = viewModelScope.launch {
            try {
                val result = g2Result {
                    access.requireCurrentSession(session)
                    work()
                    access.requireCurrentSession(session)
                }
                if (access.session.value === session) {
                    actionState.value = G2ActionState(errorRes = result.exceptionOrNull()?.g2ErrorRes())
                    if (!access.demo || result.isSuccess) reload()
                }
            } finally {
                if (access.session.value === session && actionState.value.busyId == id) {
                    actionState.value = G2ActionState()
                }
            }
        }
    }

    protected fun actionError(error: Throwable) {
        actionState.value = G2ActionState(errorRes = error.g2ErrorRes())
    }
}

@HiltViewModel
internal class MedicationTodayViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val access: G2Access,
    repository: G2Repository,
    scheduler: LocalReminderScheduler,
    writes: G2PendingWrites,
) : G2WritingViewModel(access, writes, savedState.get<String>("profileId").orEmpty(),
    setOf(G2WriteKind.SCHEDULE, G2WriteKind.SCHEDULE_CHANGE, G2WriteKind.CONFIRM, G2WriteKind.SNOOZE)) {
    private val profileId = savedState.get<String>("profileId").orEmpty()
    val demo = access.demo
    val registrations = scheduler.scheduledReminders

    val screen = load(repository.changes) {
        val session = access.session.value
        access.require(profileId, CareScope.MEDICATION, CareAction.READ)
        val mayConfirm = g2Result { access.require(profileId, CareScope.MEDICATION, CareAction.CONFIRM_INTAKE) }.isSuccess
        val maySchedule = !access.demo &&
            g2Result { access.require(profileId, CareScope.MEDICATION, CareAction.WRITE) }.isSuccess
        val data = repository.today(profileId)
        access.requireCurrentSession(session)
        if (access.demo && data.rows.isEmpty()) null
        else DaySchedule(data.rows, mayConfirm, data.prescriptions, maySchedule, data.reminderError, access.demo)
    }

    fun createSchedule(prescriptionId: String, dueAt: Long, doseText: String, allocation: IntakeAllocation?) =
        submit(G2WriteCommand.Schedule(prescriptionId, dueAt, doseText.trim().ifBlank { null }, allocation))

    fun reviseSchedule(occurrenceId: String, version: Long, at: Long?, doseText: String?) =
        submit(G2WriteCommand.ScheduleChange(occurrenceId, version, at, doseText?.trim()?.ifBlank { null }))

    fun confirm(occurrenceId: String, version: Long) = submit(G2WriteCommand.Intake(occurrenceId, version, snooze = false))

    fun snooze(occurrenceId: String, version: Long) = submit(G2WriteCommand.Intake(occurrenceId, version, snooze = true))
}

@HiltViewModel
internal class HouseholdInventoryViewModel @Inject constructor(
    savedState: SavedStateHandle,
    access: G2Access,
    repository: G2Repository,
    writes: G2PendingWrites,
) : G2WritingViewModel(access, writes, savedState.get<String>("householdId").orEmpty(), setOf(G2WriteKind.PURCHASE)) {
    private val householdId = savedState.get<String>("householdId").orEmpty()
    val screen: StateFlow<UiState<List<StockLot>>> = load(repository.changes) {
        access.require(householdId, CareScope.HOUSEHOLD_INVENTORY, CareAction.READ)
        repository.lots(householdId).takeIf { it.isNotEmpty() }
    }
    val purchases = load(repository.changes) {
        if (access.demo) return@load null
        access.require(householdId, CareScope.HOUSEHOLD_INVENTORY, CareAction.WRITE)
        repository.purchaseDrafts(householdId).takeIf { it.isNotEmpty() }
    }

    fun post(draft: PurchaseDraft, amount: String, unit: String, batchCode: String, expiresAt: Long) {
        val quantity = parseG2Quantity(amount) ?: return actionError(ContractError.Conflict())
        if (unit.isBlank() || batchCode.trim().length !in 1..80) return actionError(ContractError.Conflict())
        submit(G2WriteCommand.Purchase(draft.id, quantity, unit.trim(), expiresAt, batchCode.trim()))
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
        if (access.demo && profileId == DEMO_PROFILE_ID) demoChangeSet().takeIf { it.id == changeSetId } else null
    }
}

internal data class VaccinationScreenData(
    val log: VaccinationLog,
    val certificates: Map<String, List<MedicalDocument>> = emptyMap(),
    val mayAttach: Boolean = true,
    val saved: List<SavedVaccination> = emptyList(),
    val demo: Boolean = true,
    val reminderError: Boolean = false,
)

@HiltViewModel
internal class VaccinationLogViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val access: G2Access,
    private val evidence: G2Evidence,
    private val repository: G2Repository,
    private val writes: G2PendingWrites,
    private val renderer: CertificateRenderer? = null,
) : G2WritingViewModel(access, writes, savedState.get<String>("profileId").orEmpty(),
    setOf(G2WriteKind.VACCINATION, G2WriteKind.VACCINATION_REMINDER, G2WriteKind.VACCINATION_CHANGE)) {
    private val profileId = savedState.get<String>("profileId").orEmpty()
    private var pendingCertificate: PendingCertificate? = null
    private val image = MutableStateFlow<CertificatePreview?>(null)
    val preview = image.asStateFlow()
    private var previewJob: Job? = null

    val screen = load(repository.changes) {
        val session = access.session.value
        access.require(profileId, CareScope.VACCINATION, CareAction.READ)
        val mayWrite = g2Result { access.require(profileId, CareScope.VACCINATION, CareAction.WRITE) }.isSuccess
        val result = repository.vaccinations(profileId)
        access.requireCurrentSession(session)
        if (access.demo && profileId != DEMO_PROFILE_ID) null else VaccinationScreenData(
            log = result.demoLog, certificates = result.certificates, mayAttach = mayWrite, saved = result.records,
            demo = access.demo, reminderError = result.reminderError,
        )
    }

    init {
        viewModelScope.launch {
            var owningSession = access.session.value
            access.updates.collectLatest {
                closeCertificate()
                val current = access.session.value
                if (current !== owningSession ||
                    g2Result { access.require(profileId, CareScope.VACCINATION, CareAction.WRITE) }.isFailure
                ) pendingCertificate = null
                owningSession = current
            }
        }
    }

    fun add(draft: VaccinationDraft, input: EvidenceInput?) = execute(G2WriteKind.VACCINATION.name) {
        val session = access.session.value
        val certificate = writes.capture(input)
        access.requireCurrentSession(session)
        writes.submit(profileId, G2WriteCommand.Vaccination(draft.name, draft.date, draft.lot, draft.planned, certificate), draft.id)
    }

    fun change(item: SavedVaccination, appointment: Long?, performed: Long?, cancel: Boolean) =
        submit(G2WriteCommand.VaccinationChange(item.draft.id, item.version, appointment, performed, cancel))

    fun remind(item: SavedVaccination, at: Long?) =
        submit(G2WriteCommand.VaccinationReminder(item.draft.id, item.version, at))

    fun openCertificate(id: String, ref: DocumentRevisionRef, page: Int = 0) {
        val decoder = renderer ?: return
        closeCertificate()
        previewJob = viewModelScope.launch {
            val session = access.session.value
            val result = g2Result {
                access.require(profileId, CareScope.VACCINATION, CareAction.READ)
                val input = evidence.certificate(profileId, vaccinationSource(id), ref)
                val rendered = decoder.render(input, page)
                access.require(profileId, CareScope.VACCINATION, CareAction.READ)
                access.requireCurrentSession(session)
                rendered
            }
            image.value = result.getOrNull()
            result.exceptionOrNull()?.let(::actionError)
        }
    }

    fun closeCertificate() {
        previewJob?.cancel()
        image.value = null
    }

    fun attach(recordId: String, input: EvidenceInput) {
        if (!access.demo || action.value.busyId != null) return
        val log = (screen.value as? UiState.Success)?.data?.log ?: return
        if (log.records.none { it.id == recordId }) return
        pendingCertificate = PendingCertificate(newId(), recordId, input, access.session.value)
        retryAttachment()
    }

    fun retryAttachment() {
        val certificate = pendingCertificate ?: return
        execute(certificate.recordId) {
            access.requireCurrentSession(certificate.session)
            repository.attachDemoCertificate(profileId, certificate.recordId, certificate.id, certificate.input)
            pendingCertificate = null
        }
    }

    private data class PendingCertificate(val id: String, val recordId: String, val input: EvidenceInput,
        val session: com.glueck.app.core.auth.UserSession)
}

@HiltViewModel
internal class G2HomeViewModel @Inject constructor(access: G2Access) : ViewModel() {
    val session = access.session
    val demo = access.demo
}

private fun newId() = UUID.randomUUID().toString()
