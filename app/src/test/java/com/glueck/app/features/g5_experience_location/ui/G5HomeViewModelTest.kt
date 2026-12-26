package com.glueck.app.features.g5_experience_location.ui

import com.glueck.app.R
import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.auth.UserSession
import com.glueck.app.core.contracts.AccessChangedEvent
import com.glueck.app.core.contracts.AccessChecker
import com.glueck.app.core.contracts.AccessDecision
import com.glueck.app.core.contracts.CallContextRef
import com.glueck.app.core.contracts.CallDecision
import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.ProfileGrant
import com.glueck.app.core.contracts.SyncAdapter
import com.glueck.app.core.contracts.SyncConflictResolution
import com.glueck.app.core.contracts.SyncOperation
import com.glueck.app.core.contracts.SyncResult
import com.glueck.app.core.navigation.ScreenId
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g5_experience_location.data.FakeSyncEngine
import com.glueck.app.features.g5_experience_location.data.FirestoreEmergencyCardSyncAdapter
import com.glueck.app.features.g5_experience_location.data.InMemorySyncOutboxStore
import com.glueck.app.features.g5_experience_location.model.FamilyHomeRepository
import com.glueck.app.features.g5_experience_location.model.FamilyHomeSnapshot
import com.glueck.app.features.g5_experience_location.model.FamilyQueueItem
import com.glueck.app.features.g5_experience_location.model.HomeProfileOption
import com.glueck.app.features.g5_experience_location.model.QueueCategory
import com.glueck.app.features.g5_experience_location.model.WidgetPreviewData
import com.glueck.app.features.g5_experience_location.ui.home.G5HomeViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class G5HomeViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val accessChanges = MutableSharedFlow<AccessChangedEvent>()
    private val easyModeState = MutableStateFlow(false)

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun syncsResolvedActiveProfileClearsOnSwitchAndSignOutAndReloadsOnAccessChange() = runTest(dispatcher) {
        val setActiveCalls = mutableListOf<Pair<String, String>>()
        val loadedProfiles = mutableListOf<String>()
        val auth = FakeHomeAuthRepository(
            initial = UserSession(
                uid = "uid-1",
                displayName = "Owner",
                email = "owner@glueck.local",
                isSignedIn = true,
                activeProfileId = null,
                defaultRole = CareRole.OWNER,
            ),
            onSetActiveProfileFor = { uid, profileId -> setActiveCalls += uid to profileId },
        )
        val homeRepo = object : FamilyHomeRepository {
            override suspend fun loadHomeSnapshot(
                actorId: String,
                profileId: String,
                pendingSyncCount: Int,
                conflictCount: Int,
            ): Result<FamilyHomeSnapshot> {
                loadedProfiles += profileId
                val resolvedId = if (profileId == "profile-self-001") "profile-real-1" else profileId
                val resolvedName = if (resolvedId == "profile-real-1") "Ông An" else "Bé Bông"
                return Result.success(
                    FamilyHomeSnapshot(
                        profileId = resolvedId,
                        profileName = resolvedName,
                        queue = listOf(
                            FamilyQueueItem(
                                id = "q-$resolvedId",
                                title = "Nhắc $resolvedName",
                                subtitle = "Chi tiết",
                                category = QueueCategory.MEDICATION,
                                urgent = false,
                                targetScreen = ScreenId.S04,
                            ),
                        ),
                        widget = WidgetPreviewData(resolvedName, "Metformin", "08:00", pendingSyncCount, conflictCount, 0),
                        availableProfiles = listOf(
                            HomeProfileOption("profile-real-1", "Ông An"),
                            HomeProfileOption("profile-real-2", "Bé Bông"),
                        ),
                    ),
                )
            }
        }
        val vm = G5HomeViewModel(
            auth = auth,
            overrideEasyMode = easyModeState,
            onSetEasyMode = { easyModeState.value = it },
            syncEngine = FakeSyncEngine(store = InMemorySyncOutboxStore()),
            repository = homeRepo,
            accessChecker = FakeHomeAccessChecker(accessChanges),
        )

        // 1. Initial fallback profile resolved to profile-real-1 and synced back to T01 AuthRepository
        assertEquals(listOf("uid-1" to "profile-real-1"), setActiveCalls)
        assertEquals("profile-real-1", auth.currentSession.value.activeProfileId)
        assertEquals("Ông An", (vm.state.value as UiState.Success).data.profileName)

        // 2. Switching profile updates T01 activeProfileId and loads new profile queue
        vm.selectProfile("profile-real-2")
        assertEquals("profile-real-2", auth.currentSession.value.activeProfileId)
        assertEquals("Bé Bông", (vm.state.value as UiState.Success).data.profileName)

        // 3. C02 AccessChangedEvent triggers immediate reload
        val countBefore = loadedProfiles.size
        accessChanges.emit(
            AccessChangedEvent(
                eventId = "evt-1",
                actorId = "uid-1",
                profileId = "profile-real-2",
                grantId = "grant-1",
                reason = com.glueck.app.core.contracts.AccessChangeReason.FULL_GRANT_REVOKED,
                occurredAtEpochMillis = 100L,
                revision = 2L,
            ),
        )
        assertTrue(loadedProfiles.size > countBefore)

        // 4. Sign out clears state, conflicts, and conflict dialog
        auth.signOut()
        assertEquals(UiState.Error(R.string.g5_error_signed_out), vm.state.value)
        assertTrue(vm.conflicts.value.isEmpty())
        assertFalse(vm.showConflictDialog.value)
    }

    @Test
    fun resolveConflictWithEmergencyCardAdapterHandlesAcceptAndServerKeep() = runTest(dispatcher) {
        val auth = FakeHomeAuthRepository(
            initial = UserSession(
                uid = "uid-sync",
                displayName = "Sync User",
                email = "sync@glueck.local",
                isSignedIn = true,
                activeProfileId = "profile-1",
                defaultRole = CareRole.OWNER,
            ),
        )
        var pushCount = 0
        val adapter = object : SyncAdapter {
            override val entityType: String = FirestoreEmergencyCardSyncAdapter.ENTITY_TYPE
            override suspend fun push(operation: SyncOperation): SyncResult {
                pushCount++
                return if (operation.baseRevision == 0L) {
                    SyncResult.Conflict(
                        base = "old",
                        local = operation.payloadJson,
                        server = "server-v2",
                        serverRevision = 2L,
                    )
                } else {
                    SyncResult.Accepted(newRevision = operation.baseRevision + 1L)
                }
            }
        }
        val engine = FakeSyncEngine(
            store = InMemorySyncOutboxStore(),
            adapters = mapOf(adapter.entityType to adapter),
        )
        val homeRepo = object : FamilyHomeRepository {
            override suspend fun loadHomeSnapshot(
                actorId: String,
                profileId: String,
                pendingSyncCount: Int,
                conflictCount: Int,
            ) = Result.success(
                FamilyHomeSnapshot(
                    profileId = profileId,
                    profileName = "Sync User",
                    queue = emptyList(),
                    widget = WidgetPreviewData("Sync User", null, null, pendingSyncCount, conflictCount, 0),
                ),
            )
        }
        val vm = G5HomeViewModel(
            auth = auth,
            overrideEasyMode = easyModeState,
            onSetEasyMode = { easyModeState.value = it },
            syncEngine = engine,
            repository = homeRepo,
            accessChecker = FakeHomeAccessChecker(accessChanges),
        )

        vm.simulateSyncConflict()
        assertEquals(1, pushCount)
        assertEquals(1, vm.conflicts.value.size)
        assertEquals(G5HomeViewModel.SYNC_CONFLICT_ENTITY_ID, vm.conflicts.value.first().entityId)
        assertTrue(vm.showConflictDialog.value)

        val opId = vm.conflicts.value.first().operationId
        vm.resolveConflict(opId, SyncConflictResolution.KEEP_LOCAL)
        assertEquals(2, pushCount)
        assertTrue(vm.conflicts.value.isEmpty())
        assertFalse(vm.showConflictDialog.value)
        assertEquals(R.string.g5_s13_conflict_resolved, vm.message.value)
    }

    @Test
    fun resolveConflictKeepsDialogOpenOnReConflictAndReportsRetryableWhenOffline() = runTest(dispatcher) {
        val auth = FakeHomeAuthRepository(
            initial = UserSession(
                uid = "uid-sync-2",
                displayName = "Sync User",
                email = "sync2@glueck.local",
                isSignedIn = true,
                activeProfileId = "profile-1",
                defaultRole = CareRole.OWNER,
            ),
        )
        var mode = "CONFLICT"
        val adapter = object : SyncAdapter {
            override val entityType: String = FirestoreEmergencyCardSyncAdapter.ENTITY_TYPE
            override suspend fun push(operation: SyncOperation): SyncResult = when (mode) {
                "RETRY" -> SyncResult.Retryable("offline")
                else -> SyncResult.Conflict("base", operation.payloadJson, "server-v3", 3L)
            }
        }
        val engine = FakeSyncEngine(
            store = InMemorySyncOutboxStore(),
            adapters = mapOf(adapter.entityType to adapter),
        )
        val homeRepo = object : FamilyHomeRepository {
            override suspend fun loadHomeSnapshot(
                actorId: String,
                profileId: String,
                pendingSyncCount: Int,
                conflictCount: Int,
            ) = Result.success(
                FamilyHomeSnapshot(
                    profileId = profileId,
                    profileName = "Sync User",
                    queue = emptyList(),
                    widget = WidgetPreviewData("Sync User", null, null, pendingSyncCount, conflictCount, 0),
                ),
            )
        }
        val vm = G5HomeViewModel(
            auth = auth,
            overrideEasyMode = easyModeState,
            onSetEasyMode = { easyModeState.value = it },
            syncEngine = engine,
            repository = homeRepo,
            accessChecker = FakeHomeAccessChecker(accessChanges),
        )

        vm.simulateSyncConflict()
        val opId = vm.conflicts.value.first().operationId

        // Re-conflict keeps dialog open
        vm.resolveConflict(opId, SyncConflictResolution.KEEP_LOCAL)
        assertTrue(vm.showConflictDialog.value)
        assertEquals(R.string.g5_s13_conflict_still_open, vm.message.value)

        // Retryable closes dialog and reports queued retry
        mode = "RETRY"
        vm.resolveConflict(opId, SyncConflictResolution.KEEP_LOCAL)
        assertFalse(vm.showConflictDialog.value)
        assertEquals(R.string.g5_s13_conflict_queued_retry, vm.message.value)

        // New conflict resolved with KEEP_SERVER succeeds without re-pushing
        mode = "CONFLICT"
        vm.simulateSyncConflict()
        val opId2 = vm.conflicts.value.first().operationId
        vm.resolveConflict(opId2, SyncConflictResolution.KEEP_SERVER)
        assertFalse(vm.showConflictDialog.value)
        assertEquals(R.string.g5_s13_conflict_resolved, vm.message.value)
    }

    @Test
    fun syncNowFlushesPendingOpsWithoutInjectingSyntheticPayloads() = runTest(dispatcher) {
        val auth = FakeHomeAuthRepository(
            initial = UserSession(
                uid = "uid-sync-3",
                displayName = "Sync User",
                email = "sync3@glueck.local",
                isSignedIn = true,
                activeProfileId = "profile-1",
                defaultRole = CareRole.OWNER,
            ),
        )
        val store = InMemorySyncOutboxStore()
        var returnConflict = false
        val adapter = object : SyncAdapter {
            override val entityType: String = FirestoreEmergencyCardSyncAdapter.ENTITY_TYPE
            override suspend fun push(operation: SyncOperation): SyncResult =
                if (returnConflict) {
                    SyncResult.Conflict("base", operation.payloadJson, "server-v2", 2L)
                } else {
                    SyncResult.Accepted(1L)
                }
        }
        val engine = FakeSyncEngine(
            store = store,
            adapters = mapOf(adapter.entityType to adapter),
        )
        val homeRepo = object : FamilyHomeRepository {
            override suspend fun loadHomeSnapshot(
                actorId: String,
                profileId: String,
                pendingSyncCount: Int,
                conflictCount: Int,
            ) = Result.success(
                FamilyHomeSnapshot(
                    profileId = profileId,
                    profileName = "Sync User",
                    queue = emptyList(),
                    widget = WidgetPreviewData("Sync User", null, null, pendingSyncCount, conflictCount, 0),
                ),
            )
        }
        val vm = G5HomeViewModel(
            auth = auth,
            overrideEasyMode = easyModeState,
            onSetEasyMode = { easyModeState.value = it },
            syncEngine = engine,
            repository = homeRepo,
            accessChecker = FakeHomeAccessChecker(accessChanges),
        )

        // Clean queue: reports synced and enqueues zero synthetic operations
        vm.syncNow()
        assertFalse(vm.showConflictDialog.value)
        assertEquals(R.string.g5_s13_sync_card_synced, vm.message.value)
        assertTrue(store.observeByAccount("uid-sync-3").first().isEmpty())
        assertTrue(vm.conflicts.value.isEmpty())

        // Enqueue a real pending op that hits a server conflict -> syncNow opens conflict dialog
        returnConflict = true
        engine.enqueue(
            SyncOperation(
                operationId = "real-op-1",
                accountId = "uid-sync-3",
                profileId = "profile-1",
                entityType = FirestoreEmergencyCardSyncAdapter.ENTITY_TYPE,
                entityId = "real-entity-1",
                baseRevision = 1L,
                payloadJson = "real-payload",
                createdAtEpochMs = 1_000L,
            ),
        ).getOrThrow()

        vm.syncNow()
        assertTrue(vm.showConflictDialog.value)
        assertEquals(1, vm.conflicts.value.size)
        assertEquals("real-entity-1", vm.conflicts.value.first().entityId)
    }

    private class FakeHomeAuthRepository(
        initial: UserSession,
        private val onSetActiveProfileFor: (String, String) -> Unit = { _, _ -> },
    ) : AuthRepository {
        private val _session = MutableStateFlow(initial)
        override val currentSession: StateFlow<UserSession> = _session

        override suspend fun signInDemo(role: CareRole): Result<UserSession> = Result.success(_session.value)

        override suspend fun setActiveProfileFor(uid: String, profileId: String): Result<Unit> {
            onSetActiveProfileFor(uid, profileId)
            _session.value = _session.value.copy(activeProfileId = profileId)
            return Result.success(Unit)
        }

        override suspend fun setActiveProfile(profileId: String): Result<Unit> =
            setActiveProfileFor(_session.value.uid, profileId)

        override suspend fun signOut(): Result<Unit> {
            _session.value = UserSession(
                uid = "",
                displayName = "",
                email = "",
                isSignedIn = false,
            )
            return Result.success(Unit)
        }
    }

    private class FakeHomeAccessChecker(
        private val changes: Flow<AccessChangedEvent>,
    ) : AccessChecker {
        override suspend fun checkAccess(
            actorId: String,
            profileId: String,
            scope: CareScope,
            action: CareAction,
            engagementId: String?,
            serverNowEpochMillis: Long?,
        ): Result<AccessDecision> = Result.success(
            AccessDecision("g1", actorId, profileId, CareRole.OWNER, scope, action, 1L, 1L),
        )

        override suspend fun listVisibleProfiles(
            actorId: String,
            requiredScope: CareScope?,
            serverNowEpochMillis: Long?,
        ): Result<List<ProfileGrant>> = Result.success(emptyList())

        override suspend fun canCall(
            callerAccountId: String,
            calleeAccountId: String,
            context: CallContextRef?,
            serverNowEpochMillis: Long?,
        ): Result<CallDecision> = Result.failure(ContractError.Forbidden())

        override suspend fun canReceiveCall(
            callerAccountId: String,
            calleeAccountId: String,
            context: CallContextRef?,
            serverNowEpochMillis: Long?,
        ): Result<CallDecision> = Result.failure(ContractError.Forbidden())

        override fun observeAccessChanged(actorId: String): Flow<AccessChangedEvent> = changes
    }
}
