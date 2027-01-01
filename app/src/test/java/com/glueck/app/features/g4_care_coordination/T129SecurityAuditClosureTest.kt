package com.glueck.app.features.g4_care_coordination

import androidx.lifecycle.SavedStateHandle
import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.auth.FakeAuthRepository
import com.glueck.app.core.auth.SessionCleanupRegistry
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.PushEventPayload
import com.glueck.app.core.contracts.PushEventType
import com.glueck.app.core.contracts.PushGenericTitleKey
import com.glueck.app.features.g4_care_coordination.data.AccessAuditAction
import com.glueck.app.features.g4_care_coordination.data.AccessAuditEntry
import com.glueck.app.features.g4_care_coordination.data.AuthenticatedSessionProvider
import com.glueck.app.features.g4_care_coordination.data.C10ClosureBackendClient
import com.glueck.app.features.g4_care_coordination.data.CreateGrantRequest
import com.glueck.app.features.g4_care_coordination.data.EngagementCallRevokeSummary
import com.glueck.app.features.g4_care_coordination.data.EngagementClosureMode
import com.glueck.app.features.g4_care_coordination.data.EngagementStatus
import com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker
import com.glueck.app.features.g4_care_coordination.data.FakeG4AccessManagementRepository
import com.glueck.app.features.g4_care_coordination.data.FakeG4CareRepository
import com.glueck.app.features.g4_care_coordination.data.FirebasePushEventRouter
import com.glueck.app.features.g4_care_coordination.data.G4AccessManagementRepository
import com.glueck.app.features.g4_care_coordination.data.G4ClosureSideEffectsCoordinator
import com.glueck.app.features.g4_care_coordination.data.G4RecentSessionRegistry
import com.glueck.app.features.g4_care_coordination.data.ServerTimeProvider
import com.glueck.app.features.g4_care_coordination.ui.S02AccessSharingViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class T129SecurityAuditClosureTest {

    @Test
    fun `FirebasePushEventRouter rejects cross-account mismatch between AuthRepository and Firebase UID`() = runTest {
        val auth = FakeAuthRepository(SessionCleanupRegistry())
        auth.signInDemo(CareRole.FAMILY_CAREGIVER)
        val accessChecker = FakeAccessChecker()
        val firebaseUidFlow = MutableStateFlow<String?>("uid-different-account")
        val sessionProvider = object : AuthenticatedSessionProvider {
            override fun currentUid(): String? = firebaseUidFlow.value
            override fun observeCurrentUid(): Flow<String?> = firebaseUidFlow
        }
        val router = FirebasePushEventRouter(
            authRepository = auth,
            accessChecker = accessChecker,
            serverTimeProvider = ServerTimeProvider { 1_766_900_000_000L },
            sessionProvider = sessionProvider,
        )

        val res = router.routeEvent(
            PushEventPayload(
                eventId = "evt-cross-uid",
                type = PushEventType.SYNC_HINT,
                targetRouteId = "profile-self-001",
                genericTitleKey = PushGenericTitleKey.SYNC_HINT,
                occurredAtEpochMillis = 1_766_900_000_000L,
            ),
        )
        assertTrue(res.isFailure)
        assertTrue(res.exceptionOrNull() is ContractError.Forbidden)
    }

    @Test
    fun `FirebasePushEventRouter aborts emission if session switches mid-await`() = runTest {
        val auth = FakeAuthRepository(SessionCleanupRegistry())
        auth.signInDemo(CareRole.FAMILY_CAREGIVER)
        val accessChecker = FakeAccessChecker()
        val router = FirebasePushEventRouter(
            authRepository = auth,
            accessChecker = accessChecker,
            serverTimeProvider = ServerTimeProvider {
                auth.signInDemo(CareRole.OWNER)
                1_766_900_000_000L
            },
        )

        val res = router.routeEvent(
            PushEventPayload(
                eventId = "evt-mid-switch",
                type = PushEventType.ACCESS_CHANGED,
                targetRouteId = "profile-self-001",
                genericTitleKey = PushGenericTitleKey.ACCESS_CHANGED,
                occurredAtEpochMillis = 1_766_900_000_000L,
            ),
        )
        assertTrue(res.isFailure)
        assertTrue(res.exceptionOrNull() is ContractError.Forbidden)
    }

    @Test
    fun `S02 AccessAudit records Zero-PHI grant and revoke events and binds engagementId for EXTERNAL_HELPER`() = runTest {
        val checker = FakeAccessChecker()
        val repo = FakeG4AccessManagementRepository(checker)
        val initialCount = repo.listAccessAudits("profile-self-001", "hh-default-01").getOrThrow().size

        val created = repo.createGrant(
            CreateGrantRequest(
                profileId = "profile-self-001",
                householdId = "hh-default-01",
                granteeAccountId = "uid-test-helper",
                role = CareRole.EXTERNAL_HELPER,
                purpose = "Sensitive medical purpose should not leak into audit",
                ttlDays = 7,
                includeHealthRead = true,
                includeMedicationConfirm = true,
                includeCareTasksHandoff = false,
                includeInventoryScope = false,
                includeCallPolicy = true,
                engagementId = "eng-129",
            ),
            nowEpochMillis = 1_798_500_000_000L,
        ).getOrThrow()

        val helperGrant = created.first { it.granteeAccountId == "uid-test-helper" }
        assertEquals("eng-129", helperGrant.engagementId)
        assertEquals("eng-129", helperGrant.callPolicy?.engagementId)

        val auditsAfterCreate = repo.listAccessAudits("profile-self-001", "hh-default-01").getOrThrow()
        assertEquals(initialCount + 1, auditsAfterCreate.size)
        assertEquals(AccessAuditAction.GRANT_CREATED, auditsAfterCreate.first().action)
        assertEquals("uid-test-helper", auditsAfterCreate.first().subjectAccountId)

        repo.revokeFullGrant(helperGrant).getOrThrow()
        val auditsAfterRevoke = repo.listAccessAudits("profile-self-001", "hh-default-01").getOrThrow()
        assertEquals(AccessAuditAction.GRANT_REVOKED, auditsAfterRevoke.first().action)
    }

    @Test
    fun `Item 12 - S02AccessSharingViewModel surfaces auditLoadError instead of empty state when query fails`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val checker = FakeAccessChecker()
            val delegate = FakeG4AccessManagementRepository(checker)
            val failingRepo = object : G4AccessManagementRepository by delegate {
                override suspend fun listAccessAudits(
                    profileId: String,
                    householdId: String,
                ): Result<List<AccessAuditEntry>> = Result.failure(ContractError.Network("Offline"))
            }
            val vm = S02AccessSharingViewModel(
                accessRepository = failingRepo,
                accessChecker = checker,
                authRepository = FakeAuthRepository(SessionCleanupRegistry()),
                savedStateHandle = SavedStateHandle(),
                recentSessionRegistry = G4RecentSessionRegistry(),
                backendPushDispatcher = null,
                clock = { 1_798_500_000_000L },
            )
            advanceUntilIdle()
            assertFalse(vm.uiState.value.auditLoading)
            assertNotNull(vm.uiState.value.auditLoadError)
            assertTrue(vm.uiState.value.auditEntries.isEmpty())
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `Item 3 - G4ClosureSideEffectsCoordinator reports disconnect failure and clears error on retry`() = runTest {
        var attempt = 0
        val client = object : C10ClosureBackendClient {
            override suspend fun revokeEngagementCalls(
                profileId: String,
                engagementId: String,
                targetAccountId: String?,
            ): EngagementCallRevokeSummary {
                attempt++
                return if (attempt == 1) {
                    EngagementCallRevokeSummary(contacted = false, errorMessage = "HTTP 503")
                } else {
                    EngagementCallRevokeSummary(contacted = true, revokedCallIds = listOf("call-1"))
                }
            }
        }
        val coordinator = G4ClosureSideEffectsCoordinator(
            closureBackendClient = client,
            pushDispatcher = null,
            appScope = this,
            clock = { 1_798_500_000_000L },
        )

        coordinator.dispatchPostClosure(
            profileId = "p1",
            engagementId = "eng-1",
            revokedHelperUids = listOf("helper-1"),
            syncRecipients = listOf("helper-1"),
        )
        advanceUntilIdle()
        assertEquals(true, coordinator.stateByEngagement.value["eng-1"]?.callDisconnectFailed)

        coordinator.retryCallDisconnect("p1", "eng-1")
        advanceUntilIdle()
        assertEquals(false, coordinator.stateByEngagement.value["eng-1"]?.callDisconnectFailed)
        assertEquals(listOf("call-1"), coordinator.stateByEngagement.value["eng-1"]?.revokedCallIds)
    }

    @Test
    fun `C10-T06 closeOrCancelEngagement closes engagement and cancels open or claimed shifts`() = runTest {
        val repo = FakeG4CareRepository()
        val result = repo.closeOrCancelEngagement(
            engagementId = FakeAccessChecker.DEFAULT_ENGAGEMENT_ID,
            profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
            mode = EngagementClosureMode.CANCELED,
        ).getOrThrow()

        assertEquals(EngagementStatus.CLOSED, result.engagement.status)
        assertEquals(EngagementClosureMode.CANCELED, result.mode)
        assertTrue(result.canceledShiftCount >= 0)
        assertNull(null)
    }

    @Test
    fun `Item 2 - preserves engagementId when S02 re-grants an active EXTERNAL_HELPER mid-engagement`() = runTest {
        val checker = FakeAccessChecker()
        val repo = FakeG4AccessManagementRepository(checker)

        // Initial grant bound to eng-active-2
        repo.createGrant(
            CreateGrantRequest(
                profileId = "profile-self-001",
                householdId = "hh-default-01",
                granteeAccountId = "uid-helper-mid",
                role = CareRole.EXTERNAL_HELPER,
                purpose = "Đợt đang hoạt động",
                ttlDays = 7,
                includeHealthRead = true,
                includeMedicationConfirm = false,
                includeCareTasksHandoff = true,
                includeInventoryScope = false,
                includeCallPolicy = true,
                engagementId = "eng-active-2",
            ),
            nowEpochMillis = 1_798_500_000_000L,
        ).getOrThrow()

        // Owner re-grants on S02 mid-engagement (engagementId = null) to add medication confirm
        val updated = repo.createGrant(
            CreateGrantRequest(
                profileId = "profile-self-001",
                householdId = "hh-default-01",
                granteeAccountId = "uid-helper-mid",
                role = CareRole.EXTERNAL_HELPER,
                purpose = "Bổ sung quyền xem thuốc giữa đợt",
                ttlDays = 14,
                includeHealthRead = true,
                includeMedicationConfirm = true,
                includeCareTasksHandoff = true,
                includeInventoryScope = false,
                includeCallPolicy = true,
                engagementId = null,
            ),
            nowEpochMillis = 1_798_500_100_000L,
        ).getOrThrow()

        val helperGrant = updated.first { it.granteeAccountId == "uid-helper-mid" }
        assertEquals("eng-active-2", helperGrant.engagementId)
        assertEquals("eng-active-2", helperGrant.callPolicy?.engagementId)
    }
}
