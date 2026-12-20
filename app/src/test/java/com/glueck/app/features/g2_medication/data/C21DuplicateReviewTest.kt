package com.glueck.app.features.g2_medication.data

import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.auth.FakeAuthRepository
import com.glueck.app.core.auth.SessionCleanupRegistry
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.DocumentRevisionRef
import com.glueck.app.core.contracts.VaccinationDoseStatus
import com.glueck.app.core.data.DataSourceMode
import com.glueck.app.features.g1_profile_comms.data.FakeChannelAccessChecker
import com.glueck.app.features.g1_profile_comms.data.FakeProfileDocumentStore
import com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class C21DuplicateReviewTest {
    private val now = 1_800_000_000_000L
    private val hour = 60 * 60 * 1000L

    @Test fun sameNameDayAndCompatibleLotAreSuspected() {
        val first = given("a", "Sởi", now, "VAC-1")
        assertTrue(vaccinationsLookDuplicate(first, given("b", " sởi ", now + hour, null)))
        assertTrue(vaccinationsLookDuplicate(first, given("b", "SỞI", now, "vac-1")))
        assertFalse(vaccinationsLookDuplicate(first, given("b", "Sởi", now, "VAC-2")))
        assertFalse(vaccinationsLookDuplicate(first, given("b", "Sởi", now + 24 * hour, "VAC-1")))
        assertFalse(vaccinationsLookDuplicate(first, given("b", "Cúm", now, "VAC-1")))
        assertFalse(vaccinationsLookDuplicate(first, first))
    }

    @Test fun completedPlanMatchesARecordOfTheSameDayButAnOpenPlanDoesNot() {
        val record = given("record", "Sởi", now, null)
        val plan = planned("plan", "Sởi", now)
        assertFalse(vaccinationsLookDuplicate(record, plan))
        val completed = plan.copy(status = COMPLETED, performedAt = now + hour, version = 2)
        assertTrue(vaccinationsLookDuplicate(record, completed))
        // Two plans for the same appointment are also suspected.
        assertTrue(vaccinationsLookDuplicate(plan, planned("plan-2", "Sởi", now + hour)))
    }

    @Test fun reviewedCanceledAndMergedEntriesAreNotProposedAgain() {
        val first = given("a", "Sởi", now, null)
        val second = given("b", "Sởi", now, null)
        assertFalse(vaccinationsLookDuplicate(first, second.copy(distinctFrom = setOf("a"))))
        assertFalse(vaccinationsLookDuplicate(first.copy(distinctFrom = setOf("b")), second))
        assertFalse(vaccinationsLookDuplicate(first, second.copy(status = MERGED, mergedInto = "a")))
        assertFalse(vaccinationsLookDuplicate(first, second.copy(status = CANCELED)))
    }

    @Test fun proposalKeepsTheCertifiedRecordAndPairsEachEntryOnce() {
        val certified = given("z", "Sởi", now, null).copy(certificate = DocumentRevisionRef("doc", 1L))
        val plain = given("a", "Sởi", now, null)
        val completedPlan = planned("m", "Sởi", now).copy(status = COMPLETED, performedAt = now)
        val other = given("x", "Cúm", now, null)
        val pairs = vaccinationDuplicates(listOf(plain, other, completedPlan, certified))
        assertEquals(listOf("z" to "a", "z" to "m"), pairs.map { it.primary.draft.id to it.duplicate.draft.id })
        // Without a certificate, a recorded dose is kept over a completed plan.
        assertEquals(listOf("a" to "m"), vaccinationDuplicates(listOf(completedPlan, plain)).map {
            it.primary.draft.id to it.duplicate.draft.id
        })
    }

    @Test fun c08DosesLeaveMergedEntriesOutAndFlagPendingReview() {
        val kept = given("kept", "Sởi", now - 48 * hour, "VAC-1").copy(certificate = DocumentRevisionRef("doc", 1L))
        val merged = given("merged", "Sởi", now - 48 * hour, null).copy(status = MERGED, mergedInto = "kept", version = 2)
        val first = given("first", "Cúm", now - 24 * hour, null)
        val second = given("second", "cúm", now - 24 * hour, null)
        val plan = planned("plan", "Viêm gan B", now + 72 * hour)
        val canceled = planned("canceled", "Thủy đậu", now + 96 * hour).copy(status = CANCELED, version = 2)
        val snapshot = savedDoses("profile", listOf(plan, second, merged, canceled, kept, first))
        assertEquals(listOf("kept", "first", "second", "plan", "canceled"), snapshot.items.map { it.doseId })
        val byId = snapshot.items.associateBy { it.doseId }
        assertEquals(VaccinationDoseStatus.COMPLETED, byId.getValue("kept").status)
        assertEquals(now - 48 * hour, byId.getValue("kept").performedAtEpochMillis)
        assertTrue(byId.getValue("kept").hasCertificate)
        assertFalse(byId.getValue("kept").duplicateReviewPending)
        assertTrue(byId.getValue("first").duplicateReviewPending && byId.getValue("second").duplicateReviewPending)
        assertEquals(VaccinationDoseStatus.PLANNED, byId.getValue("plan").status)
        assertEquals(now + 72 * hour, byId.getValue("plan").appointmentAtEpochMillis)
        assertEquals(null, byId.getValue("plan").performedAtEpochMillis)
        assertEquals(VaccinationDoseStatus.CANCELED, byId.getValue("canceled").status)
        assertEquals(2L, byId.getValue("canceled").version)
    }

    @Test fun vaccinationQueryReadsTheFakeLogAndChecksAccess() = runTest {
        val cleanup = SessionCleanupRegistry()
        val auth = FakeAuthRepository(cleanup)
        val checker = FakeAccessChecker(clock = { now })
        val access = G2Access(DataSourceMode.FAKE, auth, checker)
        val evidence = G2Evidence(FakeProfileDocumentStore(auth, checker, FakeChannelAccessChecker(), cleanup, { now }, true))
        val source = FakeG2MedicationReadApi(auth, demoMedicationFixtures(now)) { now }
        val repository = FakeG2Repository(FakeG2DataSource(), source, evidence, FakeLocalReminderScheduler(clock = { now }),
            access, G2Clock { now })
        val query = G2VaccinationQuery(repository, access)

        assertTrue(query.doses(DEMO_PROFILE_ID).exceptionOrNull() is ContractError.Unauthenticated)
        auth.signInDemo(CareRole.OWNER).getOrThrow()
        val doses = query.doses(DEMO_PROFILE_ID).getOrThrow()
        val log = demoVaccinations(now)
        assertEquals(log.records.size + log.planned.size, doses.items.size)
        assertEquals(log.records.size, doses.items.count { it.status == VaccinationDoseStatus.COMPLETED })
        // The undated plan is listed last; nothing in the demo log is a duplicate.
        assertEquals("vaccination-plan-003", doses.items.last().doseId)
        assertTrue(doses.items.none { it.duplicateReviewPending })
        assertTrue(query.doses("profile-other").exceptionOrNull() is ContractError.Forbidden)
    }

    private fun given(id: String, name: String, date: Long, lot: String?) =
        SavedVaccination(VaccinationDraft(id, name, date, lot, planned = false), null, 1L, null)

    private fun planned(id: String, name: String, at: Long) =
        SavedVaccination(VaccinationDraft(id, name, at, null, planned = true), null, 1L, null)
}
