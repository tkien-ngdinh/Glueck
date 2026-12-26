package com.glueck.app.features.g2_medication.data

import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.MedicationOccurrence
import com.glueck.app.core.contracts.MedicationOccurrenceStatus
import com.glueck.app.core.contracts.MedicationProduct
import com.glueck.app.core.contracts.MedicationUseSource
import com.glueck.app.core.contracts.MedicationUseSourceKind
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** C17 (#113): diff, decisions, the ChangeSet transaction with rollback and replay, and the stock check. */
class C17TransitionTest {
    private val now = demoDay(1_797_583_860_000L).timeInMillis + 10 * HOUR
    private val keepA = product("Thuốc A", "10 mg")
    private val changeB = product("Thuốc B", "20 mg")
    private val stopC = product("Thuốc C", "5 mg")
    private val addD = product("Thuốc D", "1 g")
    private val stronger = product("Thuốc B", "40 mg")

    // ── diff ──

    @Test fun diffCoversKeepChangeStopAndAdd() {
        val lines = diffTransition(regimen(), followUp())
        assertEquals(listOf(ChangeKind.KEEP, ChangeKind.CHANGE, ChangeKind.STOP, ChangeKind.ADD), lines.map { it.suggested })
        assertEquals(listOf("Thuốc A", "Thuốc B", "Thuốc C", "Thuốc D"), lines.map { it.product.displayName })
        assertEquals(listOf("b1", "b2"), lines[1].doses.map { it.occurrence.occurrenceId })
        assertNull(lines[2].source)
        assertTrue(lines[3].doses.isEmpty())
    }

    @Test fun strengthWrittenInTheNameIsAChangeOfTheSameMedicine() {
        val line = diffTransition(listOf(dose("x", product("Cefixime 100mg"))), listOf(rx("new", product("Cefixime  200 MG")))).single()
        assertEquals(ChangeKind.CHANGE, line.suggested)
    }

    @Test fun sameIngredientOrAnotherFormIsNeverTreatedAsInterchangeable() {
        val brand = product("Biệt dược X", "500 mg").copy(activeIngredientText = "Paracetamol")
        val other = product("Biệt dược Y", "500 mg").copy(activeIngredientText = "paracetamol")
        val lines = diffTransition(listOf(dose("x", brand)), listOf(rx("y", other)))
        assertEquals(listOf(ChangeKind.UNCLEAR, ChangeKind.UNCLEAR), lines.map { it.suggested })
        assertEquals(listOf(null, "y"), lines.map { it.source?.id })

        val syrup = changeB.copy(strengthText = "40 mg", dosageForm = "Siro")
        assertEquals(ChangeKind.UNCLEAR, diffTransition(listOf(dose("b", changeB)), listOf(rx("b", syrup))).single().suggested)
    }

    @Test fun ambiguousAndRepeatedLinesStayUnclear() {
        val twoStrengths = diffTransition(listOf(dose("b", changeB)), listOf(rx("n1", stronger), rx("n2", product("Thuốc B", "80 mg"))))
        assertTrue(twoStrengths.all { it.suggested == ChangeKind.UNCLEAR })
        val repeated = diffTransition(listOf(dose("a", keepA)), listOf(rx("a1", keepA), rx("a2", keepA)))
        assertEquals(listOf(ChangeKind.KEEP, ChangeKind.UNCLEAR), repeated.map { it.suggested })
    }

    @Test fun onlyOpenFutureDosesBelongToTheRegimen() {
        val rows = listOf(
            dose("past", keepA, now - 1), dose("future", keepA, now + 1),
            dose("done", keepA, now + 2, MedicationOccurrenceStatus.RECORDED),
            dose("canceled", keepA, now + 2, MedicationOccurrenceStatus.CANCELED),
            dose("snoozed", keepA, now + 2, MedicationOccurrenceStatus.SNOOZED),
        )
        assertEquals(listOf("future", "snoozed"), currentRegimen(rows, now).map { it.occurrence.occurrenceId })
    }

    @Test fun photoLinesFormOnePrescriptionAndAnyOtherRouteArgumentOpensTheNewest() {
        val photo = "photo-" + "a".repeat(64)
        val first = rx("$photo-line-1", keepA, 100)
        val second = rx("$photo-line-2", addD, 100 + 3 * 24 * HOUR)
        val manual = rx("manual", stopC, 100 + 24 * HOUR)
        val saved = listOf(manual, second, first)
        listOf(LATEST_TRANSITION, DEMO_CHANGE_SET_ID).forEach {
            assertEquals(listOf(first, second), followUpPrescription(it, saved))
        }
        assertEquals(listOf(manual), followUpPrescription(transitionId(listOf("manual")), saved))
        // Another line joined the prescription after the link was made.
        assertNull(followUpPrescription(transitionId(listOf(first.id)), saved))
        assertNull(followUpPrescription(LATEST_TRANSITION, emptyList()))
    }

    // ── decisions ──

    @Test fun linesNeedDirectionsAndAFutureTimeBeforeTheyCount() {
        val (keep, change, stop, add) = diffTransition(regimen(), followUp())
        assertEquals(ChangeKind.KEEP, keep.decide(LineDraft(ChangeKind.KEEP), now)?.kind)
        assertNull(change.decide(LineDraft(ChangeKind.CHANGE), now))
        assertNull(change.decide(LineDraft(ChangeKind.CHANGE, "1 viên", minuteOfDay = 60), now))
        val moved = requireNotNull(change.decide(LineDraft(ChangeKind.CHANGE, " 1 viên ", minuteOfDay = 21 * 60), now))
        assertEquals("1 viên", moved.doseText)
        assertEquals(listOf(at(0, 21), at(1, 21)), moved.dueAts)
        assertNull(add.decide(LineDraft(ChangeKind.ADD, "1 viên"), now))
        assertNull(add.decide(LineDraft(ChangeKind.ADD, "1 viên", dueAt = now), now))
        assertNull(add.decide(LineDraft(ChangeKind.UNCLEAR), now))
        // A medicine missing from the new prescription has no source for another dose.
        assertNull(stop.decide(LineDraft(ChangeKind.CHANGE, "1 viên"), now))
    }

    // ── transaction ──

    @Test fun changeSetCancelsCreatesAndRecordsInOneCommit() {
        val server = Server()
        server.apply(command())
        assertEquals(MedicationOccurrenceStatus.SCHEDULED, server.status("a1"))
        assertEquals(listOf("b1", "b2", "c1"), server.doses.values.filter { it.occurrence.status == MedicationOccurrenceStatus.CANCELED }
            .map { it.occurrence.occurrenceId }.sorted())
        assertEquals(2L, server.doses.getValue("c1").occurrence.scheduleVersion)
        val applied = server.applied.getValue(command().changeSetId)
        val created = applied.lines.flatMap { it.createdIds }.map(server.doses::getValue)
        assertEquals(listOf(stronger, stronger, addD), created.map { it.occurrence.product })
        assertEquals(listOf("2 viên", "2 viên", "1 gói"), created.map { it.occurrence.doseText })
        assertEquals(server.doses.getValue("b1").occurrence.dueAtEpochMillis, created.first().occurrence.dueAtEpochMillis)
        assertEquals(setOf("b1", "b2", "c1") + created.map { it.occurrence.occurrenceId }, applied.doseIds.toSet())
    }

    @Test fun failureInTheMiddleOfTheCommitKeepsTheOldSchedule() {
        val writes = 3 + 3 + 1
        for (failAt in 1..writes) {
            val server = Server()
            val before = server.doses.toMap()
            server.failAtWrite = failAt
            assertTrue(g2Result { server.apply(command()) }.exceptionOrNull() is ContractError.Network)
            assertEquals(before, server.doses)
            assertTrue(server.applied.isEmpty())
            server.failAtWrite = null
            server.apply(command())
            assertEquals(1, server.applied.size)
        }
    }

    @Test fun replayAfterALostAcknowledgementDoesNotApplyTwice() {
        val server = Server()
        server.apply(command())
        val committed = server.doses.toMap()
        // The journal sends the decoded bytes again, later than the first try.
        val replay = G2CommandCodec.decode(G2CommandCodec.encode(command())) as G2WriteCommand.Transition
        server.apply(replay, now + 30 * 24 * HOUR)
        assertEquals(committed, server.doses)
        assertEquals(1, server.applied.size)
    }

    @Test fun anotherDecisionForAnAppliedChangeSetIsRejected() {
        val server = Server()
        server.apply(command())
        val committed = server.doses.toMap()
        val other = command().let { it.copy(decisions = it.decisions.map { line ->
            if (line.kind == ChangeKind.STOP) line.copy(kind = ChangeKind.KEEP) else line
        }) }
        assertConflict { server.apply(other) }
        assertEquals(committed, server.doses)
    }

    @Test fun staleConfirmedOrPastDosesRejectTheWholeChangeSet() {
        val edits = listOf<(SavedIntake) -> SavedIntake>(
            { it.copy(occurrence = it.occurrence.copy(scheduleVersion = 2)) },
            { it.copy(occurrence = it.occurrence.copy(status = MedicationOccurrenceStatus.RECORDED)) },
            { it.copy(occurrence = it.occurrence.copy(dueAtEpochMillis = now)) },
        )
        // Also for the kept medicine: the user decided on a schedule that no longer exists.
        for (id in listOf("a1", "c1")) edits.forEach { edit ->
            val server = Server()
            server.doses[id] = edit(server.doses.getValue(id))
            val before = server.doses.toMap()
            assertConflict { server.apply(command()) }
            assertEquals(before, server.doses)
        }
    }

    @Test fun incompleteOrForgedCommandsNeverReachTheServer() {
        val valid = command()
        val add = valid.decisions.last()
        fun decisions(change: (TransitionDecision) -> TransitionDecision) = valid.copy(decisions = valid.decisions.map(change))
        listOf(
            valid.copy(changeSetId = transitionId(listOf("other"))),
            valid.copy(decisions = valid.decisions.dropLast(1)),
            valid.copy(decisions = valid.decisions + add),
            valid.copy(decisions = emptyList()),
            decisions { if (it == add) it.copy(doseText = " ") else it },
            decisions { if (it == add) it.copy(dueAts = emptyList()) else it },
            decisions { if (it.kind == ChangeKind.STOP) it.copy(kind = ChangeKind.UNCLEAR) else it },
            decisions { if (it == add) it.copy(dueAts = listOf(now)) else it },
        ).forEach { command ->
            val server = Server()
            assertConflict { server.apply(command) }
            assertTrue(server.applied.isEmpty())
        }
    }

    @Test fun aDoseAddedAfterTheReviewIsNoticed() {
        val server = Server()
        assertTrue(command().covers(server.doses.values.toList(), now))
        assertTrue(!command().covers(server.doses.values + dose("late", keepA), now))
    }

    @Test fun linkedStockSurvivesAChangeOfTimeButNotOfDirections() {
        fun allocationAfter(text: String): IntakeAllocation? {
            val linked = dose("a1", keepA, doseText = "1 viên", allocation = allocation("1"))
            val source = rx("a", keepA)
            val line = diffTransition(listOf(linked), listOf(source)).single()
            val server = Server(listOf(linked), listOf(source))
            val decision = requireNotNull(line.decide(LineDraft(ChangeKind.CHANGE, text, minuteOfDay = 22 * 60), now))
            server.apply(G2WriteCommand.Transition(transitionId(listOf("a")), listOf("a"), listOf(decision)))
            return server.doses.values.single { it.occurrence.status == MedicationOccurrenceStatus.SCHEDULED }.allocation
        }
        assertEquals(allocation("1"), allocationAfter("1 viên"))
        assertNull(allocationAfter("2 viên"))
    }

    // ── stock ──

    @Test fun stockCheckSeparatesUnknownShortLowAndEnough() {
        val doses = listOf(dose("a1", keepA, allocation = allocation("2")), dose("a2", keepA, allocation = allocation("2")))
        fun state(lots: List<StockLot>?) = checkTransitionStock(keepA, doses, lots, now).state
        assertEquals(StockState.UNKNOWN, state(null))
        assertEquals(StockState.SHORT, state(emptyList()))
        assertEquals(StockState.SHORT, state(listOf(lot("3"))))
        assertEquals(StockState.SHORT, state(listOf(lot("9", expiresAt = now))))
        assertEquals(StockState.SHORT, state(listOf(lot("9").copy(product = stronger))))
        assertEquals(StockState.SHORT, state(listOf(lot("9").copy(unit = "hộp"))))
        assertEquals(StockState.LOW, state(listOf(lot("5").copy(minQuantity = BigDecimal(5)))))
        assertEquals(StockState.ENOUGH, state(listOf(lot("2"), lot("2"))))
        assertEquals(StockState.ENOUGH, checkTransitionStock(keepA, emptyList(), listOf(lot("1")), now).state)
    }

    @Test
    fun aDoseThatStillHoldsStockIsNeverCanceled() {
        fun held(id: String) = regimen().map { dose ->
            if (dose.occurrence.occurrenceId != id) dose else dose.copy(corrections = listOf(
                IntakeCorrection(1L, "Bấm nhầm", now, "uid", now, "uid", true, StockPosting.POSTED, "movement-$id", StockReversal.PENDING)))
        }
        listOf("b2", "c1").forEach { id -> // Changed and stopped.
            val server = Server(held(id))
            assertConflict { server.apply(command()) }
            assertTrue(server.doses.values.all { it.occurrence.status == MedicationOccurrenceStatus.SCHEDULED })
            assertTrue(server.applied.isEmpty())
        }
        Server(held("a1")).apply(command()) // A kept dose stays open, so its stock can still be returned.
    }

    // ── fixtures ──

    private fun regimen() = listOf(
        dose("a1", keepA, at(0, 12)), dose("b1", changeB, at(0, 13)), dose("c1", stopC, at(0, 18)), dose("b2", changeB, at(1, 13)),
    )

    private fun followUp() = listOf(rx("rx-a", keepA), rx("rx-b", stronger), rx("rx-d", addD))

    private fun command(): G2WriteCommand.Transition {
        val drafts = listOf(LineDraft(ChangeKind.KEEP), LineDraft(ChangeKind.CHANGE, "2 viên"), LineDraft(ChangeKind.STOP),
            LineDraft(ChangeKind.ADD, "1 gói", dueAt = at(0, 20)))
        val ids = followUp().map(SavedPrescription::id)
        return G2WriteCommand.Transition(transitionId(ids), ids,
            diffTransition(regimen(), followUp()).zip(drafts).map { (line, draft) -> requireNotNull(line.decide(draft, now)) })
    }

    /** Buffers writes and publishes them together, like a Firestore transaction. */
    private inner class Server(open: List<SavedIntake> = regimen(), saved: List<SavedPrescription> = followUp()) {
        val doses = open.associateByTo(sortedMapOf()) { it.occurrence.occurrenceId }
        val sources = saved.associateBy(SavedPrescription::id)
        val applied = mutableMapOf<String, AppliedTransition>()
        var failAtWrite: Int? = null

        fun apply(command: G2WriteCommand.Transition, at: Long = now) {
            val writes = mutableListOf<() -> Unit>()
            fun write(change: () -> Unit) {
                writes += change
                if (writes.size == failAtWrite) throw ContractError.Network()
            }
            runTransition(object : TransitionTransaction {
                private fun <T> read(value: T): T = value.also { check(writes.isEmpty()) { "Firestore requires reads before writes" } }
                override fun applied(id: String) = read(applied[id])
                override fun source(id: String) = read(sources[id])
                override fun dose(id: String) = read(doses[id])
                override fun cancel(dose: SavedIntake, now: Long) = write {
                    val row = dose.occurrence
                    doses[row.occurrenceId] = dose.copy(occurrence = row.copy(
                        status = MedicationOccurrenceStatus.CANCELED, scheduleVersion = row.scheduleVersion + 1), changedAt = now)
                }
                override fun create(dose: NewDose, now: Long) = write {
                    check(dose.id !in doses)
                    doses[dose.id] = dose(dose.id, dose.source.product, dose.dueAt, doseText = dose.doseText, allocation = dose.allocation)
                }
                override fun record(transition: AppliedTransition) = write { applied[transition.id] = transition }
            }, command, "uid", at)
            writes.forEach { it() }
        }

        fun status(id: String) = doses.getValue(id).occurrence.status
    }

    private fun at(day: Int, hour: Int) = demoDay(now, day).timeInMillis + hour * HOUR

    private fun product(name: String, strength: String? = null) = MedicationProduct(name, strength, "Viên", null)

    private fun rx(id: String, product: MedicationProduct, savedAt: Long = 1L) = SavedPrescription(id, product, savedAt)

    private fun allocation(amount: String) = IntakeAllocation("home", "lot", BigDecimal(amount), "viên")

    private fun lot(amount: String, expiresAt: Long = now + HOUR) =
        StockLot("lot", "stock", keepA, BigDecimal(amount), "viên", expiresAt)

    private fun dose(
        id: String, product: MedicationProduct, dueAt: Long = now + HOUR,
        status: MedicationOccurrenceStatus = MedicationOccurrenceStatus.SCHEDULED, doseText: String? = null,
        allocation: IntakeAllocation? = null,
    ) = SavedIntake(
        MedicationOccurrence(id, id, 1L, "old-rx", product, doseText, dueAt, dueAt, SCHEDULE_ZONE, status,
            MedicationUseSource(MedicationUseSourceKind.CONFIRMED_PRESCRIPTION, "old-rx", 1L)),
        allocation, null, null, null, null, 1L,
    )

    private fun assertConflict(work: () -> Unit) =
        assertTrue(g2Result { work() }.exceptionOrNull() is ContractError.Conflict)

    private companion object { const val HOUR = 3_600_000L }
}
