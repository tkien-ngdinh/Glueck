package com.glueck.app.features.g2_medication.data

import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.auth.FakeAuthRepository
import com.glueck.app.core.auth.SessionCleanupRegistry
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.DavMedicationSource
import com.glueck.app.core.contracts.MedicationProduct
import com.glueck.app.core.data.DataSourceMode
import com.glueck.app.features.g1_profile_comms.data.FakeChannelAccessChecker
import com.glueck.app.features.g1_profile_comms.data.FakeProfileDocumentStore
import com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

@OptIn(ExperimentalCoroutinesApi::class)
class G2PendingWritesTest {
    @Test fun vaccinationMigrationRevokesLegacyEvenWhenNoRegistrationIsVisible() = runTest {
        val delegate = FakeLocalReminderScheduler(clock = { 1L })
        val legacy = "g2/s04/generation/profile/vax-plan"
        delegate.schedule(legacy, 2L, com.glueck.app.core.contracts.ReminderOccurrence("$legacy/plan", 1000L, 2000L, "plan")).getOrThrow()
        val canceled = mutableListOf<String>()
        val scheduler = object : com.glueck.app.core.contracts.LocalReminderScheduler by delegate {
            override val scheduledReminders = kotlinx.coroutines.flow.MutableStateFlow<List<com.glueck.app.core.contracts.ScheduledReminder>>(emptyList())
            override suspend fun cancel(scheduleId: String, scheduleVersion: Long, occurrenceId: String): Result<Unit> {
                canceled += occurrenceId
                return delegate.cancel(scheduleId, scheduleVersion, occurrenceId)
            }
        }
        val reminders = G2SavedReminders(scheduler) { profile, base ->
            S04ReminderScope("g2/s21/generation/$profile/$base", profile)
        }
        reminders.vaccination("profile", SavedVaccination(
            VaccinationDraft("plan", "Synthetic", 1000L, null, true), null, 2L, 1000L,
        ))
        assertEquals(listOf("g2/s04/generation/profile/vax-plan/plan"), canceled)
        assertTrue(delegate.currentSchedules().getOrThrow().single { it.scheduleId == legacy }.reminders.isEmpty())
        assertEquals("g2/s21/generation/profile/vax-plan", delegate.scheduledReminders.value.single().scheduleId)
    }

    @Test fun vaccinationCommandsAndNamespacesSurviveReplayAndRejectUnknownRoutes() {
        val edit = G2WriteCommand.VaccinationChange("plan", 3L, 1000L, null)
        val complete = G2WriteCommand.VaccinationChange("plan", 3L, null, 900L)
        val cancel = G2WriteCommand.VaccinationChange("plan", 3L, null, null, true)
        listOf(edit, complete, cancel).forEach { assertEquals(it, G2CommandCodec.decode(G2CommandCodec.encode(it))) }
        assertEquals(edit.requestIdForExistingEntity(), complete.requestIdForExistingEntity())
        assertTrue(S04ReminderScope.parse("g2/s21/generation/profile/vax-plan")!!.vaccination)
        assertTrue(S04ReminderScope.parse("g2/s04/generation/profile/vax-plan")!!.vaccination)
        assertFalse(S04ReminderScope.parse("g2/s04/generation/profile/schedule")!!.vaccination)
        listOf("g2/s22/generation/profile/vax-plan", "g2/s21/generation/profile/schedule",
            "g2/s21/generation/profile/vax-plan/extra").forEach { assertNull(S04ReminderScope.parse(it)) }
    }

    @Test
    fun unacknowledgedCommitReplaysTheOriginalIdAndRejectsAnIncompatiblePayload() = runTest {
        val fixture = Fixture(this)
        fixture.signIn()
        val committed = FakeG2DataSource()
        var interrupted = false
        val ids = mutableListOf<String>()
        val repository = object : G2Repository by fixture.demo {
            override suspend fun saveImport(entry: MedicationImport) {
                ids += entry.id
                committed.saveImport(entry)
                if (!interrupted) {
                    interrupted = true
                    throw ContractError.Network()
                }
            }
        }
        val original = fixture.commands(repository)
        val failure = g2Result { original.submit(DEMO_PROFILE_ID, prescription(), "request-id") }
        assertTrue(failure.exceptionOrNull() is ContractError.Network)

        val reopened = fixture.commands(repository)
        assertTrue(reopened.pending(DEMO_PROFILE_ID, setOf(G2WriteKind.IMPORT)))
        val conflicting = g2Result {
            reopened.submit(DEMO_PROFILE_ID, prescription().copy(product = MedicationProduct("Other", null, null, null)), "request-id")
        }
        assertTrue(conflicting.exceptionOrNull() is ContractError.Conflict)
        val resumed = reopened.retry(DEMO_PROFILE_ID, setOf(G2WriteKind.IMPORT))
        assertEquals("request-id", resumed?.id)
        assertEquals(listOf("request-id", "request-id"), ids)
        assertFalse(reopened.pending(DEMO_PROFILE_ID, setOf(G2WriteKind.IMPORT)))
    }

    @Test
    fun draftBelongsToItsProfileAndAccountAndIsPurgedOnLogout() = runTest {
        val fixture = Fixture(this)
        fixture.signIn()
        val failing = object : G2Repository by fixture.demo {
            override suspend fun saveImport(entry: MedicationImport): Unit = throw ContractError.Network()
        }
        val commands = fixture.commands(failing)
        val kinds = setOf(G2WriteKind.IMPORT)
        assertTrue(g2Result { commands.submit(DEMO_PROFILE_ID, prescription(), "request-id") }
            .exceptionOrNull() is ContractError.Network)
        val stored = fixture.disk.entries.keys.single()
        assertEquals(DEMO_PROFILE_ID, stored.first.targetId)

        fixture.auth.setActiveProfile("other").getOrThrow()
        assertFalse(commands.pending(DEMO_PROFILE_ID, kinds))
        assertTrue(g2Result { commands.retry(DEMO_PROFILE_ID, kinds) }.isFailure)
        assertEquals(1, fixture.disk.entries.size)

        fixture.auth.signOut().getOrThrow()
        assertTrue(fixture.disk.entries.isEmpty())
        fixture.auth.signInDemo(CareRole.FAMILY_CAREGIVER).getOrThrow()
        assertFalse(commands.pending(DEMO_PROFILE_ID, kinds))
    }

    @Test
    fun persistedCommandPreservesNullEmptyDavProvenanceAndSourceBytes() {
        val command = prescription().copy(evidence = PendingEvidence("Synthetic", "image/png", byteArrayOf(3, 2, 1)))
        val encoded = G2CommandCodec.encode(command)
        val decoded = G2CommandCodec.decode(encoded) as G2WriteCommand.Import
        assertNull(decoded.product.strengthText)
        assertEquals("", decoded.product.dosageForm)
        assertEquals(command.product.dav, decoded.product.dav)
        assertArrayEquals(command.evidence!!.bytes, decoded.evidence!!.bytes)
        assertArrayEquals(encoded, G2CommandCodec.encode(decoded))
    }

    @Test
    fun stockPrecisionUsesTheSameUnitAndRejectsRoundingOrOverflow() {
        assertEquals(1_250_000L, BigDecimal("1.2500000").g2Micros())
        assertEquals(BigDecimal("1.25"), 1_250_000L.g2Quantity())
        assertNull(BigDecimal("0.0000001").g2Micros())
        assertNull(BigDecimal("900000001").g2Micros())
        assertEquals(BigDecimal("1.25"), parseG2Quantity(" 1,25 "))
        assertEquals(BigDecimal("0.000001"), parseG2Quantity("0.000001"))
        assertNull(parseG2Quantity("1,000.01"))
        assertNull(parseG2Quantity("0.0000001"))
        assertNull(parseG2Quantity("1e2"))
    }

    @Test
    fun scheduleEditsAndBatchCodesRoundTripThroughPendingCommands() {
        val edit = G2WriteCommand.ScheduleChange("occurrence", 3L, 1_800_000L, "Reviewed")
        val cancel = edit.copy(scheduledAt = null, dose = null)
        val purchase = G2WriteCommand.Purchase("bill", BigDecimal("1.25"), "unit", 2_000_000L, "LOT-A")
        val originalCommands = listOf(edit, cancel, purchase, purchase.copy(batchCode = null))
        originalCommands.forEach { assertEquals(it, G2CommandCodec.decode(G2CommandCodec.encode(it))) }
        assertEquals(edit.requestIdForExistingEntity(),
            G2WriteCommand.Intake("occurrence", 3L, false).requestIdForExistingEntity())
    }

    private fun prescription() = G2WriteCommand.Import(
        ImportKind.PRESCRIPTION, MedicationProduct("Reviewed", null, "", DavMedicationSource(19, "https://example.invalid/dav", "2026-01-01")),
        null, null, false,
    )

    private class Fixture(scope: TestScope) {
        private val dispatcher = StandardTestDispatcher(scope.testScheduler)
        private val cleanup = SessionCleanupRegistry()
        val auth = FakeAuthRepository(cleanup)
        private val checker = FakeAccessChecker()
        private val access = G2Access(DataSourceMode.FAKE, auth, checker, cleanup)
        private val evidence = G2Evidence(FakeProfileDocumentStore(auth, checker, FakeChannelAccessChecker(),
            cleanup, System::currentTimeMillis, true))
        val demo = FakeG2Repository(FakeG2DataSource(), FakeG2MedicationReadApi(auth), evidence,
            FakeLocalReminderScheduler(), access, G2Clock())
        val disk = Memory()

        suspend fun signIn() = auth.signInDemo(CareRole.OWNER).getOrThrow()
        fun commands(repo: G2Repository) = G2PendingWrites(access, repo, evidence, disk, cleanup, dispatcher)
    }

    private class Memory : G2PendingStore {
        val entries = mutableMapOf<Pair<G2WriteScope, String>, G2PendingWrite>()
        override fun list(scope: G2WriteScope, kinds: Set<G2WriteKind>) =
            entries.filter { (key, write) -> key.first == scope && write.kind in kinds }.values.toList()
        override fun put(scope: G2WriteScope, write: G2PendingWrite) {
            entries[scope to write.id] = write
        }
        override fun remove(scope: G2WriteScope, write: G2PendingWrite) {
            entries.remove(scope to write.id)
        }
        override fun clear() = entries.clear()
    }
}
