package com.glueck.app.features.g3_tracking_chat.data

import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.auth.FakeAuthRepository
import com.glueck.app.core.auth.SessionCleanupRegistry
import com.glueck.app.core.contracts.ChatThreadAttachment
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.SourceType
import com.glueck.app.core.data.DataSourceMode
import com.glueck.app.features.g3_tracking_chat.data.FakeCareHandoffSummaryProvider
import com.glueck.app.features.g3_tracking_chat.data.LiveCareHandoffSummaryProvider
import com.glueck.app.features.g3_tracking_chat.di.G3DiModule
import com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker
import javax.inject.Provider
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class FakeG3HealthReadApiTest {
    private val auth = FakeAuthRepository(SessionCleanupRegistry())
    private val access = FakeAccessChecker(clock = { NOW })
    private val api = FakeG3HealthReadApi(auth, access, NOW)

    @Test
    fun visitSummary_returnsOnlyTheRequestedVisitWithinTheActiveProfile() = runTest {
        auth.signInDemo(CareRole.OWNER).getOrThrow()

        val visit = api.visitSummary(PROFILE, "visit-01").getOrThrow()

        assertEquals(PROFILE, visit.profileId)
        assertEquals("visit-01", visit.visitId)
        assertEquals(NOW + DAY, visit.scheduledAtEpochMillis)
        assertEquals(NOW, visit.recordedAtEpochMillis)
        assertEquals(1L, visit.revision)
        assertTrue(api.visitSummary(PROFILE, "missing").exceptionOrNull() is ContractError.NotFound)
        assertTrue(api.visitSummary(PROFILE, " ").exceptionOrNull() is ContractError.Conflict)
    }

    @Test
    fun timeline_filtersWithAnInclusiveStartAndExclusiveEndAndKeepsProvenance() = runTest {
        auth.signInDemo(CareRole.OWNER).getOrThrow()
        val start = NOW - 2 * DAY

        val snapshot = api.healthTimeline(PROFILE, start, NOW - DAY).getOrThrow()

        assertEquals(PROFILE, snapshot.profileId)
        assertEquals(start, snapshot.fromInclusiveEpochMillis)
        assertEquals(NOW - DAY, snapshot.untilExclusiveEpochMillis)
        val entry = snapshot.entries.single()
        assertEquals(SourceType.HEALTH_LOG, entry.source.sourceType)
        assertEquals("health-log-weight-01", entry.source.sourceId)
        assertEquals(start, entry.occurredAtEpochMillis)
        assertEquals(start, entry.recordedAtEpochMillis)
        assertEquals("62", entry.recordedValue)
        assertEquals("kg", entry.unit)
        assertEquals(
            listOf("health-log-sleep-01", "health-log-walk-01", "health-log-weight-01"),
            api.healthTimeline(PROFILE, start, NOW).getOrThrow().entries.map { it.source.sourceId },
        )
        assertTrue(api.healthTimeline(PROFILE, NOW, NOW).getOrThrow().entries.isEmpty())
        assertTrue(api.healthTimeline(PROFILE, NOW, start).exceptionOrNull() is ContractError.Conflict)
    }

    @Test
    fun timeline_breaksTimeTiesBySourceIdAndKeepsSnapshotMetadataAcrossRanges() = runTest {
        auth.signInDemo(CareRole.OWNER).getOrThrow()
        val tiedTimestamp = NOW - DAY

        val snapshot = api.healthTimeline(PROFILE, tiedTimestamp, NOW).getOrThrow()
        val emptySnapshot = api.healthTimeline(PROFILE, NOW, NOW).getOrThrow()

        assertEquals(listOf(tiedTimestamp, tiedTimestamp), snapshot.entries.map { it.occurredAtEpochMillis })
        assertEquals(
            listOf("health-log-sleep-01", "health-log-walk-01"),
            snapshot.entries.map { it.source.sourceId },
        )
        assertEquals(1L, snapshot.revision)
        assertEquals(tiedTimestamp + 300_000L, snapshot.updatedAtEpochMillis)
        assertEquals(snapshot.revision, emptySnapshot.revision)
        assertEquals(snapshot.updatedAtEpochMillis, emptySnapshot.updatedAtEpochMillis)
        assertTrue(emptySnapshot.entries.isEmpty())
    }

    @Test
    fun timeline_returnsNoFixtureOrMetadataForAnotherAuthorizedProfile() = runTest {
        val session = auth.signInDemo(CareRole.OWNER).getOrThrow()
        val ownGrant = access.listVisibleProfiles(session.uid).getOrThrow().single { it.profileId == PROFILE }
        val otherProfile = "other-profile"
        access.upsertGrant(ownGrant.copy(grantId = "grant-other-profile", profileId = otherProfile))
        auth.setActiveProfile(otherProfile).getOrThrow()

        val snapshot = api.healthTimeline(otherProfile, NOW - 3 * DAY, NOW).getOrThrow()

        assertEquals(otherProfile, snapshot.profileId)
        assertTrue(snapshot.entries.isEmpty())
        assertNull(snapshot.revision)
        assertNull(snapshot.updatedAtEpochMillis)
        assertTrue(api.visitSummary(otherProfile, "visit-01").exceptionOrNull() is ContractError.NotFound)
    }

    @Test
    fun reads_preserveExpiredGrantErrorsBeforeValidatingVisitAndRange() = runTest {
        val session = auth.signInDemo(CareRole.OWNER).getOrThrow()
        val ownGrant = access.listVisibleProfiles(session.uid).getOrThrow().single { it.profileId == PROFILE }
        api.visitSummary(PROFILE, "visit-01").getOrThrow()
        api.healthTimeline(PROFILE, NOW - DAY, NOW).getOrThrow()

        access.upsertGrant(ownGrant.copy(expiresAtEpochMillis = NOW))

        assertTrue(api.visitSummary(PROFILE, "visit-01").exceptionOrNull() is ContractError.Expired)
        assertTrue(api.healthTimeline(PROFILE, NOW - DAY, NOW).exceptionOrNull() is ContractError.Expired)
        assertTrue(api.visitSummary(PROFILE, " ").exceptionOrNull() is ContractError.Expired)
        assertTrue(api.healthTimeline(PROFILE, NOW, NOW - DAY).exceptionOrNull() is ContractError.Expired)
    }

    @Test
    fun reads_requireTheActiveProfileAndTheMatchingC02Scope() = runTest {
        assertTrue(api.visitSummary(PROFILE, "visit-01").exceptionOrNull() is ContractError.Unauthenticated)
        assertTrue(api.healthTimeline(PROFILE, NOW - DAY, NOW).exceptionOrNull() is ContractError.Unauthenticated)
        assertTrue(api.healthTimeline(" ", NOW, NOW - DAY).exceptionOrNull() is ContractError.Unauthenticated)

        auth.signInDemo(CareRole.OWNER).getOrThrow()
        assertTrue(api.visitSummary("other-profile", "visit-01").exceptionOrNull() is ContractError.Forbidden)
        assertTrue(api.healthTimeline(" ", NOW - DAY, NOW).exceptionOrNull() is ContractError.Conflict)
        assertTrue(api.healthTimeline("other-profile", NOW, NOW - DAY).exceptionOrNull() is ContractError.Forbidden)

        auth.signInDemo(CareRole.VIEW_ONLY).getOrThrow()
        auth.setActiveProfile(PROFILE).getOrThrow()
        assertTrue(api.visitSummary(PROFILE, "visit-01").exceptionOrNull() is ContractError.Forbidden)
        assertTrue(api.healthTimeline(PROFILE, NOW - DAY, NOW).exceptionOrNull() is ContractError.Forbidden)
    }

    @Test
    fun di_selectsFakeAndLiveProvidersByMode() = runTest {
        val fake = Provider { api }
        val fakeCare = FakeCareHandoffSummaryProvider(auth, access)
        val fakeCareProvider = Provider { fakeCare }
        val liveTimelineResolution = IllegalStateException("Live timeline selected")
        val liveVisitResolution = IllegalStateException("Live visits selected")
        val liveCareResolution = IllegalStateException("Live care handoff selected")
        val liveTimeline = Provider<LiveTrackingRepository> { throw liveTimelineResolution }
        val liveVisits = Provider<LiveVisitRepository> { throw liveVisitResolution }
        val liveCare = Provider<LiveCareHandoffSummaryProvider> { throw liveCareResolution }
        assertSame(api, G3DiModule.provideVisitSummaryProvider(DataSourceMode.FAKE, fake, liveVisits))
        assertSame(api, G3DiModule.provideHealthTimelineQuery(DataSourceMode.FAKE, fake, liveTimeline))
        assertSame(fakeCare, G3DiModule.provideCareHandoffSummaryProvider(DataSourceMode.FAKE, fakeCareProvider, liveCare))

        val unused = Provider<FakeG3HealthReadApi> { error("Live mode accessed demo data") }
        val unusedCare = Provider<FakeCareHandoffSummaryProvider> { error("Live mode accessed demo care data") }
        for (mode in listOf(DataSourceMode.EMULATOR, DataSourceMode.FIREBASE)) {
            val selectedVisit = assertThrows(IllegalStateException::class.java) {
                G3DiModule.provideVisitSummaryProvider(mode, unused, liveVisits)
            }
            assertSame(liveVisitResolution, selectedVisit)
            val selectedTimeline = assertThrows(IllegalStateException::class.java) {
                G3DiModule.provideHealthTimelineQuery(mode, unused, liveTimeline)
            }
            assertSame(liveTimelineResolution, selectedTimeline)
            val selectedCare = assertThrows(IllegalStateException::class.java) {
                G3DiModule.provideCareHandoffSummaryProvider(mode, unusedCare, liveCare)
            }
            assertSame(liveCareResolution, selectedCare)
        }
    }

    @Test
    fun chatAttachments_keepOpaqueC01AndC24IdsWithoutConflatingThem() {
        val doc = ChatThreadAttachment.Document("doc-demo-001")
        val location = ChatThreadAttachment.Location("share-demo-001")

        assertEquals("doc-demo-001", doc.docId)
        assertEquals("share-demo-001", location.shareId)
        assertThrows(IllegalArgumentException::class.java) { ChatThreadAttachment.Document(" ") }
        assertThrows(IllegalArgumentException::class.java) { ChatThreadAttachment.Location("") }
    }

    private companion object {
        const val PROFILE = "profile-self-001"
        const val NOW = 1_800_000_000_000L
        const val DAY = 86_400_000L
    }
}
