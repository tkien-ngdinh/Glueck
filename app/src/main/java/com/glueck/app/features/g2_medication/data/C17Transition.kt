package com.glueck.app.features.g2_medication.data

import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.MedicationOccurrenceStatus
import com.glueck.app.core.contracts.MedicationProduct
import java.math.BigDecimal
import java.text.Normalizer

/*
 * C17 prescription transition (#113). Everything here is pure: the diff between the open C04 doses and a saved
 * follow-up prescription, the plan of one confirmed ChangeSet, and the order of reads and writes of its
 * transaction. FirestoreG2Store supplies the real transaction, the unit tests an in-memory one.
 */

internal const val TRANSITION = "transition"

/** Route argument of "the newest saved prescription". Any argument that is not a [transitionId] means the same. */
internal const val LATEST_TRANSITION = "latest"
internal const val MAX_TRANSITION_LINES = 10
internal const val MAX_TRANSITION_DOSES = 40
internal const val MAX_DOSE_TEXT = 200

private val transitionIdFormat = Regex("cs-[0-9a-f]{64}")
private val openStatuses = setOf(MedicationOccurrenceStatus.SCHEDULED, MedicationOccurrenceStatus.SNOOZED)

// ───────────────────────────── review ─────────────────────────────

/** One medicine of the comparison: its open future doses, its line in the follow-up prescription, or both. */
internal data class TransitionLine(
    val key: String,
    val suggested: ChangeKind,
    val source: SavedPrescription?,
    val doses: List<SavedIntake>,
    val stock: StockCheck = StockCheck(StockState.UNKNOWN),
) {
    val product: MedicationProduct get() = source?.product ?: doses.first().occurrence.product

    /** What the user may decide. A medicine missing from the new prescription has no source for a new dose. */
    val choices: List<ChangeKind> get() = when {
        doses.isEmpty() -> listOf(ChangeKind.ADD, ChangeKind.KEEP)
        source == null -> listOf(ChangeKind.KEEP, ChangeKind.STOP)
        else -> listOf(ChangeKind.KEEP, ChangeKind.CHANGE, ChangeKind.STOP)
    }
}

internal data class TransitionReview(
    val id: String,
    val profileId: String,
    val sources: List<SavedPrescription>,
    val lines: List<TransitionLine>,
    val profileName: String? = null,
    val applied: AppliedTransition? = null,
    val reminderError: Boolean = false,
) {
    val savedAt: Long get() = applied?.prescribedAt ?: sources.maxOf(SavedPrescription::savedAt)
    val tooLarge: Boolean get() = lines.size > MAX_TRANSITION_LINES || lines.sumOf { it.doses.size } > MAX_TRANSITION_DOSES
}

/** A reviewed dose came due since the review was read, so its line no longer matches the open schedule. */
internal fun TransitionReview.doseDue(now: Long): Boolean =
    applied == null && lines.any { line -> line.doses.any { it.occurrence.dueAtEpochMillis <= now } }

/** The stored result of a ChangeSet. Immutable, so it doubles as the idempotency record. */
internal data class AppliedTransition(
    val id: String,
    val digest: String,
    val sourceIds: List<String>,
    val prescribedAt: Long,
    val appliedAt: Long,
    val appliedBy: String,
    val lines: List<AppliedLine>,
) {
    val doseIds: List<String> get() = lines.flatMap { it.canceledIds + it.createdIds }
}

internal data class AppliedLine(
    val kind: ChangeKind,
    val old: MedicationProduct?,
    val oldAt: Long?,
    val new: MedicationProduct?,
    val newAt: Long?,
    val doseText: String?,
    val canceledIds: List<String>,
    val createdIds: List<String>,
)

/** Stable for the same set of prescription lines: adding or removing a line gives another ChangeSet. */
internal fun transitionId(sourceIds: Collection<String>): String =
    "cs-" + sha256Hex(sourceIds.sorted().joinToString("\u0000").toByteArray())

/**
 * The prescription lines that belong to [changeSetId], or the newest group for any other argument.
 * Lines of one photo form a prescription. Lines typed in by hand carry no shared ID, so those saved on the same
 * day are read as one. Null when the group changed since the link was made, or nothing is saved.
 */
internal fun followUpPrescription(changeSetId: String, prescriptions: List<SavedPrescription>): List<SavedPrescription>? {
    val groups = prescriptions.groupBy(::prescriptionGroup).values
    val group = if (changeSetId.matches(transitionIdFormat)) {
        groups.firstOrNull { rows -> transitionId(rows.map(SavedPrescription::id)) == changeSetId }
    } else {
        groups.maxByOrNull { rows -> rows.maxOf(SavedPrescription::savedAt) }
    }
    return group?.sortedWith(compareBy(SavedPrescription::savedAt, SavedPrescription::id))
}

private val photoLine = Regex("(photo-[0-9a-f]{64})-line-[0-9]+")

private fun prescriptionGroup(saved: SavedPrescription): String =
    photoLine.matchEntire(saved.id)?.groupValues?.get(1) ?: "day-${demoDay(saved.savedAt).timeInMillis}"

// ───────────────────────────── diff ─────────────────────────────

/** Open doses that are still ahead. Past and recorded doses are history and never part of a ChangeSet. */
internal fun currentRegimen(intakes: List<SavedIntake>, now: Long): List<SavedIntake> = intakes.filter {
    it.occurrence.status in openStatuses && it.occurrence.dueAtEpochMillis > now
}.sortedWith(compareBy({ it.occurrence.dueAtEpochMillis }, { it.occurrence.occurrenceId }))

/**
 * Suggests a decision per medicine. Only an identical product is kept on its own and only the same name with
 * another strength is suggested as a change; a shared ingredient never makes two medicines interchangeable, so
 * those and every ambiguous match stay [ChangeKind.UNCLEAR] until the user decides.
 */
internal fun diffTransition(current: List<SavedIntake>, followUp: List<SavedPrescription>): List<TransitionLine> {
    val old = mutableListOf<MutableList<SavedIntake>>()
    current.forEach { dose ->
        val known = old.firstOrNull { sameProduct(it.first().product, dose.product) }
        if (known != null) known += dose else old += mutableListOf(dose)
    }
    val openOld = old.toMutableList()
    val openNew = followUp.toMutableList()
    val lines = mutableListOf<TransitionLine>()
    fun pair(doses: MutableList<SavedIntake>, source: SavedPrescription, kind: ChangeKind) {
        lines += TransitionLine("rx-${source.id}", kind, source, doses)
        openOld.removeAll { it === doses }
        openNew.removeAll { it === source }
    }

    old.forEach { doses ->
        openNew.firstOrNull { sameProduct(it.product, doses.first().product) }?.let { pair(doses, it, ChangeKind.KEEP) }
    }
    // A second line of a medicine that is already matched cannot be read as another medicine.
    val repeated = openNew.filter { source -> lines.any { sameProduct(it.product, source.product) } }.map(SavedPrescription::id).toSet()
    openOld.toList().forEach { doses ->
        val product = doses.first().product
        val name = product.baseName()
        val source = openNew.filter { it.id !in repeated && it.product.baseName() == name }.singleOrNull()
        val onlyOld = openOld.count { it.first().product.baseName() == name } == 1
        if (source != null && onlyOld) {
            pair(doses, source, if (isStrengthChange(product, source.product)) ChangeKind.CHANGE else ChangeKind.UNCLEAR)
        }
    }
    openOld.forEach { doses ->
        val unclear = openNew.any { related(doses.first().product, it.product) }
        lines += TransitionLine("dose-${doses.first().occurrence.occurrenceId}",
            if (unclear) ChangeKind.UNCLEAR else ChangeKind.STOP, null, doses)
    }
    openNew.forEach { source ->
        val unclear = source.id in repeated || openOld.any { related(it.first().product, source.product) } ||
            openNew.any { it.id != source.id && related(it.product, source.product) }
        lines += TransitionLine("rx-${source.id}", if (unclear) ChangeKind.UNCLEAR else ChangeKind.ADD, source, emptyList())
    }
    return lines
}

private val SavedIntake.product get() = occurrence.product

private val strengthInName =
    Regex("""\d+(?:[.,]\d+)?\s*(?:mcg|µg|mg|g|ml|iu|ui|%)(?:\s*/\s*\d*(?:[.,]\d+)?\s*(?:ml|g|mg))?(?![\p{L}])""")
private val spaces = Regex("""\s+""")

private fun String.folded() = Normalizer.normalize(this, Normalizer.Form.NFC).lowercase().replace(spaces, " ").trim()

/** The name without its strength, so "Cefixime 100mg" and "Cefixime 200mg" read as one medicine. */
private fun MedicationProduct.baseName(): String {
    val name = displayName.folded()
    return name.replace(strengthInName, " ").replace(spaces, " ").trim().ifEmpty { name }
}

private fun MedicationProduct.strength(): String? =
    (strengthText?.folded() ?: strengthInName.find(displayName.folded())?.value)?.replace(" ", "")?.ifEmpty { null }

private fun MedicationProduct.ingredient() = activeIngredientText?.folded()?.ifEmpty { null }

private fun related(first: MedicationProduct, second: MedicationProduct) = first.baseName() == second.baseName() ||
    (first.ingredient() != null && first.ingredient() == second.ingredient())

private fun isStrengthChange(old: MedicationProduct, new: MedicationProduct): Boolean {
    val before = old.strength()
    val after = new.strength()
    return before != null && after != null && before != after &&
        old.dosageForm?.folded() == new.dosageForm?.folded() && old.ingredient() == new.ingredient()
}

// ───────────────────────────── user decisions ─────────────────────────────

/** What the user entered for a line. [minuteOfDay] moves every replaced dose, [dueAt] is the first dose of a new one. */
internal data class LineDraft(
    val kind: ChangeKind,
    val doseText: String = "",
    val minuteOfDay: Int? = null,
    val dueAt: Long? = null,
)

internal val ChangeKind.cancelsDoses get() = this == ChangeKind.STOP || this == ChangeKind.CHANGE

/** Whether [draft] would cancel a dose whose stock is still to be given back; a canceled dose could never return it. */
internal fun TransitionLine.dropsHeldStock(draft: LineDraft) = draft.kind.cancelsDoses && doses.any { it.heldMovementId != null }

internal data class DoseRef(val id: String, val version: Long)

/** One confirmed line. [dueAts] holds the replacement of each [current] dose, or the first dose of an added medicine. */
internal data class TransitionDecision(
    val kind: ChangeKind,
    val sourceId: String?,
    val current: List<DoseRef>,
    val dueAts: List<Long> = emptyList(),
    val doseText: String? = null,
)

/** The confirmed decision, or null while the line is unclear or misses its directions or a future time. */
internal fun TransitionLine.decide(draft: LineDraft, now: Long): TransitionDecision? {
    if (draft.kind !in choices) return null
    val refs = doses.map { DoseRef(it.occurrence.occurrenceId, it.occurrence.scheduleVersion) }
    if (draft.kind != ChangeKind.CHANGE && draft.kind != ChangeKind.ADD) return TransitionDecision(draft.kind, source?.id, refs)
    val text = draft.doseText.trim()
    val times = newTimes(draft)
    if (text.length !in 1..MAX_DOSE_TEXT || times.isEmpty() || times.any { it <= now }) return null
    return TransitionDecision(draft.kind, source?.id, refs, times, text)
}

/** Times of the doses [draft] would create. */
internal fun TransitionLine.newTimes(draft: LineDraft): List<Long> = when (draft.kind) {
    ChangeKind.CHANGE -> doses.map { dose ->
        val due = dose.occurrence.dueAtEpochMillis
        draft.minuteOfDay?.let { demoDay(due).timeInMillis + it * 60_000L } ?: due
    }
    ChangeKind.ADD -> listOfNotNull(draft.dueAt)
    else -> emptyList()
}

// ───────────────────────────── transaction ─────────────────────────────

internal data class NewDose(
    val id: String, val source: SavedPrescription, val dueAt: Long, val doseText: String?, val allocation: IntakeAllocation?,
)

/** Reads and writes of one ChangeSet transaction. Every read happens before the first write, as Firestore requires. */
internal interface TransitionTransaction {
    fun applied(id: String): AppliedTransition?
    fun source(id: String): SavedPrescription?
    fun dose(id: String): SavedIntake?
    fun cancel(dose: SavedIntake, now: Long)
    fun create(dose: NewDose, now: Long)
    fun record(transition: AppliedTransition)
}

/**
 * Applies [command] once: stopped and replaced doses are canceled, new doses are created and the result is
 * recorded, all in [txn]. A replay of the same request returns without writing. Any stale version, past dose or
 * unclear line throws [ContractError.Conflict] before the first write, so the old schedule stays whole.
 */
internal fun runTransition(
    txn: TransitionTransaction, command: G2WriteCommand.Transition, uid: String, now: Long, checkpoint: () -> Unit = {},
) {
    command.validate()
    val digest = command.digest()
    val saved = txn.applied(command.changeSetId)
    checkpoint()
    if (saved != null) {
        if (saved.digest != digest) throw ContractError.Conflict()
        return
    }
    val sources = command.sourceIds.associateWith { txn.source(it) ?: throw ContractError.NotFound() }
    val cancel = mutableListOf<SavedIntake>()
    val create = mutableListOf<NewDose>()
    val lines = command.decisions.mapIndexed { index, decision ->
        val doses = decision.current.map { ref ->
            val dose = txn.dose(ref.id) ?: throw ContractError.NotFound()
            val row = dose.occurrence
            if (row.scheduleVersion != ref.version || row.status !in openStatuses || row.dueAtEpochMillis <= now ||
                (decision.kind.cancelsDoses && dose.heldMovementId != null)
            ) {
                throw ContractError.Conflict()
            }
            dose
        }
        if (doses.any { !sameProduct(it.product, doses.first().product) }) throw ContractError.Conflict()
        val source = decision.sourceId?.let(sources::getValue)
        val replaced = if (decision.kind.cancelsDoses) doses else emptyList()
        val added = decision.dueAts.mapIndexed { position, dueAt ->
            if (source == null || dueAt <= now || dueAt > Long.MAX_VALUE - 3_600_000L) throw ContractError.Conflict()
            NewDose(
                "${command.changeSetId}-$index-$position", source, dueAt, decision.doseText,
                // The linked amount was entered for the old directions, so it only survives a change of time.
                doses.getOrNull(position)?.takeIf {
                    sameProduct(it.product, source.product) && it.occurrence.doseText?.trim() == decision.doseText
                }?.allocation,
            )
        }
        cancel += replaced
        create += added
        AppliedLine(
            decision.kind, doses.firstOrNull()?.product, doses.firstOrNull()?.occurrence?.dueAtEpochMillis,
            source?.product, added.firstOrNull()?.dueAt, decision.doseText,
            replaced.map { it.occurrence.occurrenceId }, added.map(NewDose::id),
        )
    }
    checkpoint()
    cancel.forEach { txn.cancel(it, now) }
    create.forEach { txn.create(it, now) }
    txn.record(AppliedTransition(command.changeSetId, digest, command.sourceIds, sources.values.maxOf { it.savedAt }, now, uid, lines))
}

private fun G2WriteCommand.Transition.validate() {
    val refs = decisions.flatMap(TransitionDecision::current)
    val valid = sourceIds.size in 1..MAX_TRANSITION_LINES && sourceIds.all(::validDocumentId) &&
        changeSetId == transitionId(sourceIds) &&
        decisions.size in 1..MAX_TRANSITION_LINES && refs.size <= MAX_TRANSITION_DOSES &&
        refs.all { validDocumentId(it.id) && it.version in 1L until Long.MAX_VALUE } &&
        refs.distinctBy(DoseRef::id).size == refs.size &&
        // Every line of the prescription is decided exactly once.
        decisions.mapNotNull(TransitionDecision::sourceId).sorted() == sourceIds.sorted() &&
        decisions.all(TransitionDecision::isComplete)
    if (!valid) throw ContractError.Conflict()
}

private fun TransitionDecision.isComplete(): Boolean {
    val directions = doseText != null && doseText.isNotBlank() && doseText.length <= MAX_DOSE_TEXT
    return when (kind) {
        ChangeKind.KEEP -> dueAts.isEmpty() && (current.isNotEmpty() || sourceId != null)
        ChangeKind.STOP -> dueAts.isEmpty() && current.isNotEmpty()
        ChangeKind.CHANGE -> sourceId != null && current.isNotEmpty() && dueAts.size == current.size && directions
        ChangeKind.ADD -> sourceId != null && current.isEmpty() && dueAts.size == 1 && directions
        ChangeKind.UNCLEAR -> false
    }
}

internal fun G2WriteCommand.Transition.digest(): String = sha256Hex(G2CommandCodec.encode(this))

/** Whether the reviewed doses are still the whole open schedule, so a dose added meanwhile is reviewed too. */
internal fun G2WriteCommand.Transition.covers(intakes: List<SavedIntake>, now: Long): Boolean =
    currentRegimen(intakes, now).map { it.occurrence.occurrenceId }.toSet() ==
        decisions.flatMap(TransitionDecision::current).map(DoseRef::id).toSet()

// ───────────────────────────── C05 stock ─────────────────────────────

internal enum class StockState { UNKNOWN, ENOUGH, LOW, SHORT }

/** [available] is the valid balance in [unit]. UNKNOWN means no readable cabinet, not an empty one. */
internal data class StockCheck(val state: StockState, val available: BigDecimal? = null, val unit: String? = null)

/**
 * Compares the valid lots of [product] with the amounts already linked to [doses]. Directions are free text, so
 * without linked amounts only an empty or low balance can be reported.
 */
internal fun checkTransitionStock(product: MedicationProduct, doses: List<SavedIntake>, lots: List<StockLot>?, now: Long): StockCheck {
    if (lots == null) return StockCheck(StockState.UNKNOWN)
    val valid = lots.filter { it.expiresAtEpochMillis > now && it.quantity.signum() > 0 && sameProduct(it.product, product) }
    val needed = doses.filter { sameProduct(it.product, product) }.mapNotNull(SavedIntake::allocation).groupBy(IntakeAllocation::unit)
        .mapValues { (_, rows) -> rows.sumOf { it.quantity } }
    val unit = needed.keys.firstOrNull() ?: valid.firstOrNull()?.unit
    fun balance(of: String?): BigDecimal = valid.filter { it.unit == of }.sumOf { it.quantity }
    val available = balance(unit)
    val threshold = valid.filter { it.unit == unit }.mapNotNull(StockLot::minQuantity).maxOrNull()
    val state = when {
        valid.isEmpty() || needed.any { (of, amount) -> balance(of) < amount } -> StockState.SHORT
        threshold != null && available <= threshold -> StockState.LOW
        else -> StockState.ENOUGH
    }
    return StockCheck(state, available, unit)
}
