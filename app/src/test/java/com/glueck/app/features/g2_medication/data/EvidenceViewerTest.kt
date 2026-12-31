package com.glueck.app.features.g2_medication.data

import android.graphics.Bitmap
import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.auth.FakeAuthRepository
import com.glueck.app.core.auth.SessionCleanupRegistry
import com.glueck.app.core.contracts.AccessChecker
import com.glueck.app.core.contracts.AccessDecision
import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.DocumentContentSource
import com.glueck.app.core.contracts.DocumentRepository
import com.glueck.app.core.contracts.DocumentRevisionRef
import com.glueck.app.core.contracts.DocumentType
import com.glueck.app.core.contracts.GrantStatus
import com.glueck.app.core.contracts.MedicalDocument
import com.glueck.app.core.contracts.MedicationProduct
import com.glueck.app.core.contracts.NewDocument
import com.glueck.app.core.contracts.ProfileGrant
import com.glueck.app.core.contracts.SourceRef
import com.glueck.app.core.contracts.SourceType
import com.glueck.app.core.data.DataSourceMode
import com.glueck.app.features.g1_profile_comms.data.FakeChannelAccessChecker
import com.glueck.app.features.g1_profile_comms.data.FakeProfileDocumentStore
import com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.job
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** #131: the source photo behind S03, S05, S17 and S21, always read through C01 with C02 asked on every page. */
@OptIn(ExperimentalCoroutinesApi::class)
class EvidenceViewerTest {
    private val photo = byteArrayOf(7, 7, 7)

    @Test
    fun opensThePinnedRevisionOfTheLinkedPaperOnly() = runTest {
        val fixture = Fixture(this)
        fixture.owner()
        val saved = fixture.prescription("rx")
        fixture.documents.replaceContent(saved.ref.documentId, 1L, "image/png", DocumentContentSource { byteArrayOf(9).inputStream() }).getOrThrow()

        fixture.viewer.open(saved, 0)
        assertArrayEquals(photo, fixture.rendered.single())

        val refused = listOf(
            saved.copy(source = SourceRef(SourceType.PRESCRIPTION, "other")),
            saved.copy(type = DocumentType.PURCHASE_RECEIPT),
        )
        refused.forEach { assertTrue(g2Result { fixture.viewer.open(it, 0) }.exceptionOrNull() is ContractError.Forbidden) }
        assertTrue(g2Result { fixture.viewer.open(saved.copy(ref = saved.ref.copy(revision = 99L)), 0) }
            .exceptionOrNull() is ContractError.NotFound)
        assertEquals(1, fixture.rendered.size)
    }

    @Test
    fun revokingAccessClosesTheOpenPaperAndBlocksTheNextPage() = runTest {
        val fixture = Fixture(this)
        fixture.owner()
        val saved = fixture.prescription("rx")
        val session = fixture.viewer.session(backgroundScope)
        runCurrent()
        session.open(saved)
        runCurrent()
        assertEquals(1, fixture.rendered.size)
        assertEquals(0, session.state.value?.image?.page)

        fixture.revokeAll()
        runCurrent()
        assertNull(session.state.value)
        session.open(saved)
        runCurrent()
        assertNull(session.state.value?.image)
        assertTrue(session.state.value.toString(), session.state.value?.error is ContractError.Forbidden)
        assertEquals("C01 was never asked for the bytes again", 1, fixture.rendered.size)
    }

    @Test
    fun thePageStaysWhileTheNextOneLoadsAndWhenItCannotBeFetched() = runTest {
        val fixture = Fixture(this)
        fixture.owner()
        val saved = fixture.prescription("rx")
        val session = fixture.viewer.session(backgroundScope)
        runCurrent()
        session.open(saved)
        assertEquals(OpenPaper(saved), session.state.value)
        runCurrent()

        session.page(1)
        assertEquals("The first page is still shown", 0 to true, session.state.value?.run { image?.page to loading })
        runCurrent()
        assertEquals(1 to false, session.state.value?.run { image?.page to loading })
        session.page(PAGES)
        runCurrent()
        assertEquals("There is no such page", 2, fixture.rendered.size)

        fixture.contentError = ContractError.Network()
        session.page(0)
        runCurrent()
        assertEquals("The page already read stays", 1, session.state.value?.image?.page)
        assertTrue(session.state.value?.error is ContractError.Network)
        fixture.contentError = null
        session.page(0)
        assertNull("The old error goes away with the new try", session.state.value?.error)
        runCurrent()
        assertEquals(0, session.state.value?.image?.page)

        fixture.contentError = ContractError.NotFound()
        session.page(1)
        runCurrent()
        assertNull("A deleted paper is not kept on screen", session.state.value?.image)
        session.close()
        assertNull(session.state.value)
    }

    @Test
    fun onlyLosingTheRightToThisPaperClosesIt() = runTest {
        val fixture = Fixture(this)
        fixture.owner()
        val saved = fixture.prescription("rx")
        val session = fixture.viewer.session(backgroundScope)
        runCurrent()
        session.open(saved)
        runCurrent()

        fixture.changeHouseholdGrant()
        runCurrent()
        assertEquals("Another grant changed", 0, session.state.value?.image?.page)
        fixture.offline = true
        fixture.changeHouseholdGrant()
        runCurrent()
        assertEquals("C02 did not answer", 0, session.state.value?.image?.page)
        fixture.offline = false
        fixture.revokeAll()
        runCurrent()
        assertNull(session.state.value)
    }

    @Test
    fun onlyLotsPostedFromABillNameTheirPurchase() {
        val lot = StockLot("lot-bill", "item", MedicationProduct("Mẫu", null, null, null), java.math.BigDecimal.ONE, "viên", 1L)
        assertEquals("bill", lot.purchaseId)
        assertNull(lot.copy(lotId = "demo").purchaseId)
    }

    @Test
    fun aConfirmedBillIsSharedWithTheHouseholdAndS05PrefersThatCopy() = runTest {
        val fixture = Fixture(this)
        fixture.owner()
        fixture.saveBill("bill")
        fixture.settle()
        assertTrue(fixture.owed.isEmpty())

        val household = fixture.evidence.receipts(DEMO_HOUSEHOLD_ID, null).getValue("bill")
        assertEquals(DEMO_HOUSEHOLD_ID to CareScope.HOUSEHOLD_INVENTORY, household.targetId to household.scope)
        assertEquals(household, fixture.evidence.receipts(DEMO_HOUSEHOLD_ID, DEMO_PROFILE_ID).getValue("bill"))
        fixture.viewer.open(household, 0)
        assertArrayEquals(photo, fixture.rendered.single())
    }

    @Test
    fun aFailedHouseholdCopyKeepsTheBillSavedAndS05FallsBackToTheOriginal() = runTest {
        val fixture = Fixture(this)
        fixture.owner()
        fixture.refuseHousehold = true
        fixture.saveBill("bill")
        fixture.settle()
        assertFalse(fixture.writes.pending(DEMO_PROFILE_ID, setOf(G2WriteKind.IMPORT)))
        assertEquals(1, fixture.owed.size)

        assertTrue(fixture.evidence.receipts(DEMO_HOUSEHOLD_ID, null).isEmpty())
        val original = fixture.evidence.receipts(DEMO_HOUSEHOLD_ID, DEMO_PROFILE_ID).getValue("bill")
        assertEquals(DEMO_PROFILE_ID to CareScope.MEDICATION, original.targetId to original.scope)
        fixture.viewer.open(original, 0)
        assertArrayEquals(photo, fixture.rendered.single())
    }

    @Test
    fun anOwedCopyIsMadeTheNextTimeS05LoadsWithoutSavingTheBillAgain() = runTest {
        val fixture = Fixture(this)
        fixture.owner()
        fixture.refuseHousehold = true
        fixture.saveBill("bill")
        fixture.settle()

        fixture.now += DAY
        fixture.copies.retry(DEMO_HOUSEHOLD_ID)
        fixture.settle()
        assertEquals("Still offline: the photo stays owed", 1, fixture.owed.size)

        fixture.refuseHousehold = false
        fixture.now += DAY
        fixture.copies.retry("another-household")
        fixture.settle()
        assertTrue(fixture.evidence.receipts(DEMO_HOUSEHOLD_ID, null).isEmpty())

        repeat(2) { fixture.copies.retry(DEMO_HOUSEHOLD_ID) }
        fixture.settle()
        val household = fixture.evidence.receipts(DEMO_HOUSEHOLD_ID, null).getValue("bill")
        fixture.viewer.open(household, 0)
        assertArrayEquals(photo, fixture.rendered.single())
        assertTrue(fixture.owed.isEmpty())
        assertEquals("One bill and one copy", listOf(1, 1), listOf(fixture.bills, fixture.householdUploads))
    }

    @Test
    fun linesOfOnePhotoShareOneCopy() = runTest {
        val fixture = Fixture(this)
        fixture.owner()
        fixture.refuseHousehold = true
        listOf("line-1", "line-2").forEach { fixture.saveBill(it, photoId = "photo-1") }
        fixture.settle()
        assertEquals(2, fixture.owed.size)

        fixture.refuseHousehold = false
        fixture.now += DAY
        fixture.copies.retry(DEMO_HOUSEHOLD_ID)
        fixture.settle()
        val shared = fixture.evidence.receipts(DEMO_HOUSEHOLD_ID, null)
        assertEquals(setOf("line-1", "line-2"), shared.keys)
        assertEquals(setOf("g2-receipt-photo-1"), shared.values.map { it.ref.documentId }.toSet())
        assertTrue(fixture.owed.isEmpty())
    }

    @Test
    fun aHangingCopyDoesNotHoldTheBillAndStaysOwed() = runTest {
        val fixture = Fixture(this)
        fixture.owner()
        fixture.hangHousehold = true
        fixture.saveBill("bill")
        assertEquals("The bill is saved at once", 0L, testScheduler.currentTime)
        advanceTimeBy(61_000L)
        assertEquals(1, fixture.owed.size)

        fixture.hangHousehold = false
        fixture.now += DAY
        fixture.copies.retry(DEMO_HOUSEHOLD_ID)
        fixture.settle()
        assertTrue(fixture.owed.isEmpty())
    }

    /** S05 asks on every reload, and every attempt downloads the whole photo. */
    @Test
    fun aCopyThatKeepsFailingWaitsLongerBeforeThePhotoIsDownloadedAgain() = runTest {
        val fixture = Fixture(this)
        fixture.owner()
        fixture.refuseHousehold = true
        listOf("line-1", "line-2").forEach { fixture.saveBill(it, photoId = "photo-1") }
        fixture.settle()
        assertEquals("Both lines need the same photo", 1, fixture.opened)

        suspend fun reload(after: Long): Int {
            fixture.now += after
            repeat(3) { fixture.copies.retry(DEMO_HOUSEHOLD_ID) }
            fixture.settle()
            return fixture.opened
        }
        assertEquals(listOf(1, 2, 2, 3), listOf(reload(29_000L), reload(1_000L), reload(59_000L), reload(1_000L)))
        repeat(20) { reload(DAY) }
        val opened = fixture.opened
        assertEquals("The wait stops growing at six hours", listOf(opened, opened + 1),
            listOf(reload(6 * 3_600_000L - 1L), reload(1L)))
        assertEquals("Nothing is given up", 2, fixture.owed.size)
    }

    @Test
    fun aRefusedRequestStaysOwedWhileATakenIdDoesNot() = runTest {
        val fixture = Fixture(this)
        fixture.owner()
        fixture.householdError = ContractError.Conflict(message = "The server refused this file")
        fixture.saveBill("bill")
        fixture.settle()
        assertEquals(1, fixture.owed.size)

        fixture.householdError = ContractError.Conflict(serverRevision = 1L)
        fixture.now += DAY
        fixture.copies.retry(DEMO_HOUSEHOLD_ID)
        fixture.settle()
        assertTrue(fixture.owed.isEmpty())
    }

    @Test
    fun withoutTheRightToTheCabinetThePhotoIsNotFetchedAndStaysOwed() = runTest {
        val fixture = Fixture(this)
        fixture.owner()
        fixture.refuseHousehold = true
        fixture.saveBill("bill")
        fixture.settle()
        val opened = fixture.opened

        fixture.refuseHousehold = false
        fixture.now += DAY
        fixture.revokeAll()
        fixture.copies.retry(DEMO_HOUSEHOLD_ID)
        fixture.settle()
        assertEquals(opened, fixture.opened)
        assertEquals(1, fixture.owed.size)
    }

    @Test
    fun aCopyIsNeverMadeUnderAnotherAccount() = runTest {
        val fixture = Fixture(this)
        fixture.owner()
        fixture.refuseHousehold = true
        fixture.saveBill("bill")
        fixture.settle()
        fixture.refuseHousehold = false
        fixture.now += DAY
        fixture.useAnotherAccount()
        fixture.copies.retry(DEMO_HOUSEHOLD_ID)
        fixture.settle()
        assertEquals(0, fixture.householdUploads)
        assertEquals(1, fixture.owed.size)
    }

    private inner class Fixture(scope: TestScope) {
        private val scheduler = scope.testScheduler
        private val dispatcher = StandardTestDispatcher(scheduler)
        private val cleanup = SessionCleanupRegistry()
        private val auth = FakeAuthRepository(cleanup)
        private val checker = FakeAccessChecker()
        private val c02 = object : AccessChecker by checker {
            override suspend fun checkAccess(
                actorId: String, profileId: String, scope: CareScope, action: CareAction, engagementId: String?, serverNowEpochMillis: Long?,
            ): Result<AccessDecision> = if (offline) Result.failure(ContractError.Network())
            else checker.checkAccess(actorId, profileId, scope, action, engagementId, serverNowEpochMillis)
        }
        private val access = G2Access(DataSourceMode.FAKE, auth, c02, cleanup)
        var refuseHousehold = false
        var hangHousehold = false
        var householdError: ContractError? = null
        var contentError: ContractError? = null
        var offline = false
        var now = 0L
        var householdUploads = 0
        var opened = 0
        var bills = 0
        val documents = FakeProfileDocumentStore(auth, checker, FakeChannelAccessChecker(), cleanup, System::currentTimeMillis, false)
        private val c01 = object : DocumentRepository by documents {
            override suspend fun addDocument(request: NewDocument, content: DocumentContentSource): Result<MedicalDocument> {
                if (request.targetId == DEMO_HOUSEHOLD_ID) {
                    if (hangHousehold) awaitCancellation()
                    if (refuseHousehold) return Result.failure(ContractError.Network())
                    householdError?.let { return Result.failure(it) }
                    householdUploads++
                }
                return documents.addDocument(request, content)
            }
            override suspend fun openContent(documentId: String, revision: Long?): Result<java.io.InputStream> {
                opened++
                return contentError?.let { Result.failure(it) } ?: documents.openContent(documentId, revision)
            }
        }
        val evidence = G2Evidence(c01)
        val rendered = mutableListOf<ByteArray>()
        val viewer = EvidenceViewer(access, evidence) { input, page ->
            rendered += input.content.open().use { it.readBytes() }
            CertificatePreview(emptyBitmap(), page, PAGES)
        }
        private val copying = SupervisorJob(scope.backgroundScope.coroutineContext.job)
        val owed = mutableSetOf<OwedReceiptCopy>()
        val copies = G2ReceiptCopies(evidence, object : OwedReceiptStore {
            override fun all(accountId: String, householdId: String) =
                owed.filter { it.accountId == accountId && it.householdId == householdId }
            override fun add(copy: OwedReceiptCopy) { owed += copy }
            override fun remove(copy: OwedReceiptCopy) { owed -= copy }
        }, access, G2Clock { now }, CoroutineScope(scope.backgroundScope.coroutineContext + copying))
        private val saved = object : G2Repository by FakeG2Repository(FakeG2DataSource(), FakeG2MedicationReadApi(auth), evidence,
            FakeLocalReminderScheduler(), access, G2Clock()) {
            // As in FirestoreG2Repository: the photo is copied after the bill is committed.
            override suspend fun saveImport(entry: MedicationImport) {
                bills++
                copies.committed(entry)
            }
        }
        val writes = G2PendingWrites(access, saved, evidence, Memory(), cleanup, dispatcher)

        suspend fun owner() {
            auth.signInDemo(CareRole.OWNER).getOrThrow()
            grant(GrantStatus.ACTIVE)
        }

        /** The fake C01 reads bytes on a real thread, so one runCurrent() can return too early. Virtual time stands still. */
        fun settle() {
            val deadline = System.nanoTime() + 10_000_000_000L
            while (copying.children.any { it.isActive }) {
                check(System.nanoTime() < deadline) { "The copy did not finish" }
                scheduler.runCurrent()
                Thread.sleep(1)
            }
        }

        suspend fun useAnotherAccount() {
            auth.signOut()
            auth.signInDemo(CareRole.FAMILY_CAREGIVER).getOrThrow()
            grant(GrantStatus.ACTIVE)
        }

        suspend fun revokeAll() {
            val uid = auth.currentSession.value.uid
            checker.listVisibleProfiles(uid).getOrThrow().forEach {
                checker.upsertGrant(it.copy(status = GrantStatus.REVOKED, revision = it.revision + 1))
            }
        }

        suspend fun changeHouseholdGrant() = grant(GrantStatus.ACTIVE, ++householdRevision)
        private var householdRevision = 1L

        private suspend fun grant(status: GrantStatus, revision: Long = 1L) {
            val uid = auth.currentSession.value.uid
            checker.upsertGrant(ProfileGrant(
                grantId = "issue131-household", profileId = DEMO_HOUSEHOLD_ID, ownerAccountId = uid, granteeAccountId = uid,
                role = CareRole.OWNER, purpose = "Household bills", status = status, callPolicy = null, revision = revision,
                scopes = mapOf(CareScope.HOUSEHOLD_INVENTORY to setOf(CareAction.READ, CareAction.WRITE)),
                effectiveFromEpochMillis = 0L, expiresAtEpochMillis = null, updatedAtEpochMillis = 0L,
            ))
        }

        suspend fun prescription(id: String): EvidenceSource {
            val source = SourceRef(SourceType.PRESCRIPTION, id)
            val document = evidence.attach(DEMO_PROFILE_ID, "paper-$id", source, CareScope.MEDICATION, DocumentType.PRESCRIPTION,
                EvidenceInput("Paper", "image/png", DocumentContentSource { photo.inputStream() }))
            return SavedPrescription(id, MedicationProduct("Mẫu", null, null, null), 1L,
                DocumentRevisionRef(document.documentId, document.revision)).evidenceSource(DEMO_PROFILE_ID)!!
        }

        suspend fun saveBill(id: String, photoId: String? = null) {
            writes.submit(DEMO_PROFILE_ID, G2WriteCommand.Import(ImportKind.RECEIPT, MedicationProduct("Mẫu", null, null, null),
                DEMO_HOUSEHOLD_ID, PendingEvidence("Bill", "image/png", photo), false, evidenceRequestId = photoId), id)
        }
    }

    private companion object {
        const val PAGES = 2
        const val DAY = 86_400_000L
    }

    private class Memory : G2PendingStore {
        private val entries = mutableMapOf<Pair<G2WriteScope, String>, G2PendingWrite>()
        override fun list(scope: G2WriteScope, kinds: Set<G2WriteKind>) =
            entries.filter { (key, write) -> key.first == scope && write.kind in kinds }.values.toList()
        override fun put(scope: G2WriteScope, write: G2PendingWrite) { entries[scope to write.id] = write }
        override fun remove(scope: G2WriteScope, write: G2PendingWrite) { entries.remove(scope to write.id) }
        override fun clear() = entries.clear()
    }

    /** The JVM android.jar has no working Bitmap factory; the viewer only passes the object on. */
    private fun emptyBitmap(): Bitmap {
        val unsafe = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null)
        return unsafe.javaClass.getMethod("allocateInstance", Class::class.java).invoke(unsafe, Bitmap::class.java) as Bitmap
    }
}
