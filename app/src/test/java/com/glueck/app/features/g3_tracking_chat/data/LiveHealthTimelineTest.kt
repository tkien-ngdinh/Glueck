package com.glueck.app.features.g3_tracking_chat.data

import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.auth.FakeAuthRepository
import com.glueck.app.core.auth.SessionCleanupRegistry
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.HealthTimelineEntry
import com.glueck.app.core.contracts.SourceRef
import com.glueck.app.core.contracts.SourceType
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LiveHealthTimelineTest {
    private val cleanup = SessionCleanupRegistry()
    private val auth = FakeAuthRepository(cleanup)
    private val checker = FakeAccessChecker(clock = { NOW })
    private val access = G3Access(auth, checker, cleanup)

    @Test
    fun liveTimelineValidatesSessionAndPermissionsBeforeTheRange() = runTest {
        suspend fun rejected(profileId: String) =
            readLiveHealthTimeline(access, profileId, NOW, NOW - 1) {
                error("An invalid request must not read health records")
            }.exceptionOrNull()

        assertTrue(rejected(" ") is ContractError.Unauthenticated)

        val session = auth.signInDemo(CareRole.OWNER).getOrThrow()
        assertTrue(rejected(" ") is ContractError.Conflict)
        assertTrue(rejected("other-profile") is ContractError.Forbidden)
        assertTrue(rejected(PROFILE) is ContractError.Conflict)

        val grant = checker.listVisibleProfiles(session.uid).getOrThrow().single { it.profileId == PROFILE }
        checker.upsertGrant(grant.copy(expiresAtEpochMillis = NOW))
        assertTrue(rejected(PROFILE) is ContractError.Expired)
        checker.revokeGrant(grant.grantId)
        assertTrue(rejected(PROFILE) is ContractError.Forbidden)
    }

    @Test
    fun equalBoundsReturnNoEntriesButKeepTimelineMetadata() = runTest {
        auth.signInDemo(CareRole.OWNER).getOrThrow()
        val empty = readLiveHealthTimeline(access, PROFILE, NOW, NOW) {
            listOf(entry("in-range-start", NOW, NOW + 25))
        }.getOrThrow()

        assertTrue(empty.entries.isEmpty())
        assertEquals(NOW + 25, empty.updatedAtEpochMillis)
    }

    @Test
    fun timelineUsesExclusiveEndAndStableOrderForMatchingTimestamps() = runTest {
        auth.signInDemo(CareRole.OWNER).getOrThrow()
        val snapshot = readLiveHealthTimeline(access, PROFILE, NOW - 1, NOW + 1) {
            listOf(entry("b", NOW, NOW), entry("a", NOW, NOW), entry("start", NOW - 1, NOW), entry("end", NOW + 1, NOW + 10))
        }.getOrThrow()

        assertEquals(listOf("a", "b", "start"), snapshot.entries.map { it.source.sourceId })
        assertEquals(NOW + 10, snapshot.updatedAtEpochMillis)
    }

    @Test
    fun timelineDiscardsRecordsWhenTheSessionChangesDuringTheRead() = runTest {
        auth.signInDemo(CareRole.OWNER).getOrThrow()
        val result = readLiveHealthTimeline(access, PROFILE, NOW - 1, NOW + 1) {
            auth.signOut().getOrThrow()
            listOf(entry("old-session", NOW, NOW))
        }

        assertTrue(result.exceptionOrNull() is ContractError.Unauthenticated)
    }

    @Test
    fun revokingReadAccessClosesTheLiveStreamAndCallsTheCacheCleanup() = runTest {
        val session = auth.signInDemo(CareRole.OWNER).getOrThrow()
        val grant = checker.listVisibleProfiles(session.uid).getOrThrow().single { it.profileId == PROFILE }
        var removed = 0
        var closed = false
        val states = mutableListOf<UiState<String>>()
        backgroundScope.launch {
            access.observe(access.currentTarget(PROFILE), CareScope.HEALTH_TRACKING, { removed++ }) {
                flow {
                    try {
                        emit(UiState.Success("authorized data"))
                        awaitCancellation()
                    } finally {
                        closed = true
                    }
                }
            }.collect(states::add)
        }
        runCurrent()
        assertEquals(UiState.Success("authorized data"), states.last())

        checker.revokeGrant(grant.grantId)
        runCurrent()

        assertTrue(closed)
        assertEquals(1, removed)
        assertTrue(states.last() is UiState.Error)
    }

    @Test
    fun expiredReadsClearCacheButTransientNetworkErrorsLeaveItAlone() = runTest {
        val session = auth.signInDemo(CareRole.OWNER).getOrThrow()
        val grant = checker.listVisibleProfiles(session.uid).getOrThrow().single { it.profileId == PROFILE }
        var removed = 0
        val target = access.currentTarget(PROFILE)
        access.observe<String>(target, CareScope.HEALTH_TRACKING, { removed++ }) {
            flow { throw ContractError.Network() }
        }.first { it is UiState.Error }
        assertEquals(0, removed)

        checker.upsertGrant(grant.copy(expiresAtEpochMillis = NOW))
        access.observe<String>(target, CareScope.HEALTH_TRACKING, { removed++ }) {
            error("An expired grant must not start a Firestore listener")
        }.first { it is UiState.Error }
        assertEquals(1, removed)
    }

    private fun entry(id: String, at: Long, recorded: Long) = HealthTimelineEntry(
        SourceRef(SourceType.HEALTH_LOG, id), at, recorded, "Weight", "62.7", "kg",
    )

    private companion object {
        const val PROFILE = "profile-self-001"
        const val NOW = 1_790_000_000_000L
    }
}
