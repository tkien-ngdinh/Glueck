package com.glueck.app.features.g5_experience_location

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
import com.glueck.app.features.g5_experience_location.data.FakeLocationShareContract
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FakeLocationShareContractTest {

    private class StubAccessChecker : AccessChecker {
        val revokedActors = mutableSetOf<Pair<String, String>>() // actorId to profileId
        var forceExpired = false

        override suspend fun checkAccess(
            actorId: String,
            profileId: String,
            scope: CareScope,
            action: CareAction,
            engagementId: String?,
            serverNowEpochMillis: Long?,
        ): Result<AccessDecision> {
            if (actorId.isBlank()) return Result.failure(ContractError.Unauthenticated())
            if (scope != CareScope.LOCATION_SHARING) {
                return Result.failure(ContractError.Forbidden("Unexpected scope $scope"))
            }
            if (forceExpired) return Result.failure(ContractError.Expired())
            if ((actorId to profileId) in revokedActors) {
                return Result.failure(ContractError.Forbidden("Location sharing grant revoked"))
            }
            return Result.success(
                AccessDecision(
                    grantId = "grant-1",
                    actorId = actorId,
                    profileId = profileId,
                    role = CareRole.OWNER,
                    scope = scope,
                    action = action,
                    evaluatedAtEpochMillis = serverNowEpochMillis ?: 0L,
                    grantRevision = 1L,
                    isSimulated = true,
                ),
            )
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
        ): Result<CallDecision> = Result.failure(ContractError.Forbidden())

        override suspend fun canReceiveCall(
            callerAccountId: String,
            calleeAccountId: String,
            context: CallContextRef?,
            serverNowEpochMillis: Long?,
        ): Result<CallDecision> = Result.failure(ContractError.Forbidden())

        override fun observeAccessChanged(actorId: String): Flow<AccessChangedEvent> = emptyFlow()
    }

    private var now = 1_000_000L
    private val accessChecker = StubAccessChecker()
    private val contract = FakeLocationShareContract(accessChecker) { now }

    private fun point(seq: Long, lat: Double = 10.77 + seq * 0.001, lng: Double = 106.70 + seq * 0.001) =
        LocationPoint(
            latitude = lat,
            longitude = lng,
            accuracyMeters = 8.5f,
            capturedAtEpochMillis = now,
            sequence = seq,
        )

    @Test
    fun createSession_supportsSnapshotAndLiveTtlAndBuildsCardRef() = runTest {
        val snapshot = contract.createSession(
            CreateLocationShareRequest(
                actorId = "owner-1",
                profileId = "profile-1",
                deviceId = "device-A",
                mode = LocationShareMode.SNAPSHOT,
                ttl = LocationShareTtl.MINUTES_15,
                channelId = "chat-family-1",
                initialPoint = point(seq = 1L),
                requestId = "req-1",
            ),
        ).getOrThrow()

        assertEquals(LocationShareStatus.ACTIVE, snapshot.status)
        assertEquals(now + 15 * 60_000L, snapshot.expiresAtEpochMillis)
        assertEquals(1L, snapshot.lastSequence)

        val card = snapshot.toCardRef()
        assertEquals(snapshot.shareId, card.shareId)
        assertEquals(LocationShareMode.SNAPSHOT, card.mode)

        // Idempotent retry with same requestId returns same session without Busy error
        val retried = contract.createSession(
            CreateLocationShareRequest(
                actorId = "owner-1",
                profileId = "profile-1",
                deviceId = "device-A",
                mode = LocationShareMode.SNAPSHOT,
                ttl = LocationShareTtl.MINUTES_15,
                requestId = "req-1",
            ),
        ).getOrThrow()
        assertEquals(snapshot.shareId, retried.shareId)
    }

    @Test
    fun createSession_enforcesOneActiveBroadcastPerDeviceAndMaxThreeViewers() = runTest {
        val first = contract.createSession(
            CreateLocationShareRequest(
                actorId = "owner-1",
                profileId = "profile-1",
                deviceId = "device-A",
                mode = LocationShareMode.LIVE,
                ttl = LocationShareTtl.MINUTES_30,
                viewerAccountIds = setOf("v1", "v2", "v3"),
            ),
        ).getOrThrow()

        // Second active broadcast on same device fails with Busy
        val secondOnSameDevice = contract.createSession(
            CreateLocationShareRequest(
                actorId = "owner-1",
                profileId = "profile-1",
                deviceId = "device-A",
                mode = LocationShareMode.LIVE,
                ttl = LocationShareTtl.MINUTES_60,
            ),
        )
        assertTrue(secondOnSameDevice.exceptionOrNull() is ContractError.Busy)

        // More than 3 viewers on another device fails with Busy
        val tooManyViewers = contract.createSession(
            CreateLocationShareRequest(
                actorId = "owner-1",
                profileId = "profile-1",
                deviceId = "device-B",
                mode = LocationShareMode.LIVE,
                ttl = LocationShareTtl.MINUTES_30,
                viewerAccountIds = setOf("v1", "v2", "v3", "v4"),
            ),
        )
        assertTrue(tooManyViewers.exceptionOrNull() is ContractError.Busy)

        // 4th distinct viewer via getVisibleSessions does not get added past 3
        val visibleForFourthViewer = contract.getVisibleSessions("v4", "profile-1").getOrThrow()
        assertTrue(visibleForFourthViewer.none { it.shareId == first.shareId })
    }

    @Test
    fun updatePoint_ignoresLateOutOfOrderSequence() = runTest {
        val session = contract.createSession(
            CreateLocationShareRequest(
                actorId = "owner-1",
                profileId = "profile-1",
                deviceId = "device-A",
                mode = LocationShareMode.LIVE,
                ttl = LocationShareTtl.MINUTES_30,
            ),
        ).getOrThrow()

        val newerPoint = point(seq = 10L, lat = 10.80, lng = 106.75)
        val afterNewer = contract.updatePoint(session.shareId, "owner-1", newerPoint).getOrThrow()
        assertEquals(10L, afterNewer.lastSequence)
        assertEquals(newerPoint, afterNewer.latestPoint)

        // Late packet with smaller sequence (seq = 5) must NOT overwrite seq = 10
        val latePoint = point(seq = 5L, lat = 10.70, lng = 106.60)
        val afterLate = contract.updatePoint(session.shareId, "owner-1", latePoint).getOrThrow()
        assertEquals(10L, afterLate.lastSequence)
        assertEquals(newerPoint, afterLate.latestPoint)

        // Duplicate sequence (seq = 10) also must NOT overwrite
        val dupPoint = point(seq = 10L, lat = 10.99, lng = 106.99)
        val afterDup = contract.updatePoint(session.shareId, "owner-1", dupPoint).getOrThrow()
        assertEquals(newerPoint, afterDup.latestPoint)
    }

    @Test
    fun ttlExpiration_hidesCoordinatesAndRejectsFurtherUpdates() = runTest {
        val session = contract.createSession(
            CreateLocationShareRequest(
                actorId = "owner-1",
                profileId = "profile-1",
                deviceId = "device-A",
                mode = LocationShareMode.LIVE,
                ttl = LocationShareTtl.MINUTES_15,
                initialPoint = point(seq = 1L),
            ),
        ).getOrThrow()

        // Advance clock past 15-minute TTL
        now += LocationShareTtl.MINUTES_15.durationMillis + 1L

        val visible = contract.getVisibleSessions("owner-1", "profile-1").getOrThrow()
        assertEquals(1, visible.size)
        assertEquals(LocationShareStatus.EXPIRED, visible.single().status)
        assertNull(visible.single().latestPoint)

        val updateAfterExpiry = contract.updatePoint(session.shareId, "owner-1", point(seq = 2L))
        assertTrue(updateAfterExpiry.exceptionOrNull() is ContractError.Expired)
    }

    @Test
    fun stopSession_hidesCoordinatesAndAllowsNewSessionOnDevice() = runTest {
        val session = contract.createSession(
            CreateLocationShareRequest(
                actorId = "owner-1",
                profileId = "profile-1",
                deviceId = "device-A",
                mode = LocationShareMode.LIVE,
                ttl = LocationShareTtl.MINUTES_60,
                initialPoint = point(seq = 1L),
            ),
        ).getOrThrow()

        contract.stopSession(session.shareId, "owner-1").getOrThrow()

        val visible = contract.getVisibleSessions("owner-1", "profile-1").getOrThrow()
        assertEquals(LocationShareStatus.STOPPED, visible.single().status)
        assertNull(visible.single().latestPoint)

        val updateStopped = contract.updatePoint(session.shareId, "owner-1", point(seq = 2L))
        assertTrue(updateStopped.exceptionOrNull() is ContractError.Forbidden)

        // Device is now free to start a new broadcast session
        val nextSession = contract.createSession(
            CreateLocationShareRequest(
                actorId = "owner-1",
                profileId = "profile-1",
                deviceId = "device-A",
                mode = LocationShareMode.SNAPSHOT,
                ttl = LocationShareTtl.MINUTES_15,
            ),
        )
        assertTrue(nextSession.isSuccess)
    }

    @Test
    fun accessRevocation_blocksReadsAndHidesCoordinatesOnUpdate() = runTest {
        val session = contract.createSession(
            CreateLocationShareRequest(
                actorId = "owner-1",
                profileId = "profile-1",
                deviceId = "device-A",
                mode = LocationShareMode.LIVE,
                ttl = LocationShareTtl.MINUTES_30,
                initialPoint = point(seq = 1L),
            ),
        ).getOrThrow()

        // Revoke viewer-1 access
        accessChecker.revokedActors.add("viewer-1" to "profile-1")
        val viewerRead = contract.getVisibleSessions("viewer-1", "profile-1")
        assertTrue(viewerRead.exceptionOrNull() is ContractError.Forbidden)

        // Revoke owner-1 access -> updatePoint fails Forbidden and revokes/hides coordinates
        accessChecker.revokedActors.add("owner-1" to "profile-1")
        val ownerUpdate = contract.updatePoint(session.shareId, "owner-1", point(seq = 2L))
        assertTrue(ownerUpdate.exceptionOrNull() is ContractError.Forbidden)

        // Even if access is later restored, the revoked session stays REVOKED with null coordinates
        accessChecker.revokedActors.remove("owner-1" to "profile-1")
        val visibleAfterRestore = contract.getVisibleSessions("owner-1", "profile-1").getOrThrow()
        assertEquals(LocationShareStatus.REVOKED, visibleAfterRestore.single().status)
        assertNull(visibleAfterRestore.single().latestPoint)
    }

    @Test
    fun updatePoint_byNonOwnerWithoutGrantDoesNotRevokeOwnerSession() = runTest {
        val session = contract.createSession(
            CreateLocationShareRequest(
                actorId = "owner-1",
                profileId = "profile-1",
                deviceId = "device-A",
                mode = LocationShareMode.LIVE,
                ttl = LocationShareTtl.MINUTES_30,
                initialPoint = point(seq = 1L),
            ),
        ).getOrThrow()

        // Intruder has no grant on profile-1 and tries to overwrite owner's session
        accessChecker.revokedActors.add("intruder" to "profile-1")
        val intruderResult = contract.updatePoint(session.shareId, "intruder", point(seq = 2L))
        assertTrue(intruderResult.exceptionOrNull() is ContractError.Forbidden)

        // Owner's session must remain ACTIVE with coordinates intact
        val ownerVisible = contract.getVisibleSessions("owner-1", "profile-1").getOrThrow().single()
        assertEquals(LocationShareStatus.ACTIVE, ownerVisible.status)
        assertEquals(1L, ownerVisible.lastSequence)
        assertTrue(ownerVisible.latestPoint != null)

        val ownerNext = contract.updatePoint(session.shareId, "owner-1", point(seq = 2L))
        assertTrue(ownerNext.isSuccess)
    }

    @Test
    fun createSession_scopesRequestIdByActorAndProfileAndIgnoresBlankRequestId() = runTest {
        val ownerSession = contract.createSession(
            CreateLocationShareRequest(
                actorId = "owner-1",
                profileId = "profile-1",
                deviceId = "device-A",
                mode = LocationShareMode.LIVE,
                ttl = LocationShareTtl.MINUTES_15,
                initialPoint = point(seq = 1L),
                requestId = "shared-req-id",
            ),
        ).getOrThrow()

        // Different actor with same requestId must get a distinct session
        val otherActorSession = contract.createSession(
            CreateLocationShareRequest(
                actorId = "owner-2",
                profileId = "profile-1",
                deviceId = "device-B",
                mode = LocationShareMode.LIVE,
                ttl = LocationShareTtl.MINUTES_15,
                requestId = "shared-req-id",
            ),
        ).getOrThrow()
        assertTrue(ownerSession.shareId != otherActorSession.shareId)

        // Same actor on different profile with same requestId must get a distinct session
        val otherProfileSession = contract.createSession(
            CreateLocationShareRequest(
                actorId = "owner-1",
                profileId = "profile-2",
                deviceId = "device-C",
                mode = LocationShareMode.LIVE,
                ttl = LocationShareTtl.MINUTES_15,
                requestId = "shared-req-id",
            ),
        ).getOrThrow()
        assertTrue(ownerSession.shareId != otherProfileSession.shareId)

        // Blank requestId is never deduplicated across calls
        val blank1 = contract.createSession(
            CreateLocationShareRequest(
                actorId = "owner-3",
                profileId = "profile-3",
                deviceId = "device-D",
                mode = LocationShareMode.SNAPSHOT,
                ttl = LocationShareTtl.MINUTES_15,
                requestId = "   ",
            ),
        ).getOrThrow()
        val blank2 = contract.createSession(
            CreateLocationShareRequest(
                actorId = "owner-4",
                profileId = "profile-4",
                deviceId = "device-E",
                mode = LocationShareMode.SNAPSHOT,
                ttl = LocationShareTtl.MINUTES_15,
                requestId = "",
            ),
        ).getOrThrow()
        assertTrue(blank1.shareId != blank2.shareId)
    }

    @Test
    fun snapshotMode_rejectsSecondPointAndInvalidCoordinates() = runTest {
        val snapshot = contract.createSession(
            CreateLocationShareRequest(
                actorId = "owner-1",
                profileId = "profile-1",
                deviceId = "device-A",
                mode = LocationShareMode.SNAPSHOT,
                ttl = LocationShareTtl.MINUTES_15,
                initialPoint = point(seq = 1L),
            ),
        ).getOrThrow()

        val secondPoint = contract.updatePoint(snapshot.shareId, "owner-1", point(seq = 2L))
        assertTrue(secondPoint.exceptionOrNull() is ContractError.Conflict)

        val invalidLat = contract.createSession(
            CreateLocationShareRequest(
                actorId = "owner-1",
                profileId = "profile-1",
                deviceId = "device-B",
                mode = LocationShareMode.LIVE,
                ttl = LocationShareTtl.MINUTES_15,
                initialPoint = LocationPoint(
                    latitude = 95.0,
                    longitude = 106.7,
                    accuracyMeters = 5f,
                    capturedAtEpochMillis = now,
                    sequence = 1L,
                ),
            ),
        )
        assertTrue(invalidLat.exceptionOrNull() is IllegalArgumentException)
    }
}
