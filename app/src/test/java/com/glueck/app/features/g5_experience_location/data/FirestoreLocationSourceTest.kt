package com.glueck.app.features.g5_experience_location.data

import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.contracts.AccessChangedEvent
import com.glueck.app.core.contracts.AccessChecker
import com.glueck.app.core.contracts.AccessDecision
import com.glueck.app.core.contracts.CallContextRef
import com.glueck.app.core.contracts.CallDecision
import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.CreateLocationShareRequest
import com.glueck.app.core.contracts.LocationPoint
import com.glueck.app.core.contracts.LocationShareMode
import com.glueck.app.core.contracts.LocationShareStatus
import com.glueck.app.core.contracts.LocationShareTtl
import com.glueck.app.core.contracts.ProfileGrant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FirestoreLocationSourceTest {

    private var nowMillis = 1_760_000_000_000L
    private val allowedActors = mutableSetOf("owner-1", "viewer-1", "viewer-2", "viewer-3", "viewer-4")

    private val accessChecker = object : AccessChecker {
        override suspend fun checkAccess(
            actorId: String,
            profileId: String,
            scope: CareScope,
            action: CareAction,
            engagementId: String?,
            serverNowEpochMillis: Long?,
        ): Result<AccessDecision> = if (actorId in allowedActors && scope == CareScope.LOCATION_SHARING) {
            Result.success(
                AccessDecision(
                    grantId = "grant-1",
                    actorId = actorId,
                    profileId = profileId,
                    role = CareRole.OWNER,
                    scope = scope,
                    action = action,
                    evaluatedAtEpochMillis = serverNowEpochMillis ?: nowMillis,
                    grantRevision = 1L,
                    isSimulated = true,
                ),
            )
        } else {
            Result.failure(ContractError.Forbidden("Denied"))
        }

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
        ): Result<CallDecision> = Result.failure(ContractError.Forbidden("Not used"))

        override suspend fun canReceiveCall(
            callerAccountId: String,
            calleeAccountId: String,
            context: CallContextRef?,
            serverNowEpochMillis: Long?,
        ): Result<CallDecision> = Result.failure(ContractError.Forbidden("Not used"))

        override fun observeAccessChanged(actorId: String): Flow<AccessChangedEvent> = emptyFlow()
    }

    private class InMemoryLocationGateway : LocationShareRemoteGateway {
        val store = LinkedHashMap<String, RemoteLocationSession>()

        private fun key(profileId: String, shareId: String) = "$profileId::$shareId"

        override suspend fun findSession(profileId: String, shareId: String): Result<RemoteLocationSession?> =
            Result.success(store[key(profileId, shareId)])

        override suspend fun listSessions(profileId: String): Result<List<RemoteLocationSession>> =
            Result.success(store.values.filter { it.session.profileId == profileId })

        override suspend fun createSession(remote: RemoteLocationSession): Result<Unit> {
            store[key(remote.session.profileId, remote.session.shareId)] = remote
            return Result.success(Unit)
        }

        override suspend fun updatePoint(profileId: String, shareId: String, point: LocationPoint): Result<Unit> {
            val existing = store[key(profileId, shareId)]
                ?: return Result.failure(ContractError.NotFound("Missing"))
            store[key(profileId, shareId)] = existing.copy(
                session = existing.session.copy(
                    latestPoint = point,
                    lastSequence = point.sequence,
                ),
            )
            return Result.success(Unit)
        }

        override suspend fun updateStatus(
            profileId: String,
            shareId: String,
            status: LocationShareStatus,
            clearPoint: Boolean,
        ): Result<Unit> {
            val existing = store[key(profileId, shareId)]
                ?: return Result.failure(ContractError.NotFound("Missing"))
            store[key(profileId, shareId)] = existing.copy(
                session = existing.session.copy(
                    status = status,
                    latestPoint = if (clearPoint) null else existing.session.latestPoint,
                ),
            )
            return Result.success(Unit)
        }

        var viewerUpdateResult: Result<Unit> = Result.success(Unit)

        override suspend fun addViewer(
            profileId: String,
            shareId: String,
            viewerAccountId: String,
        ): Result<Unit> {
            viewerUpdateResult.getOrElse { return Result.failure(it) }
            val existing = store[key(profileId, shareId)]
                ?: return Result.failure(ContractError.NotFound("Missing"))
            val next = existing.viewerAccountIds + viewerAccountId
            store[key(profileId, shareId)] = existing.copy(
                viewerAccountIds = next,
                session = existing.session.copy(viewerCount = next.size),
            )
            return Result.success(Unit)
        }
    }

    @Test
    fun createUpdateExpireAndStopLifecycle() = runTest {
        val gateway = InMemoryLocationGateway()
        val source = FirestoreLocationSource(accessChecker, gateway) { nowMillis }

        val created = source.createSession(
            CreateLocationShareRequest(
                actorId = "owner-1",
                profileId = "profile-1",
                deviceId = "dev-1",
                mode = LocationShareMode.LIVE,
                ttl = LocationShareTtl.MINUTES_15,
                initialPoint = LocationPoint(10.76, 106.66, 10f, nowMillis, sequence = 1L),
                isEmergencySos = true,
            ),
        ).getOrThrow()

        assertTrue(created.isEmergencySos)
        assertEquals(LocationShareStatus.ACTIVE, created.status)
        assertNotNull(created.latestPoint)

        // Out-of-order point (seq 1 <= 1) is ignored
        val ignored = source.updatePoint(
            created.shareId,
            "owner-1",
            LocationPoint(10.80, 106.70, 5f, nowMillis + 1_000L, sequence = 1L),
        ).getOrThrow()
        assertEquals(10.76, ignored.latestPoint!!.latitude, 0.0001)

        // Newer point (seq 2) updates coordinates
        val updated = source.updatePoint(
            created.shareId,
            "owner-1",
            LocationPoint(10.77, 106.67, 6f, nowMillis + 5_000L, sequence = 2L),
        ).getOrThrow()
        assertEquals(10.77, updated.latestPoint!!.latitude, 0.0001)
        assertEquals(2L, updated.lastSequence)

        // Advance past TTL -> getVisibleSessions transitions to EXPIRED and hides point
        nowMillis += 16L * 60_000L
        val visible = source.getVisibleSessions("owner-1", "profile-1").getOrThrow()
        assertEquals(LocationShareStatus.EXPIRED, visible.first().status)
        assertNull(visible.first().latestPoint)
    }

    @Test
    fun rejectsUnauthorizedActorAndEnforcesSingleActiveBroadcastPerDevice() = runTest {
        val gateway = InMemoryLocationGateway()
        val source = FirestoreLocationSource(accessChecker, gateway) { nowMillis }

        val denied = source.createSession(
            CreateLocationShareRequest(
                actorId = "stranger",
                profileId = "profile-1",
                deviceId = "dev-1",
                mode = LocationShareMode.LIVE,
                ttl = LocationShareTtl.MINUTES_30,
            ),
        )
        assertTrue(denied.exceptionOrNull() is ContractError.Forbidden)

        val first = source.createSession(
            CreateLocationShareRequest(
                actorId = "owner-1",
                profileId = "profile-1",
                deviceId = "dev-1",
                mode = LocationShareMode.LIVE,
                ttl = LocationShareTtl.MINUTES_30,
            ),
        )
        assertTrue(first.isSuccess)

        val second = source.createSession(
            CreateLocationShareRequest(
                actorId = "owner-1",
                profileId = "profile-1",
                deviceId = "dev-1",
                mode = LocationShareMode.LIVE,
                ttl = LocationShareTtl.MINUTES_30,
            ),
        )
        assertTrue(second.exceptionOrNull() is ContractError.Busy)
    }

    @Test
    fun stopClearsCoordinatesAndRejectsFurtherUpdates() = runTest {
        val gateway = InMemoryLocationGateway()
        val source = FirestoreLocationSource(accessChecker, gateway) { nowMillis }

        val created = source.createSession(
            CreateLocationShareRequest(
                actorId = "owner-1",
                profileId = "profile-1",
                deviceId = "dev-1",
                mode = LocationShareMode.LIVE,
                ttl = LocationShareTtl.MINUTES_30,
                initialPoint = LocationPoint(10.76, 106.66, 8f, nowMillis, sequence = 1L),
            ),
        ).getOrThrow()

        assertTrue(source.stopSession(created.shareId, "owner-1").isSuccess)

        val list = source.getVisibleSessions("owner-1", "profile-1").getOrThrow()
        assertEquals(LocationShareStatus.STOPPED, list.first().status)
        assertNull(list.first().latestPoint)

        val afterStop = source.updatePoint(
            created.shareId,
            "owner-1",
            LocationPoint(10.78, 106.68, 5f, nowMillis + 2_000L, sequence = 2L),
        )
        assertTrue(afterStop.exceptionOrNull() is ContractError.Forbidden)
    }

    @Test
    fun viewerRegistrationOnlyIncrementsCountWhenGatewaySucceeds() = runTest {
        val gateway = InMemoryLocationGateway()
        val source = FirestoreLocationSource(accessChecker, gateway) { nowMillis }

        source.createSession(
            CreateLocationShareRequest(
                actorId = "owner-1",
                profileId = "profile-1",
                deviceId = "dev-1",
                mode = LocationShareMode.LIVE,
                ttl = LocationShareTtl.MINUTES_30,
            ),
        ).getOrThrow()

        gateway.viewerUpdateResult = Result.failure(ContractError.Forbidden("Denied"))
        val deniedView = source.getVisibleSessions("viewer-1", "profile-1").getOrThrow()
        assertEquals(0, deniedView.first().viewerCount)

        gateway.viewerUpdateResult = Result.success(Unit)
        val okView = source.getVisibleSessions("viewer-1", "profile-1").getOrThrow()
        assertEquals(1, okView.first().viewerCount)
    }

    @Test
    fun restrictedViewerSessionBlocksUnselectedReaders() = runTest {
        val gateway = InMemoryLocationGateway()
        val source = FirestoreLocationSource(accessChecker, gateway) { nowMillis }

        source.createSession(
            CreateLocationShareRequest(
                actorId = "owner-1",
                profileId = "profile-1",
                deviceId = "dev-1",
                mode = LocationShareMode.SNAPSHOT,
                ttl = LocationShareTtl.MINUTES_15,
                viewerAccountIds = setOf("viewer-1", "viewer-2"),
                initialPoint = LocationPoint(10.76, 106.66, 8f, nowMillis, sequence = 1L),
                restrictViewers = true,
            ),
        ).getOrThrow()

        // Selected viewer can see it; unselected reader with LOCATION_SHARING READ is excluded & not auto-added
        val allowed = source.getVisibleSessions("viewer-1", "profile-1").getOrThrow()
        assertEquals(1, allowed.size)

        val excluded = source.getVisibleSessions("viewer-3", "profile-1").getOrThrow()
        assertTrue(excluded.isEmpty())
        assertEquals(setOf("viewer-1", "viewer-2"), gateway.store.values.first().viewerAccountIds)
    }
}
