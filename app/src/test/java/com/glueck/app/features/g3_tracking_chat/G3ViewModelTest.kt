package com.glueck.app.features.g3_tracking_chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import com.glueck.app.R
import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.auth.FakeAuthRepository
import com.glueck.app.core.auth.SessionCleanupRegistry
import com.glueck.app.core.contracts.CallDecision
import com.glueck.app.core.contracts.CallEndReason
import com.glueck.app.core.contracts.CallMediaType
import com.glueck.app.core.contracts.CallPolicy
import com.glueck.app.core.contracts.CallStatus
import com.glueck.app.core.contracts.HealthTimelineEntry
import com.glueck.app.core.contracts.HealthTimelineQuery
import com.glueck.app.core.contracts.HealthTimelineSnapshot
import com.glueck.app.core.contracts.SourceRef
import com.glueck.app.core.contracts.SourceType
import com.glueck.app.core.contracts.VisitSummary
import com.glueck.app.core.contracts.VisitSummaryProvider
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g1_profile_comms.data.FakeCallLauncher
import com.glueck.app.features.g3_tracking_chat.data.ChatItem
import com.glueck.app.features.g3_tracking_chat.data.DAY_MILLIS
import com.glueck.app.features.g3_tracking_chat.data.FakeG3DataSource
import com.glueck.app.features.g3_tracking_chat.data.FakeG3HealthReadApi
import com.glueck.app.features.g3_tracking_chat.data.G3_DEMO_CAREGIVER
import com.glueck.app.features.g3_tracking_chat.data.G3_DEMO_OWNER
import com.glueck.app.features.g3_tracking_chat.data.G3_DEMO_PROFILE
import com.glueck.app.features.g3_tracking_chat.data.HealthMetric
import com.glueck.app.features.g3_tracking_chat.data.VisitGroup
import com.glueck.app.features.g3_tracking_chat.viewmodel.ChatViewModel
import com.glueck.app.features.g3_tracking_chat.viewmodel.GoalsViewModel
import com.glueck.app.features.g3_tracking_chat.viewmodel.HealthJournalViewModel
import com.glueck.app.features.g3_tracking_chat.viewmodel.VisitViewModel
import com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker
import com.glueck.app.features.g5_experience_location.data.FakeLocationShareContract
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class G3ViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val store = ViewModelStore()
    private val data = FakeG3DataSource(TODAY)
    private val cleanup = SessionCleanupRegistry()
    private val auth = FakeAuthRepository(cleanup)
    private var now = TODAY * DAY_MILLIS
    private val access = FakeAccessChecker(clock = { now })
    private val calls = FakeCallLauncher(auth, access, cleanup)
    private val locations = FakeLocationShareContract(access, clock = { now })

    @Before
    fun useTestMain() { Dispatchers.setMain(dispatcher) }

    @After
    fun clearViewModels() {
        store.clear()
        Dispatchers.resetMain()
    }

    @Test
    fun visitPreviewKeepsOnlySelectedGroupsAndTheRequestedDateWindow() = runTest(dispatcher) {
        val appointment = TODAY * DAY_MILLIS + 200
        val until = (TODAY + 1) * DAY_MILLIS
        val visits = object : VisitSummaryProvider {
            override suspend fun visitSummary(profileId: String, visitId: String): Result<VisitSummary> =
                Result.success(VisitSummary(profileId, visitId, "Visit", appointment, appointment, 1))
        }
        val timeline = object : HealthTimelineQuery {
            override suspend fun healthTimeline(
                profileId: String,
                fromInclusiveEpochMillis: Long,
                untilExclusiveEpochMillis: Long,
            ) = Result.success(
                HealthTimelineSnapshot(
                    profileId, fromInclusiveEpochMillis, untilExclusiveEpochMillis, listOf(
                        entry("measurement", (TODAY - 1) * DAY_MILLIS, "kg"),
                        entry("routine", (TODAY - 12) * DAY_MILLIS, "h"),
                        entry("next-day", until, "kg"),
                        entry("document", appointment, "kg", SourceType.DOCUMENT),
                    ),
                ),
            )
        }
        val vm = retain(VisitViewModel(visits, timeline))
        vm.open(G3_DEMO_PROFILE, "visit-01")
        assertEquals(listOf("measurement", "routine"), (vm.state.value as UiState.Success).data.entries.map { it.source.sourceId })

        vm.setPeriod(7)
        val narrow = (vm.state.value as UiState.Success).data
        assertEquals(until - 7 * DAY_MILLIS, narrow.from)
        assertEquals(listOf("measurement"), narrow.entries.map { it.source.sourceId })

        vm.toggle(VisitGroup.Measurements)
        assertTrue((vm.state.value as UiState.Success).data.entries.isEmpty())
    }

    @Test
    fun goalChangeStartsNextWeekAndEarlierTargetsAndMissingDaysSurvive() = runTest(dispatcher) {
        val vm = retain(GoalsViewModel(data))
        vm.selectWeek(-1)
        val earlierWeek = vm.state.value.week
        val currentTarget = data.goalVersions.value.last().target

        vm.scheduleTarget(6200)
        assertEquals(6200, vm.state.value.week.version.target)
        assertEquals(data.thisWeek + 7, vm.state.value.week.version.effectiveWeek)
        assertTrue(vm.state.value.week.days.all { it.steps == null })

        vm.selectWeek(-1)
        assertEquals(earlierWeek, vm.state.value.week)
        assertTrue(earlierWeek.days.any { it.steps == null })
        vm.selectWeek(0)
        assertEquals(currentTarget, vm.state.value.week.version.target)

        // The progress row is projected from the same reading used by the journal.
        data.addReading(HealthMetric.Steps, 5271.0, TODAY * DAY_MILLIS + 43_200_000)
        assertEquals(5271, vm.state.value.week.days.single { it.day == TODAY }.steps)
    }

    @Test
    fun chatRetriesReuseClientMessageIdWithinTheChannel() = runTest(dispatcher) {
        auth.signInDemo(CareRole.OWNER).getOrThrow()
        val vm = retain(ChatViewModel(data, auth, access, calls, locations))
        vm.send(FAMILY, "retry-1", "I have the appointment slip.")
        vm.send(FAMILY, "retry-1", "I have the appointment slip.")
        vm.send(CARE, "retry-1", "I will update the care team.")

        val family = vm.messages.value.getValue(FAMILY).filterIsInstance<ChatItem.Text>()
        assertEquals("I have the appointment slip.", family.single { it.clientMessageId == "retry-1" }.text)
        assertEquals(1, vm.messages.value.getValue(CARE).count { it.clientMessageId == "retry-1" })
        auth.signOut().getOrThrow()
        vm.send(FAMILY, "signed-out", "Hidden")
        assertFalse(vm.messages.value.getValue(FAMILY).any { it.clientMessageId == "signed-out" })
    }

    @Test
    fun chatCallsAndLocationCardsUseTheExistingFakeContracts() = runTest(dispatcher) {
        auth.signInDemo(CareRole.OWNER).getOrThrow()
        val vm = retain(ChatViewModel(data, auth, access, calls, locations))
        vm.startCall(FAMILY, CallMediaType.AUDIO)
        assertEquals(FAMILY, vm.call.value?.context?.channelId)
        assertEquals(CallMediaType.AUDIO, vm.call.value?.mediaType)
        val call = vm.messages.value.getValue(FAMILY).filterIsInstance<ChatItem.Call>().single()
        assertEquals(vm.call.value?.callId, call.callId)
        vm.endCall(FAMILY, call.callId)
        assertEquals(CallStatus.ENDED, vm.call.value?.status)
        val reopened = retain(ChatViewModel(data, auth, access, calls, locations))
        assertEquals(call, reopened.messages.value.getValue(FAMILY).filterIsInstance<ChatItem.Call>().single())
        assertEquals(CallStatus.ENDED, reopened.observeCall(call.callId).first()?.status)

        reopened.shareLocation(FAMILY)
        val card = reopened.messages.value.getValue(FAMILY).filterIsInstance<ChatItem.Location>().single()
        reopened.checkLocation(FAMILY, card.share)
        assertTrue(reopened.shareState.value is UiState.Success)
        reopened.checkLocation(CARE, card.share)
        assertTrue(reopened.shareState.value is UiState.Error)
        now = card.share.expiresAtEpochMillis
        reopened.checkLocation(FAMILY, card.share)
        assertTrue(reopened.shareState.value is UiState.Error)
    }

    @Test
    fun busyCallAndRetryKeepOneCallCardInTheCorrectChannel() = runTest(dispatcher) {
        auth.signInDemo(CareRole.OWNER).getOrThrow()
        calls.simulateBusy(G3_DEMO_CAREGIVER)
        val vm = retain(ChatViewModel(data, auth, access, calls, locations))
        repeat(2) { vm.startCall(FAMILY, CallMediaType.AUDIO, requestId = "same-attempt") }

        val card = vm.messages.value.getValue(FAMILY).filterIsInstance<ChatItem.Call>().single()
        assertEquals(CallEndReason.BUSY, vm.observeCall(card.callId).first()?.endReason)
        assertTrue(vm.messages.value.getValue(CARE).none { it is ChatItem.Call })
        assertNull(vm.observeCall("missing-call").first())
    }

    @Test
    fun callButtonsFollowAudioOnlyPolicyAndRevocation() = runTest(dispatcher) {
        auth.signInDemo(CareRole.OWNER).getOrThrow()
        access.upsertCallPolicy(
            G3_DEMO_OWNER, G3_DEMO_CAREGIVER,
            CallPolicy(
                policyId = "g3-audio-only", allowedAudio = true, allowedVideo = false,
                canInitiate = true, canReceive = true, effectiveFromEpochMillis = now - 1,
            ),
        )
        val vm = retain(ChatViewModel(data, auth, access, calls, locations))
        val states = mutableListOf<CallDecision?>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.callPermissions(FAMILY).collect { states += it }
        }
        runCurrent()
        val allowed = checkNotNull(states.last())
        assertTrue(allowed.allowedAudio)
        assertFalse(allowed.allowedVideo)

        vm.startCall(FAMILY, CallMediaType.VIDEO)
        assertTrue(vm.messages.value.getValue(FAMILY).none { it is ChatItem.Call })
        access.revokeCallPolicy(G3_DEMO_OWNER, G3_DEMO_CAREGIVER)
        runCurrent()
        assertNull(states.last())
    }

    @Test
    fun healthJournalValidatesMeasurementsBeforeAddingThem() = runTest(dispatcher) {
        val vm = retain(HealthJournalViewModel(data))
        val existing = data.health.value.size
        assertFalse(vm.add(HealthMetric.Weight, 0.0))
        assertFalse(vm.add(HealthMetric.Steps, 1.5))
        assertFalse(vm.add(HealthMetric.Sleep, 24.1))
        assertEquals(existing, data.health.value.size)
        assertTrue(vm.add(HealthMetric.Weight, 63.1))
        assertTrue(data.health.value.last().manuallyAdded)
        assertEquals(63.1, data.health.value.last().value, 0.0)
    }

    @Test
    fun visitUsesContractStatesForDeniedExpiredAndMissingRecords() = runTest(dispatcher) {
        val api = FakeG3HealthReadApi(auth, access, now)
        val vm = retain(VisitViewModel(api, api))
        auth.signInDemo(CareRole.FAMILY_CAREGIVER).getOrThrow()
        auth.setActiveProfile(G3_DEMO_PROFILE).getOrThrow()
        vm.open(G3_DEMO_PROFILE, "visit-01")
        assertEquals(UiState.Error(R.string.g3_permission), vm.state.value)

        val owner = auth.signInDemo(CareRole.OWNER).getOrThrow()
        vm.open(G3_DEMO_PROFILE, "missing")
        assertEquals(UiState.Empty, vm.state.value)

        val grant = access.listVisibleProfiles(owner.uid).getOrThrow().single { it.profileId == G3_DEMO_PROFILE }
        access.upsertGrant(grant.copy(expiresAtEpochMillis = now))
        vm.open(G3_DEMO_PROFILE, "visit-01")
        assertEquals(UiState.Error(R.string.g3_expired), vm.state.value)
    }

    private fun <T : ViewModel> retain(viewModel: T): T = viewModel.also { store.put(it.javaClass.name, it) }

    private fun entry(id: String, at: Long, unit: String, type: SourceType = SourceType.HEALTH_LOG) =
        HealthTimelineEntry(SourceRef(type, id), at, at, id, "42", unit)

    private companion object {
        const val TODAY = 20_789L
        const val FAMILY = "channel-family-01"
        const val CARE = "channel-care-01"
    }
}
