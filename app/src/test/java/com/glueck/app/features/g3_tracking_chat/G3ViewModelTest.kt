package com.glueck.app.features.g3_tracking_chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.auth.FakeAuthRepository
import com.glueck.app.core.auth.SessionCleanupRegistry
import com.glueck.app.core.contracts.CallMediaType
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
import com.glueck.app.features.g3_tracking_chat.data.G3_DEMO_PROFILE
import com.glueck.app.features.g3_tracking_chat.data.HealthMetric
import com.glueck.app.features.g3_tracking_chat.data.VisitGroup
import com.glueck.app.features.g3_tracking_chat.viewmodel.ChatViewModel
import com.glueck.app.features.g3_tracking_chat.viewmodel.GoalsViewModel
import com.glueck.app.features.g3_tracking_chat.viewmodel.VisitViewModel
import com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker
import com.glueck.app.features.g5_experience_location.data.FakeLocationShareContract
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
        val vm = retain(ChatViewModel(data, auth, calls, locations))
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
        val vm = retain(ChatViewModel(data, auth, calls, locations))
        vm.startCall(FAMILY, CallMediaType.AUDIO)
        assertEquals(FAMILY, vm.call.value?.context?.channelId)
        assertEquals(CallMediaType.AUDIO, vm.call.value?.mediaType)
        vm.endCall(FAMILY)
        assertEquals(CallStatus.ENDED, vm.call.value?.status)

        vm.shareLocation(FAMILY)
        val card = vm.messages.value.getValue(FAMILY).filterIsInstance<ChatItem.Location>().single()
        vm.checkLocation(FAMILY, card.share)
        assertTrue(vm.shareState.value is UiState.Success)
        vm.checkLocation(CARE, card.share)
        assertTrue(vm.shareState.value is UiState.Error)
        now = card.share.expiresAtEpochMillis
        vm.checkLocation(FAMILY, card.share)
        assertTrue(vm.shareState.value is UiState.Error)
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
