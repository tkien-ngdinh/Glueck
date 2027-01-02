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
import com.glueck.app.core.contracts.MedicationProduct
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
import com.glueck.app.features.g2_medication.data.sameProduct
import com.glueck.app.features.g2_medication.data.vaccinationSource
import com.glueck.app.features.g2_medication.data.SavedPrescription
import com.glueck.app.features.g2_medication.data.StockLot
import com.glueck.app.features.g2_medication.data.VaccinationLog
import com.glueck.app.features.g2_medication.data.PurchaseDraft
import com.glueck.app.features.g2_medication.data.IntakeAllocation
import com.glueck.app.features.g2_medication.data.parseG2Count
import com.glueck.app.features.g2_medication.data.parseG2Quantity
import com.glueck.app.features.g2_medication.data.StockChange
import com.glueck.app.features.g2_medication.data.StockChangeType
import com.glueck.app.features.g2_medication.data.StockMovementRecord
import com.glueck.app.features.g2_medication.data.SupplyEstimate
import com.glueck.app.features.g2_medication.data.dropsHeldStock
import com.glueck.app.features.g2_medication.data.estimateSupply
import com.glueck.app.features.g2_medication.data.MAX_CORRECTION_REASON
import com.glueck.app.features.g2_medication.data.VaccinationDuplicate
import com.glueck.app.features.g2_medication.data.G2Evidence
import com.glueck.app.features.g2_medication.data.VaccinationDraft
import com.glueck.app.features.g2_medication.data.SavedVaccination
import com.glueck.app.features.g2_medication.data.EvidenceSource
import com.glueck.app.features.g2_medication.data.EvidenceViewer
import com.glueck.app.features.g2_medication.data.vaccinationEvidence
import com.glueck.app.features.g2_medication.data.demoChangeSet
import com.glueck.app.features.g2_medication.data.G2Clock
import com.glueck.app.features.g2_medication.data.LineDraft
import com.glueck.app.features.g2_medication.data.MedicationChangeSet
import com.glueck.app.features.g2_medication.data.TransitionLine
import com.glueck.app.features.g2_medication.data.TransitionReview
import com.glueck.app.features.g2_medication.data.decide
import com.glueck.app.features.g2_medication.data.doseDue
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
    /** Recorded doses whose stock goes back at once when this person corrects them; the others wait for a stock writer. */
    val returnsStock: Set<String> = emptySet(),
    /** Doses recorded in the days before today. They can be corrected but do not count for today. */
    val earlier: List<DayIntake> = emptyList(),
) {
    fun row(occurrenceId: String?): DayIntake? = (rows + earlier).firstOrNull { it.occurrence.occurrenceId == occurrenceId }
}
internal data class G2ActionState(val busyId: String? = null, val errorRes: Int? = null)

internal abstract class G2WritingViewModel(
    private val access: G2Access,
    private val writes: G2PendingWrites,
    private val target: () -> String,
    private val kinds: Set<G2WriteKind>,
) : G2ScreenViewModel(access) {
    constructor(access: G2Access, writes: G2PendingWrites, target: String, kinds: Set<G2WriteKind>) :
        this(access, writes, { target }, kinds)

    private val actionState = MutableStateFlow(G2ActionState())
    val action = actionState.asStateFlow()
    val pending = load(writes.updates) { writes.pending(target(), kinds) }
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

    fun retryPending() = execute("retry") { writes.retry(target(), kinds) }

    protected fun submit(command: G2WriteCommand) {
        execute(command.kind.name) { writes.submit(target(), command) }
    }

    protected fun execute(id: String, errorRes: (Throwable) -> Int = Throwable::g2ErrorRes, work: suspend () -> Unit) {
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
                    actionState.value = G2ActionState(errorRes = result.exceptionOrNull()?.let(errorRes))
                    if (!access.demo || result.isSuccess) reload()
                }
            } finally {
                if (access.session.value === session && actionState.value.busyId == id) {
                    actionState.value = G2ActionState()
                }
            }
        }
    }

    protected fun actionError(error: Throwable) = actionError(error.g2ErrorRes())

    protected fun actionError(errorRes: Int) {
        actionState.value = G2ActionState(errorRes = errorRes)
    }
}

@HiltViewModel
internal class MedicationTodayViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val access: G2Access,
    private val repository: G2Repository,
    scheduler: LocalReminderScheduler,
    private val writes: G2PendingWrites,
) : G2WritingViewModel(access, writes, savedState.get<String>("profileId").orEmpty(),
    setOf(G2WriteKind.SCHEDULE, G2WriteKind.SCHEDULE_CHANGE, G2WriteKind.CONFIRM, G2WriteKind.SNOOZE, G2WriteKind.CORRECTION)) {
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
        val recorded = (data.rows + data.earlier).filter { it.tookStock() }
        val writable = recorded.mapNotNull { it.stockHouseholdId }.distinct().filter { household ->
            access.demo || g2Result { access.require(household, CareScope.HOUSEHOLD_INVENTORY, CareAction.WRITE) }.isSuccess
        }
        val returnsStock = recorded.filter { it.stockHouseholdId in writable }.map { it.occurrence.occurrenceId }.toSet()
        access.requireCurrentSession(session)
        if (access.demo && data.rows.isEmpty() && data.earlier.isEmpty()) null
        else DaySchedule(data.rows, mayConfirm, data.prescriptions, maySchedule, data.reminderError, access.demo, returnsStock, data.earlier)
    }

    /** The lot in [allocation] may be the batch number printed on the package, which is what S05 shows. */
    fun createSchedule(prescriptionId: String, dueAt: Long, doseText: String, allocation: IntakeAllocation?) {
        val product = (screen.value as? UiState.Success)?.data?.prescriptions?.find { it.id == prescriptionId }?.product
        execute(
            G2WriteKind.SCHEDULE.name,
            errorRes = { if (it is NoMatchingLot) R.string.g2_stock_link_no_match else it.g2ErrorRes() },
        ) {
            val session = access.session.value
            val linked = allocation?.let { it.copy(lotId = linkedLot(repository.lots(it.householdId), it, product).lotId) }
            access.requireCurrentSession(session)
            writes.submit(profileId, G2WriteCommand.Schedule(prescriptionId, dueAt, doseText.trim().ifBlank { null }, linked))
        }
    }

    fun reviseSchedule(occurrenceId: String, version: Long, at: Long?, doseText: String?) =
        submit(G2WriteCommand.ScheduleChange(occurrenceId, version, at, doseText?.trim()?.ifBlank { null }))

    fun confirm(occurrenceId: String, version: Long) = submit(G2WriteCommand.Intake(occurrenceId, version, snooze = false))

    /** Withdraws a recorded result. The reason is mandatory and kept with the withdrawn record. */
    fun correct(occurrenceId: String, version: Long, reason: String) {
        val text = reason.trim()
        if (text.length !in 1..MAX_CORRECTION_REASON) return actionError(R.string.g2_correction_reason_required)
        submit(G2WriteCommand.Correction(occurrenceId, version, text))
    }

    fun snooze(occurrenceId: String, version: Long) = submit(G2WriteCommand.Intake(occurrenceId, version, snooze = true))
}

private class NoMatchingLot : Exception()

/** Of two purchases from one batch, links one that covers the dose; the order is stable so that a repeated save stays the same command. */
private fun linkedLot(lots: List<StockLot>, wanted: IntakeAllocation, product: MedicationProduct?): StockLot = lots
    .filter { it.lotId == wanted.lotId || it.batchCode?.trim().equals(wanted.lotId, ignoreCase = true) }
    .filter { product != null && sameProduct(it.product, product) && it.unit == wanted.unit && it.expiresAtEpochMillis > System.currentTimeMillis() }
    .minWithOrNull(compareBy({ it.lotId != wanted.lotId }, { it.quantity < wanted.quantity }, { it.lotId }))
    ?: throw NoMatchingLot()

/** Who may run C05 commands on this screen; [recipientProfileId] is the active profile an issue goes to. */
internal data class StockActions(val mayWrite: Boolean, val recipientProfileId: String?)

internal data class StockHistory(val lotId: String, val rows: List<StockMovementRecord>, val loading: Boolean = false)

@HiltViewModel
internal class HouseholdInventoryViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val access: G2Access,
    private val repository: G2Repository,
    private val writes: G2PendingWrites,
    private val clock: G2Clock,
    private val evidence: G2Evidence,
    viewer: EvidenceViewer,
) : G2WritingViewModel(access, writes, savedState.get<String>("householdId").orEmpty(),
    setOf(G2WriteKind.PURCHASE, G2WriteKind.STOCK_CHANGE)) {
    private val householdId = savedState.get<String>("householdId").orEmpty()
    val screen: StateFlow<UiState<List<StockLot>>> = load(repository.changes) {
        access.require(householdId, CareScope.HOUSEHOLD_INVENTORY, CareAction.READ)
        repository.lots(householdId).takeIf { it.isNotEmpty() }
    }
    val stockActions: StateFlow<UiState<StockActions>> = load(repository.changes) {
        val session = access.session.value
        access.require(householdId, CareScope.HOUSEHOLD_INVENTORY, CareAction.READ)
        val mayWrite = g2Result { access.require(householdId, CareScope.HOUSEHOLD_INVENTORY, CareAction.WRITE) }.isSuccess
        val recipient = session.activeProfileId?.takeIf { profile ->
            g2Result { access.require(profile, CareScope.MEDICATION, CareAction.WRITE) }.isSuccess
        }
        access.requireCurrentSession(session)
        StockActions(mayWrite, recipient)
    }

    /**
     * C05-T06 days left per lot, from the doses of the active profile only. A lot is missing here, and shows as not
     * enough data, when the caller may not read that profile: household access never reveals a schedule.
     */
    val supply: StateFlow<UiState<Map<String, SupplyEstimate>>> = load(repository.changes) {
        val session = access.session.value
        access.require(householdId, CareScope.HOUSEHOLD_INVENTORY, CareAction.READ)
        val profileId = session.activeProfileId?.takeIf { profile ->
            g2Result { access.require(profile, CareScope.MEDICATION, CareAction.READ) }.isSuccess
        } ?: return@load emptyMap()
        val planned = repository.plannedUse(profileId)
        val lots = repository.lots(householdId)
        access.requireCurrentSession(session)
        val now = clock.now()
        lots.associate { it.lotId to estimateSupply(it, planned, now) }
    }
    /** Bill photos by purchase ID, for the lots and the drafts of this cabinet. */
    val receipts: StateFlow<UiState<Map<String, EvidenceSource>>> = load(repository.changes) {
        val session = access.session.value
        access.require(householdId, CareScope.HOUSEHOLD_INVENTORY, CareAction.READ)
        evidence.receipts(householdId, session.activeProfileId).also { access.requireCurrentSession(session) }
    }
    val paper = viewer.session(viewModelScope)

    private val historyState = MutableStateFlow<StockHistory?>(null)
    val history = historyState.asStateFlow()
    private var historyJob: Job? = null

    fun issue(lotId: String, amount: String) {
        val quantity = parseG2Quantity(amount) ?: return actionError(ContractError.Conflict())
        val recipient = (stockActions.value as? UiState.Success)?.data?.recipientProfileId
            ?: return actionError(ContractError.Forbidden())
        stock(StockChange(StockChangeType.ISSUE, lotId, quantity = quantity, recipientProfileId = recipient))
    }

    fun transfer(lotId: String, location: String, threshold: String) {
        val minimum = threshold.trim().takeIf { it.isNotEmpty() }?.let { parseG2Quantity(it) ?: return actionError(ContractError.Conflict()) }
        stock(StockChange(StockChangeType.TRANSFER, lotId, location = location.trim().ifBlank { null }, minQuantity = minimum))
    }

    fun stocktake(lotId: String, counted: String, reason: String, threshold: String) {
        val balance = parseG2Count(counted) ?: return actionError(ContractError.Conflict())
        val minimum = threshold.trim().takeIf { it.isNotEmpty() }?.let { parseG2Quantity(it) ?: return actionError(ContractError.Conflict()) }
        if (reason.isBlank()) return actionError(ContractError.Conflict())
        stock(StockChange(StockChangeType.STOCKTAKE, lotId, quantity = balance, reason = reason.trim(), minQuantity = minimum))
    }

    private fun stock(change: StockChange) {
        val requestId = UUID.randomUUID().toString()
        execute(G2WriteKind.STOCK_CHANGE.name) {
            writes.submit(householdId, G2WriteCommand.Stock(change), requestId)
            historyState.value?.let { if (it.lotId == change.lotId) openHistory(it.lotId) }
        }
    }

    fun openHistory(lotId: String) {
        historyJob?.cancel()
        historyJob = viewModelScope.launch {
            val session = access.session.value
            historyState.value = StockHistory(lotId, emptyList(), loading = true)
            val result = g2Result {
                repository.stockHistory(householdId, lotId).also { access.requireCurrentSession(session) }
            }
            result.onSuccess { historyState.value = StockHistory(lotId, it) }.onFailure {
                historyState.value = null
                actionError(it)
            }
        }
    }

    fun closeHistory() {
        historyJob?.cancel()
        historyState.value = null
    }
    /** Bills waiting to be posted. Someone who may only view the cabinet has none to post, which is no error. */
    val purchases = load(repository.changes) {
        if (access.demo || !access.mayWriteStock(householdId)) return@load null
        repository.purchaseDrafts(householdId).takeIf { it.isNotEmpty() }
    }

    fun post(draft: PurchaseDraft, amount: String, unit: String, batchCode: String, expiresAt: Long) {
        val quantity = parseG2Quantity(amount) ?: return actionError(ContractError.Conflict())
        if (unit.isBlank() || batchCode.trim().length !in 1..80) return actionError(ContractError.Conflict())
        submit(G2WriteCommand.Purchase(draft.id, quantity, unit.trim(), expiresAt, batchCode.trim()))
    }
}

/** Either the fixed FAKE comparison of the S17 frame or the review of saved data. */
internal data class TransitionScreenData(
    val demo: MedicationChangeSet? = null,
    val review: TransitionReview? = null,
    val mayWrite: Boolean = false,
)

@HiltViewModel
internal class PrescriptionTransitionViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val access: G2Access,
    repository: G2Repository,
    private val writes: G2PendingWrites,
    private val clock: G2Clock,
    viewer: EvidenceViewer,
) : G2WritingViewModel(access, writes, { access.session.value.activeProfileId.orEmpty() }, setOf(G2WriteKind.TRANSITION)) {
    val demo = access.demo
    private val changeSetId = savedState.get<String>("changeSetId").orEmpty()
    private val decisions = MutableStateFlow<Map<String, LineDraft>>(emptyMap())

    /** The photo of the follow-up prescription, opened beside the comparison (C17-T02). */
    val paper = viewer.session(viewModelScope)

    /** Decisions of the user by [draftKey]; lines without one show the suggestion of the diff. */
    val drafts = decisions.asStateFlow()

    val screen: StateFlow<UiState<TransitionScreenData>> = load(repository.changes) {
        val session = access.session.value
        val profileId = session.activeProfileId.orEmpty()
        access.require(profileId, CareScope.MEDICATION, CareAction.READ)
        if (access.demo) {
            // The FAKE change set belongs to the demo profile.
            return@load demoChangeSet().takeIf { profileId == DEMO_PROFILE_ID && it.id == changeSetId }?.let { TransitionScreenData(demo = it) }
        }
        val mayWrite = g2Result { access.require(profileId, CareScope.MEDICATION, CareAction.WRITE) }.isSuccess
        val review = repository.transition(profileId, changeSetId)
        access.requireCurrentSession(session)
        review?.let { TransitionScreenData(review = it, mayWrite = mayWrite) }
    }

    fun save(line: TransitionLine, draft: LineDraft) = decisions.update { it + (line.draftKey to draft) }

    /**
     * Sends every confirmed line as one ChangeSet. Its ID is the request ID, so a retry cannot apply it twice.
     * A review that no longer fits is read again; lines whose doses did not change keep their decision.
     */
    fun apply(review: TransitionReview) {
        val now = clock.now()
        val confirmed = review.lines.mapNotNull { it.decide(drafts.value.of(it), now) }
        if (review.doseDue(now) || confirmed.size != review.lines.size) {
            actionError(review.errorRes(ContractError.Conflict()))
            return reload()
        }
        if (review.lines.any { it.dropsHeldStock(drafts.value.of(it)) }) return actionError(R.string.g2_s17_stock_held_error)
        execute(G2WriteKind.TRANSITION.name, { review.errorRes(it) }) {
            writes.submit(review.profileId, G2WriteCommand.Transition(review.id, review.sources.map(SavedPrescription::id), confirmed))
        }
    }

    /** A dose can also come due between the check above and the commit, so the clock is read again. */
    private fun TransitionReview.errorRes(error: Throwable): Int =
        if (error is ContractError.Conflict && doseDue(clock.now())) R.string.g2_s17_dose_due_error else error.g2ErrorRes()
}

/** Includes the dose versions, so a decision made on an older schedule is asked again. */
private val TransitionLine.draftKey get() =
    key + doses.joinToString("") { "|${it.occurrence.occurrenceId}:${it.occurrence.scheduleVersion}" }

internal fun Map<String, LineDraft>.of(line: TransitionLine): LineDraft = this[line.draftKey] ?: LineDraft(line.suggested)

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
    private val repository: G2Repository,
    private val writes: G2PendingWrites,
    viewer: EvidenceViewer,
) : G2WritingViewModel(access, writes, savedState.get<String>("profileId").orEmpty(),
    setOf(G2WriteKind.VACCINATION, G2WriteKind.VACCINATION_REMINDER, G2WriteKind.VACCINATION_CHANGE,
        G2WriteKind.VACCINATION_REVIEW)) {
    private val profileId = savedState.get<String>("profileId").orEmpty()
    private var pendingCertificate: PendingCertificate? = null
    val paper = viewer.session(viewModelScope)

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

    /** DuplicateReview: [merge] folds the duplicate into the kept entry, otherwise both stay as separate doses. */
    fun review(pair: VaccinationDuplicate, merge: Boolean) =
        submit(G2WriteCommand.VaccinationReview(pair.duplicate.draft.id, pair.duplicate.version, pair.primary.draft.id, merge))

    fun openCertificate(id: String, ref: DocumentRevisionRef) = paper.open(vaccinationEvidence(profileId, id, ref))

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
