package com.glueck.app.features.g2_medication.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.glueck.app.R
import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.auth.FakeAuthRepository
import com.glueck.app.core.auth.SessionCleanupRegistry
import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.DocumentContentSource
import com.glueck.app.core.contracts.DocumentQuery
import com.glueck.app.core.contracts.DocumentType
import com.glueck.app.core.contracts.GrantStatus
import com.glueck.app.core.contracts.LocalReminderScheduler
import com.glueck.app.core.contracts.MedicationOccurrenceStatus
import com.glueck.app.core.contracts.ProfileGrant
import com.glueck.app.core.contracts.ReminderReconcileResult
import com.glueck.app.core.contracts.ReminderScheduleSnapshot
import com.glueck.app.core.contracts.SourceRef
import com.glueck.app.core.contracts.SourceType
import com.glueck.app.core.data.DataSourceMode
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g1_profile_comms.data.FakeChannelAccessChecker
import com.glueck.app.features.g1_profile_comms.data.FakeProfileDocumentStore
import com.glueck.app.features.g2_medication.data.ChangeKind
import com.glueck.app.features.g2_medication.data.DEMO_CHANGE_SET_ID
import com.glueck.app.features.g2_medication.data.DEMO_HOUSEHOLD_ID
import com.glueck.app.features.g2_medication.data.DEMO_LOT_ID
import com.glueck.app.features.g2_medication.data.DEMO_PROFILE_ID
import com.glueck.app.features.g2_medication.data.DavCatalogDrug
import com.glueck.app.features.g2_medication.data.DavCatalogSample
import com.glueck.app.features.g2_medication.data.EvidenceInput
import com.glueck.app.features.g2_medication.data.FakeG2DataSource
import com.glueck.app.features.g2_medication.data.FakeG2MedicationReadApi
import com.glueck.app.features.g2_medication.data.FakeLocalReminderScheduler
import com.glueck.app.features.g2_medication.data.G2Access
import com.glueck.app.features.g2_medication.data.G2Evidence
import com.glueck.app.features.g2_medication.data.ImportKind
import com.glueck.app.features.g2_medication.data.SNOOZE_MILLIS
import com.glueck.app.features.g2_medication.data.demoMedicationFixtures
import com.glueck.app.features.g2_medication.data.demoVaccinations
import com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker
import java.math.BigDecimal
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class G2ViewModelTest {
    private val now = 1_800_000_000_000L
    private val dispatcher = StandardTestDispatcher()
    private val cleanup = SessionCleanupRegistry()
    private val auth = FakeAuthRepository(cleanup)
    private val checker = FakeAccessChecker(clock = { now + dispatcher.scheduler.currentTime })
    private val access = G2Access(DataSourceMode.FAKE, auth, checker)
    private val documents = FakeProfileDocumentStore(auth, checker, FakeChannelAccessChecker(), cleanup, { now }, true)
    private val evidence = G2Evidence(documents)
    private val source = FakeG2MedicationReadApi(auth, demoMedicationFixtures(now)) { now }
    private val scheduler = FakeLocalReminderScheduler(clock = { now })
    private val models = mutableListOf<ViewModel>()
    private val profileState get() = SavedStateHandle(mapOf("profileId" to DEMO_PROFILE_ID))
    private val stockState get() = SavedStateHandle(mapOf("householdId" to DEMO_HOUSEHOLD_ID))

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun cleanUp() = Dispatchers.resetMain()

    @Test
    fun inventoryTracksHouseholdReadGrantAndRevocation() = runVmTest {
        owner()
        val noGrants = FakeAccessChecker(clock = { now }, seedDefaults = false)
        val deniedAccess = G2Access(DataSourceMode.FAKE, auth, noGrants)
        val viewModel = HouseholdInventoryViewModel(stockState, deniedAccess, source).track()
        runCurrent()

        assertTrue(source.lots(DEMO_HOUSEHOLD_ID).isSuccess)
        assertEquals(UiState.Error(R.string.g2_access_denied), viewModel.screen.value)

        val grant = grantInventoryRead(noGrants)
        runCurrent()
        assertEquals(2, viewModel.screen.value.data().size)

        noGrants.revokeGrant(grant.grantId)
        runCurrent()
        assertEquals(UiState.Error(R.string.g2_access_denied), viewModel.screen.value)
    }

    @Test
    fun todayStaysReadableOnReminderFailureAndSkipsSuccessfulReconciliationOnReload() = runVmTest {
        owner()
        var attempts = 0
        val flakyScheduler = object : LocalReminderScheduler by scheduler {
            override suspend fun reconcile(snapshot: ReminderScheduleSnapshot): Result<ReminderReconcileResult> {
                attempts++
                if (attempts == 1) return Result.failure(ContractError.Forbidden())
                return scheduler.reconcile(snapshot)
            }
        }
        val viewModel = MedicationTodayViewModel(profileState, access, source, flakyScheduler).track()
        runCurrent()
        assertEquals(1, viewModel.screen.value.data().rows.size)
        assertEquals(1, attempts)

        viewModel.reload()
        runCurrent()
        assertEquals(1, viewModel.screen.value.data().rows.size)
        assertEquals(2, attempts)

        viewModel.reload()
        runCurrent()
        assertEquals(2, attempts)
    }

    @Test
    fun confirmingSameOccurrenceFromTwoViewModelsUpdatesInventoryOnlyOnce() = runVmTest {
        owner()
        // Use the same default C02 seed as a signed-in owner in the FAKE app.
        val today = today().track()
        val anotherToday = today().track()
        val cabinet = HouseholdInventoryViewModel(stockState, access, source).track()
        runCurrent()

        val occurrence = today.screen.value.data().rows.single().occurrence
        val before = cabinet.screen.value.data().single { it.lotId == DEMO_LOT_ID }.quantity
        val otherLotBefore = cabinet.screen.value.data().single { it.lotId != DEMO_LOT_ID }.quantity
        assertEquals(occurrence.occurrenceId, scheduler.scheduledReminders.value.single().reminder.occurrenceId)

        today.confirm(occurrence.occurrenceId, occurrence.scheduleVersion)
        runCurrent()
        val firstIntake = source.currentMedications(DEMO_PROFILE_ID).getOrThrow()

        anotherToday.confirm(occurrence.occurrenceId, occurrence.scheduleVersion)
        runCurrent()

        assertEquals(firstIntake, source.currentMedications(DEMO_PROFILE_ID).getOrThrow())
        assertEquals(occurrence.occurrenceId, firstIntake.items.single().lastRecordedIntake?.occurrenceId)
        assertEquals(before - BigDecimal.ONE, cabinet.screen.value.data().single { it.lotId == DEMO_LOT_ID }.quantity)
        assertEquals(otherLotBefore, cabinet.screen.value.data().single { it.lotId != DEMO_LOT_ID }.quantity)
        val stock = source.stock(DEMO_HOUSEHOLD_ID).getOrThrow().items.single()
        assertEquals("viên", stock.unit)
        assertEquals(BigDecimal(7), stock.availableQuantity)
        assertEquals(MedicationOccurrenceStatus.RECORDED, today.screen.value.data().rows.single().occurrence.status)
        assertEquals(true, today.screen.value.data().rows.single().stockDeducted)
        assertTrue(scheduler.scheduledReminders.value.isEmpty())
        assertTrue(source.openIntakes(DEMO_PROFILE_ID, 0L, Long.MAX_VALUE).getOrThrow().items.isEmpty())
        assertNull(anotherToday.action.value.errorRes)
    }

    @Test
    fun snoozeUpdatesReminderAndKeepsStockAndIntakeHistory() = runVmTest {
        owner()
        val viewModel = today().track()
        runCurrent()
        val before = viewModel.screen.value.data().rows.single().occurrence
        val stock = source.stock(DEMO_HOUSEHOLD_ID).getOrThrow()

        viewModel.snooze(before.occurrenceId, before.scheduleVersion)
        runCurrent()

        val after = viewModel.screen.value.data().rows.single().occurrence
        assertEquals(before.scheduledAtEpochMillis, after.scheduledAtEpochMillis)
        assertEquals(before.dueAtEpochMillis + SNOOZE_MILLIS, after.dueAtEpochMillis)
        assertEquals(MedicationOccurrenceStatus.SNOOZED, after.status)
        assertEquals(after.dueAtEpochMillis, scheduler.scheduledReminders.value.single().reminder.triggerAtEpochMillis)
        assertEquals(stock, source.stock(DEMO_HOUSEHOLD_ID).getOrThrow())
        assertNull(source.currentMedications(DEMO_PROFILE_ID).getOrThrow().items.single().lastRecordedIntake)
    }

    @Test
    fun savingDavMatchKeepsMissingFieldsNullEvenAfterManualInput() = runVmTest {
        owner()
        val viewModel = importer().track()
        runCurrent()
        viewModel.setStrength("Manual strength")
        viewModel.setIngredient("Manual ingredient")
        viewModel.setForm("Manual form")
        viewModel.search("DÉMO A")
        advanceTimeBy(DAV_SEARCH_DEBOUNCE_MILLIS)
        runCurrent()
        viewModel.select(viewModel.form.value.lookup!!.data().single())
        viewModel.save()
        runCurrent()

        val saved = requireNotNull(viewModel.form.value.saved)
        assertNull(saved.product.strengthText)
        assertNull(saved.product.activeIngredientText)
        assertNull(saved.product.dosageForm)
        assertNull(requireNotNull(saved.davMatch).manufacturerName)
        assertEquals(1L, saved.product.dav?.sourceId)
        assertEquals("https://example.invalid/dav/demo/1", saved.product.dav?.sourceUrl)
    }

    @Test
    fun latestDavQueryWinsEvenIfAnOlderIoCallFinishesLast() = runVmTest {
        owner()
        val older = CompletableDeferred<List<DavCatalogDrug>>()
        val newerRow = DavCatalogSample.entries.last()
        val called = mutableListOf<String>()
        val viewModel = importer(search = { query ->
            called += query
            if (query == "slow") withContext(NonCancellable) { older.await() } else listOf(newerRow)
        }).track()
        runCurrent()

        try {
            viewModel.search("discard")
            viewModel.search("slow")
            assertEquals(UiState.Loading, viewModel.form.value.lookup)
            advanceTimeBy(DAV_SEARCH_DEBOUNCE_MILLIS)
            runCurrent()
            assertEquals(listOf("slow"), called)
            viewModel.search("new")
            advanceTimeBy(DAV_SEARCH_DEBOUNCE_MILLIS)
            runCurrent()
            assertEquals(UiState.Success(listOf(newerRow)), viewModel.form.value.lookup)
            older.complete(listOf(DavCatalogSample.entries.first()))
            runCurrent()
            assertEquals("new", viewModel.form.value.query)
            assertEquals(UiState.Success(listOf(newerRow)), viewModel.form.value.lookup)
            viewModel.search("")
            assertNull(viewModel.form.value.lookup)
        } finally {
            older.complete(emptyList())
        }
    }

    @Test
    fun davSourceErrorsSupportRetryAndDoNotBecomeEmptyOrSampleResults() = runVmTest {
        owner()
        var prepareFails = true
        var searchFails = true
        val viewModel = importer(
            prepare = { if (prepareFails) error("checksum mismatch") },
            search = { if (searchFails) error("catalog read failed") else emptyList() },
        ).track()
        runCurrent()
        assertEquals(UiState.Error(R.string.g2_dav_source_error), viewModel.form.value.catalog)
        assertNull(viewModel.form.value.lookup)
        viewModel.search("cefixime")
        assertEquals("", viewModel.form.value.query)
        prepareFails = false
        viewModel.retryDav()
        runCurrent()
        assertEquals(UiState.Success(Unit), viewModel.form.value.catalog)
        viewModel.search("cefixime")
        advanceTimeBy(DAV_SEARCH_DEBOUNCE_MILLIS)
        runCurrent()
        assertEquals(UiState.Error(R.string.g2_dav_source_error), viewModel.form.value.lookup)
        searchFails = false
        viewModel.retryDav()
        advanceTimeBy(DAV_SEARCH_DEBOUNCE_MILLIS)
        runCurrent()
        assertEquals(UiState.Empty, viewModel.form.value.lookup)
    }

    @Test
    fun davMappingKeepsEmptyFieldsAndOriginalProvenance() = runVmTest {
        owner()
        val row = DavCatalogSample.entries.first().copy(
            sourceId = 65588L, medicineName = "Cephalothin 2000 mg", activeIngredientText = "",
            strengthText = "2000mg", dosageForm = "", manufacturerName = "Zeiss Pharma Limited",
        )
        val viewModel = importer(search = { listOf(row) }).track()
        runCurrent()
        viewModel.search("cephalothin")
        advanceTimeBy(DAV_SEARCH_DEBOUNCE_MILLIS)
        runCurrent()
        viewModel.select(row)
        viewModel.save()
        runCurrent()
        val saved = requireNotNull(viewModel.form.value.saved)
        assertEquals(row, saved.davMatch)
        assertEquals(row.medicineName, saved.product.displayName)
        assertEquals("", saved.product.activeIngredientText)
        assertEquals("", saved.product.dosageForm)
        assertEquals(row.strengthText, saved.product.strengthText)
        assertEquals(row.sourceId, saved.product.dav?.sourceId)
        assertEquals(row.sourceUrl, saved.product.dav?.sourceUrl)
        assertEquals(row.retrievedAtUtc, saved.product.dav?.retrievedAtUtc)
    }

    @Test
    fun mockOcrReceiptDoesNotCreateAnyOccurrenceReminderOrActiveMedicine() = runVmTest {
        owner()
        today().track()
        val viewModel = importer().track()
        runCurrent()
        val intakes = source.openIntakes(DEMO_PROFILE_ID, 0L, Long.MAX_VALUE).getOrThrow()
        val active = source.currentMedications(DEMO_PROFILE_ID).getOrThrow()
        val reminders = scheduler.currentSchedules().getOrThrow()

        viewModel.setKind(ImportKind.RECEIPT)
        viewModel.simulateOcr()
        assertEquals("", viewModel.form.value.query)
        assertNull(viewModel.form.value.lookup)
        viewModel.setName("Reviewed receipt item")
        viewModel.save()
        runCurrent()

        val saved = requireNotNull(viewModel.form.value.saved)
        assertEquals(ImportKind.RECEIPT, saved.kind)
        assertEquals("Reviewed receipt item", saved.product.displayName)
        assertTrue(saved.simulatedOcr)
        assertNull(saved.product.dav)
        assertEquals(intakes, source.openIntakes(DEMO_PROFILE_ID, 0L, Long.MAX_VALUE).getOrThrow())
        assertEquals(active, source.currentMedications(DEMO_PROFILE_ID).getOrThrow())
        assertEquals(reminders, scheduler.currentSchedules().getOrThrow())
    }

    @Test
    fun prescriptionEvidenceIsStoredByC01AndLinkedToTheSavedDraft() = runVmTest {
        owner()
        val viewModel = importer().track()
        runCurrent()
        viewModel.setName("Manual entry")
        viewModel.pickAttachment(sampleEvidence())
        viewModel.save()
        val resolved = viewModel.form.first { it.saved != null || it.errorRes != null }

        assertNull(resolved.errorRes)
        val saved = requireNotNull(resolved.saved)
        val link = SourceRef(SourceType.PRESCRIPTION, saved.id)
        val document = documents.documents(DocumentQuery(DEMO_PROFILE_ID, setOf(DocumentType.PRESCRIPTION), link))
            .getOrThrow().single()
        assertEquals(document.documentId, saved.evidence?.documentId)
        assertEquals(document.revision, saved.evidence?.revision)
    }

    @Test
    fun changeSetDisplaysOldAndNewRevisionsAndAllReviewStates() = runVmTest {
        owner()
        val viewModel = PrescriptionTransitionViewModel(
            SavedStateHandle(mapOf("changeSetId" to DEMO_CHANGE_SET_ID)), access,
        ).track()
        runCurrent()

        val changeSet = viewModel.screen.value.data()
        assertEquals(DEMO_CHANGE_SET_ID, changeSet.id)
        assertEquals(1L, changeSet.scheduleVersion)
        assertTrue(changeSet.previous.prescriptionId != changeSet.latest.prescriptionId)
        assertEquals(ChangeKind.entries, changeSet.lines.map { it.kind })
        assertNull(changeSet.lines.single { it.kind == ChangeKind.STOP }.new)
    }

    @Test
    fun vaccinationCertificateLinksToRecordedDoseAndNotTheAppointment() = runVmTest {
        owner()
        val viewModel = VaccinationLogViewModel(profileState, access, evidence, G2Clock { now }).track()
        runCurrent()
        val before = viewModel.screen.value.data()
        assertEquals(demoVaccinations(now), before.log)
        val recordId = before.log.records.single().id
        val appointmentId = before.log.planned.single().id

        viewModel.attach(appointmentId, sampleEvidence())
        assertNull(viewModel.action.value.busyId)
        viewModel.attach(recordId, sampleEvidence())
        val (state, action) = viewModel.screen.combine(viewModel.action) { state, action -> state to action }
            .first { (state, action) ->
                action.errorRes != null ||
                    (state as? UiState.Success)?.data?.certificates?.get(recordId).orEmpty().isNotEmpty()
            }

        assertNull(action.errorRes)
        assertEquals(before.log, state.data().log)
        val document = state.data().certificates.getValue(recordId).single()
        assertEquals(DocumentType.VACCINATION_CERTIFICATE, document.type)
        assertEquals(setOf(SourceRef(SourceType.VACCINATION, recordId)), document.links)
        assertNull(state.data().certificates[appointmentId])
    }

    @Test
    fun nonFakeModeDoesNotExposeDemoVaccination() = runVmTest {
        owner()
        val viewModel = VaccinationLogViewModel(
            profileState, G2Access(DataSourceMode.EMULATOR, auth, checker), evidence,
        ).track()
        runCurrent()

        assertEquals(UiState.Error(R.string.g2_unavailable), viewModel.screen.value)
    }

    private suspend fun owner() = auth.signInDemo(CareRole.OWNER).getOrThrow()

    private suspend fun grantInventoryRead(accessChecker: FakeAccessChecker): ProfileGrant {
        val ownerUid = auth.currentSession.value.uid
        val grant = ProfileGrant(
            grantId = "g2-test-inventory-read",
            profileId = DEMO_HOUSEHOLD_ID,
            ownerAccountId = ownerUid,
            granteeAccountId = ownerUid,
            role = CareRole.OWNER,
            purpose = "Exercise household inventory with a C02 read grant",
            scopes = mapOf(CareScope.HOUSEHOLD_INVENTORY to setOf(CareAction.READ)),
            callPolicy = null,
            status = GrantStatus.ACTIVE,
            effectiveFromEpochMillis = now,
            expiresAtEpochMillis = null,
            revision = 1L,
            updatedAtEpochMillis = now,
        )
        accessChecker.upsertGrant(grant)
        return grant
    }

    private fun runVmTest(test: suspend TestScope.() -> Unit) = runTest {
        try {
            test()
        } finally {
            models.forEach { it.viewModelScope.cancel() }
            runCurrent()
        }
    }

    private fun today() = MedicationTodayViewModel(profileState, access, source, scheduler)
    private fun importer(
        prepare: suspend () -> Unit = {},
        search: suspend (String) -> List<DavCatalogDrug> = { FakeG2DataSource().search(it) },
    ) = MedicationImportViewModel(profileState, access, FakeG2DataSource(), evidence, prepare, search)
    private fun sampleEvidence() = EvidenceInput("demo.jpg", "image/jpeg", DocumentContentSource {
        byteArrayOf(1, 2, 3).inputStream()
    })
    private fun <T : ViewModel> T.track(): T = apply { models += this }
    private fun <T> UiState<T>.data(): T {
        assertNotNull("Expected success but got $this", this as? UiState.Success)
        return (this as UiState.Success).data
    }
}
