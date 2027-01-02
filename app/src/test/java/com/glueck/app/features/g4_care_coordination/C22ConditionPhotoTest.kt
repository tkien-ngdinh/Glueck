package com.glueck.app.features.g4_care_coordination

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.contracts.AccessChangedEvent
import com.glueck.app.core.contracts.AccessChecker
import com.glueck.app.core.contracts.AccessDecision
import com.glueck.app.core.contracts.CallContextRef
import com.glueck.app.core.contracts.CallDecision
import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.DocumentContentSource
import com.glueck.app.core.contracts.DocumentQuery
import com.glueck.app.core.contracts.DocumentRepository
import com.glueck.app.core.contracts.DocumentStatus
import com.glueck.app.core.contracts.DocumentType
import com.glueck.app.core.contracts.MedicalDocument
import com.glueck.app.core.contracts.NewDocument
import com.glueck.app.core.contracts.ProfileGrant
import com.glueck.app.core.contracts.SourceRef
import com.glueck.app.core.contracts.SourceType
import com.glueck.app.core.contracts.TimelineAdapter
import com.glueck.app.core.contracts.TimelineEvent
import com.glueck.app.core.contracts.TimelineItem
import com.glueck.app.core.contracts.TimelinePage
import com.glueck.app.core.contracts.TimelineQuery
import com.glueck.app.core.contracts.TimelineWithdrawal
import com.glueck.app.features.g4_care_coordination.data.C22ConditionPhotoLogic
import com.glueck.app.features.g4_care_coordination.data.CareAssetStatus
import com.glueck.app.features.g4_care_coordination.data.ConditionReportPhase
import com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker
import com.glueck.app.features.g4_care_coordination.data.FakeG4CareRepository
import com.glueck.app.features.g4_care_coordination.ui.S22SharedAssetsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicInteger

/**
 * Deep unit tests for Issue #132 Block 2 (C22): photo payload boundaries, dynamic asset selection,
 * Check-In & Return ConditionReport persistence through C01 DocumentRepository (SHARED_ASSETS),
 * reload after ViewModel recreation (app kill/reopen), upload failure rollback, TimelineAdapter
 * publishing, and VIEW_ONLY write blocking.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class C22ConditionPhotoTest {

    private val viewModelStore = ViewModelStore()
    private val vmCounter = AtomicInteger(0)

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        viewModelStore.clear()
        Dispatchers.resetMain()
    }

    private fun registerVm(vm: S22SharedAssetsViewModel): S22SharedAssetsViewModel =
        ViewModelProvider(
            viewModelStore,
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T = vm as T
            },
        )["s22-${vmCounter.incrementAndGet()}", S22SharedAssetsViewModel::class.java]

    @Test
    fun `C22ConditionPhotoLogic enforces size and MIME boundaries and formats dynamic labels`() {
        assertTrue(C22ConditionPhotoLogic.validatePhotoPayload(ByteArray(0), "image/jpeg").isFailure)
        assertTrue(
            C22ConditionPhotoLogic.validatePhotoPayload(
                ByteArray(C22ConditionPhotoLogic.MAX_PHOTO_BYTES + 1),
                "image/jpeg",
            ).isFailure,
        )
        assertTrue(C22ConditionPhotoLogic.validatePhotoPayload(byteArrayOf(1, 2, 3), "application/pdf").isFailure)
        assertEquals("image/png", C22ConditionPhotoLogic.validatePhotoPayload(byteArrayOf(1, 2, 3), "IMAGE/PNG").getOrThrow())
        assertEquals("BP01", C22ConditionPhotoLogic.shortAssetCode("GLUECK-ASSET-BP01"))
    }

    @Test
    fun `checkIn and return upload ConditionReport photos to SHARED_ASSETS, publish Timeline, and survive reopen`() = runTest {
        val repo = FakeG4CareRepository()
        val docRepo = InMemoryDocumentRepository()
        val timelineEvents = mutableListOf<TimelineEvent>()
        val timeline = RecordingTimelineAdapter(timelineEvents)

        val vm = registerVm(
            S22SharedAssetsViewModel(
                repository = repo,
                authRepository = null,
                accessRepository = null,
                accessChecker = FakeAccessChecker(),
                documentRepository = docRepo,
                timelineAdapter = timeline,
                backendPushDispatcher = null,
                savedStateHandle = SavedStateHandle(mapOf("householdId" to FakeAccessChecker.DEFAULT_HOUSEHOLD_ID)),
            ),
        )
        val job1 = launch { vm.uiState.collect {} }

        val initialState = vm.uiState.first { it.assets.isNotEmpty() }
        assertEquals("asset-01", initialState.selectedAsset?.assetId)

        // 1. Check-in with ConditionReport photo
        val checkInBytes = "jpeg-checkin-bytes-bp01".toByteArray()
        vm.onConditionNoteChanged("Máy sạch, pin 95%")
        vm.attachPendingConditionPhoto(checkInBytes, "image/jpeg")
        vm.checkInByQr(qrCode = "GLUECK-ASSET-BP01", borrowerName = "Chị Lan")

        val afterCheckIn = vm.uiState.first { it.selectedAsset?.status == CareAssetStatus.IN_USE }
        val checkInReport = afterCheckIn.selectedAsset!!.conditionReports.last()
        assertEquals(ConditionReportPhase.CHECK_IN, checkInReport.phase)
        assertNotNull(checkInReport.photoDocumentId)
        assertNotNull(afterCheckIn.selectedAsset!!.activeCustodyRecordId)
        assertNull(afterCheckIn.pendingPhotoBytes)

        // 2. Return with ConditionReport photo
        val returnBytes = "jpeg-return-bytes-bp01".toByteArray()
        vm.onConditionNoteChanged("Đã lau cồn, hoạt động tốt")
        vm.attachPendingConditionPhoto(returnBytes, "image/png")
        vm.returnByQr(qrCode = "GLUECK-ASSET-BP01", needsCheck = false, outOfService = false)

        val afterReturn = vm.uiState.first { it.selectedAsset?.status == CareAssetStatus.AVAILABLE }
        val reports = afterReturn.selectedAsset!!.conditionReports
        assertEquals(2, reports.size)
        assertEquals(ConditionReportPhase.RETURN, reports[1].phase)
        assertNotNull(reports[1].photoDocumentId)
        assertEquals(2, docRepo.storedDocs.size)
        assertTrue(docRepo.storedDocs.values.all {
            it.scope == CareScope.SHARED_ASSETS &&
                it.type == DocumentType.ASSET_CONDITION_PHOTO &&
                it.targetId == FakeAccessChecker.DEFAULT_HOUSEHOLD_ID
        })
        assertEquals(2, timelineEvents.size)
        assertTrue(timelineEvents.all {
            it.source.sourceType == SourceType.ASSET_HANDOVER &&
                it.scope == CareScope.SHARED_ASSETS
        })
        job1.cancel()

        // 3. Simulate kill & reopen app: brand-new ViewModel reloads persisted photo via DocumentRepository
        val reopenedVm = registerVm(
            S22SharedAssetsViewModel(
                repository = repo,
                authRepository = null,
                accessRepository = null,
                accessChecker = FakeAccessChecker(),
                documentRepository = docRepo,
                timelineAdapter = timeline,
                backendPushDispatcher = null,
                savedStateHandle = SavedStateHandle(mapOf("householdId" to FakeAccessChecker.DEFAULT_HOUSEHOLD_ID)),
            ),
        )
        val job2 = launch { reopenedVm.uiState.collect {} }
        reopenedVm.uiState.first { it.selectedAsset?.conditionReports?.size == 2 }
        val returnDocId = reports[1].photoDocumentId!!
        reopenedVm.loadConditionPhoto(returnDocId)
        val reloaded = reopenedVm.uiState.first { it.loadedPhotos.containsKey(returnDocId) }
        assertArrayEquals(returnBytes, reloaded.loadedPhotos[returnDocId])
        job2.cancel()
    }

    @Test
    fun `upload failure aborts handover cleanly and preserves staged photo for retry`() = runTest {
        val repo = FakeG4CareRepository()
        val failingDocRepo = InMemoryDocumentRepository(failNextUpload = true)

        val vm = registerVm(
            S22SharedAssetsViewModel(
                repository = repo,
                authRepository = null,
                accessRepository = null,
                accessChecker = FakeAccessChecker(),
                documentRepository = failingDocRepo,
                timelineAdapter = null,
                backendPushDispatcher = null,
                savedStateHandle = SavedStateHandle(mapOf("householdId" to FakeAccessChecker.DEFAULT_HOUSEHOLD_ID)),
            ),
        )
        val job = launch { vm.uiState.collect {} }
        vm.uiState.first { it.assets.isNotEmpty() }

        val draftBytes = "retry-photo".toByteArray()
        vm.attachPendingConditionPhoto(draftBytes, "image/jpeg")
        vm.checkInByQr(qrCode = "GLUECK-ASSET-BP01", borrowerName = "Chị Lan")

        val state = vm.uiState.first { it.feedback?.isError == true }
        assertEquals(CareAssetStatus.AVAILABLE, state.selectedAsset?.status)
        assertArrayEquals(draftBytes, state.pendingPhotoBytes)
        job.cancel()
    }

    @Test
    fun `VIEW_ONLY actor has canWrite false and cannot attach photo or mutate assets`() = runTest {
        val repo = FakeG4CareRepository()
        val readOnlyChecker = object : AccessChecker {
            override suspend fun checkAccess(
                actorId: String,
                profileId: String,
                scope: CareScope,
                action: CareAction,
                engagementId: String?,
                serverNowEpochMillis: Long?,
            ): Result<AccessDecision> = if (action == CareAction.READ) {
                Result.success(AccessDecision("g-ro", actorId, profileId, CareRole.VIEW_ONLY, scope, action, 1L, 1L, true))
            } else {
                Result.failure(ContractError.Forbidden("Read-only"))
            }

            override suspend fun listVisibleProfiles(actorId: String, requiredScope: CareScope?, serverNowEpochMillis: Long?) =
                Result.success(emptyList<ProfileGrant>())

            override suspend fun canCall(callerAccountId: String, calleeAccountId: String, context: CallContextRef?, serverNowEpochMillis: Long?) =
                Result.failure<CallDecision>(ContractError.Forbidden())

            override suspend fun canReceiveCall(callerAccountId: String, calleeAccountId: String, context: CallContextRef?, serverNowEpochMillis: Long?) =
                Result.failure<CallDecision>(ContractError.Forbidden())

            override fun observeAccessChanged(actorId: String): Flow<AccessChangedEvent> = emptyFlow()
        }

        val vm = registerVm(
            S22SharedAssetsViewModel(
                repository = repo,
                authRepository = null,
                accessRepository = null,
                accessChecker = readOnlyChecker,
                documentRepository = InMemoryDocumentRepository(),
                timelineAdapter = null,
                backendPushDispatcher = null,
                savedStateHandle = SavedStateHandle(mapOf("householdId" to FakeAccessChecker.DEFAULT_HOUSEHOLD_ID)),
            ),
        )
        val job = launch { vm.uiState.collect {} }

        val state = vm.uiState.first { !it.canWrite }
        assertFalse(state.canWrite)
        vm.attachPendingConditionPhoto(byteArrayOf(1, 2, 3), "image/jpeg")
        assertNull(vm.uiState.value.pendingPhotoBytes)
        vm.checkInByQr("GLUECK-ASSET-BP01", "Viewer")
        assertEquals(CareAssetStatus.AVAILABLE, repo.observeAssets(FakeAccessChecker.DEFAULT_HOUSEHOLD_ID).first().first().status)
        job.cancel()
    }


    @Test
    fun `selectAsset and QR switch clear staged condition photo and note`() = runTest {
        val repo = FakeG4CareRepository()
        val docRepo = InMemoryDocumentRepository()
        val vm = registerVm(
            S22SharedAssetsViewModel(
                repository = repo,
                authRepository = null,
                accessRepository = null,
                accessChecker = FakeAccessChecker(),
                documentRepository = docRepo,
                timelineAdapter = RecordingTimelineAdapter(mutableListOf()),
                backendPushDispatcher = null,
                savedStateHandle = SavedStateHandle(mapOf("householdId" to FakeAccessChecker.DEFAULT_HOUSEHOLD_ID)),
            ),
        )
        val job = launch { vm.uiState.collect {} }
        testScheduler.advanceUntilIdle()

        val assets = vm.uiState.value.assets
        assertTrue(assets.size >= 2)
        val assetA = assets[0]
        val assetB = assets[1]

        vm.selectAsset(assetA.assetId)
        vm.attachPendingConditionPhoto(byteArrayOf(1, 2, 3, 4), "image/jpeg")
        vm.onConditionNoteChanged("Note for A")
        testScheduler.advanceUntilIdle()
        assertTrue(vm.uiState.value.pendingPhotoBytes != null)
        assertEquals("Note for A", vm.uiState.value.conditionNoteInput)

        // Switching chip to B must clear A's staged photo and note
        vm.selectAsset(assetB.assetId)
        testScheduler.advanceUntilIdle()
        assertEquals(assetB.assetId, vm.uiState.value.selectedAsset?.assetId)
        assertTrue(vm.uiState.value.pendingPhotoBytes == null)
        assertEquals("", vm.uiState.value.conditionNoteInput)

        // Switching via QR input to A must also clear B's staged photo and note
        vm.attachPendingConditionPhoto(byteArrayOf(5, 6, 7, 8), "image/jpeg")
        vm.onConditionNoteChanged("Note for B")
        testScheduler.advanceUntilIdle()
        vm.onQrInputChanged(assetA.qrCode)
        testScheduler.advanceUntilIdle()
        assertEquals(assetA.assetId, vm.uiState.value.selectedAsset?.assetId)
        assertTrue(vm.uiState.value.pendingPhotoBytes == null)
        assertEquals("", vm.uiState.value.conditionNoteInput)

        job.cancel()
    }

    @Test
    fun `returnByQr rejects asset not IN_USE before uploading photo and repo returns Conflict`() = runTest {
        val repo = FakeG4CareRepository()
        val docRepo = InMemoryDocumentRepository()
        val vm = registerVm(
            S22SharedAssetsViewModel(
                repository = repo,
                authRepository = null,
                accessRepository = null,
                accessChecker = FakeAccessChecker(),
                documentRepository = docRepo,
                timelineAdapter = RecordingTimelineAdapter(mutableListOf()),
                backendPushDispatcher = null,
                savedStateHandle = SavedStateHandle(mapOf("householdId" to FakeAccessChecker.DEFAULT_HOUSEHOLD_ID)),
            ),
        )
        val job = launch { vm.uiState.collect {} }
        testScheduler.advanceUntilIdle()

        val available = vm.uiState.value.assets.first { it.status == CareAssetStatus.AVAILABLE }
        val initialReportCount = available.conditionReports.size
        vm.selectAsset(available.assetId)
        vm.attachPendingConditionPhoto(byteArrayOf(9, 8, 7, 6), "image/jpeg")
        vm.onConditionNoteChanged("Phantom return")
        testScheduler.advanceUntilIdle()

        vm.returnByQr(qrCode = available.qrCode)
        testScheduler.advanceUntilIdle()

        // Must fail before uploading photo or appending a phantom RETURN report
        assertTrue(docRepo.storedDocs.isEmpty())
        assertTrue(vm.uiState.value.feedback?.isError == true)
        val after = vm.uiState.value.assets.first { it.assetId == available.assetId }
        assertEquals(CareAssetStatus.AVAILABLE, after.status)
        assertEquals(initialReportCount, after.conditionReports.size)

        // Repository layer also enforces IN_USE directly
        val repoResult = repo.returnAssetByQr(
            qrCode = available.qrCode,
            conditionNote = "Direct repo return",
            needsCheck = false,
            outOfService = false,
        )
        assertTrue(repoResult.isFailure)
        assertTrue(repoResult.exceptionOrNull() is ContractError.Conflict)

        job.cancel()
    }


    @Test
    fun `attaching photo without clicking chip clears on switch and scan ignores mismatched asset photo`() = runTest {
        val repo = FakeG4CareRepository()
        val docRepo = InMemoryDocumentRepository()
        val vm = registerVm(
            S22SharedAssetsViewModel(
                repository = repo,
                authRepository = null,
                accessRepository = null,
                accessChecker = FakeAccessChecker(),
                documentRepository = docRepo,
                timelineAdapter = RecordingTimelineAdapter(mutableListOf()),
                backendPushDispatcher = null,
                savedStateHandle = SavedStateHandle(mapOf("householdId" to FakeAccessChecker.DEFAULT_HOUSEHOLD_ID)),
            ),
        )
        val job = launch { vm.uiState.collect {} }
        testScheduler.advanceUntilIdle()

        val assets = vm.uiState.value.assets
        assertTrue(assets.size >= 2)
        val defaultShown = vm.uiState.value.selectedAsset!!
        val other = assets.first { it.assetId != defaultShown.assetId }

        // Case A: never clicked any chip yet -> attach photo/note to default shown asset -> switch to other
        vm.attachPendingConditionPhoto(byteArrayOf(1, 2, 3, 4), "image/jpeg")
        vm.onConditionNoteChanged("note-of-shown")
        testScheduler.advanceUntilIdle()
        vm.selectAsset(other.assetId)
        testScheduler.advanceUntilIdle()
        assertTrue(vm.uiState.value.pendingPhotoBytes == null)
        assertEquals("", vm.uiState.value.conditionNoteInput)

        // Case B: attach photo/note to `other` -> scan `defaultShown` QR via handleScannedOrManualCode
        vm.attachPendingConditionPhoto(byteArrayOf(5, 6, 7, 8), "image/jpeg")
        vm.onConditionNoteChanged("note-of-other")
        testScheduler.advanceUntilIdle()
        vm.handleScannedOrManualCode(defaultShown.qrCode)
        testScheduler.advanceUntilIdle()

        val targetAfter = vm.uiState.value.assets.first { it.assetId == defaultShown.assetId }
        assertTrue(targetAfter.conditionReports.none { it.conditionNote == "note-of-other" })
        assertTrue(docRepo.storedDocs.isEmpty())

        job.cancel()
    }

    @Test
    fun `reportBroken allows AVAILABLE asset while normal return still rejects it`() = runTest {
        val repo = FakeG4CareRepository()
        val docRepo = InMemoryDocumentRepository()
        val vm = registerVm(
            S22SharedAssetsViewModel(
                repository = repo,
                authRepository = null,
                accessRepository = null,
                accessChecker = FakeAccessChecker(),
                documentRepository = docRepo,
                timelineAdapter = RecordingTimelineAdapter(mutableListOf()),
                backendPushDispatcher = null,
                savedStateHandle = SavedStateHandle(mapOf("householdId" to FakeAccessChecker.DEFAULT_HOUSEHOLD_ID)),
            ),
        )
        val job = launch { vm.uiState.collect {} }
        testScheduler.advanceUntilIdle()

        val available = vm.uiState.value.assets.first { it.status == CareAssetStatus.AVAILABLE }
        vm.selectAsset(available.assetId)
        vm.onConditionNoteChanged("Broken screen in storage")
        vm.returnByQr(qrCode = available.qrCode, outOfService = true)
        testScheduler.advanceUntilIdle()

        val after = vm.uiState.value.assets.first { it.assetId == available.assetId }
        assertEquals(CareAssetStatus.OUT_OF_SERVICE, after.status)
        assertTrue(after.conditionReports.any { it.conditionNote == "Broken screen in storage" })

        job.cancel()
    }

    private class InMemoryDocumentRepository(
        private var failNextUpload: Boolean = false,
    ) : DocumentRepository {
        val storedDocs = linkedMapOf<String, MedicalDocument>()
        private val storedBytes = linkedMapOf<String, ByteArray>()

        override suspend fun addDocument(request: NewDocument, content: DocumentContentSource): Result<MedicalDocument> {
            if (failNextUpload) {
                failNextUpload = false
                return Result.failure(ContractError.Network("Simulated Render upload timeout"))
            }
            val bytes = content.open().use { it.readBytes() }
            val sha = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
            val doc = MedicalDocument(
                documentId = request.documentId,
                targetId = request.targetId,
                scope = request.scope,
                type = request.type,
                title = request.title,
                mimeType = request.mimeType,
                sizeBytes = bytes.size.toLong(),
                checksumSha256 = sha,
                status = DocumentStatus.AVAILABLE,
                revision = 1L,
                recordedByAccountId = FakeAccessChecker.ACTOR_OWNER,
                recordedAtEpochMillis = 1_798_500_000_000L,
                engagementId = request.engagementId,
            )
            storedDocs[doc.documentId] = doc
            storedBytes[doc.documentId] = bytes
            return Result.success(doc)
        }

        override suspend fun replaceContent(documentId: String, baseRevision: Long, mimeType: String, content: DocumentContentSource) =
            Result.failure<MedicalDocument>(ContractError.NotFound())

        override suspend fun document(documentId: String) =
            storedDocs[documentId]?.let { Result.success(it) } ?: Result.failure(ContractError.Forbidden())

        override suspend fun documents(query: DocumentQuery) =
            Result.success(storedDocs.values.filter { it.targetId == query.targetId })

        override suspend fun revisions(documentId: String) =
            storedDocs[documentId]?.let { Result.success(listOf(it)) } ?: Result.failure(ContractError.Forbidden())

        override suspend fun openContent(documentId: String, revision: Long?): Result<InputStream> =
            storedBytes[documentId]?.let { Result.success(ByteArrayInputStream(it)) }
                ?: Result.failure(ContractError.Forbidden())

        override suspend fun link(documentId: String, source: SourceRef): Result<MedicalDocument> {
            val existing = storedDocs[documentId] ?: return Result.failure(ContractError.Forbidden())
            val updated = existing.copy(links = existing.links + source)
            storedDocs[documentId] = updated
            return Result.success(updated)
        }

        override suspend fun unlink(documentId: String, source: SourceRef): Result<MedicalDocument> =
            storedDocs[documentId]?.let { Result.success(it) } ?: Result.failure(ContractError.Forbidden())
    }

    private class RecordingTimelineAdapter(
        private val events: MutableList<TimelineEvent>,
    ) : TimelineAdapter {
        override suspend fun publish(event: TimelineEvent): Result<TimelineItem> {
            events += event
            return Result.success(TimelineItem("tl-${events.size}", event, "uid-1", "uid-1"))
        }

        override suspend fun withdraw(withdrawal: TimelineWithdrawal) = Result.success(Unit)
        override suspend fun timeline(query: TimelineQuery) = Result.success(TimelinePage(emptyList(), null))
    }
}
