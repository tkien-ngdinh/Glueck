package com.glueck.app.features.g2_medication.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.glueck.app.R
import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.auth.FakeAuthRepository
import com.glueck.app.core.auth.SessionCleanupRegistry
import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.GrantStatus
import com.glueck.app.core.contracts.MedicationProduct
import com.glueck.app.core.contracts.ProfileGrant
import com.glueck.app.core.data.DataSourceMode
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g1_profile_comms.data.FakeChannelAccessChecker
import com.glueck.app.features.g1_profile_comms.data.FakeProfileDocumentStore
import com.glueck.app.features.g2_medication.data.DEMO_HOUSEHOLD_ID
import com.glueck.app.features.g2_medication.data.DEMO_LOT_ID
import com.glueck.app.features.g2_medication.data.DEMO_PROFILE_ID
import com.glueck.app.features.g2_medication.data.EvidenceViewer
import com.glueck.app.features.g2_medication.data.FakeG2DataSource
import com.glueck.app.features.g2_medication.data.FakeG2MedicationReadApi
import com.glueck.app.features.g2_medication.data.FakeG2Repository
import com.glueck.app.features.g2_medication.data.FakeLocalReminderScheduler
import com.glueck.app.features.g2_medication.data.G2Access
import com.glueck.app.features.g2_medication.data.G2Clock
import com.glueck.app.features.g2_medication.data.G2Evidence
import com.glueck.app.features.g2_medication.data.G2PendingStore
import com.glueck.app.features.g2_medication.data.G2PendingWrite
import com.glueck.app.features.g2_medication.data.G2PendingWrites
import com.glueck.app.features.g2_medication.data.G2Repository
import com.glueck.app.features.g2_medication.data.G2WriteKind
import com.glueck.app.features.g2_medication.data.G2WriteScope
import com.glueck.app.features.g2_medication.data.PurchaseDraft
import com.glueck.app.features.g2_medication.data.StockChange
import com.glueck.app.features.g2_medication.data.StockChangeType
import com.glueck.app.features.g2_medication.data.demoMedicationFixtures
import com.glueck.app.features.g2_medication.data.parseG2Count
import com.glueck.app.features.g2_medication.data.parseG2Quantity
import java.math.BigDecimal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** C05 commands of #108 through the FAKE repository, the journal and the S05 ViewModel. */
@OptIn(ExperimentalCoroutinesApi::class)
class C05InventoryFlowTest {
    private val now = 1_800_000_000_000L
    private val dispatcher = StandardTestDispatcher()
    private val cleanup = SessionCleanupRegistry()
    private val auth = FakeAuthRepository(cleanup)
    private val checker = com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker(clock = { now })
    private val access = G2Access(DataSourceMode.FAKE, auth, checker)
    private val evidence = G2Evidence(FakeProfileDocumentStore(auth, checker, FakeChannelAccessChecker(), cleanup, { now }, true))
    private val source = FakeG2MedicationReadApi(auth, demoMedicationFixtures(now)) { now }
    private val repository = FakeG2Repository(FakeG2DataSource(), source, evidence, FakeLocalReminderScheduler(clock = { now }),
        access, G2Clock { now })
    private val viewModels = mutableListOf<HouseholdInventoryViewModel>()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)

    @After fun tearDown() = Dispatchers.resetMain()

    @Test fun issueFromS05LowersTheLotAndCabinetAndShowsInTheHistory() = runFlow {
        owner()
        val viewModel = inventory()
        runCurrent()
        assertEquals(StockActions(mayWrite = true, recipientProfileId = DEMO_PROFILE_ID), viewModel.stockActions.value.data())

        viewModel.issue(DEMO_LOT_ID, "1,5")
        runCurrent()

        assertNull(viewModel.action.value.errorRes)
        assertEquals(BigDecimal("1.5"), lot(viewModel).quantity)
        assertEquals(BigDecimal("6.5"), source.stock(DEMO_HOUSEHOLD_ID).getOrThrow().items.single().availableQuantity)
        viewModel.openHistory(DEMO_LOT_ID)
        runCurrent()
        val row = viewModel.history.value!!.rows.single()
        assertEquals(StockChangeType.ISSUE, row.type)
        assertEquals(BigDecimal(3) to BigDecimal("1.5"), row.before to row.after)
        assertEquals(DEMO_PROFILE_ID, row.recipientProfileId)
    }

    @Test fun issuingMoreThanTheLotHoldsIsRejectedAndKeepsTheBalance() = runFlow {
        owner()
        val viewModel = inventory()
        runCurrent()
        viewModel.issue(DEMO_LOT_ID, "3.000001")
        runCurrent()
        assertEquals(R.string.g2_conflict, viewModel.action.value.errorRes)
        assertEquals(BigDecimal(3), lot(viewModel).quantity)
        assertEquals(UiState.Success(false), viewModel.pending.value)
    }

    @Test fun transferAndStocktakeUpdatePlacementThresholdAndBalance() = runFlow {
        owner()
        val viewModel = inventory()
        runCurrent()
        viewModel.transfer(DEMO_LOT_ID, " Tủ bếp ", "2")
        runCurrent()
        viewModel.stocktake(DEMO_LOT_ID, "4", "Đếm lại", "")
        runCurrent()
        viewModel.stocktake(DEMO_LOT_ID, "1", " ", "")
        runCurrent()
        assertEquals(R.string.g2_conflict, viewModel.action.value.errorRes)

        val lot = lot(viewModel)
        assertEquals("Tủ bếp", lot.location)
        assertEquals(BigDecimal(2), lot.minQuantity)
        assertEquals(BigDecimal(4), lot.quantity)
        val history = source.stockHistory(DEMO_HOUSEHOLD_ID, DEMO_LOT_ID).getOrThrow()
        assertEquals(listOf(StockChangeType.STOCKTAKE, StockChangeType.TRANSFER), history.map { it.type })
        assertEquals("Đếm lại", history.first().reason)
        // The cabinet total follows the counted balance: 8 - 3 + 4.
        assertEquals(BigDecimal(9), source.stock(DEMO_HOUSEHOLD_ID).getOrThrow().items.single().availableQuantity)
    }

    @Test fun aCountMayBeZeroWhileAnIssueMayNot() = runFlow {
        assertEquals(0, parseG2Count(" 0,0 ")!!.signum())
        assertEquals(BigDecimal("1.5"), parseG2Count("1,5"))
        listOf("", "-1", "1e2", "0.0000001").forEach { assertNull(it, parseG2Count(it)) }
        listOf("0", "0.0").forEach { assertNull(it, parseG2Quantity(it)) }

        owner()
        val viewModel = inventory()
        runCurrent()
        viewModel.stocktake(DEMO_LOT_ID, "0.0", "Hỏng", "")
        runCurrent()
        assertNull(viewModel.action.value.errorRes)
        assertEquals(0, lot(viewModel).quantity.signum())
    }

    @Test fun retriedRequestAppliesOnceAndConcurrentIssuesCannotGoNegative() = runFlow {
        owner()
        val issue = StockChange(StockChangeType.ISSUE, DEMO_LOT_ID, BigDecimal(2), recipientProfileId = DEMO_PROFILE_ID)
        repository.changeStock(DEMO_HOUSEHOLD_ID, "same-request", issue)
        repository.changeStock(DEMO_HOUSEHOLD_ID, "same-request", issue)
        assertEquals(BigDecimal(1), source.lots(DEMO_HOUSEHOLD_ID).getOrThrow().single { it.lotId == DEMO_LOT_ID }.quantity)
        val reused = runCatching { repository.changeStock(DEMO_HOUSEHOLD_ID, "same-request", issue.copy(quantity = BigDecimal.ONE)) }
        assertTrue(reused.exceptionOrNull() is ContractError.Conflict)

        // Two devices race for the last unit: exactly one wins.
        val last = issue.copy(quantity = BigDecimal.ONE)
        val results = listOf("device-a", "device-b").map { id ->
            async { runCatching { repository.changeStock(DEMO_HOUSEHOLD_ID, id, last) } }
        }.map { it.await() }
        assertEquals(1, results.count { it.isSuccess })
        assertTrue(results.single { it.isFailure }.exceptionOrNull() is ContractError.Conflict)
        assertEquals(BigDecimal.ZERO.compareTo(source.lots(DEMO_HOUSEHOLD_ID).getOrThrow().single { it.lotId == DEMO_LOT_ID }.quantity), 0)
    }

    @Test fun readOnlyHouseholdAccessCanReadHistoryButNotChangeStock() = runFlow {
        // The default FAKE C02 seed gives the demo owner READ only on the demo household.
        auth.signInDemo(CareRole.OWNER).getOrThrow()
        val viewModel = inventory()
        runCurrent()
        assertEquals(false, viewModel.stockActions.value.data().mayWrite)
        val denied = runCatching {
            repository.changeStock(DEMO_HOUSEHOLD_ID, "view-only", StockChange(StockChangeType.TRANSFER, DEMO_LOT_ID, location = "Tủ B"))
        }
        assertTrue(denied.exceptionOrNull() is ContractError.Forbidden)
        assertTrue(repository.stockHistory(DEMO_HOUSEHOLD_ID, DEMO_LOT_ID).isEmpty())
        assertEquals(BigDecimal(3), lot(viewModel).quantity)
    }

    /** Seen on a real device (#131): a member with READ only was told that access was denied. */
    @Test fun aMemberWhoMayOnlyViewTheCabinetSeesNoErrorAndNoBillToPost() = runFlow {
        auth.signInDemo(CareRole.OWNER).getOrThrow()
        val draft = PurchaseDraft("bill", MedicationProduct("Mẫu", null, null, null))
        val withBill = object : G2Repository by repository {
            override suspend fun purchaseDrafts(householdId: String) = listOf(draft)
        }
        val realMode = G2Access(DataSourceMode.EMULATOR, auth, checker)
        val viewer = inventory(realMode, withBill)
        runCurrent()
        assertEquals(UiState.Empty, viewer.purchases.value)

        owner()
        runCurrent()
        assertEquals(listOf(draft), viewer.purchases.value.data())
    }

    /** Signs in the demo owner and adds a C02 household WRITE grant on top of the seeded READ. */
    private suspend fun owner() {
        auth.signInDemo(CareRole.OWNER).getOrThrow()
        val uid = auth.currentSession.value.uid
        checker.upsertGrant(ProfileGrant(
            grantId = "c05-test-inventory-write", profileId = DEMO_HOUSEHOLD_ID, ownerAccountId = uid,
            granteeAccountId = uid, role = CareRole.OWNER, purpose = "Exercise C05 stock commands",
            scopes = mapOf(CareScope.HOUSEHOLD_INVENTORY to setOf(CareAction.READ, CareAction.WRITE)),
            callPolicy = null, status = GrantStatus.ACTIVE, effectiveFromEpochMillis = now, expiresAtEpochMillis = null,
            revision = 1L, updatedAtEpochMillis = now,
        ))
    }

    private fun inventory(access: G2Access = this.access, repository: G2Repository = this.repository) = HouseholdInventoryViewModel(
        SavedStateHandle(mapOf("householdId" to DEMO_HOUSEHOLD_ID)), access, repository, writes(), G2Clock { now },
        evidence, EvidenceViewer(access, evidence) { _, _ -> error("No page is opened in this test") },
    ).also { viewModels += it }

    private fun lot(viewModel: HouseholdInventoryViewModel) = viewModel.screen.value.data().single { it.lotId == DEMO_LOT_ID }

    private fun writes(): G2PendingWrites {
        val memory = object : G2PendingStore {
            private val entries = mutableMapOf<Pair<G2WriteScope, String>, G2PendingWrite>()
            override fun list(scope: G2WriteScope, kinds: Set<G2WriteKind>) =
                entries.filter { (key, write) -> key.first == scope && write.kind in kinds }.values.toList()
            override fun put(scope: G2WriteScope, write: G2PendingWrite) { entries[scope to write.id] = write }
            override fun remove(scope: G2WriteScope, write: G2PendingWrite) { entries.remove(scope to write.id) }
            override fun clear() = entries.clear()
        }
        return G2PendingWrites(access, repository, evidence, memory, cleanup, dispatcher)
    }

    private fun runFlow(test: suspend TestScope.() -> Unit) = runTest(dispatcher) {
        try {
            test()
        } finally {
            viewModels.forEach { it.viewModelScope.cancel() }
            runCurrent()
        }
    }

    private fun <T> UiState<T>.data(): T {
        assertTrue("Expected success but got $this", this is UiState.Success)
        return (this as UiState.Success).data
    }
}
