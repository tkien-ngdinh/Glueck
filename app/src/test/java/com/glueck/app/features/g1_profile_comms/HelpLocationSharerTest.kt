package com.glueck.app.features.g1_profile_comms

import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.auth.FakeAuthRepository
import com.glueck.app.core.auth.SessionCleanupRegistry
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.LocationPoint
import com.glueck.app.core.contracts.LocationShareContract
import com.glueck.app.core.contracts.LocationShareStatus
import com.glueck.app.features.g1_profile_comms.data.C24HelpLocationSharer
import com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker
import com.glueck.app.features.g5_experience_location.data.FakeLocationShareContract
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HelpLocationSharerTest {
    private val cleanup = SessionCleanupRegistry()
    private val auth = FakeAuthRepository(cleanup)
    private var now = 1_800_000_000_000L
    private val locations: LocationShareContract = FakeLocationShareContract(FakeAccessChecker(clock = { now }), { now })
    private val sharer = C24HelpLocationSharer(
        auth, locations, { LocationPoint(10.0, 106.0, 5f, now, 1) }, { "device-1" }, cleanup,
    )

    private suspend fun share() = sharer.share(
        "help-1",
        auth.currentSession.value.activeProfileId!!,
        setOf(FakeAccessChecker.ACTOR_FAMILY_CAREGIVER),
    ).getOrThrow()

    private suspend fun statusOfTheShare() = locations.getVisibleSessions(
        auth.currentSession.value.uid,
        auth.currentSession.value.activeProfileId,
    ).getOrThrow().single().status

    @Test
    fun anUnconfirmedShareIsStoppedBeforeTheAccountChanges() = runTest {
        auth.signInDemo(CareRole.OWNER).getOrThrow()
        share()

        auth.signOut().getOrThrow()
        auth.signInDemo(CareRole.OWNER).getOrThrow()

        assertEquals(LocationShareStatus.STOPPED, statusOfTheShare())
    }

    @Test
    fun aKeptShareRunsUntilItExpires() = runTest {
        auth.signInDemo(CareRole.OWNER).getOrThrow()
        val card = share()
        sharer.keep(card.shareId)

        auth.signOut().getOrThrow()
        auth.signInDemo(CareRole.OWNER).getOrThrow()
        assertEquals(10.0, sharer.point(card).getOrThrow().latitude, 0.0)

        now = card.expiresAtEpochMillis + 1
        assertTrue(sharer.point(card).exceptionOrNull() is ContractError.Expired)
    }
}
