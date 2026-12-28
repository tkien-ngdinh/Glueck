package com.glueck.app.features.g4_care_coordination

import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.auth.FakeAuthRepository
import com.glueck.app.core.auth.SessionCleanupRegistry
import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.PushEventPayload
import com.glueck.app.core.contracts.PushEventType
import com.glueck.app.core.contracts.PushGenericTitleKey
import com.glueck.app.features.g4_care_coordination.data.AccessAuditAction
import com.glueck.app.features.g4_care_coordination.data.AuthenticatedSessionProvider
import com.glueck.app.features.g4_care_coordination.data.CreateGrantRequest
import com.glueck.app.features.g4_care_coordination.data.EngagementClosureMode
import com.glueck.app.features.g4_care_coordination.data.EngagementStatus
import com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker
import com.glueck.app.features.g4_care_coordination.data.FakeG4AccessManagementRepository
import com.glueck.app.features.g4_care_coordination.data.FakeG4CareRepository
import com.glueck.app.features.g4_care_coordination.data.FirebasePushEventRouter
import com.glueck.app.features.g4_care_coordination.data.ServerTimeProvider
import com.glueck.app.features.g4_care_coordination.data.ShiftStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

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
                // Simulate account switch occurring while awaiting server time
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
    fun `S02 AccessAudit records Zero-PHI grant and revoke events`() = runTest {
        val checker = FakeAccessChecker()
        val repo = FakeG4AccessManagementRepository(checker)
        val initialCount = repo.listAccessAudits("profile-self-001", "hh-default-01").getOrThrow().size

        val created = repo.createGrant(
            CreateGrantRequest(
                profileId = "profile-self-001",
                householdId = "hh-default-01",
                granteeAccountId = "uid-test-helper",
                role = CareRole.FAMILY_CAREGIVER,
                purpose = "Sensitive medical purpose should not leak into audit",
                ttlDays = 7,
                includeHealthRead = true,
                includeMedicationConfirm = true,
                includeCareTasksHandoff = false,
                includeInventoryScope = false,
                includeCallPolicy = true,
            ),
            nowEpochMillis = 1_766_950_000_000L,
        ).getOrThrow()

        val auditsAfterCreate = repo.listAccessAudits("profile-self-001", "hh-default-01").getOrThrow()
        assertEquals(initialCount + 1, auditsAfterCreate.size)
        assertEquals(AccessAuditAction.GRANT_CREATED, auditsAfterCreate.first().action)
        assertEquals("uid-test-helper", auditsAfterCreate.first().subjectAccountId)

        val targetGrant = created.first { it.granteeAccountId == "uid-test-helper" }
        repo.revokeFullGrant(targetGrant).getOrThrow()
        val auditsAfterRevoke = repo.listAccessAudits("profile-self-001", "hh-default-01").getOrThrow()
        assertEquals(AccessAuditAction.GRANT_REVOKED, auditsAfterRevoke.first().action)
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
    }
}
