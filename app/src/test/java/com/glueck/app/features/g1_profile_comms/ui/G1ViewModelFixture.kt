package com.glueck.app.features.g1_profile_comms.ui

import androidx.lifecycle.SavedStateHandle
import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.auth.FakeAuthRepository
import com.glueck.app.core.auth.SessionCleanupRegistry
import com.glueck.app.core.auth.UserDirectory
import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.AiDataCleanupRegistry
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.features.g1_profile_comms.data.HelpLocationSharer
import com.glueck.app.core.contracts.ActiveMedication
import com.glueck.app.core.contracts.DocumentRepository
import com.glueck.app.core.contracts.HealthHistoryKind
import com.glueck.app.core.contracts.MedicationSnapshot
import com.glueck.app.core.contracts.MedicationSummaryProvider
import com.glueck.app.core.contracts.RenderedPdfReport
import com.glueck.app.core.contracts.ShortReportRenderer
import com.glueck.app.core.contracts.ShortReportRequest
import com.glueck.app.features.g1_profile_comms.data.CallHistorySource
import com.glueck.app.features.g1_profile_comms.data.CallMedia
import com.glueck.app.features.g1_profile_comms.data.NoopCallMedia
import com.glueck.app.features.g1_profile_comms.data.ProfileSnapshotLabels
import com.glueck.app.features.g1_profile_comms.data.ProfileSnapshotReporter
import com.glueck.app.core.contracts.GrantStatus
import com.glueck.app.core.contracts.ProfileGrant
import com.glueck.app.core.contracts.LocationPoint
import com.glueck.app.core.contracts.LocationShareCardRef
import com.glueck.app.core.contracts.LocationShareMode
import com.glueck.app.core.contracts.TimelineAdapter
import com.glueck.app.features.g1_profile_comms.data.PendingTimeline
import com.glueck.app.features.g1_profile_comms.data.PendingTimelineStore
import com.glueck.app.features.g1_profile_comms.model.HelpRequestRepository
import kotlinx.coroutines.CoroutineScope
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g1_profile_comms.data.AesGcmCipher
import com.glueck.app.features.g1_profile_comms.data.FakeCallLauncher
import com.glueck.app.features.g1_profile_comms.data.FakeChannelAccessChecker
import com.glueck.app.features.g1_profile_comms.data.FakeContactDirectory
import com.glueck.app.features.g1_profile_comms.data.FakeG1Simulator
import com.glueck.app.features.g1_profile_comms.data.FakeHelpRequestRepository
import com.glueck.app.features.g1_profile_comms.data.FakeIncomingCalls
import com.glueck.app.features.g1_profile_comms.data.FakeOfflinePackRepository
import com.glueck.app.features.g1_profile_comms.data.FakePrivateSpaceRepository
import com.glueck.app.features.g1_profile_comms.data.IncomingCallSource
import com.glueck.app.features.g1_profile_comms.data.FakeProfileDocumentStore
import com.glueck.app.features.g1_profile_comms.ui.call.ActiveCallHolder
import com.glueck.app.features.g1_profile_comms.ui.call.CallViewModel
import com.glueck.app.features.g1_profile_comms.ui.help.HelpViewModel
import com.glueck.app.features.g1_profile_comms.ui.offline.OfflinePackViewModel
import com.glueck.app.features.g1_profile_comms.ui.privacy.PrivateSpaceViewModel
import com.glueck.app.features.g1_profile_comms.ui.profile.ProfileViewModel
import com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before

/** The FAKE graph of G1, wired the way Hilt wires it. */
@OptIn(ExperimentalCoroutinesApi::class)
abstract class G1ViewModelFixture {
    protected val dispatcher: TestDispatcher = UnconfinedTestDispatcher()
    private val clock = { 1_800_000_000_000L + dispatcher.scheduler.currentTime }

    protected val cleanup = SessionCleanupRegistry()
    protected val auth = FakeAuthRepository(cleanup)
    protected val access = FakeAccessChecker(clock = clock)
    protected val store = FakeProfileDocumentStore(
        auth, access, FakeChannelAccessChecker(), cleanup, clock, seedDefaults = true,
    )
    protected val calls = FakeCallLauncher(auth, access, cleanup, clock, dispatcher)
    private val cipher = AesGcmCipher()
    protected val privateSpace = FakePrivateSpaceRepository(auth, cipher, clock)
    protected val help = FakeHelpRequestRepository(auth, access, clock, seedDefaults = true)
    protected val packs = FakeOfflinePackRepository(auth, access, store, cipher, cleanup, clock, 100L)
    protected val simulator = FakeG1Simulator(calls, help, packs)
    protected val contacts = FakeContactDirectory(auth, access)
    protected val activeCall = ActiveCallHolder()

    /** Empty unless a test adds names, like demo accounts. */
    protected val names = mutableMapOf<String, String>()
    private val directory = object : UserDirectory {
        override suspend fun publish(uid: String, displayName: String) = Unit
        override suspend fun displayName(uid: String) = names[uid]
    }

    protected val aiData = AiDataCleanupRegistry()

    /** Stands in for GPS and C24. */
    protected class FakeLocationSharer : HelpLocationSharer {
        var available = true
        var expiresAt = Long.MAX_VALUE
        var point: Result<LocationPoint> = Result.success(LocationPoint(10.0, 106.0, 5f, 0, 1))
        val shared = mutableListOf<Set<String>>()
        val kept = mutableListOf<String>()
        val stopped = mutableListOf<String>()

        override suspend fun share(requestId: String, profileId: String, recipients: Set<String>): Result<LocationShareCardRef> {
            if (!available) return Result.failure(ContractError.Retryable("No location"))
            shared += recipients
            return Result.success(
                LocationShareCardRef("loc-${shared.size}", profileId, LocationShareMode.SNAPSHOT, 0, expiresAt),
            )
        }

        override fun keep(shareId: String) {
            kept += shareId
        }

        override suspend fun stop(shareId: String) {
            stopped += shareId
        }

        override suspend fun point(card: LocationShareCardRef) = point
    }

    protected val location = FakeLocationSharer()

    protected class MemoryPendingTimeline : PendingTimelineStore {
        val entries = mutableListOf<PendingTimeline>()

        override fun all(accountId: String) = entries.filter { it.accountId == accountId }

        override fun add(entry: PendingTimeline) {
            if (entry !in entries) entries += entry
        }

        override fun remove(entry: PendingTimeline) {
            entries -= entry
        }
    }

    protected val pendingTimeline = MemoryPendingTimeline()

    @Before
    fun setMainDispatcher() = Dispatchers.setMain(dispatcher)

    @After
    fun resetMainDispatcher() = Dispatchers.resetMain()

    protected suspend fun signIn(role: CareRole) {
        auth.signInDemo(role).getOrThrow()
    }

    protected fun TestScope.advance(millis: Long = 10_000) {
        dispatcher.scheduler.advanceTimeBy(millis)
        dispatcher.scheduler.runCurrent()
    }

    /** Lets the demo owner read a second profile, which the seed does not have. */
    protected suspend fun grantProfile(profileId: String) {
        access.upsertGrant(
            ProfileGrant(
                grantId = "grant-$profileId",
                profileId = profileId,
                ownerAccountId = "someone-else",
                granteeAccountId = FakeAccessChecker.ACTOR_OWNER,
                role = CareRole.FAMILY_CAREGIVER,
                purpose = "test",
                scopes = mapOf(CareScope.PROFILE_CORE to setOf(CareAction.READ)),
                status = GrantStatus.ACTIVE,
                effectiveFromEpochMillis = 0,
                revision = 1,
                updatedAtEpochMillis = 0,
            ),
        )
    }

    protected fun profileViewModel(
        profileId: String? = null,
        io: CoroutineDispatcher = dispatcher,
        timeline: TimelineAdapter = store,
        documents: DocumentRepository = store,
    ) = ProfileViewModel(
        SavedStateHandle(mapOf("profileId" to profileId)), auth, store, documents, timeline, io, access, pendingTimeline,
    )

    protected fun callViewModel(
        callId: String = "call-01",
        incoming: IncomingCallSource = FakeIncomingCalls,
        media: CallMedia = NoopCallMedia,
        history: CallHistorySource = calls,
    ) = CallViewModel(
        SavedStateHandle(mapOf("callId" to callId)), auth, calls, contacts, simulator, activeCall,
        media,
        incoming,
        directory,
        history,
        { clearedNotices += it },
    )

    /** Calls whose ringing notification was taken down. */
    protected val clearedNotices = mutableListOf<String>()

    protected fun privateSpaceViewModel() = PrivateSpaceViewModel(auth, privateSpace, aiData)

    protected fun helpViewModel(
        requestId: String = "help-01",
        repository: HelpRequestRepository = help,
    ) = HelpViewModel(
        SavedStateHandle(mapOf("requestId" to requestId)), auth, repository, contacts, calls, simulator, directory,
        location, CoroutineScope(dispatcher),
    )

    protected fun offlineViewModel(profileId: String? = null, sources: DocumentRepository = store) =
        OfflinePackViewModel(
            SavedStateHandle(mapOf("profileId" to profileId)), auth, sources, packs, simulator, snapshotReporter(sources),
        )

    /** What the summary PDF was asked to contain. */
    protected val rendered = mutableListOf<ShortReportRequest>()
    protected var medicines: Result<MedicationSnapshot<ActiveMedication>> =
        Result.success(MedicationSnapshot("profile-self-001", emptyList(), 1, 0))

    protected fun snapshotReporter(sources: DocumentRepository = store) = ProfileSnapshotReporter(
        store,
        object : MedicationSummaryProvider {
            override suspend fun currentMedications(profileId: String) = medicines
            override suspend fun upcomingIntakes(profileId: String, untilExclusiveEpochMillis: Long) = error("unused")
            override suspend fun openIntakes(
                profileId: String, fromInclusiveEpochMillis: Long, untilExclusiveEpochMillis: Long,
            ) = error("unused")
        },
        object : ShortReportRenderer {
            override suspend fun renderCompactPdf(request: ShortReportRequest): Result<RenderedPdfReport> {
                rendered += request
                val bytes = "%PDF ${rendered.size}".toByteArray()
                return Result.success(
                    RenderedPdfReport("s.pdf", "application/pdf", bytes, 1, "", request.generatedAtEpochMillis, emptySet()),
                )
            }
        },
        sources,
        {
            ProfileSnapshotLabels(
                "Summary", "Profile", "Name", "Born", "Not declared", "Declared", "Document", "Medicines",
                "None recorded", "Unavailable", "No dose", HealthHistoryKind.entries.associateWith { it.name },
            )
        },
        clock,
    )

    protected inline fun <reified T> UiState<Any>.data(): T {
        assertTrue("Expected Success but was $this", this is UiState.Success)
        return (this as UiState.Success).data as T
    }
}
