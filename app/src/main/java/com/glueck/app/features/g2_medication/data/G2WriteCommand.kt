package com.glueck.app.features.g2_medication.data

import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.DavMedicationSource
import com.glueck.app.core.contracts.MedicationProduct
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.math.BigDecimal

internal enum class G2WriteKind(val scope: CareScope, val action: CareAction = CareAction.WRITE) {
    IMPORT(CareScope.MEDICATION),
    SCHEDULE(CareScope.MEDICATION),
    SCHEDULE_CHANGE(CareScope.MEDICATION),
    CONFIRM(CareScope.MEDICATION, CareAction.CONFIRM_INTAKE),
    SNOOZE(CareScope.MEDICATION, CareAction.CONFIRM_INTAKE),
    PURCHASE(CareScope.HOUSEHOLD_INVENTORY),
    VACCINATION(CareScope.VACCINATION),
    VACCINATION_REMINDER(CareScope.VACCINATION),
    VACCINATION_CHANGE(CareScope.VACCINATION),
    STOCK_CHANGE(CareScope.HOUSEHOLD_INVENTORY),
    VACCINATION_REVIEW(CareScope.VACCINATION),
    TRANSITION(CareScope.MEDICATION),
    CORRECTION(CareScope.MEDICATION, CareAction.CONFIRM_INTAKE),
}

internal sealed interface G2WriteCommand {
    val kind: G2WriteKind

    data class Import(
        val type: ImportKind,
        val product: MedicationProduct,
        val householdId: String?,
        val evidence: PendingEvidence?,
        val simulatedOcr: Boolean,
        val lineId: String = G2_SINGLE_LINE,
        val evidenceRequestId: String? = null,
    ) : G2WriteCommand { override val kind = G2WriteKind.IMPORT }

    data class Schedule(
        val prescriptionId: String,
        val dueAt: Long,
        val dose: String?,
        val allocation: IntakeAllocation?,
    ) : G2WriteCommand { override val kind = G2WriteKind.SCHEDULE }

    data class ScheduleChange(
        val occurrenceId: String,
        val version: Long,
        val scheduledAt: Long?,
        val dose: String?,
    ) : G2WriteCommand { override val kind = G2WriteKind.SCHEDULE_CHANGE }

    data class Intake(
        val occurrenceId: String,
        val version: Long,
        val snooze: Boolean,
    ) : G2WriteCommand { override val kind = if (snooze) G2WriteKind.SNOOZE else G2WriteKind.CONFIRM }

    /** C04 CorrectionEvent: withdraws the result recorded at [version] and opens the dose again. */
    data class Correction(
        val occurrenceId: String,
        val version: Long,
        val reason: String,
    ) : G2WriteCommand { override val kind = G2WriteKind.CORRECTION }

    data class Purchase(
        val purchaseId: String,
        val quantity: BigDecimal,
        val unit: String,
        val expiresAt: Long,
        val batchCode: String? = null,
    ) : G2WriteCommand { override val kind = G2WriteKind.PURCHASE }

    data class Vaccination(
        val name: String,
        val date: Long,
        val lot: String?,
        val planned: Boolean,
        val evidence: PendingEvidence?,
    ) : G2WriteCommand { override val kind = G2WriteKind.VACCINATION }

    data class VaccinationReminder(
        val planId: String,
        val version: Long,
        val dueAt: Long?,
    ) : G2WriteCommand { override val kind = G2WriteKind.VACCINATION_REMINDER }

    data class VaccinationChange(
        val planId: String,
        val version: Long,
        val appointmentAt: Long?,
        val performedAt: Long?,
        val cancel: Boolean = false,
    ) : G2WriteCommand { override val kind = G2WriteKind.VACCINATION_CHANGE }

    /** C05 issue/transfer/stocktake. The journal ID (a UUID per confirmation) is the movement key. */
    data class Stock(val change: StockChange) : G2WriteCommand { override val kind = G2WriteKind.STOCK_CHANGE }

    /** C21 DuplicateReview of [recordId] at [version] against [otherId]: merge into it or keep both. */
    data class VaccinationReview(
        val recordId: String,
        val version: Long,
        val otherId: String,
        val merge: Boolean,
    ) : G2WriteCommand { override val kind = G2WriteKind.VACCINATION_REVIEW }

    /** C17: the decisions for every line of a follow-up prescription, applied as one ChangeSet. */
    data class Transition(
        val changeSetId: String,
        val sourceIds: List<String>,
        val decisions: List<TransitionDecision>,
    ) : G2WriteCommand { override val kind = G2WriteKind.TRANSITION }

    fun requestIdForExistingEntity(): String? = when (this) {
        is Intake -> "intake-$occurrenceId-$version"
        is ScheduleChange -> "intake-$occurrenceId-$version"
        is Correction -> "intake-$occurrenceId-$version"
        is Purchase -> "purchase-$purchaseId"
        is VaccinationReminder -> "reminder-$planId-$version"
        is VaccinationChange -> "reminder-$planId-$version"
        // Same key space as the plan changes: one command per entry version.
        is VaccinationReview -> "reminder-$recordId-$version"
        is Transition -> changeSetId
        else -> null
    }
}

internal const val MAX_G2_EVIDENCE_BYTES = 10 * 1024 * 1024

internal data class PendingEvidence(val title: String, val mimeType: String, val bytes: ByteArray) {
    fun content() = EvidenceInput(title, mimeType, { bytes.inputStream() })
}

internal object G2CommandCodec {
    fun encode(command: G2WriteCommand): ByteArray {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            out.writeUTF(command.kind.name)
            when (command) {
                is G2WriteCommand.Import -> {
                    out.writeUTF(command.type.name)
                    out.product(command.product)
                    out.optional(command.householdId)
                    out.evidence(command.evidence)
                    out.writeBoolean(command.simulatedOcr)
                    // Leave the original byte encoding intact for already journaled single lines.
                    if (command.lineId != G2_SINGLE_LINE || command.evidenceRequestId != null) {
                        out.writeUTF(command.lineId)
                        out.optional(command.evidenceRequestId)
                    }
                }
                is G2WriteCommand.Schedule -> {
                    out.writeUTF(command.prescriptionId)
                    out.writeLong(command.dueAt)
                    out.optional(command.dose)
                    out.writeBoolean(command.allocation != null)
                    command.allocation?.let {
                        out.writeUTF(it.householdId)
                        out.writeUTF(it.lotId)
                        out.writeUTF(it.quantity.stripTrailingZeros().toString())
                        out.writeUTF(it.unit)
                    }
                }
                is G2WriteCommand.ScheduleChange -> {
                    out.writeUTF(command.occurrenceId)
                    out.writeLong(command.version)
                    out.writeBoolean(command.scheduledAt != null)
                    command.scheduledAt?.let(out::writeLong)
                    out.optional(command.dose)
                }
                is G2WriteCommand.Intake -> {
                    out.writeUTF(command.occurrenceId)
                    out.writeLong(command.version)
                }
                is G2WriteCommand.Correction -> {
                    out.writeUTF(command.occurrenceId)
                    out.writeLong(command.version)
                    out.writeUTF(command.reason)
                }
                is G2WriteCommand.Purchase -> {
                    out.writeUTF(command.purchaseId)
                    out.writeUTF(command.quantity.stripTrailingZeros().toString())
                    out.writeUTF(command.unit)
                    out.writeLong(command.expiresAt)
                    if (command.batchCode != null) out.writeUTF(command.batchCode)
                }
                is G2WriteCommand.Vaccination -> {
                    out.writeUTF(command.name)
                    out.writeLong(command.date)
                    out.optional(command.lot)
                    out.writeBoolean(command.planned)
                    out.evidence(command.evidence)
                }
                is G2WriteCommand.VaccinationChange -> {
                    out.writeUTF(command.planId)
                    out.writeLong(command.version)
                    out.optional(command.appointmentAt?.toString())
                    out.optional(command.performedAt?.toString())
                    out.writeBoolean(command.cancel)
                }
                is G2WriteCommand.VaccinationReminder -> {
                    out.writeUTF(command.planId)
                    out.writeLong(command.version)
                    out.writeBoolean(command.dueAt != null)
                    command.dueAt?.let(out::writeLong)
                }
                is G2WriteCommand.Stock -> with(command.change) {
                    out.writeUTF(type.name)
                    out.writeUTF(lotId)
                    out.optional(quantity?.stripTrailingZeros()?.toPlainString())
                    out.optional(location)
                    out.optional(reason)
                    out.optional(recipientProfileId)
                    out.optional(minQuantity?.stripTrailingZeros()?.toPlainString())
                }
                is G2WriteCommand.VaccinationReview -> {
                    out.writeUTF(command.recordId)
                    out.writeLong(command.version)
                    out.writeUTF(command.otherId)
                    out.writeBoolean(command.merge)
                }
                is G2WriteCommand.Transition -> {
                    out.writeUTF(command.changeSetId)
                    out.rows(command.sourceIds) { out.writeUTF(it) }
                    out.rows(command.decisions) { line ->
                        out.writeUTF(line.kind.name)
                        out.optional(line.sourceId)
                        out.rows(line.current) { dose ->
                            out.writeUTF(dose.id)
                            out.writeLong(dose.version)
                        }
                        out.rows(line.dueAts) { out.writeLong(it) }
                        out.optional(line.doseText)
                    }
                }
            }
        }
        return bytes.toByteArray()
    }

    fun decode(payload: ByteArray): G2WriteCommand = DataInputStream(ByteArrayInputStream(payload)).use { input ->
        when (val kind = G2WriteKind.valueOf(input.readUTF())) {
            G2WriteKind.IMPORT -> G2WriteCommand.Import(
                ImportKind.valueOf(input.readUTF()), input.product(), input.optional(), input.evidence(), input.readBoolean(),
                lineId = if (input.available() == 0) G2_SINGLE_LINE else input.readUTF(),
                evidenceRequestId = if (input.available() == 0) null else input.optional(),
            )
            G2WriteKind.SCHEDULE -> G2WriteCommand.Schedule(
                input.readUTF(), input.readLong(), input.optional(),
                if (input.readBoolean()) IntakeAllocation(input.readUTF(), input.readUTF(), input.readUTF().toBigDecimal(), input.readUTF()) else null,
            )
            G2WriteKind.SCHEDULE_CHANGE -> G2WriteCommand.ScheduleChange(
                input.readUTF(), input.readLong(), if (input.readBoolean()) input.readLong() else null, input.optional(),
            )
            G2WriteKind.CONFIRM, G2WriteKind.SNOOZE ->
                G2WriteCommand.Intake(input.readUTF(), input.readLong(), kind == G2WriteKind.SNOOZE)
            G2WriteKind.CORRECTION -> G2WriteCommand.Correction(input.readUTF(), input.readLong(), input.readUTF())
            G2WriteKind.PURCHASE -> G2WriteCommand.Purchase(
                input.readUTF(), input.readUTF().toBigDecimal(), input.readUTF(), input.readLong(),
                batchCode = if (input.available() == 0) null else input.readUTF(),
            )
            G2WriteKind.VACCINATION -> G2WriteCommand.Vaccination(
                input.readUTF(), input.readLong(), input.optional(), input.readBoolean(), input.evidence(),
            )
            G2WriteKind.VACCINATION_CHANGE -> G2WriteCommand.VaccinationChange(
                input.readUTF(), input.readLong(), input.optional()?.toLong(), input.optional()?.toLong(), input.readBoolean(),
            )
            G2WriteKind.VACCINATION_REMINDER -> G2WriteCommand.VaccinationReminder(
                input.readUTF(), input.readLong(), if (input.readBoolean()) input.readLong() else null,
            )
            G2WriteKind.STOCK_CHANGE -> G2WriteCommand.Stock(StockChange(
                StockChangeType.valueOf(input.readUTF()), input.readUTF(), input.optional()?.toBigDecimal(),
                input.optional(), input.optional(), input.optional(), input.optional()?.toBigDecimal(),
            ))
            G2WriteKind.VACCINATION_REVIEW -> G2WriteCommand.VaccinationReview(
                input.readUTF(), input.readLong(), input.readUTF(), input.readBoolean(),
            )
            G2WriteKind.TRANSITION -> G2WriteCommand.Transition(
                input.readUTF(), input.rows { readUTF() },
                input.rows {
                    TransitionDecision(
                        ChangeKind.valueOf(readUTF()), optional(), rows { DoseRef(readUTF(), readLong()) },
                        rows { readLong() }, optional(),
                    )
                },
            )
        }
    }

    private fun DataOutputStream.optional(value: String?) {
        writeBoolean(value != null)
        value?.let(::writeUTF)
    }

    private fun DataInputStream.optional(): String? = if (readBoolean()) readUTF() else null

    private fun <T> DataOutputStream.rows(values: List<T>, write: (T) -> Unit) {
        writeInt(values.size)
        values.forEach(write)
    }

    private fun <T> DataInputStream.rows(next: DataInputStream.() -> T): List<T> {
        val size = readInt()
        if (size !in 0..available()) throw ContractError.Conflict()
        return List(size) { next() }
    }

    private fun DataOutputStream.product(value: MedicationProduct) {
        writeUTF(value.displayName)
        optional(value.strengthText)
        optional(value.dosageForm)
        optional(value.activeIngredientText)
        writeBoolean(value.dav != null)
        value.dav?.let {
            writeLong(it.sourceId)
            writeUTF(it.sourceUrl)
            writeUTF(it.retrievedAtUtc)
        }
    }

    private fun DataInputStream.product(): MedicationProduct {
        val name = readUTF()
        val strength = optional()
        val form = optional()
        val ingredient = optional()
        val dav = if (readBoolean()) DavMedicationSource(readLong(), readUTF(), readUTF()) else null
        return MedicationProduct(name, strength, form, dav, ingredient)
    }

    private fun DataOutputStream.evidence(value: PendingEvidence?) {
        writeBoolean(value != null)
        if (value != null) {
            if (value.bytes.size !in 1..MAX_G2_EVIDENCE_BYTES) throw ContractError.Conflict()
            writeUTF(value.title)
            writeUTF(value.mimeType)
            writeInt(value.bytes.size)
            write(value.bytes)
        }
    }

    private fun DataInputStream.evidence(): PendingEvidence? {
        if (!readBoolean()) return null
        val title = readUTF()
        val mime = readUTF()
        val size = readInt()
        if (size !in 1..MAX_G2_EVIDENCE_BYTES || size > available()) throw ContractError.Conflict()
        return PendingEvidence(title, mime, ByteArray(size).also(::readFully))
    }
}
