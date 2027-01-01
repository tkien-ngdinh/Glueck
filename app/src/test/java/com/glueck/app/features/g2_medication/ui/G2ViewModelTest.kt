package com.glueck.app.features.g2_medication.ui

import com.glueck.app.core.contracts.MedicationOccurrence
import com.glueck.app.core.contracts.MedicationUseSource
import com.glueck.app.core.contracts.MedicationUseSourceKind
import com.glueck.app.features.g2_medication.data.SavedIntake
import com.glueck.app.features.g2_medication.data.SCHEDULE_ZONE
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
import com.glueck.app.core.contracts.MedicationProduct
import com.glueck.app.features.g2_medication.data.AppliedTransition
import com.glueck.app.features.g2_medication.data.LATEST_TRANSITION
import com.glueck.app.features.g2_medication.data.LineDraft
import com.glueck.app.features.g2_medication.data.SavedPrescription
import com.glueck.app.features.g2_medication.data.TransitionDecision
import com.glueck.app.features.g2_medication.data.TransitionLine
import com.glueck.app.features.g2_medication.data.TransitionReview
import com.glueck.app.features.g2_medication.data.digest
import com.glueck.app.features.g2_medication.data.transitionId
import com.glueck.app.features.g2_medication.data.G2WriteCommand
import com.glueck.app.features.g2_medication.data.C03Image
import com.glueck.app.features.g2_medication.data.MedicationImport
import com.glueck.app.features.g2_medication.data.ChangeKind
import com.glueck.app.features.g2_medication.data.DEMO_CHANGE_SET_ID
import com.glueck.app.features.g2_medication.data.DEMO_HOUSEHOLD_ID
import com.glueck.app.features.g2_medication.data.DEMO_LOT_ID
import com.glueck.app.features.g2_medication.data.DEMO_PROFILE_ID
import com.glueck.app.features.g2_medication.data.DavCatalogDrug
import com.glueck.app.features.g2_medication.data.DavCatalogSample
import com.glueck.app.features.g2_medication.data.EvidenceInput
import com.glueck.app.features.g2_medication.data.EvidenceViewer
import com.glueck.app.features.g2_medication.data.FakeG2Repository
import com.glueck.app.features.g2_medication.data.G2Clock
import com.glueck.app.features.g2_medication.data.G2PendingStore
import com.glueck.app.features.g2_medication.data.G2PendingWrite
import com.glueck.app.features.g2_medication.data.G2PendingWrites
import com.glueck.app.features.g2_medication.data.G2Repository
import com.glueck.app.features.g2_medication.data.G2WriteKind
import com.glueck.app.features.g2_medication.data.G2WriteScope
import com.glueck.app.features.g2_medication.data.FakeG2DataSource
import com.glueck.app.features.g2_medication.data.FakeG2MedicationReadApi
import com.glueck.app.features.g2_medication.data.FakeLocalReminderScheduler
import com.glueck.app.features.g2_medication.data.G2Access
import com.glueck.app.features.g2_medication.data.G2Evidence
import com.glueck.app.features.g2_medication.data.ImportKind
import com.glueck.app.features.g2_medication.data.IntakeCorrection
import com.glueck.app.features.g2_medication.data.StockLot
import com.glueck.app.features.g2_medication.data.IntakeAllocation
import com.glueck.app.features.g2_medication.data.ScheduleInput
import com.glueck.app.features.g2_medication.data.G2Today
import com.glueck.app.features.g2_medication.data.StockPosting
import com.glueck.app.features.g2_medication.data.StockReversal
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
    private var now = 1_800_000_000_000L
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
        val viewModel = HouseholdInventoryViewModel(stockState, deniedAccess, repository(deniedAccess), writes(deniedAccess), G2Clock { now }, evidence, viewer(deniedAccess)).track()
        runCurrent()

        assertTrue(source.lots(DEMO_HOUSEHOLD_ID).isSuccess)
        assertEquals(UiState.Error(R.string.g2_access_denied), viewModel.screen.value)

        val grant = grantInventoryRead(noGrants)
        runCurrent()
        assertEquals(24, viewModel.screen.value.data().size)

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
        val viewModel = MedicationTodayViewModel(profileState, access, repository(scheduler = flakyScheduler), flakyScheduler, writes(repository = repository(scheduler = flakyScheduler))).track()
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
        val cabinet = HouseholdInventoryViewModel(stockState, access, repository(), writes(), G2Clock { now }, evidence, viewer()).track()
        runCurrent()

        val occurrence = today.screen.value.data().rows.single().occurrence
        val before = cabinet.screen.value.data().single { it.lotId == DEMO_LOT_ID }.quantity
        val otherLotsBefore = cabinet.screen.value.data().filter { it.lotId != DEMO_LOT_ID }
        assertEquals(occurrence.occurrenceId, scheduler.scheduledReminders.value.single().reminder.occurrenceId)

        today.confirm(occurrence.occurrenceId, occurrence.scheduleVersion)
        runCurrent()
        val firstIntake = source.currentMedications(DEMO_PROFILE_ID).getOrThrow()

        anotherToday.confirm(occurrence.occurrenceId, occurrence.scheduleVersion)
        runCurrent()

        assertEquals(firstIntake, source.currentMedications(DEMO_PROFILE_ID).getOrThrow())
        assertEquals(occurrence.occurrenceId, firstIntake.items.single().lastRecordedIntake?.occurrenceId)
        assertEquals(before - BigDecimal.ONE, cabinet.screen.value.data().single { it.lotId == DEMO_LOT_ID }.quantity)
        assertEquals(otherLotsBefore, cabinet.screen.value.data().filter { it.lotId != DEMO_LOT_ID })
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
    fun aRecordedDoseReturnsItsStockOnlyForAPersonWhoMayWriteTheHousehold() = runVmTest {
        owner()
        val today = today().track()
        runCurrent()
        val dose = today.screen.value.data().rows.single().occurrence
        assertTrue(today.screen.value.data().returnsStock.isEmpty())
        today.confirm(dose.occurrenceId, dose.scheduleVersion)
        runCurrent()
        assertEquals("FAKE always returns it", setOf(dose.occurrenceId), today.screen.value.data().returnsStock)

        val rules = FakeAccessChecker(clock = { now })
        val saved = MedicationTodayViewModel(profileState, G2Access(DataSourceMode.EMULATOR, auth, rules), repository(), scheduler, writes()).track()
        runCurrent()
        assertTrue(saved.screen.value.data().returnsStock.isEmpty())
        val read = grantInventoryRead(rules)
        rules.upsertGrant(read.copy(grantId = "stock-write", scopes = mapOf(CareScope.HOUSEHOLD_INVENTORY to setOf(CareAction.READ, CareAction.WRITE))))
        saved.reload()
        runCurrent()
        assertEquals(setOf(dose.occurrenceId), saved.screen.value.data().returnsStock)
    }

    /** Seen on a real device (#131): S05 shows the batch number, but S04 only took the internal lot ID. */
    @Test
    fun aScheduleLinksTheLotByTheBatchNumberShownInTheCabinet() = runVmTest {
        owner()
        val product = MedicationProduct("Mẫu", "500 mg", null, null)
        val good = StockLot("lot-photo-1", "s", product, BigDecimal(20), "tablet", Long.MAX_VALUE, "LOT-131A")
        val lots = listOf(
            good, good.copy(lotId = "lot-photo-0", quantity = BigDecimal.ONE),
            good.copy(lotId = "lot-old", batchCode = "OLD", expiresAtEpochMillis = 1),
            good.copy(lotId = "lot-other", batchCode = "OTHER", product = product.copy(displayName = "Khác")),
        )
        val saved = mutableListOf<IntakeAllocation?>()
        val stocked = object : G2Repository by repository() {
            override suspend fun today(profileId: String) =
                G2Today(emptyList(), listOf(SavedPrescription("rx", product, now)))
            override suspend fun lots(householdId: String) = lots
            override suspend fun createIntake(profileId: String, input: ScheduleInput) { saved += input.allocation }
        }
        val realMode = G2Access(DataSourceMode.EMULATOR, auth, checker)
        val today = MedicationTodayViewModel(profileState, realMode, stocked, scheduler, writes(realMode, stocked)).track()
        runCurrent()
        fun link(lot: String, unit: String = "tablet"): Int? {
            today.createSchedule("rx", now + 3_600_000, "", IntakeAllocation(DEMO_HOUSEHOLD_ID, lot, BigDecimal(2), unit))
            runCurrent()
            return today.action.value.errorRes
        }

        assertNull(link("lot-131a"))
        assertNull(link("lot-photo-0"))
        assertEquals(listOf("lot-photo-1", "lot-photo-0"), saved.map { it?.lotId })
        listOf("LOT-131B", "OLD", "OTHER").forEach { assertEquals(R.string.g2_stock_link_no_match, link(it)) }
        assertEquals(R.string.g2_stock_link_no_match, link("LOT-131A", "box"))
        assertEquals(2, saved.size)
    }

    @Test
    fun aDoseRecordedYesterdayOpensForCorrectionAndLeavesTodayUntouched() = runVmTest {
        owner()
        val today = today().track()
        runCurrent()
        val dose = today.screen.value.data().rows.single().occurrence
        today.confirm(dose.occurrenceId, dose.scheduleVersion)
        runCurrent()
        assertTrue(today.screen.value.data().earlier.isEmpty())
        now += 86_400_000L
        today.reload()
        runCurrent()

        val next = today.screen.value.data()
        assertTrue(next.rows.isEmpty())
        assertEquals(dose.occurrenceId, next.earlier.single().occurrence.occurrenceId)
        assertEquals(next.earlier.single(), next.row(dose.occurrenceId))
        assertEquals(setOf(dose.occurrenceId), next.returnsStock)

        today.correct(dose.occurrenceId, dose.scheduleVersion, "Bấm nhầm hôm qua")
        runCurrent()
        val corrected = today.screen.value.data()
        assertTrue(corrected.earlier.isEmpty())
        assertEquals(MedicationOccurrenceStatus.SCHEDULED, corrected.row(dose.occurrenceId)?.occurrence?.status)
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
    fun parserKeepsSourceAndTreatsPurchaseQuantityAsOutsideTheQuery() {
        val lines = c03Lines(listOf("", "  1. DÉMO A 250 mg × 2 hộp ", "Uống sau ăn", "DÉMO A"))
        assertEquals(listOf("line-1", "line-2", "line-3"), lines.map(C03Line::id))
        assertEquals("1. DÉMO A 250 mg × 2 hộp", lines.first().originalText)
        assertEquals("DÉMO A 250 mg", c03Query(lines.first().text))
        assertEquals("Uống sau ăn", c03Query(lines[1].text))
        assertEquals("DÉMO A", c03Query(lines.last().text))
        assertEquals("DÉMO A X 100 mg", c03Query("DÉMO A X 100 mg"))
    }

    @Test
    fun parserSplitsOnlyTheFieldsThatALinePrints() {
        assertEquals(C03Fields("DÉMO A", "250 mg", "2", "hộp"), c03Fields("1. DÉMO A 250 mg × 2 hộp"))
        assertEquals(C03Fields("DEMO 200", "5mg/ml", "14", "vien"), c03Fields("2. DEMO 200 5mg/ml   SL: 14 vien"))
        assertEquals("DEMO 200 5mg/ml", c03Query("2. DEMO 200 5mg/ml   SL: 14 vien"))
        assertEquals(C03Fields("DEMO", null, "3", null), c03Fields("DEMO Số lượng 3"))
        assertEquals(C03Fields("DEMO", "4mg", "2", "vi"), c03Fields("1. DEMO 4mg x 2 vi"))
        assertEquals(C03Fields("DEMO B12", null, null, null), c03Fields("DEMO B12"))
        assertEquals(C03Fields("DEMO X", "100 mg", null, null), c03Fields("DEMO X 100 mg"))
    }

    @Test
    fun ocrFailureAndEmptyAreRetryableAndDeniedUrisCanBeReplaced() = runVmTest {
        owner()
        var attempt = 0
        val viewModel = importer(scan = {
            attempt++
            when (attempt) {
                1 -> error("OCR failed")
                2 -> emptyList()
                else -> listOf("DÉMO A")
            }
        }).track()
        runCurrent()
        viewModel.pickAttachment(EvidenceInput("revoked", "image/png", DocumentContentSource {
            throw SecurityException()
        }))
        runCurrent()
        assertEquals(UiState.Error(R.string.g2_photo_denied), viewModel.form.value.ocr)
        assertEquals(0, attempt)

        viewModel.pickAttachment(sampleEvidence())
        runCurrent()
        assertEquals(UiState.Error(R.string.g2_ocr_failed), viewModel.form.value.ocr)
        viewModel.retryOcr()
        runCurrent()
        assertEquals(UiState.Empty, viewModel.form.value.ocr)
        viewModel.retryOcr()
        runCurrent()
        assertEquals(UiState.Success(Unit), viewModel.form.value.ocr)
        assertEquals("DÉMO A", viewModel.form.value.lines.single().originalText)
        assertEquals(null, viewModel.form.value.saved)
    }

    @Test
    fun readOnlyMedicationGrantCannotOpenImageOrConfirmImport() = runVmTest {
        owner()
        val uid = auth.currentSession.value.uid
        val scoped = FakeAccessChecker(clock = { now }, seedDefaults = false)
        scoped.upsertGrant(ProfileGrant(
            grantId = "c03-read-only", profileId = DEMO_PROFILE_ID, ownerAccountId = uid, granteeAccountId = uid,
            role = CareRole.VIEW_ONLY, purpose = "C03 read-only test",
            scopes = mapOf(CareScope.MEDICATION to setOf(CareAction.READ)), callPolicy = null,
            status = GrantStatus.ACTIVE, effectiveFromEpochMillis = now,
            expiresAtEpochMillis = null, revision = 1L, updatedAtEpochMillis = now,
        ))
        val limitedAccess = G2Access(DataSourceMode.FAKE, auth, scoped)
        val viewModel = MedicationImportViewModel(
            profileState, limitedAccess, writes(limitedAccess), {}, { emptyList() },
            prepareImage = { error("A denied image must never be opened") }, scanImage = { emptyList() },
            viewer = viewer(limitedAccess),
        ).track()
        runCurrent()
        assertEquals(UiState.Success(false), viewModel.screen.value)
        assertNull(viewModel.startCamera())
        var opened = false
        viewModel.pickAttachment(EvidenceInput("test image", "image/png", DocumentContentSource {
            opened = true
            byteArrayOf(1).inputStream()
        }))
        runCurrent()
        assertTrue(!opened)
        assertEquals(UiState.Error(R.string.g2_access_denied), viewModel.form.value.ocr)
        viewModel.setName("Synthetic manual product")
        viewModel.save()
        runCurrent()
        assertNull(viewModel.form.value.saved)
    }

    @Test
    fun confirmedPhotoRowsReplayAcrossAnImporterAndSkipNeverWrites() = runVmTest {
        owner()
        val savedRows = FakeG2DataSource()
        val received = mutableListOf<MedicationImport>()
        var fail = true
        val repository = object : G2Repository by repository() {
            override suspend fun saveImport(entry: MedicationImport) {
                received += entry
                savedRows.saveImport(entry)
                if (fail) {
                    fail = false
                    throw ContractError.Network()
                }
            }
        }
        val sharedWrites = writes(repository = repository)
        val source = listOf("1. First scanned name", "2. Not a medicine", "3. Second scanned name")
        val first = importer(scan = { source }, search = { emptyList() }, pendingWrites = sharedWrites).track()
        runCurrent()
        first.pickAttachment(sampleEvidence())
        runCurrent()
        first.save()
        assertTrue(received.isEmpty())
        first.useOcrLine(1)
        first.editOcrLine("Reviewed first")
        assertEquals(source.first(), first.form.value.currentLine?.originalText)
        advanceTimeBy(DAV_SEARCH_DEBOUNCE_MILLIS)
        runCurrent()
        assertEquals(UiState.Empty, first.form.value.lookup)
        first.save()
        first.save()
        runCurrent()
        first.form.first { !it.saving } // C01's content hashing uses real Dispatchers.IO.
        val pendingId = received.single().id
        assertTrue(pendingId.endsWith("-line-1"))
        assertTrue(first.form.value.saved == null)

        val reopened = importer(scan = { source }, pendingWrites = sharedWrites).track()
        runCurrent()
        reopened.retryPending()
        runCurrent()
        reopened.form.first { !it.saving }
        assertEquals(pendingId, requireNotNull(reopened.form.value.saved).id)
        assertEquals(2, received.size)
        assertEquals(received[0].evidence, received[1].evidence)
        reopened.reset()
        reopened.pickAttachment(sampleEvidence())
        runCurrent()
        reopened.useOcrLine(2)
        reopened.skipOcrLine()
        assertEquals(C03ReviewStatus.SKIPPED, reopened.form.value.lines[1].status)
        reopened.useOcrLine(3)
        reopened.save()
        runCurrent()
        reopened.form.first { !it.saving }
        assertEquals(3, received.size)
        assertEquals("line-3", received.last().lineId)
        assertEquals(received.first().evidence, received.last().evidence)
        assertTrue(received.none { it.lineId == "line-2" })
    }

    @Test
    fun confirmedReceiptDoesNotCreateAnyOccurrenceReminderOrActiveMedicine() = runVmTest {
        owner()
        today().track()
        val viewModel = importer().track()
        runCurrent()
        val intakes = source.openIntakes(DEMO_PROFILE_ID, 0L, Long.MAX_VALUE).getOrThrow()
        val active = source.currentMedications(DEMO_PROFILE_ID).getOrThrow()
        val reminders = scheduler.currentSchedules().getOrThrow()

        viewModel.setKind(ImportKind.RECEIPT)
        assertEquals("", viewModel.form.value.query)
        assertNull(viewModel.form.value.lookup)
        viewModel.setName("Reviewed receipt item")
        viewModel.save()
        runCurrent()

        val saved = requireNotNull(viewModel.form.value.saved)
        assertEquals(ImportKind.RECEIPT, saved.kind)
        assertEquals("Reviewed receipt item", saved.product.displayName)
        assertTrue(!saved.simulatedOcr)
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
            SavedStateHandle(mapOf("changeSetId" to DEMO_CHANGE_SET_ID)), access, repository(), writes(), G2Clock { now }, viewer(),
        ).track()
        runCurrent()

        val changeSet = requireNotNull(viewModel.screen.value.data().demo)
        assertEquals(DEMO_CHANGE_SET_ID, changeSet.id)
        assertEquals(1L, changeSet.scheduleVersion)
        assertTrue(changeSet.previous.prescriptionId != changeSet.latest.prescriptionId)
        assertEquals(listOf(ChangeKind.KEEP, ChangeKind.CHANGE, ChangeKind.STOP, ChangeKind.ADD), changeSet.lines.map { it.kind })
        assertNull(changeSet.lines.single { it.kind == ChangeKind.STOP }.new)
    }

    @Test
    fun savedChangeSetIsSentOnceEveryLineIsConfirmedAndThenShowsTheAppliedState() = runVmTest {
        owner()
        val realMode = G2Access(DataSourceMode.EMULATOR, auth, checker)
        val source = SavedPrescription("rx-new", MedicationProduct("Follow-up", null, null, null), now)
        val line = TransitionLine("rx-rx-new", ChangeKind.ADD, source, emptyList())
        val id = transitionId(listOf(source.id))
        val sent = mutableListOf<G2WriteCommand.Transition>()
        val saved = object : G2Repository by repository(realMode) {
            override suspend fun transition(profileId: String, changeSetId: String) = TransitionReview(
                id, profileId, listOf(source), listOf(line),
                applied = sent.lastOrNull()?.let { AppliedTransition(id, it.digest(), it.sourceIds, now, now, "uid", emptyList()) },
            )
            override suspend fun applyTransition(profileId: String, command: G2WriteCommand.Transition) {
                assertEquals(DEMO_PROFILE_ID, profileId)
                sent += command
            }
        }
        val viewModel = PrescriptionTransitionViewModel(
            SavedStateHandle(mapOf("changeSetId" to LATEST_TRANSITION)), realMode, saved, writes(realMode, saved), G2Clock { now }, viewer(realMode),
        ).track()
        runCurrent()
        val review = requireNotNull(viewModel.screen.value.data().review)
        assertNull(viewModel.screen.value.data().demo)
        assertEquals(ChangeKind.ADD, viewModel.drafts.value.of(line).kind)

        viewModel.apply(review)
        runCurrent()
        assertTrue(sent.isEmpty())
        assertEquals(R.string.g2_conflict, viewModel.action.value.errorRes)

        viewModel.save(line, LineDraft(ChangeKind.ADD, "1 tablet", dueAt = now + 60_000L))
        viewModel.apply(review)
        runCurrent()
        assertNull(viewModel.action.value.errorRes)
        assertEquals(TransitionDecision(ChangeKind.ADD, source.id, emptyList(), listOf(now + 60_000L), "1 tablet"),
            sent.single().decisions.single())
        assertNotNull(viewModel.screen.value.data().review?.applied)
    }

    @Test
    fun doseThatComesDueDuringTheReviewIsExplainedAndKeepsTheOtherDecisions() = runVmTest {
        owner()
        val realMode = G2Access(DataSourceMode.EMULATOR, auth, checker)
        val source = SavedPrescription("rx-new", MedicationProduct("Follow-up", null, null, null), now)
        val id = transitionId(listOf(source.id))
        val open = demoOccurrence(now + 60_000L)
        val added = TransitionLine("rx-rx-new", ChangeKind.ADD, source, emptyList())
        var time = now
        var sends = 0
        var dueWhileSending = false
        val saved = object : G2Repository by repository(realMode) {
            override suspend fun transition(profileId: String, changeSetId: String) = TransitionReview(id, profileId, listOf(source),
                listOfNotNull(added, TransitionLine("dose-a", ChangeKind.STOP, null, listOf(open)).takeIf { open.occurrence.dueAtEpochMillis > time }))
            override suspend fun applyTransition(profileId: String, command: G2WriteCommand.Transition) {
                sends++
                if (dueWhileSending) time = now + 60_000L
                throw ContractError.Conflict()
            }
        }
        val viewModel = PrescriptionTransitionViewModel(
            SavedStateHandle(mapOf("changeSetId" to LATEST_TRANSITION)), realMode, saved, writes(realMode, saved), G2Clock { time }, viewer(realMode),
        ).track()
        runCurrent()
        val draft = LineDraft(ChangeKind.ADD, "1 tablet", dueAt = now + 3_600_000L)
        viewModel.save(added, draft)
        val review = requireNotNull(viewModel.screen.value.data().review)
        assertEquals(2, review.lines.size)

        viewModel.apply(review)
        runCurrent()
        assertEquals(1, sends)
        assertEquals(R.string.g2_conflict, viewModel.action.value.errorRes)

        dueWhileSending = true
        viewModel.apply(review)
        runCurrent()
        assertEquals(2, sends)
        assertEquals(R.string.g2_s17_dose_due_error, viewModel.action.value.errorRes)

        viewModel.apply(review)
        runCurrent()
        assertEquals(2, sends)
        assertEquals(R.string.g2_s17_dose_due_error, viewModel.action.value.errorRes)
        assertEquals(listOf(added), viewModel.screen.value.data().review?.lines)
        assertEquals(draft, viewModel.drafts.value.of(added))
    }

    @Test
    fun aDoseWaitingForItsStockIsExplainedBeforeAnythingIsSent() = runVmTest {
        owner()
        val realMode = G2Access(DataSourceMode.EMULATOR, auth, checker)
        val source = SavedPrescription("rx-new", MedicationProduct("Follow-up", null, null, null), now)
        val held = demoOccurrence(now + 60_000L).copy(corrections = listOf(IntakeCorrection(1L, "Bấm nhầm", now, "uid", now, "uid", true,
            StockPosting.POSTED, "movement-a", StockReversal.PENDING)))
        val stopped = TransitionLine("dose-a", ChangeKind.STOP, null, listOf(held))
        var sends = 0
        val saved = object : G2Repository by repository(realMode) {
            override suspend fun transition(profileId: String, changeSetId: String) =
                TransitionReview(transitionId(listOf(source.id)), profileId, listOf(source), listOf(stopped))
            override suspend fun applyTransition(profileId: String, command: G2WriteCommand.Transition) { sends++ }
        }
        val viewModel = PrescriptionTransitionViewModel(
            SavedStateHandle(mapOf("changeSetId" to LATEST_TRANSITION)), realMode, saved, writes(realMode, saved), G2Clock { now }, viewer(realMode),
        ).track()
        runCurrent()

        viewModel.apply(requireNotNull(viewModel.screen.value.data().review))
        runCurrent()
        assertEquals(0, sends)
        assertEquals(R.string.g2_s17_stock_held_error, viewModel.action.value.errorRes)
    }

    private fun demoOccurrence(dueAt: Long) = SavedIntake(
        MedicationOccurrence("a", "a", 1L, "old-rx", MedicationProduct("Earlier", null, null, null), "1 tablet", dueAt, dueAt, SCHEDULE_ZONE,
            MedicationOccurrenceStatus.SCHEDULED, MedicationUseSource(MedicationUseSourceKind.CONFIRMED_PRESCRIPTION, "old-rx", 1L)),
        null, null, null, null, null, 1L,
    )

    @Test
    fun vaccinationCertificateLinksToRecordedDoseAndNotTheAppointment() = runVmTest {
        owner()
        val viewModel = VaccinationLogViewModel(profileState, access, repository(), writes(), viewer()).track()
        runCurrent()
        val before = viewModel.screen.value.data()
        assertEquals(demoVaccinations(now), before.log)
        val recordId = before.log.records.first { it.id == "vaccination-demo-001" }.id
        val appointmentId = before.log.planned.first { it.id == "vaccination-plan-001" }.id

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
        val realMode = G2Access(DataSourceMode.EMULATOR, auth, checker)
        val viewModel = VaccinationLogViewModel(profileState, realMode, repository(realMode), writes(realMode), viewer(realMode)).track()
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

    private fun today() = MedicationTodayViewModel(profileState, access, repository(), scheduler, writes())

    private fun repository(
        access: G2Access = this.access,
        scheduler: LocalReminderScheduler = this.scheduler,
    ) = FakeG2Repository(FakeG2DataSource(), source, evidence, scheduler, access, G2Clock { now })

    private fun writes(access: G2Access = this.access, repository: G2Repository = repository(access)): G2PendingWrites {
        val memory = object : G2PendingStore {
            private val entries = mutableMapOf<Pair<G2WriteScope, String>, G2PendingWrite>()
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
        return G2PendingWrites(access, repository, evidence, memory, cleanup, dispatcher)
    }
    private fun importer(
        prepare: suspend () -> Unit = {},
        search: suspend (String) -> List<DavCatalogDrug> = { FakeG2DataSource().search(it) },
        scan: (suspend (C03Image) -> List<String>)? = null,
        pendingWrites: G2PendingWrites = writes(),
    ) = MedicationImportViewModel(profileState, access, pendingWrites, prepare, search,
        prepareImage = scan?.let { { bytes -> C03Image(bytes, null, "synthetic-image") } }, scanImage = scan, viewer = viewer())
    private fun viewer(access: G2Access = this.access) =
        EvidenceViewer(access, evidence) { _, _ -> error("No page is opened in this test") }
    private fun sampleEvidence() = EvidenceInput("demo.jpg", "image/jpeg", DocumentContentSource {
        byteArrayOf(1, 2, 3).inputStream()
    })
    private fun <T : ViewModel> T.track(): T = apply { models += this }
    private fun <T> UiState<T>.data(): T {
        assertNotNull("Expected success but got $this", this as? UiState.Success)
        return (this as UiState.Success).data
    }
}
