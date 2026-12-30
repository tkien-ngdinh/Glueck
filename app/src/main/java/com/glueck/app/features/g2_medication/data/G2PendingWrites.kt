package com.glueck.app.features.g2_medication.data

import com.glueck.app.core.auth.SessionCleanupRegistry
import com.glueck.app.core.auth.UserSession
import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.DocumentRevisionRef
import com.glueck.app.core.contracts.DocumentType
import com.glueck.app.core.contracts.SourceRef
import com.glueck.app.core.contracts.SourceType
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

@Singleton
internal class G2PendingWrites internal constructor(
    private val access: G2Access,
    private val repository: G2Repository,
    private val evidence: G2Evidence,
    private val store: G2PendingStore,
    cleanup: SessionCleanupRegistry,
    private val io: CoroutineDispatcher,
) {
    @Inject constructor(
        access: G2Access,
        repository: G2Repository,
        evidence: G2Evidence,
        store: G2PendingStore,
        cleanup: SessionCleanupRegistry,
    ) : this(access, repository, evidence, store, cleanup, Dispatchers.IO)

    private val mutex = Mutex()
    private val journalRevision = MutableStateFlow(0L)
    val updates = journalRevision.map { Unit }
    private val running = mutableSetOf<Job>()

    init {
        cleanup.register("g2-pending-writes") {
            val jobs = synchronized(running) { running.toList() }
            jobs.forEach { it.cancel() }
            withContext(io) {
                mutex.withLock {
                    store.clear()
                    journalRevision.update { it + 1 }
                }
            }
        }
    }

    suspend fun capture(input: EvidenceInput?): PendingEvidence? = input?.let {
        withContext(io) {
            val bytes = java.io.ByteArrayOutputStream()
            it.content.open().use { source ->
                val buffer = ByteArray(16 * 1024)
                while (true) {
                    ensureActive()
                    val size = source.read(buffer)
                    if (size < 0) break
                    if (bytes.size() + size > MAX_G2_EVIDENCE_BYTES) throw ContractError.Conflict()
                    bytes.write(buffer, 0, size)
                }
            }
            if (bytes.size() == 0) throw ContractError.Conflict()
            PendingEvidence(it.title, it.mimeType, bytes.toByteArray())
        }
    }

    suspend fun submit(targetId: String, command: G2WriteCommand, requestId: String? = null): MedicationImport? =
        inSession { session ->
            val scope = authorize(session, targetId, command.kind)
            authorizeDependencies(session, command)
            val payload = withContext(io) {
                try {
                    G2CommandCodec.encode(command)
                } catch (_: java.io.UTFDataFormatException) {
                    throw ContractError.Conflict(message = "G2 request field is too long")
                }
            }
            val id = requestId ?: command.requestIdForExistingEntity()
            if (id != null && !validDocumentId(id)) throw ContractError.Conflict()
            val write = locked(session) {
                val kinds = when (command) {
                    is G2WriteCommand.Intake, is G2WriteCommand.ScheduleChange, is G2WriteCommand.Correction ->
                        setOf(G2WriteKind.CONFIRM, G2WriteKind.SNOOZE, G2WriteKind.SCHEDULE_CHANGE, G2WriteKind.CORRECTION)
                    is G2WriteCommand.VaccinationChange, is G2WriteCommand.VaccinationReminder,
                    is G2WriteCommand.VaccinationReview ->
                        setOf(G2WriteKind.VACCINATION_CHANGE, G2WriteKind.VACCINATION_REMINDER, G2WriteKind.VACCINATION_REVIEW)
                    else -> setOf(command.kind)
                }
                val outstanding = store.list(scope, kinds)
                val sameId = outstanding.find { it.id == id }
                if (sameId != null && !sameId.payload.contentEquals(payload)) throw ContractError.Conflict()
                sameId ?: outstanding.find { id == null && it.kind == command.kind && it.payload.contentEquals(payload) }
                    ?: G2PendingWrite(id ?: UUID.randomUUID().toString(), command.kind, payload).also {
                        store.put(scope, it)
                        journalRevision.update { version -> version + 1 }
                    }
            }
            send(session, scope, write, command)
        }

    suspend fun pending(targetId: String, kinds: Set<G2WriteKind>): Boolean = inSession { session ->
        for (kind in kinds) {
            val scope = recoverableScope(session, targetId, kind) ?: continue
            if (locked(session) { store.list(scope, setOf(kind)).isNotEmpty() }) return@inSession true
        }
        false
    }

    suspend fun retry(targetId: String, kinds: Set<G2WriteKind>): MedicationImport? = inSession { session ->
        var imported: MedicationImport? = null
        var found = false
        for (kind in kinds) {
            val scope = recoverableScope(session, targetId, kind) ?: continue
            val requests = locked(session) { store.list(scope, setOf(kind)) }
            for (write in requests) {
                found = true
                val command = withContext(io) { G2CommandCodec.decode(write.payload) }
                val result = send(session, scope, write, command)
                if (result != null) imported = result
            }
        }
        if (!found) throw ContractError.NotFound("No authorized pending G2 request")
        imported
    }

    private suspend fun send(
        session: UserSession, scope: G2WriteScope, write: G2PendingWrite, command: G2WriteCommand,
    ): MedicationImport? {
        val result = try {
            authorize(session, scope.targetId, command.kind)
            authorizeDependencies(session, command)
            watchAccess(session, scope, write, command) {
                transmit(session, scope, write, command)
            }.also {
                authorize(session, scope.targetId, command.kind)
                authorizeDependencies(session, command)
            }
        } catch (error: ContractError) {
            if (access.session.value === session &&
                (error is ContractError.Conflict || error is ContractError.NotFound ||
                    error is ContractError.Forbidden || error is ContractError.Expired)
            ) {
                locked(session) { remove(scope, write) }
            }
            throw error
        }
        locked(session) { remove(scope, write) }
        return result
    }

    private fun remove(scope: G2WriteScope, write: G2PendingWrite) {
        store.remove(scope, write)
        journalRevision.update { it + 1 }
    }

    private suspend fun transmit(
        session: UserSession, scope: G2WriteScope, write: G2PendingWrite, command: G2WriteCommand,
    ): MedicationImport? = when (command) {
        is G2WriteCommand.Import -> import(session, scope.targetId, write.id, command)
        is G2WriteCommand.Schedule -> {
            repository.createIntake(scope.targetId, ScheduleInput(write.id, command.prescriptionId,
                command.dueAt, command.dose, command.allocation))
            null
        }
        is G2WriteCommand.ScheduleChange -> {
            repository.reviseIntake(scope.targetId, command)
            null
        }
        is G2WriteCommand.Intake -> {
            if (command.snooze) repository.snooze(scope.targetId, command.occurrenceId, command.version)
            else repository.confirm(scope.targetId, command.occurrenceId, command.version)
            null
        }
        is G2WriteCommand.Correction -> {
            repository.correct(scope.targetId, command)
            null
        }
        is G2WriteCommand.Purchase -> {
            repository.postPurchase(scope.targetId, command.purchaseId, command.quantity, command.unit,
                command.expiresAt, command.batchCode)
            null
        }
        is G2WriteCommand.Vaccination -> {
            val ref = command.evidence?.let {
                val doc = evidence.attach(scope.targetId, "g2-evidence-${write.id}", vaccinationSource(write.id),
                    CareScope.VACCINATION, DocumentType.VACCINATION_CERTIFICATE, it.content())
                DocumentRevisionRef(doc.documentId, doc.revision)
            }
            access.requireCurrentSession(session)
            repository.saveVaccination(scope.targetId, VaccinationDraft(write.id, command.name, command.date,
                command.lot, command.planned), ref)
            null
        }
        is G2WriteCommand.VaccinationChange -> {
            repository.changeVaccination(scope.targetId, command)
            null
        }
        is G2WriteCommand.VaccinationReminder -> {
            repository.updateVaccinationReminder(scope.targetId, command.planId, command.version, command.dueAt)
            null
        }
        is G2WriteCommand.Stock -> {
            repository.changeStock(scope.targetId, write.id, command.change)
            null
        }
        is G2WriteCommand.VaccinationReview -> {
            repository.reviewVaccination(scope.targetId, command)
            null
        }
        is G2WriteCommand.Transition -> {
            repository.applyTransition(scope.targetId, command)
            null
        }
    }

    private suspend fun <T> watchAccess(
        session: UserSession,
        scope: G2WriteScope,
        write: G2PendingWrite,
        command: G2WriteCommand,
        work: suspend () -> T,
    ): T = coroutineScope {
        val operation = this
        val watcher = launch {
            access.updates.drop(1).collectLatest {
                val error = g2Result {
                    authorize(session, scope.targetId, command.kind)
                    authorizeDependencies(session, command)
                }.exceptionOrNull()
                if (error is ContractError.Forbidden || error is ContractError.Expired ||
                    error is ContractError.Unauthenticated
                ) {
                    if (access.session.value === session) locked(session) { remove(scope, write) }
                    operation.cancel()
                }
            }
        }
        try {
            work()
        } finally {
            watcher.cancel()
        }
    }

    private suspend fun import(
        session: UserSession, profileId: String, id: String, command: G2WriteCommand.Import,
    ): MedicationImport {
        val receipt = command.type == ImportKind.RECEIPT
        val doc = command.evidence?.let {
            evidence.attach(profileId, "g2-evidence-${command.evidenceRequestId ?: id}",
                SourceRef(if (receipt) SourceType.STOCK_RECEIPT else SourceType.PRESCRIPTION, id),
                CareScope.MEDICATION, if (receipt) DocumentType.PURCHASE_RECEIPT else DocumentType.PRESCRIPTION, it.content())
        }
        access.requireCurrentSession(session)
        access.require(profileId, CareScope.MEDICATION, CareAction.WRITE)
        val entry = MedicationImport(id, profileId, command.type, command.product,
            doc?.let { DocumentRevisionRef(it.documentId, it.revision) }, null, command.simulatedOcr,
            command.householdId, command.lineId)
        repository.saveImport(entry)
        if (receipt) shareReceipt(id, command)
        return entry
    }

    /**
     * C05: the original bill stays in the profile, which other members of the household cannot open. Their S05 reads
     * this copy. The bill is already saved, so a failed copy never fails the command: S05 then uses the original.
     */
    private suspend fun shareReceipt(id: String, command: G2WriteCommand.Import) {
        val householdId = command.householdId ?: return
        val photo = command.evidence ?: return
        g2Result {
            evidence.attach(householdId, "g2-receipt-${command.evidenceRequestId ?: id}", SourceRef(SourceType.STOCK_RECEIPT, id),
                CareScope.HOUSEHOLD_INVENTORY, DocumentType.PURCHASE_RECEIPT, photo.content())
        }
    }

    private suspend fun authorizeDependencies(session: UserSession, command: G2WriteCommand) {
        if (command is G2WriteCommand.Import && command.type == ImportKind.RECEIPT && !access.demo) {
            access.require(command.householdId ?: throw ContractError.Conflict(), CareScope.HOUSEHOLD_INVENTORY, CareAction.WRITE)
        }
        // An issue is handed to a profile, so it also needs the right to write that profile's medication.
        if (command is G2WriteCommand.Stock) {
            command.change.recipientProfileId?.let { access.require(it, CareScope.MEDICATION, CareAction.WRITE) }
        }
        access.requireCurrentSession(session)
    }

    private suspend fun authorize(session: UserSession, targetId: String, kind: G2WriteKind): G2WriteScope {
        access.requireCurrentSession(session)
        access.require(targetId, kind.scope, kind.action)
        access.requireCurrentSession(session)
        return G2WriteScope(session.uid, targetId, kind.scope)
    }

    private suspend fun recoverableScope(session: UserSession, targetId: String, kind: G2WriteKind): G2WriteScope? =
        try {
            authorize(session, targetId, kind)
        } catch (error: ContractError) {
            if (error !is ContractError.Forbidden && error !is ContractError.Expired) throw error
            access.requireCurrentSession(session)
            if (kind.scope == CareScope.HOUSEHOLD_INVENTORY || session.activeProfileId == targetId) {
                val scope = G2WriteScope(session.uid, targetId, kind.scope)
                locked(session) { store.list(scope, setOf(kind)).forEach { remove(scope, it) } }
            }
            null
        }

    private suspend fun <T> locked(session: UserSession, work: () -> T): T =
        withContext(io) {
            mutex.withLock {
                ensureActive()
                access.requireCurrentSession(session)
                work()
            }
        }

    private suspend fun <T> inSession(work: suspend (UserSession) -> T): T {
        val session = access.session.value
        val job = checkNotNull(currentCoroutineContext()[Job])
        synchronized(running) {
            access.requireCurrentSession(session)
            running.add(job)
        }
        try {
            if (!session.isSignedIn) throw ContractError.Unauthenticated()
            return work(session).also { access.requireCurrentSession(session) }
        } finally {
            synchronized(running) { running.remove(job) }
        }
    }
}
