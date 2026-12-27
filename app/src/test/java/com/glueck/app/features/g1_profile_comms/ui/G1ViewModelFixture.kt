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
import com.glueck.app.features.g1_profile_comms.data.HelpLocationCard
import com.glueck.app.features.g1_profile_comms.data.HelpLocationSharer
import com.glueck.app.core.contracts.DocumentRepository
import com.glueck.app.core.contracts.GrantStatus
import com.glueck.app.core.contracts.ProfileGrant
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
        val shared = mutableListOf<Set<String>>()
        val stopped = mutableListOf<String>()

        override suspend fun share(requestId: String, profileId: String, recipients: Set<String>): Result<HelpLocationCard> {
            if (!available) return Result.failure(ContractError.Retryable("No location"))
            shared += recipients
            return Result.success(HelpLocationCard("loc-${shared.size}", "[location]"))
        }

        override suspend fun stop(shareId: String) {
            stopped += shareId
        }
    }

    protected val location = FakeLocationSharer()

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

    protected fun profileViewModel(profileId: String? = null, io: CoroutineDispatcher = dispatcher) =
        ProfileViewModel(SavedStateHandle(mapOf("profileId" to profileId)), auth, store, store, store, io)

    protected fun callViewModel(
        callId: String = "call-01",
        incoming: IncomingCallSource = FakeIncomingCalls,
    ) = CallViewModel(
        SavedStateHandle(mapOf("callId" to callId)), auth, calls, contacts, simulator, activeCall,
        com.glueck.app.features.g1_profile_comms.data.NoopCallMedia,
        incoming,
        directory,
    )

    protected fun privateSpaceViewModel() = PrivateSpaceViewModel(auth, privateSpace, aiData)

    protected fun helpViewModel(requestId: String = "help-01") = HelpViewModel(
        SavedStateHandle(mapOf("requestId" to requestId)), auth, help, contacts, calls, simulator, directory, location,
    )

    protected fun offlineViewModel(profileId: String? = null, sources: DocumentRepository = store) =
        OfflinePackViewModel(SavedStateHandle(mapOf("profileId" to profileId)), auth, sources, packs, simulator)

    protected inline fun <reified T> UiState<Any>.data(): T {
        assertTrue("Expected Success but was $this", this is UiState.Success)
        return (this as UiState.Success).data as T
    }
}
