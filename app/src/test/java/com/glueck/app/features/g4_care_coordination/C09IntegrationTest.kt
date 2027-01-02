package com.glueck.app.features.g4_care_coordination

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import java.util.concurrent.atomic.AtomicInteger
import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.contracts.AccessChangedEvent
import com.glueck.app.core.contracts.AccessChecker
import com.glueck.app.core.contracts.AccessDecision
import com.glueck.app.core.contracts.CallContextRef
import com.glueck.app.core.contracts.CallDecision
import com.glueck.app.core.contracts.ProfileGrant
import com.glueck.app.core.contracts.ActiveMedication
import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.HealthTimelineEntry
import com.glueck.app.core.contracts.HealthTimelineQuery
import com.glueck.app.core.contracts.HealthTimelineSnapshot
import com.glueck.app.core.contracts.MedicationIntakeSource
import com.glueck.app.core.contracts.MedicationOccurrence
import com.glueck.app.core.contracts.MedicationProduct
import com.glueck.app.core.contracts.MedicationSnapshot
import com.glueck.app.core.contracts.MedicationSummaryProvider
import com.glueck.app.core.contracts.MedicationUseSource
import com.glueck.app.core.contracts.MedicationUseSourceKind
import com.glueck.app.core.contracts.RecordedMedicationIntake
import com.glueck.app.core.contracts.SourceRef
import com.glueck.app.core.contracts.SourceType
import com.glueck.app.core.contracts.TimelineAdapter
import com.glueck.app.core.contracts.TimelineEvent
import com.glueck.app.core.contracts.TimelineItem
import com.glueck.app.core.contracts.TimelinePage
import com.glueck.app.core.contracts.TimelineQuery
import com.glueck.app.core.contracts.TimelineWithdrawal
import com.glueck.app.core.data.DataSourceMode
import com.glueck.app.features.g4_care_coordination.data.BackendHttpResponse
import com.glueck.app.features.g4_care_coordination.data.BackendHttpTransport
import com.glueck.app.features.g4_care_coordination.data.C09CareCoordinationLogic
import com.glueck.app.features.g4_care_coordination.data.CareTaskItem
import com.glueck.app.features.g4_care_coordination.data.CareTaskStatus
import com.glueck.app.features.g4_care_coordination.data.ContactAttemptChannel
import com.glueck.app.features.g4_care_coordination.data.ContactAttemptOutcome
import com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker
import com.glueck.app.features.g4_care_coordination.data.FakeG4AccessManagementRepository
import com.glueck.app.features.g4_care_coordination.data.FakeG4CareRepository
import com.glueck.app.features.g4_care_coordination.data.GlueckBackendPushDispatcher
import com.glueck.app.features.g4_care_coordination.data.HandoffSourceKind
import com.glueck.app.features.g4_care_coordination.data.HandoffStatus
import com.glueck.app.features.g4_care_coordination.ui.S09CareTasksHandoffViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

/**
 * Deep unit tests for Issue #132 Block 1 (C09): overdue threshold boundaries, idempotent
 * FollowUpEvent + Zero-PHI T02b push deduplication, read-only C04/C07 source picking,
 * TimelineAdapter publishing, and VIEW_ONLY write blocking.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class C09IntegrationTest {

    private val utc = TimeZone.getTimeZone("UTC")
    private val viewModelStore = ViewModelStore()
    private val vmCounter = AtomicInteger(0)

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        viewModelStore.clear()
        Dispatchers.resetMain()
    }

    private fun registerVm(vm: S09CareTasksHandoffViewModel): S09CareTasksHandoffViewModel =
        ViewModelProvider(
            viewModelStore,
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T = vm as T
            },
        )["s09-${vmCounter.incrementAndGet()}", S09CareTasksHandoffViewModel::class.java]

    private fun utcMillis(year: Int, monthZeroBased: Int, day: Int, hour: Int, minute: Int): Long =
        Calendar.getInstance(utc).apply {
            set(year, monthZeroBased, day, hour, minute, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

    @Test
    fun `C09CareCoordinationLogic overdue boundaries handle grace period, DONE tasks, and invalid labels`() {
        val now = utcMillis(2027, Calendar.JANUARY, 1, 9, 45)
        val pending900 = CareTaskItem("t1", "p1", "Đo huyết áp", "Cô Mai", "09:00", "C09", CareTaskStatus.PENDING)
        val pending930 = pending900.copy(taskId = "t2", scheduledTimeLabel = "09:30")
        val pending931 = pending900.copy(taskId = "t3", scheduledTimeLabel = "09:31")
        val inProgress900 = pending900.copy(taskId = "t4", status = CareTaskStatus.IN_PROGRESS)
        val done900 = pending900.copy(taskId = "t5", status = CareTaskStatus.DONE)
        val badTime = pending900.copy(taskId = "t6", scheduledTimeLabel = "not-a-time")

        assertEquals(45L, C09CareCoordinationLogic.computeOverdueMinutes(pending900, now, timeZone = utc))
        assertEquals(15L, C09CareCoordinationLogic.computeOverdueMinutes(pending930, now, timeZone = utc))
        assertNull(C09CareCoordinationLogic.computeOverdueMinutes(pending931, now, timeZone = utc))
        assertNull(C09CareCoordinationLogic.computeOverdueMinutes(inProgress900, now, timeZone = utc))
        assertNull(C09CareCoordinationLogic.computeOverdueMinutes(done900, now, timeZone = utc))
        assertNull(C09CareCoordinationLogic.computeOverdueMinutes(badTime, now, timeZone = utc))
    }

    @Test
    fun `C09CareCoordinationLogic followUpEventId is deterministic per day and opaque-ID safe`() {
        val morning = utcMillis(2027, Calendar.JANUARY, 1, 9, 15)
        val evening = utcMillis(2027, Calendar.JANUARY, 1, 21, 0)
        val nextDay = utcMillis(2027, Calendar.JANUARY, 2, 9, 15)

        val id1 = C09CareCoordinationLogic.buildFollowUpEventId("task/with spaces", morning)
        val id2 = C09CareCoordinationLogic.buildFollowUpEventId("task/with spaces", evening)
        val idNext = C09CareCoordinationLogic.buildFollowUpEventId("task/with spaces", nextDay)

        assertEquals(id1, id2)
        assertTrue(id1 != idNext)
        assertTrue(Regex("^[A-Za-z0-9._:-]{1,128}$").matches(id1))
    }

    @Test
    fun `FakeG4CareRepository acknowledgeHandoff and recordTaskFollowUpEvent are strictly idempotent`() = runTest {
        val repo = FakeG4CareRepository()
        val handoff = repo.createAndSendHandoff(
            profileId = "p1",
            authorName = "Chị Lan",
            summary = "Bàn giao sáng",
            sourceReference = "C04 #occ-1",
            attachedSourceIds = listOf("c04:m1", "c04:m1"),
        ).getOrThrow()
        assertEquals(listOf("c04:m1"), handoff.attachedSourceIds)

        val firstAck = repo.acknowledgeHandoff(handoff.handoffId, "Cô Mai", "p1").getOrThrow()
        val secondAck = repo.acknowledgeHandoff(handoff.handoffId, "Người khác", "p1").getOrThrow()
        assertEquals(HandoffStatus.ACKNOWLEDGED, firstAck.status)
        assertEquals("Cô Mai", secondAck.acknowledgedBy)

        val fu1 = repo.recordTaskFollowUpEvent("p1", "t1", "Đo huyết áp", "Cô Mai", 30L, "c09-fu-t1-1").getOrThrow()
        val fu2 = repo.recordTaskFollowUpEvent("p1", "t1", "Đo huyết áp", "Cô Mai", 45L, "c09-fu-t1-1").getOrThrow()
        assertTrue(fu1.newlyCreated)
        assertFalse(fu2.newlyCreated)
        assertEquals(1, repo.observeFollowUpEvents("p1").first().size)
    }

    @Test
    fun `S09 ViewModel loads read-only C04 and C07 sources, sends handoff, and publishes TimelineAdapter`() = runTest {
        val repo = FakeG4CareRepository()
        val publishedEvents = mutableListOf<TimelineEvent>()
        val timeline = RecordingTimelineAdapter(publishedEvents)
        val now = utcMillis(2027, Calendar.JANUARY, 1, 10, 0)

        val vm = S09CareTasksHandoffViewModel(
            repository = repo,
            authRepository = null,
            accessRepository = FakeG4AccessManagementRepository(FakeAccessChecker()),
            accessChecker = FakeAccessChecker(),
            medicationSummaryProvider = stubMedicationProvider(now),
            healthTimelineQuery = stubHealthQuery(now),
            timelineAdapter = timeline,
            backendPushDispatcher = null,
            savedStateHandle = SavedStateHandle(mapOf("profileId" to FakeAccessChecker.DEFAULT_PROFILE_ID)),
            clock = { now },
        )
        registerVm(vm)
        val collectJob = launch { vm.uiState.collect {} }

        val state = vm.uiState.first { it.availableHandoffSources.size >= 3 }
        val medSource = state.availableHandoffSources.first { it.kind == HandoffSourceKind.MEDICATION_C04 }
        assertTrue(medSource.readOnlyBadge)
        assertTrue(medSource.subtitle.contains("Metformin"))

        assertTrue(state.selectedHandoffSources.isEmpty())
        state.availableHandoffSources.forEach { vm.onToggleHandoffSource(it.sourceId) }
        vm.onNewHandoffSummaryChanged("Tinh thần tỉnh táo")
        vm.sendNewHandoff(authorName = "Chị Lan")

        val handoffs = repo.observeHandoffs(FakeAccessChecker.DEFAULT_PROFILE_ID).first()
        val created = handoffs.first()
        assertTrue(created.sourceReference.contains("C04 #occ-01"))
        assertTrue(created.sourceReference.contains("C07 #v12"))
        assertTrue(created.summary.contains("Tinh thần tỉnh táo"))
        assertEquals(1, publishedEvents.size)
        assertEquals(SourceType.CARE_TASK, publishedEvents.first().source.sourceType)
        assertEquals(CareScope.CARE_TASKS_HANDOFF, publishedEvents.first().scope)

        collectJob.cancel()
    }

    @Test
    fun `S09 ViewModel degrades gracefully when C04 and C07 return Forbidden`() = runTest {
        val repo = FakeG4CareRepository()
        val forbiddenMed = object : MedicationSummaryProvider {
            override suspend fun currentMedications(profileId: String) =
                Result.failure<MedicationSnapshot<ActiveMedication>>(ContractError.Forbidden())
            override suspend fun upcomingIntakes(profileId: String, untilExclusiveEpochMillis: Long) =
                Result.failure<MedicationSnapshot<MedicationOccurrence>>(ContractError.Forbidden())
            override suspend fun openIntakes(profileId: String, fromInclusiveEpochMillis: Long, untilExclusiveEpochMillis: Long) =
                Result.failure<MedicationSnapshot<MedicationOccurrence>>(ContractError.Forbidden())
        }
        val forbiddenHealth = object : HealthTimelineQuery {
            override suspend fun healthTimeline(
                profileId: String,
                fromInclusiveEpochMillis: Long,
                untilExclusiveEpochMillis: Long,
            ): Result<HealthTimelineSnapshot> = Result.failure(ContractError.Forbidden())
        }

        val vm = S09CareTasksHandoffViewModel(
            repository = repo,
            authRepository = null,
            accessRepository = FakeG4AccessManagementRepository(FakeAccessChecker()),
            accessChecker = FakeAccessChecker(),
            medicationSummaryProvider = forbiddenMed,
            healthTimelineQuery = forbiddenHealth,
            timelineAdapter = null,
            backendPushDispatcher = null,
            savedStateHandle = SavedStateHandle(mapOf("profileId" to FakeAccessChecker.DEFAULT_PROFILE_ID)),
        )
        registerVm(vm)
        val collectJob = launch { vm.uiState.collect {} }

        val state = vm.uiState.first { it.contactAttempts.isNotEmpty() }
        assertTrue(state.availableHandoffSources.none { it.kind == HandoffSourceKind.MEDICATION_C04 })
        assertTrue(state.availableHandoffSources.none { it.kind == HandoffSourceKind.HEALTH_SUMMARY_C07 })
        assertEquals(1, state.availableHandoffSources.count { it.kind == HandoffSourceKind.CONTACT_ATTEMPT })

        collectJob.cancel()
    }

    @Test
    fun `C09-T06 triggerTaskFollowUp dispatches Zero-PHI T02b push once and deduplicates repeat clicks`() = runTest {
        val repo = FakeG4CareRepository()
        val postedBodies = mutableListOf<Pair<String, String>>()
        val transport = object : BackendHttpTransport {
            override suspend fun get(url: String, headers: Map<String, String>) = BackendHttpResponse(200, "{\"ok\":true}")
            override suspend fun postJson(url: String, jsonBody: String, headers: Map<String, String>): BackendHttpResponse {
                postedBodies += url to jsonBody
                return BackendHttpResponse(200, "{\"ok\":true,\"fcmSentCount\":1,\"deniedCount\":0,\"deduplicatedCount\":0}")
            }
        }
        val dispatcher = GlueckBackendPushDispatcher(
            mode = DataSourceMode.FIREBASE,
            tokenProvider = { "id-tok-test" },
            httpTransport = transport,
            configuredBaseUrlProvider = { "https://glueck.onrender.com" },
            emulatorHostProvider = { "10.0.2.2" },
            retryDelayMs = 0L,
        )
        // Local 14:30 makes seed task-02 (13:00 PENDING) clearly overdue by 90 min
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 14)
            set(Calendar.MINUTE, 30)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val vm = S09CareTasksHandoffViewModel(
            repository = repo,
            authRepository = null,
            accessRepository = FakeG4AccessManagementRepository(FakeAccessChecker()),
            accessChecker = FakeAccessChecker(),
            medicationSummaryProvider = null,
            healthTimelineQuery = null,
            timelineAdapter = null,
            backendPushDispatcher = dispatcher,
            savedStateHandle = SavedStateHandle(mapOf("profileId" to FakeAccessChecker.DEFAULT_PROFILE_ID)),
            clock = { cal.timeInMillis },
        )
        registerVm(vm)
        val collectJob = launch { vm.uiState.collect {} }

        val stateWithOverdue = vm.uiState.first { it.overdueTasks.any { o -> o.task.taskId == "task-02" } }
        assertNotNull(stateWithOverdue.overdueTasks.firstOrNull { it.task.taskId == "task-02" })

        vm.triggerTaskFollowUp("task-02")
        vm.triggerTaskFollowUp("task-02")

        assertEquals(1, postedBodies.size)
        val (url, body) = postedBodies.first()
        assertEquals("https://glueck.onrender.com/dispatchPushEvent", url)
        assertTrue(body.contains("\"eventType\":\"HELP_REQUEST_UNCLAIMED\""))
        assertTrue(body.contains("\"genericTitleKey\":\"push_title_help_request\""))
        assertFalse(body.contains("huyết áp"))
        assertFalse(body.contains("Gọi hỏi thăm"))

        collectJob.cancel()
    }

    @Test
    fun `VIEW_ONLY actor has canWrite false and cannot create tasks or send handoffs`() = runTest {
        val repo = FakeG4CareRepository()
        val readOnlyChecker = object : AccessChecker {
            override suspend fun checkAccess(
                actorId: String,
                profileId: String,
                scope: CareScope,
                action: CareAction,
                engagementId: String?,
                serverNowEpochMillis: Long?,
            ): Result<AccessDecision> = if (action == CareAction.READ) {
                Result.success(
                    AccessDecision(
                        grantId = "grant-view-only",
                        actorId = actorId,
                        profileId = profileId,
                        role = CareRole.VIEW_ONLY,
                        scope = scope,
                        action = action,
                        evaluatedAtEpochMillis = serverNowEpochMillis ?: 1_798_500_000_000L,
                        grantRevision = 1L,
                        isSimulated = true,
                    ),
                )
            } else {
                Result.failure(ContractError.Forbidden("Read-only access"))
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

        val vm = S09CareTasksHandoffViewModel(
            repository = repo,
            authRepository = null,
            accessRepository = FakeG4AccessManagementRepository(FakeAccessChecker()),
            accessChecker = readOnlyChecker,
            medicationSummaryProvider = null,
            healthTimelineQuery = null,
            timelineAdapter = null,
            backendPushDispatcher = null,
            savedStateHandle = SavedStateHandle(mapOf("profileId" to FakeAccessChecker.DEFAULT_PROFILE_ID)),
        )
        registerVm(vm)
        val collectJob = launch { vm.uiState.collect {} }

        val state = vm.uiState.first { !it.canWrite }
        assertFalse(state.canWrite)
        val beforeCount = repo.observeTasks(FakeAccessChecker.DEFAULT_PROFILE_ID).first().size
        vm.onNewTaskTitleChanged("Unauthorized task")
        vm.createTask()
        assertEquals(beforeCount, repo.observeTasks(FakeAccessChecker.DEFAULT_PROFILE_ID).first().size)

        collectJob.cancel()
    }

    private fun stubMedicationProvider(now: Long): MedicationSummaryProvider = object : MedicationSummaryProvider {
        override suspend fun currentMedications(profileId: String): Result<MedicationSnapshot<ActiveMedication>> =
            Result.success(
                MedicationSnapshot(
                    profileId = profileId,
                    items = listOf(
                        ActiveMedication(
                            medicationId = "med-01",
                            product = MedicationProduct("Metformin", "500mg", "Viên", null),
                            doseText = "1 viên sau ăn sáng",
                            source = MedicationUseSource(MedicationUseSourceKind.CONFIRMED_PRESCRIPTION, "rx-1", now),
                            lastRecordedIntake = RecordedMedicationIntake("occ-01", now - 3_600_000L, now - 3_600_000L, MedicationIntakeSource.CAREGIVER_REPORTED),
                        ),
                    ),
                    revision = 3L,
                    updatedAtEpochMillis = now,
                ),
            )

        override suspend fun upcomingIntakes(profileId: String, untilExclusiveEpochMillis: Long) =
            Result.success(MedicationSnapshot<MedicationOccurrence>(profileId, emptyList(), 3L, now))

        override suspend fun openIntakes(profileId: String, fromInclusiveEpochMillis: Long, untilExclusiveEpochMillis: Long) =
            Result.success(MedicationSnapshot<MedicationOccurrence>(profileId, emptyList(), 3L, now))
    }

    private fun stubHealthQuery(now: Long): HealthTimelineQuery = object : HealthTimelineQuery {
        override suspend fun healthTimeline(
            profileId: String,
            fromInclusiveEpochMillis: Long,
            untilExclusiveEpochMillis: Long,
        ): Result<HealthTimelineSnapshot> = Result.success(
            HealthTimelineSnapshot(
                profileId = profileId,
                fromInclusiveEpochMillis = fromInclusiveEpochMillis,
                untilExclusiveEpochMillis = untilExclusiveEpochMillis,
                entries = listOf(
                    HealthTimelineEntry(
                        source = SourceRef(SourceType.HEALTH_LOG, "log-bp-1"),
                        occurredAtEpochMillis = now - 1_800_000L,
                        recordedAtEpochMillis = now - 1_800_000L,
                        label = "Huyết áp",
                        recordedValue = "126/80",
                        unit = "mmHg",
                    ),
                ),
                revision = 12L,
                updatedAtEpochMillis = now,
            ),
        )
    }

    private class RecordingTimelineAdapter(
        private val events: MutableList<TimelineEvent>,
    ) : TimelineAdapter {
        override suspend fun publish(event: TimelineEvent): Result<TimelineItem> {
            events += event
            return Result.success(TimelineItem("tl-${events.size}", event, "uid-1", "uid-1"))
        }
        override suspend fun withdraw(withdrawal: TimelineWithdrawal) = Result.success(Unit)
        override suspend fun timeline(query: TimelineQuery) = Result.success(TimelinePage(emptyList(), null))
    }
}
