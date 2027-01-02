package com.glueck.app.features.g4_care_coordination

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.contracts.AccessChangeReason
import com.glueck.app.core.contracts.AccessChangedEvent
import com.glueck.app.core.contracts.AccessChecker
import com.glueck.app.core.contracts.AccessDecision
import com.glueck.app.core.contracts.CallContextRef
import com.glueck.app.core.contracts.CallDecision
import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ProfileGrant
import com.glueck.app.features.g4_care_coordination.data.CareAssetStatus
import com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker
import com.glueck.app.features.g4_care_coordination.data.FakeG4AccessManagementRepository
import com.glueck.app.features.g4_care_coordination.data.FakeG4CareRepository
import com.glueck.app.features.g4_care_coordination.data.ReplacementStatus
import com.glueck.app.features.g4_care_coordination.ui.S09CareTasksHandoffViewModel
import com.glueck.app.features.g4_care_coordination.ui.S22SharedAssetsViewModel
import com.glueck.app.features.g4_care_coordination.ui.S23ShiftReplacementViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

/**
 * QA-03 End-to-End 5-Role RBAC Matrix Test Suite (#132).
 *
 * Verifies OWNER, CARE_RECIPIENT, FAMILY_CAREGIVER, EXTERNAL_HELPER, VIEW_ONLY,
 * INVENTORY_MANAGER, and UNAUTHENTICATED across FakeAccessChecker and the three
 * Issue #132 G4 ViewModels (S09, S22, S23).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class Qa03RbacMatrixTest {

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

    private fun <T : ViewModel> registerVm(vm: T, clazz: Class<T>): T =
        ViewModelProvider(
            viewModelStore,
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <V : ViewModel> create(modelClass: Class<V>): V = vm as V
            },
        )["qa03-${vmCounter.incrementAndGet()}", clazz]

    /**
     * Wraps [delegate] while forcing every `checkAccess` call to evaluate as [pinnedActorId],
     * allowing ViewModels to be tested under all 5 CareRoles without mocking AuthRepository.
     */
    private fun pinnedActorChecker(
        delegate: AccessChecker,
        pinnedActorId: String,
        pinnedEngagementId: String? = null,
    ): AccessChecker = object : AccessChecker {
        override suspend fun checkAccess(
            actorId: String,
            profileId: String,
            scope: CareScope,
            action: CareAction,
            engagementId: String?,
            serverNowEpochMillis: Long?,
        ): Result<AccessDecision> = delegate.checkAccess(
            actorId = pinnedActorId,
            profileId = profileId,
            scope = scope,
            action = action,
            engagementId = pinnedEngagementId ?: engagementId,
            serverNowEpochMillis = serverNowEpochMillis,
        )

        override suspend fun listVisibleProfiles(
            actorId: String,
            requiredScope: CareScope?,
            serverNowEpochMillis: Long?,
        ): Result<List<ProfileGrant>> = delegate.listVisibleProfiles(pinnedActorId, requiredScope, serverNowEpochMillis)

        override suspend fun canCall(
            callerAccountId: String,
            calleeAccountId: String,
            context: CallContextRef?,
            serverNowEpochMillis: Long?,
        ): Result<CallDecision> = delegate.canCall(pinnedActorId, calleeAccountId, context, serverNowEpochMillis)

        override suspend fun canReceiveCall(
            callerAccountId: String,
            calleeAccountId: String,
            context: CallContextRef?,
            serverNowEpochMillis: Long?,
        ): Result<CallDecision> = delegate.canReceiveCall(callerAccountId, pinnedActorId, context, serverNowEpochMillis)

        override fun observeAccessChanged(actorId: String): Flow<AccessChangedEvent> =
            delegate.observeAccessChanged(pinnedActorId)
    }

    @Test
    fun `5-role RBAC matrix on AccessChecker enforces exact scope, action, call and isolation boundaries`() = runTest {
        val checker = FakeAccessChecker()
        val profile = FakeAccessChecker.DEFAULT_PROFILE_ID
        val household = FakeAccessChecker.DEFAULT_HOUSEHOLD_ID
        val eng = FakeAccessChecker.DEFAULT_ENGAGEMENT_ID

        // 1. OWNER: full medical + management + household shared assets
        assertTrue(checker.checkAccess(FakeAccessChecker.ACTOR_OWNER, profile, CareScope.ACCESS_MANAGEMENT, CareAction.MANAGE_GRANT).isSuccess)
        assertTrue(checker.checkAccess(FakeAccessChecker.ACTOR_OWNER, profile, CareScope.CARE_TASKS_HANDOFF, CareAction.WRITE).isSuccess)
        assertTrue(checker.checkAccess(FakeAccessChecker.ACTOR_OWNER, profile, CareScope.SUPPORT_SHIFTS, CareAction.WRITE).isSuccess)
        assertTrue(checker.checkAccess(FakeAccessChecker.ACTOR_OWNER, household, CareScope.SHARED_ASSETS, CareAction.WRITE).isSuccess)

        // 2. CARE_RECIPIENT: can read/write C09 & confirm medication, cannot manage grants or touch household assets
        assertTrue(checker.checkAccess(FakeAccessChecker.ACTOR_CARE_RECIPIENT, profile, CareScope.CARE_TASKS_HANDOFF, CareAction.WRITE).isSuccess)
        assertTrue(checker.checkAccess(FakeAccessChecker.ACTOR_CARE_RECIPIENT, profile, CareScope.MEDICATION, CareAction.CONFIRM_INTAKE).isSuccess)
        assertTrue(checker.checkAccess(FakeAccessChecker.ACTOR_CARE_RECIPIENT, profile, CareScope.ACCESS_MANAGEMENT, CareAction.MANAGE_GRANT).isFailure)
        assertTrue(checker.checkAccess(FakeAccessChecker.ACTOR_CARE_RECIPIENT, household, CareScope.SHARED_ASSETS, CareAction.READ).isFailure)

        // 3. FAMILY_CAREGIVER: can write C09 & call owner, cannot manage grants or mutate PROFILE_CORE
        assertTrue(checker.checkAccess(FakeAccessChecker.ACTOR_FAMILY_CAREGIVER, profile, CareScope.CARE_TASKS_HANDOFF, CareAction.WRITE).isSuccess)
        assertTrue(checker.checkAccess(FakeAccessChecker.ACTOR_FAMILY_CAREGIVER, profile, CareScope.PROFILE_CORE, CareAction.READ).isSuccess)
        assertTrue(checker.checkAccess(FakeAccessChecker.ACTOR_FAMILY_CAREGIVER, profile, CareScope.PROFILE_CORE, CareAction.WRITE).isFailure)
        assertTrue(checker.checkAccess(FakeAccessChecker.ACTOR_FAMILY_CAREGIVER, profile, CareScope.ACCESS_MANAGEMENT, CareAction.READ).isFailure)
        assertTrue(checker.canCall(FakeAccessChecker.ACTOR_FAMILY_CAREGIVER, FakeAccessChecker.ACTOR_OWNER, CallContextRef(profileId = profile)).isSuccess)

        // 4. EXTERNAL_HELPER: engagement-scoped & time-bounded; fails without engagementId or after expiry
        assertTrue(checker.checkAccess(FakeAccessChecker.ACTOR_EXTERNAL_HELPER, profile, CareScope.SUPPORT_SHIFTS, CareAction.WRITE, engagementId = eng).isSuccess)
        assertTrue(checker.checkAccess(FakeAccessChecker.ACTOR_EXTERNAL_HELPER, profile, CareScope.CARE_TASKS_HANDOFF, CareAction.WRITE, engagementId = eng).isSuccess)
        assertTrue(checker.checkAccess(FakeAccessChecker.ACTOR_EXTERNAL_HELPER, profile, CareScope.HEALTH_TRACKING, CareAction.READ, engagementId = eng).isFailure)
        assertTrue(checker.checkAccess(FakeAccessChecker.ACTOR_EXTERNAL_HELPER, profile, CareScope.SUPPORT_SHIFTS, CareAction.READ, engagementId = "wrong-eng").isFailure)
        val farFuture = System.currentTimeMillis() + 30L * 86_400_000L
        assertTrue(checker.checkAccess(FakeAccessChecker.ACTOR_EXTERNAL_HELPER, profile, CareScope.SUPPORT_SHIFTS, CareAction.READ, engagementId = eng, serverNowEpochMillis = farFuture).isFailure)

        // 5. VIEW_ONLY: read-only on MEDICATION & EMERGENCY_CARD; zero write & zero call
        assertTrue(checker.checkAccess(FakeAccessChecker.ACTOR_VIEW_ONLY, profile, CareScope.MEDICATION, CareAction.READ).isSuccess)
        assertTrue(checker.checkAccess(FakeAccessChecker.ACTOR_VIEW_ONLY, profile, CareScope.EMERGENCY_CARD, CareAction.READ).isSuccess)
        assertTrue(checker.checkAccess(FakeAccessChecker.ACTOR_VIEW_ONLY, profile, CareScope.MEDICATION, CareAction.CONFIRM_INTAKE).isFailure)
        assertTrue(checker.checkAccess(FakeAccessChecker.ACTOR_VIEW_ONLY, profile, CareScope.CARE_TASKS_HANDOFF, CareAction.WRITE).isFailure)
        assertTrue(checker.checkAccess(FakeAccessChecker.ACTOR_VIEW_ONLY, profile, CareScope.SUPPORT_SHIFTS, CareAction.WRITE).isFailure)
        assertTrue(checker.canCall(FakeAccessChecker.ACTOR_VIEW_ONLY, FakeAccessChecker.ACTOR_OWNER, CallContextRef(profileId = profile)).isFailure)

        // 6. INVENTORY_MANAGER (household-only) & UNAUTHENTICATED: zero access to medical profile
        assertTrue(checker.checkAccess(FakeAccessChecker.ACTOR_INVENTORY_MANAGER, household, CareScope.HOUSEHOLD_INVENTORY, CareAction.WRITE).isSuccess)
        assertTrue(checker.checkAccess(FakeAccessChecker.ACTOR_INVENTORY_MANAGER, profile, CareScope.PROFILE_CORE, CareAction.READ).isFailure)
        assertTrue(checker.checkAccess("", profile, CareScope.PROFILE_CORE, CareAction.READ).isFailure)
    }

    @Test
    fun `S09, S22 and S23 ViewModels enforce canWrite across all 5 CareRoles`() = runTest {
        val checker = FakeAccessChecker()
        val accessRepo = FakeG4AccessManagementRepository(checker)

        // S09: OWNER, CARE_RECIPIENT, FAMILY_CAREGIVER, EXTERNAL_HELPER (scoped) -> canWrite=true; VIEW_ONLY -> canWrite=false
        val s09Expectations = listOf(
            Triple(FakeAccessChecker.ACTOR_OWNER, null, true),
            Triple(FakeAccessChecker.ACTOR_CARE_RECIPIENT, null, true),
            Triple(FakeAccessChecker.ACTOR_FAMILY_CAREGIVER, null, true),
            Triple(FakeAccessChecker.ACTOR_EXTERNAL_HELPER, FakeAccessChecker.DEFAULT_ENGAGEMENT_ID, true),
            Triple(FakeAccessChecker.ACTOR_VIEW_ONLY, null, false),
        )
        for ((actorId, engId, expectedWrite) in s09Expectations) {
            val repo = FakeG4CareRepository()
            val vm = registerVm(
                S09CareTasksHandoffViewModel(
                    repository = repo,
                    authRepository = null,
                    accessRepository = accessRepo,
                    accessChecker = pinnedActorChecker(checker, actorId, engId),
                    medicationSummaryProvider = null,
                    healthTimelineQuery = null,
                    timelineAdapter = null,
                    backendPushDispatcher = null,
                    savedStateHandle = SavedStateHandle(mapOf("profileId" to FakeAccessChecker.DEFAULT_PROFILE_ID)),
                ),
                S09CareTasksHandoffViewModel::class.java,
            )
            val job = launch { vm.uiState.collect {} }
            val state = vm.uiState.first { it.canWrite == expectedWrite }
            assertEquals("S09 canWrite mismatch for $actorId", expectedWrite, state.canWrite)
            if (!expectedWrite) {
                val beforeCount = repo.observeTasks(FakeAccessChecker.DEFAULT_PROFILE_ID).first().size
                vm.onNewTaskTitleChanged("Blocked task")
                vm.createTask()
                assertEquals(beforeCount, repo.observeTasks(FakeAccessChecker.DEFAULT_PROFILE_ID).first().size)
            }
            job.cancel()
        }

        // S22: all 5 CareRoles — only household OWNER has SHARED_ASSETS:WRITE; profile-only roles are isolated (canWrite=false)
        for ((actorId, expectedWrite) in listOf(
            FakeAccessChecker.ACTOR_OWNER to true,
            FakeAccessChecker.ACTOR_CARE_RECIPIENT to false,
            FakeAccessChecker.ACTOR_FAMILY_CAREGIVER to false,
            FakeAccessChecker.ACTOR_EXTERNAL_HELPER to false,
            FakeAccessChecker.ACTOR_VIEW_ONLY to false,
        )) {
            val repo = FakeG4CareRepository()
            val vm = registerVm(
                S22SharedAssetsViewModel(
                    repository = repo,
                    authRepository = null,
                    accessRepository = null,
                    accessChecker = pinnedActorChecker(checker, actorId),
                    documentRepository = null,
                    timelineAdapter = null,
                    backendPushDispatcher = null,
                    savedStateHandle = SavedStateHandle(mapOf("householdId" to FakeAccessChecker.DEFAULT_HOUSEHOLD_ID)),
                ),
                S22SharedAssetsViewModel::class.java,
            )
            val job = launch { vm.uiState.collect {} }
            val state = vm.uiState.first { it.canWrite == expectedWrite }
            assertEquals("S22 canWrite mismatch for $actorId", expectedWrite, state.canWrite)
            if (!expectedWrite) {
                vm.checkInByQr("GLUECK-ASSET-BP01", "Viewer")
                assertEquals(CareAssetStatus.AVAILABLE, repo.observeAssets(FakeAccessChecker.DEFAULT_HOUSEHOLD_ID).first().first().status)
            }
            job.cancel()
        }

        // S23: all 5 CareRoles — OWNER & scoped EXTERNAL_HELPER have SUPPORT_SHIFTS:WRITE; others denied
        for ((actorId, engId, expectedWrite) in listOf(
            Triple(FakeAccessChecker.ACTOR_OWNER, null, true),
            Triple(FakeAccessChecker.ACTOR_CARE_RECIPIENT, null, false),
            Triple(FakeAccessChecker.ACTOR_FAMILY_CAREGIVER, null, false),
            Triple(FakeAccessChecker.ACTOR_EXTERNAL_HELPER, FakeAccessChecker.DEFAULT_ENGAGEMENT_ID, true),
            Triple(FakeAccessChecker.ACTOR_VIEW_ONLY, null, false),
        )) {
            val repo = FakeG4CareRepository()
            val vm = registerVm(
                S23ShiftReplacementViewModel(
                    repository = repo,
                    authRepository = null,
                    accessRepository = null,
                    accessChecker = pinnedActorChecker(checker, actorId, engId),
                    profileRepository = null,
                    timelineAdapter = null,
                    closureBackendClient = null,
                    backendPushDispatcher = null,
                    savedStateHandle = SavedStateHandle(mapOf("requestId" to "shift-req-01")),
                ),
                S23ShiftReplacementViewModel::class.java,
            )
            val job = launch { vm.uiState.collect {} }
            val state = vm.uiState.first { it.canWrite == expectedWrite && it.replacement != null }
            assertEquals("S23 canWrite mismatch for $actorId", expectedWrite, state.canWrite)
            if (!expectedWrite) {
                assertFalse(state.canSubmitReplacementOffer)
                vm.sendReplacementOfferForSelected()
                assertEquals(ReplacementStatus.OPEN, repo.observeReplacement("shift-req-01").first()?.status)
            }
            job.cancel()
        }
    }

    @Test
    fun `closing engagement immediately revokes EXTERNAL_HELPER grants and call policy and emits event`() = runTest {
        val checker = FakeAccessChecker()
        val eng = FakeAccessChecker.DEFAULT_ENGAGEMENT_ID
        val profile = FakeAccessChecker.DEFAULT_PROFILE_ID
        val events = mutableListOf<AccessChangedEvent>()
        val collectJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            checker.observeAccessChanged(FakeAccessChecker.ACTOR_EXTERNAL_HELPER).collect { events += it }
        }
        runCurrent()

        assertTrue(checker.checkAccess(FakeAccessChecker.ACTOR_EXTERNAL_HELPER, profile, CareScope.SUPPORT_SHIFTS, CareAction.WRITE, eng).isSuccess)
        assertTrue(checker.canCall(FakeAccessChecker.ACTOR_EXTERNAL_HELPER, FakeAccessChecker.ACTOR_OWNER, CallContextRef(profileId = profile, engagementId = eng)).isSuccess)

        checker.closeEngagement(eng)
        runCurrent()

        assertTrue(checker.checkAccess(FakeAccessChecker.ACTOR_EXTERNAL_HELPER, profile, CareScope.SUPPORT_SHIFTS, CareAction.READ, eng).isFailure)
        assertTrue(checker.canCall(FakeAccessChecker.ACTOR_EXTERNAL_HELPER, FakeAccessChecker.ACTOR_OWNER, CallContextRef(profileId = profile, engagementId = eng)).isFailure)
        assertTrue(events.any { it.reason == AccessChangeReason.ENGAGEMENT_CLOSED && it.callPolicyRevoked })
        collectJob.cancel()
    }
}
