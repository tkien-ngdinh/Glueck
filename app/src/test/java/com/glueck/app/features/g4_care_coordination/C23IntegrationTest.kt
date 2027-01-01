package com.glueck.app.features.g4_care_coordination

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.contracts.AccessChangedEvent
import com.glueck.app.core.contracts.AccessChecker
import com.glueck.app.core.contracts.AccessDecision
import com.glueck.app.core.contracts.CallContextRef
import com.glueck.app.core.contracts.CallDecision
import com.glueck.app.core.contracts.CallPolicy
import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.HealthHistoryDraft
import com.glueck.app.core.contracts.HealthHistoryEntry
import com.glueck.app.core.contracts.Profile
import com.glueck.app.core.contracts.ProfileGrant
import com.glueck.app.core.contracts.ProfileRepository
import com.glueck.app.core.contracts.ProfileUpdate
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
import com.glueck.app.features.g4_care_coordination.data.C10ClosureBackendClient
import com.glueck.app.features.g4_care_coordination.data.C23ShiftReplacementLogic
import com.glueck.app.features.g4_care_coordination.data.EngagementCallRevokeSummary
import com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker
import com.glueck.app.features.g4_care_coordination.data.FakeG4AccessManagementRepository
import com.glueck.app.features.g4_care_coordination.data.FakeG4CareRepository
import com.glueck.app.features.g4_care_coordination.data.GlueckBackendPushDispatcher
import com.glueck.app.features.g4_care_coordination.data.ReplacementCandidate
import com.glueck.app.features.g4_care_coordination.data.ReplacementStatus
import com.glueck.app.features.g4_care_coordination.ui.S23ShiftReplacementViewModel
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.TimeZone
import java.util.concurrent.atomic.AtomicInteger

/**
 * Deep unit tests for Issue #132 Block 3 (C23): shift-bounded C02 grant scoping without
 * historical health records, C11 call policy revocation only when outgoing helper has no remaining
 * shifts, C09 handoff generation from unfinished tasks, TimelineAdapter publishing, and VIEW_ONLY
 * write blocking.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class C23IntegrationTest {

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

    private fun registerVm(vm: S23ShiftReplacementViewModel): S23ShiftReplacementViewModel =
        ViewModelProvider(
            viewModelStore,
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T = vm as T
            },
        )["s23-${vmCounter.incrementAndGet()}", S23ShiftReplacementViewModel::class.java]

    @Test
    fun `C23ShiftReplacementLogic computes same-day and overnight windows and excludes historical scopes`() {
        val utc = TimeZone.getTimeZone("UTC")
        val (dayStart, dayEnd) = C23ShiftReplacementLogic.computeShiftWindowEpochMillis(
            dayLabel = "2027-01-02",
            startHour = 14,
            endHour = 18,
            fallbackNowMillis = 0L,
            timeZone = utc,
        )
        assertEquals(4L * 3_600_000L, dayEnd - dayStart)

        val (nightStart, nightEnd) = C23ShiftReplacementLogic.computeShiftWindowEpochMillis(
            dayLabel = "2027-01-02",
            startHour = 22,
            endHour = 6,
            fallbackNowMillis = 0L,
            timeZone = utc,
        )
        assertEquals(8L * 3_600_000L, nightEnd - nightStart)

        val scopes = C23ShiftReplacementLogic.buildShiftScopedGrants(includeMedicationConfirm = true)
        assertTrue(CareScope.SUPPORT_SHIFTS in scopes)
        assertTrue(CareScope.CARE_TASKS_HANDOFF in scopes)
        assertTrue(CareScope.MEDICATION in scopes)
        C23ShiftReplacementLogic.FORBIDDEN_HISTORICAL_SCOPES.forEach { forbidden ->
            assertFalse("Must never auto-grant $forbidden during C23 handover", forbidden in scopes)
        }
    }

    @Test
    fun `confirmReplacement syncs C02 shift-bounded grant, revokes outgoing C11 call, creates C09 handoff and publishes Timeline`() = runTest {
        val now = 1_798_800_000_000L
        val checker = FakeAccessChecker()
        val accessRepo = FakeG4AccessManagementRepository(checker)
        val repo = FakeG4CareRepository()
        val oldHelperUid = "uid-helper-old"
        val newHelperUid = "uid-helper-new"

        // Seed active call policy for outgoing helper
        checker.upsertCallPolicy(
            callerAccountId = oldHelperUid,
            calleeAccountId = FakeAccessChecker.ACTOR_OWNER,
            policy = CallPolicy(
                policyId = "call-old-1",
                allowedAudio = true,
                allowedVideo = true,
                canInitiate = true,
                canReceive = true,
                effectiveFromEpochMillis = now - 3_600_000L,
                expiresAtEpochMillis = now + 86_400_000L,
                engagementId = FakeAccessChecker.DEFAULT_ENGAGEMENT_ID,
                isRevoked = false,
            ),
        )
        assertTrue(
            checker.canCall(
                oldHelperUid,
                FakeAccessChecker.ACTOR_OWNER,
                CallContextRef(profileId = FakeAccessChecker.DEFAULT_PROFILE_ID, engagementId = FakeAccessChecker.DEFAULT_ENGAGEMENT_ID),
                now,
            ).isSuccess,
        )

        val createdReq = repo.createReplacementRequest(
            profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
            engagementId = FakeAccessChecker.DEFAULT_ENGAGEMENT_ID,
            shiftId = "shift-01",
            shiftTimeLabel = "2027-01-02 · 14:00 - 18:00",
            originalHelperName = "Cô Mai",
            reason = "Bận việc gia đình",
            handoffNote = "Nhớ đo huyết áp lúc 15:30",
            scopePreview = "MEDICATION (READ, CONFIRM_INTAKE) · CARE_TASKS_HANDOFF",
            pendingTasksCount = 2,
            candidates = listOf(
                ReplacementCandidate("cand-new", "Chị Hoa", hasOverlapConflict = false, offered = false, accountId = newHelperUid, invited = true),
            ),
            shiftDayLabel = "2027-01-02",
            shiftStartHour = 14,
            shiftEndHour = 18,
            originalHelperUid = oldHelperUid,
        ).getOrThrow()
        repo.recordCandidateOffer(createdReq.requestId, "cand-new", "Nhớ đo huyết áp lúc 15:30", FakeAccessChecker.DEFAULT_PROFILE_ID).getOrThrow()

        val revokedEngagements = mutableListOf<Triple<String, String, String?>>()
        val closureClient = object : C10ClosureBackendClient {
            override suspend fun revokeEngagementCalls(
                profileId: String,
                engagementId: String,
                targetAccountId: String?,
            ): EngagementCallRevokeSummary {
                revokedEngagements += Triple(profileId, engagementId, targetAccountId)
                return EngagementCallRevokeSummary(contacted = true, revokedCallIds = listOf("call-live-1"))
            }
        }
        val pushPayloads = mutableListOf<String>()
        val pushDispatcher = GlueckBackendPushDispatcher(
            mode = DataSourceMode.FIREBASE,
            tokenProvider = { "id-tok" },
            httpTransport = object : BackendHttpTransport {
                override suspend fun get(url: String, headers: Map<String, String>) = BackendHttpResponse(200, "{\"ok\":true}")
                override suspend fun postJson(url: String, jsonBody: String, headers: Map<String, String>): BackendHttpResponse {
                    pushPayloads += jsonBody
                    return BackendHttpResponse(200, "{\"ok\":true,\"fcmSentCount\":1,\"deniedCount\":0,\"deduplicatedCount\":0}")
                }
            },
            configuredBaseUrlProvider = { "https://glueck.onrender.com" },
            emulatorHostProvider = { "10.0.2.2" },
            retryDelayMs = 0L,
        )
        val timelineEvents = mutableListOf<TimelineEvent>()
        val timeline = RecordingTimelineAdapter(timelineEvents)

        val vm = registerVm(
            S23ShiftReplacementViewModel(
                repository = repo,
                authRepository = null,
                accessRepository = accessRepo,
                accessChecker = checker,
                profileRepository = stubProfileRepo("Nguyễn Minh Anh"),
                timelineAdapter = timeline,
                closureBackendClient = closureClient,
                backendPushDispatcher = pushDispatcher,
                savedStateHandle = SavedStateHandle(
                    mapOf(
                        "profileId" to FakeAccessChecker.DEFAULT_PROFILE_ID,
                        "requestId" to createdReq.requestId,
                    ),
                ),
                clock = { now },
            ),
        )
        val job = launch { vm.uiState.collect {} }

        val loaded = vm.uiState.first { it.replacement?.requestId == createdReq.requestId && it.pendingTasks.isNotEmpty() }
        assertEquals("Nguyễn Minh Anh", loaded.profileDisplayName)
        assertFalse(loaded.oldHelperHasOtherClaimedShifts)

        vm.confirmReplacement("cand-new", loaded.replacement!!.revision)
        val doneState = vm.uiState.first { it.replacement?.status == ReplacementStatus.REPLACED }

        // 1. C02 shift-bounded grant granted to incoming helper, historical scopes strictly denied
        assertTrue(doneState.lastAccessSync?.grantSynced == true)
        assertTrue(doneState.lastAccessSync?.oldHelperCallPolicyRevoked == true)
        val (winStart, winEnd) = C23ShiftReplacementLogic.computeShiftWindowEpochMillis("2027-01-02", 14, 18, now)
        val inShiftMid = winStart + 3_600_000L
        assertTrue(
            checker.checkAccess(newHelperUid, FakeAccessChecker.DEFAULT_PROFILE_ID, CareScope.CARE_TASKS_HANDOFF, CareAction.WRITE, FakeAccessChecker.DEFAULT_ENGAGEMENT_ID, inShiftMid).isSuccess,
        )
        assertTrue(
            checker.checkAccess(newHelperUid, FakeAccessChecker.DEFAULT_PROFILE_ID, CareScope.HEALTH_TRACKING, CareAction.READ, FakeAccessChecker.DEFAULT_ENGAGEMENT_ID, inShiftMid).isFailure,
        )
        // After shift window ends, new helper's grant expires
        assertTrue(
            checker.checkAccess(newHelperUid, FakeAccessChecker.DEFAULT_PROFILE_ID, CareScope.CARE_TASKS_HANDOFF, CareAction.READ, FakeAccessChecker.DEFAULT_ENGAGEMENT_ID, winEnd + 1_000L).isFailure,
        )

        // 2. Outgoing helper's C11 call policy is revoked and Render disconnect + CALL_REVOKED push fired
        assertTrue(
            checker.canCall(
                oldHelperUid,
                FakeAccessChecker.ACTOR_OWNER,
                CallContextRef(profileId = FakeAccessChecker.DEFAULT_PROFILE_ID, engagementId = FakeAccessChecker.DEFAULT_ENGAGEMENT_ID),
                now,
            ).isFailure,
        )
        assertEquals(1, revokedEngagements.size)
        assertEquals(oldHelperUid, revokedEngagements.first().third)
        assertTrue(pushPayloads.any { it.contains("\"eventType\":\"CALL_REVOKED\"") && it.contains(oldHelperUid) })

        // 3. C09 append-only handoff generated including unfinished tasks
        val latestHandoff = repo.observeHandoffs(FakeAccessChecker.DEFAULT_PROFILE_ID).first().first()
        assertEquals("C23 · shift-01", latestHandoff.sourceReference)
        assertTrue(latestHandoff.summary.contains("Chị Hoa"))
        assertTrue(latestHandoff.summary.contains("Việc dở dang"))

        // 4. TimelineAdapter published handover event
        assertEquals(1, timelineEvents.size)
        assertEquals(SourceType.CARE_TASK, timelineEvents.first().source.sourceType)

        job.cancel()
    }

    @Test
    fun `confirmReplacement keeps outgoing helper C11 call policy when they still hold another claimed shift`() = runTest {
        val now = 1_798_800_000_000L
        val checker = FakeAccessChecker()
        val accessRepo = FakeG4AccessManagementRepository(checker)
        val repo = FakeG4CareRepository()
        // Claim shift-03 for Cô Mai so she holds TWO shifts (shift-01 & shift-03)
        repo.claimShift("shift-03", "Cô Mai", FakeAccessChecker.DEFAULT_ENGAGEMENT_ID, FakeAccessChecker.DEFAULT_PROFILE_ID).getOrThrow()

        val oldHelperUid = "uid-co-mai"
        val newHelperUid = "uid-chi-hoa"
        checker.upsertCallPolicy(
            callerAccountId = oldHelperUid,
            calleeAccountId = FakeAccessChecker.ACTOR_OWNER,
            policy = CallPolicy("call-keep", true, true, true, true, now - 1_000L, now + 86_400_000L, FakeAccessChecker.DEFAULT_ENGAGEMENT_ID, false),
        )
        val req = repo.createReplacementRequest(
            profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
            engagementId = FakeAccessChecker.DEFAULT_ENGAGEMENT_ID,
            shiftId = "shift-01",
            shiftTimeLabel = "2026-12-08 · 14:00 - 18:00",
            originalHelperName = "Cô Mai",
            reason = "Bận buổi chiều",
            handoffNote = "",
            scopePreview = "CARE_TASKS_HANDOFF",
            pendingTasksCount = 1,
            candidates = listOf(ReplacementCandidate("cand-h", "Chị Hoa", false, false, newHelperUid, true)),
            shiftDayLabel = "2026-12-08",
            shiftStartHour = 14,
            shiftEndHour = 18,
            originalHelperUid = oldHelperUid,
        ).getOrThrow()
        repo.recordCandidateOffer(req.requestId, "cand-h", "", FakeAccessChecker.DEFAULT_PROFILE_ID).getOrThrow()

        var revokeCallsCount = 0
        val closureClient = object : C10ClosureBackendClient {
            override suspend fun revokeEngagementCalls(
                profileId: String,
                engagementId: String,
                targetAccountId: String?,
            ): EngagementCallRevokeSummary {
                revokeCallsCount++
                return EngagementCallRevokeSummary(contacted = true)
            }
        }

        val vm = registerVm(
            S23ShiftReplacementViewModel(
                repository = repo,
                authRepository = null,
                accessRepository = accessRepo,
                accessChecker = checker,
                profileRepository = null,
                timelineAdapter = null,
                closureBackendClient = closureClient,
                backendPushDispatcher = null,
                savedStateHandle = SavedStateHandle(mapOf("profileId" to FakeAccessChecker.DEFAULT_PROFILE_ID, "requestId" to req.requestId)),
                clock = { now },
            ),
        )
        val job = launch { vm.uiState.collect {} }

        val state = vm.uiState.first { it.replacement?.requestId == req.requestId && it.oldHelperHasOtherClaimedShifts }
        assertTrue(state.oldHelperHasOtherClaimedShifts)

        vm.confirmReplacement("cand-h", state.replacement!!.revision)
        val confirmed = vm.uiState.first { it.replacement?.status == ReplacementStatus.REPLACED }

        assertFalse(confirmed.lastAccessSync?.oldHelperCallPolicyRevoked == true)
        assertEquals(0, revokeCallsCount)
        assertTrue(
            checker.canCall(
                oldHelperUid,
                FakeAccessChecker.ACTOR_OWNER,
                CallContextRef(profileId = FakeAccessChecker.DEFAULT_PROFILE_ID, engagementId = FakeAccessChecker.DEFAULT_ENGAGEMENT_ID),
                now,
            ).isSuccess,
        )
        job.cancel()
    }

    @Test
    fun `VIEW_ONLY actor has canWrite false and cannot submit or confirm shift replacement`() = runTest {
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
                Result.success(AccessDecision("g-ro", actorId, profileId, CareRole.VIEW_ONLY, scope, action, 1L, 1L, true))
            } else {
                Result.failure(ContractError.Forbidden("Read-only"))
            }

            override suspend fun listVisibleProfiles(actorId: String, requiredScope: CareScope?, serverNowEpochMillis: Long?) =
                Result.success(emptyList<ProfileGrant>())
            override suspend fun canCall(callerAccountId: String, calleeAccountId: String, context: CallContextRef?, serverNowEpochMillis: Long?) =
                Result.failure<CallDecision>(ContractError.Forbidden())
            override suspend fun canReceiveCall(callerAccountId: String, calleeAccountId: String, context: CallContextRef?, serverNowEpochMillis: Long?) =
                Result.failure<CallDecision>(ContractError.Forbidden())
            override fun observeAccessChanged(actorId: String): Flow<AccessChangedEvent> = emptyFlow()
        }

        val vm = registerVm(
            S23ShiftReplacementViewModel(
                repository = repo,
                authRepository = null,
                accessRepository = null,
                accessChecker = readOnlyChecker,
                profileRepository = null,
                timelineAdapter = null,
                closureBackendClient = null,
                backendPushDispatcher = null,
                savedStateHandle = SavedStateHandle(mapOf("requestId" to "shift-req-01")),
            ),
        )
        val job = launch { vm.uiState.collect {} }

        val state = vm.uiState.first { !it.canWrite && it.replacement != null }
        assertFalse(state.canWrite)
        assertFalse(state.canSubmitReplacementOffer)
        assertFalse(state.canManageReplacement)
        vm.sendReplacementOfferForSelected()
        assertEquals(ReplacementStatus.OPEN, repo.observeReplacement("shift-req-01").first()?.status)
        job.cancel()
    }

    private fun stubProfileRepo(name: String): ProfileRepository = object : ProfileRepository {
        private val p = Profile(FakeAccessChecker.DEFAULT_PROFILE_ID, FakeAccessChecker.DEFAULT_HOUSEHOLD_ID, name, 1950, 1L, FakeAccessChecker.ACTOR_OWNER, 1L)
        override suspend fun visibleProfiles() = Result.success(listOf(p))
        override suspend fun profile(profileId: String) = Result.success(p)
        override suspend fun updateProfile(profileId: String, baseRevision: Long, update: ProfileUpdate) = Result.success(p)
        override suspend fun healthHistory(profileId: String) = Result.success(emptyList<HealthHistoryEntry>())
        override suspend fun saveHealthHistory(profileId: String, draft: HealthHistoryDraft, baseRevision: Long?) =
            Result.failure<HealthHistoryEntry>(ContractError.Forbidden())
        override suspend fun healthHistoryRevisions(profileId: String, entryId: String) = Result.success(emptyList<HealthHistoryEntry>())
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
