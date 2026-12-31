package com.glueck.app.features.g2_medication.data

import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.auth.FakeAuthRepository
import com.glueck.app.core.auth.SessionCleanupRegistry
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.MedicationOccurrence
import com.glueck.app.core.contracts.MedicationOccurrenceStatus
import com.glueck.app.core.contracts.MedicationProduct
import com.glueck.app.core.contracts.MedicationUseSource
import com.glueck.app.core.contracts.MedicationUseSourceKind
import com.glueck.app.core.contracts.SourceRef
import com.glueck.app.core.contracts.SourceType
import com.glueck.app.core.contracts.TimelineAdapter
import com.glueck.app.core.contracts.TimelineEvent
import com.glueck.app.core.contracts.TimelineItem
import com.glueck.app.core.contracts.TimelineQuery
import com.glueck.app.core.contracts.TimelineWithdrawal
import com.glueck.app.core.data.DataSourceMode
import com.glueck.app.features.g1_profile_comms.data.FakeChannelAccessChecker
import com.glueck.app.features.g1_profile_comms.data.FakeProfileDocumentStore
import com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** #131: what C03, C04, C17 and C21 records put on the C01 timeline, and what happens when C01 does not answer. */
@OptIn(ExperimentalCoroutinesApi::class)
class G2TimelineTest {
    private val text = object : G2TimelineText {
        override fun prescription(product: MedicationProduct) = "rx ${product.label()}"
        override fun receipt(product: MedicationProduct) = "bill ${product.label()}"
        override fun intake(product: MedicationProduct) = "taken ${product.label()}"
        override fun transition(lines: Int) = "applied $lines"
        override fun vaccination(name: String) = "dose $name"
    }
    private val product = MedicationProduct("Thuốc mẫu", "5 mg", null, null)

    @Test
    fun prescriptionReceiptAndTransitionKeepTheTimeAndIdOfTheSavedRecord() {
        assertEquals(TimelineChange(CareScope.MEDICATION, SourceRef(SourceType.PRESCRIPTION, "rx"), 1L, 10L, "rx Thuốc mẫu 5 mg"),
            SavedPrescription("rx", product, 10L).timelineChange(text))
        assertEquals(TimelineChange(CareScope.HOUSEHOLD_INVENTORY, SourceRef(SourceType.STOCK_RECEIPT, "bill"), 1L, 20L, "bill Thuốc mẫu 5 mg"),
            SavedReceipt("bill", product, 20L).timelineChange(text))
        val line = AppliedLine(ChangeKind.KEEP, product, null, product, null, null, emptyList(), emptyList())
        assertEquals(TimelineChange(CareScope.MEDICATION, SourceRef(SourceType.PRESCRIPTION, "cs-1"), 1L, 30L, "applied 2"),
            AppliedTransition("cs-1", "digest", listOf("rx"), 5L, 30L, "uid", listOf(line, line)).timelineChange(text))
    }

    @Test
    fun onlyRecordedDosesAreShownAndACorrectionTakesTheEntryAway() {
        assertNull(dose(MedicationOccurrenceStatus.SCHEDULED, 1L).timelineChange(text))
        assertNull(dose(MedicationOccurrenceStatus.CANCELED, 2L).timelineChange(text))
        val recorded = dose(MedicationOccurrenceStatus.RECORDED, 2L).copy(recordedAt = 50L).timelineChange(text)!!
        assertEquals(listOf(2L, 50L, "taken Thuốc mẫu 5 mg"), listOf(recorded.revision, recorded.at, recorded.summary))
        val corrected = dose(MedicationOccurrenceStatus.SCHEDULED, 3L).copy(corrections = listOf(correction)).timelineChange(text)!!
        assertEquals(3L, corrected.revision)
        assertNull(corrected.at)
        assertNull(corrected.summary)
    }

    @Test
    fun anAppointmentIsNoProofOfADoseAndAMergedOrCanceledEntryLeaves() {
        val plan = SavedVaccination(VaccinationDraft("v", "Mũi mẫu", 100L, null, planned = true), null, 1L, null)
        assertNull(plan.timelineChange(text))
        val done = plan.copy(status = COMPLETED, version = 2L, performedAt = 120L).timelineChange(text)!!
        assertEquals(listOf(2L, 120L, "dose Mũi mẫu"), listOf(done.revision, done.at, done.summary))
        val given = plan.copy(draft = plan.draft.copy(planned = false)).timelineChange(text)!!
        assertEquals(100L, given.at)
        listOf(MERGED, CANCELED).forEach { status ->
            val gone = plan.copy(status = status, version = 3L).timelineChange(text)!!
            assertEquals(3L to null, gone.revision to gone.at)
        }
    }

    @Test
    fun theStrengthIsNotRepeatedWhenTheNameAlreadyHasIt() {
        assertEquals("Thuốc 5 mg", product.copy(displayName = "Thuốc 5 mg").label())
        assertEquals("Thuốc", product.copy(displayName = "Thuốc", strengthText = " ").label())
    }

    @Test
    fun recordCorrectAndRecordAgainLeaveOneEntryAtTheNewestRevision() = runTest {
        val fixture = Fixture(this)
        fixture.signIn()
        fixture.dose = dose(MedicationOccurrenceStatus.RECORDED, 2L)
        fixture.timeline.committed(DEMO_PROFILE_ID, TimelineRecord.INTAKE, "dose")
        fixture.timeline.committed(DEMO_PROFILE_ID, TimelineRecord.INTAKE, "dose")
        assertEquals(listOf(2L), fixture.shown())

        fixture.dose = dose(MedicationOccurrenceStatus.SCHEDULED, 3L).copy(corrections = listOf(correction))
        fixture.timeline.committed(DEMO_PROFILE_ID, TimelineRecord.INTAKE, "dose")
        assertTrue(fixture.shown().isEmpty())

        fixture.dose = dose(MedicationOccurrenceStatus.RECORDED, 4L).copy(corrections = listOf(correction))
        fixture.timeline.committed(DEMO_PROFILE_ID, TimelineRecord.INTAKE, "dose")
        assertEquals(listOf(4L), fixture.shown())
        assertTrue(fixture.owed.entries.isEmpty())
    }

    @Test
    fun aFailedPublishStaysOwedAndIsSentFromTheRecordAsItIsThen() = runTest {
        val fixture = Fixture(this)
        fixture.signIn()
        fixture.failure = ContractError.Network()
        fixture.dose = dose(MedicationOccurrenceStatus.RECORDED, 2L)
        fixture.timeline.committed(DEMO_PROFILE_ID, TimelineRecord.INTAKE, "dose")
        assertEquals(1, fixture.owed.entries.size)
        assertTrue(fixture.shown().isEmpty())

        fixture.failure = null
        fixture.dose = dose(MedicationOccurrenceStatus.RECORDED, 4L)
        fixture.timeline.retry("another-profile")
        runCurrent()
        assertTrue(fixture.shown().isEmpty())
        fixture.timeline.retry(DEMO_PROFILE_ID)
        runCurrent()
        assertEquals(listOf(4L), fixture.shown())
        assertTrue(fixture.owed.entries.isEmpty())
    }

    @Test
    fun aTimelineThatNeverAnswersDoesNotHoldTheCommand() = runTest {
        val fixture = Fixture(this)
        fixture.signIn()
        fixture.hang = true
        fixture.dose = dose(MedicationOccurrenceStatus.RECORDED, 2L)
        fixture.timeline.committed(DEMO_PROFILE_ID, TimelineRecord.INTAKE, "dose")
        assertEquals(5_000L, testScheduler.currentTime)
        assertEquals(1, fixture.owed.entries.size)
    }

    @Test
    fun aNewerEntryIsNotAskedAgainWhileARefusedWithdrawalStaysOwed() = runTest {
        val fixture = Fixture(this)
        fixture.signIn()
        fixture.dose = dose(MedicationOccurrenceStatus.RECORDED, 2L)
        fixture.timeline.committed(DEMO_PROFILE_ID, TimelineRecord.INTAKE, "dose")
        fixture.failure = ContractError.Conflict(serverRevision = 2L)
        fixture.timeline.committed(DEMO_PROFILE_ID, TimelineRecord.INTAKE, "dose")
        assertTrue(fixture.owed.entries.isEmpty())

        fixture.failure = ContractError.Forbidden()
        fixture.dose = dose(MedicationOccurrenceStatus.SCHEDULED, 3L).copy(corrections = listOf(correction))
        fixture.timeline.committed(DEMO_PROFILE_ID, TimelineRecord.INTAKE, "dose")
        assertEquals(listOf(2L), fixture.shown())
        fixture.failure = null
        fixture.timeline.retry(DEMO_PROFILE_ID)
        runCurrent()
        assertTrue(fixture.shown().isEmpty())
        assertTrue(fixture.owed.entries.isEmpty())
    }

    @Test
    fun aRequestThatC01FindsWrongIsNotTakenForSent() = runTest {
        val fixture = Fixture(this)
        fixture.signIn()
        fixture.dose = dose(MedicationOccurrenceStatus.RECORDED, 2L)
        fixture.failure = ContractError.Conflict(message = "Invalid timeline source, revision or scope")
        fixture.timeline.committed(DEMO_PROFILE_ID, TimelineRecord.INTAKE, "dose")
        assertEquals(1, fixture.owed.entries.size)
    }

    /** The retry has read the recorded dose; the correction that follows cannot reach C01. */
    @Test
    fun finishingAnOlderRetryKeepsWhatANewerCommitOwes() = runTest {
        val fixture = Fixture(this)
        fixture.signIn()
        fixture.dose = dose(MedicationOccurrenceStatus.RECORDED, 2L)
        fixture.failure = ContractError.Network()
        fixture.timeline.committed(DEMO_PROFILE_ID, TimelineRecord.INTAKE, "dose")

        fixture.failure = null
        val gate = CompletableDeferred<Unit>()
        fixture.gate = gate
        launch { fixture.timeline.retry(DEMO_PROFILE_ID) }
        runCurrent()
        fixture.gate = null
        fixture.failure = ContractError.Network()
        fixture.dose = dose(MedicationOccurrenceStatus.SCHEDULED, 3L).copy(corrections = listOf(correction))
        fixture.timeline.committed(DEMO_PROFILE_ID, TimelineRecord.INTAKE, "dose")
        fixture.failure = null
        gate.complete(Unit)
        runCurrent()
        assertEquals(listOf(2L), fixture.shown())
        assertEquals(1, fixture.owed.entries.size)

        fixture.timeline.retry(DEMO_PROFILE_ID)
        runCurrent()
        assertTrue(fixture.shown().isEmpty())
        assertTrue(fixture.owed.entries.isEmpty())
    }

    private val correction = IntakeCorrection(2L, "Bấm nhầm", 60L, "uid", 50L, "uid", true, null, null, StockReversal.NONE)

    private fun dose(status: MedicationOccurrenceStatus, version: Long) = SavedIntake(
        MedicationOccurrence("dose", "dose", version, "rx", product, "1 viên", 40L, 40L, SCHEDULE_ZONE, status,
            MedicationUseSource(MedicationUseSourceKind.CONFIRMED_PRESCRIPTION, "rx", 1L)),
        null, null, 50L.takeIf { status == MedicationOccurrenceStatus.RECORDED }, null, null, 55L,
    )

    private class Owed : OwedTimelineStore {
        val entries = mutableSetOf<OwedTimeline>()
        override fun all(accountId: String, targetId: String) =
            entries.filter { it.accountId == accountId && it.targetId == targetId }
        override fun add(entry: OwedTimeline) { entries += entry }
        override fun remove(entry: OwedTimeline) { entries -= entry }
    }

    private inner class Fixture(scope: TestScope) {
        private val cleanup = SessionCleanupRegistry()
        private val auth = FakeAuthRepository(cleanup)
        private val checker = FakeAccessChecker()
        private val c01 = FakeProfileDocumentStore(auth, checker, FakeChannelAccessChecker(), cleanup, System::currentTimeMillis, false)
        var failure: ContractError? = null
        var hang = false
        var gate: CompletableDeferred<Unit>? = null
        lateinit var dose: SavedIntake
        val owed = Owed()
        private val adapter = object : TimelineAdapter by c01 {
            override suspend fun publish(event: TimelineEvent): Result<TimelineItem> {
                gate?.await()
                if (hang) awaitCancellation()
                return failure?.let { Result.failure(it) } ?: c01.publish(event)
            }
            override suspend fun withdraw(withdrawal: TimelineWithdrawal): Result<Unit> =
                failure?.let { Result.failure(it) } ?: c01.withdraw(withdrawal)
        }
        val timeline = G2Timeline(adapter, { _, _, _ -> dose.timelineChange(text) }, owed,
            G2Access(DataSourceMode.FAKE, auth, checker, cleanup), scope.backgroundScope)

        suspend fun signIn() = auth.signInDemo(CareRole.OWNER).getOrThrow()
        suspend fun shown(): List<Long> =
            c01.timeline(TimelineQuery(DEMO_PROFILE_ID)).getOrThrow().items.map { it.event.sourceRevision }
    }
}
