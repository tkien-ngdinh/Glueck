package com.glueck.app.features.g4_care_coordination.ui

import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.glueck.app.R
import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.auth.FakeAuthRepository
import com.glueck.app.core.auth.SessionCleanupRegistry
import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.contracts.AccessChecker
import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.ProfileGrant
import com.glueck.app.features.g4_care_coordination.data.CareAssetItem
import com.glueck.app.features.g4_care_coordination.data.CareHandoffItem
import com.glueck.app.features.g4_care_coordination.data.CareTaskItem
import com.glueck.app.features.g4_care_coordination.data.CreateGrantRequest
import com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker
import com.glueck.app.features.g4_care_coordination.data.FakeG4AccessManagementRepository
import com.glueck.app.features.g4_care_coordination.data.G4AccessManagementRepository
import com.glueck.app.features.g4_care_coordination.data.G4RecentSessionRegistry
import com.glueck.app.features.g4_care_coordination.data.G4CareRepository
import com.glueck.app.features.g4_care_coordination.data.ReplacementCandidate
import com.glueck.app.features.g4_care_coordination.data.ReplacementStatus
import com.glueck.app.features.g4_care_coordination.data.ShiftReplacementItem
import com.glueck.app.features.g4_care_coordination.data.SupportEngagementItem
import com.glueck.app.features.g4_care_coordination.data.SupportEventItem
import com.glueck.app.features.g4_care_coordination.data.SupportEventType
import com.glueck.app.features.g4_care_coordination.data.SupportShiftItem
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import javax.inject.Inject

/**
 * Feedback message wrapper carrying string resource IDs so UI remains 100% localized VI/EN.
 */
data class G4FeedbackMessage(
    @param:StringRes val messageRes: Int,
    val isError: Boolean = false,
)

private fun mapG4ErrorFeedback(
    error: Throwable,
    @StringRes defaultRes: Int = R.string.g4_common_err_action_failed,
): G4FeedbackMessage = when (error) {
    is ContractError.Unauthenticated -> G4FeedbackMessage(R.string.g4_common_err_unauthenticated, isError = true)
    is ContractError.Forbidden,
    is ContractError.Expired,
        -> G4FeedbackMessage(R.string.g4_common_err_forbidden, isError = true)
    is ContractError.NotFound -> G4FeedbackMessage(R.string.g4_common_not_found, isError = true)
    else -> G4FeedbackMessage(defaultRes, isError = true)
}

// ============================================================================
// S02: Access Sharing & RBAC (C02) — Decoupled Health/Care Scopes vs Inventory vs CallPolicy
// ============================================================================

data class S02UiState(
    val profileId: String = FakeAccessChecker.DEFAULT_PROFILE_ID,
    val householdId: String = FakeAccessChecker.DEFAULT_HOUSEHOLD_ID,
    val currentActorUid: String = "",
    val currentActorDisplayName: String = "",
    val currentActorRole: CareRole? = null,
    val grants: List<ProfileGrant> = emptyList(),
    val quickFillUids: Map<CareRole, String> = emptyMap(),
    val inviteeNameInput: String = "",
    val purposeInput: String = "",
    val selectedRole: CareRole = CareRole.FAMILY_CAREGIVER,
    val ttlDays: Int = 7,
    val includeHealthRead: Boolean = true,
    val includeMedicationConfirm: Boolean = true,
    val includeCareTasksHandoff: Boolean = false,
    val includeInventoryScope: Boolean = false,
    val includeCallPolicy: Boolean = false,
    val careTasksAccessAllowed: Boolean? = null,
    val medicationAccessAllowed: Boolean? = null,
    val feedback: G4FeedbackMessage? = null,
)

@HiltViewModel
class S02AccessSharingViewModel internal constructor(
    private val accessRepository: G4AccessManagementRepository,
    private val accessChecker: AccessChecker,
    private val authRepository: AuthRepository,
    savedStateHandle: SavedStateHandle,
    private val recentSessionRegistry: G4RecentSessionRegistry,
    private val clock: () -> Long,
) : ViewModel() {

    @Inject
    constructor(
        accessRepository: G4AccessManagementRepository,
        accessChecker: AccessChecker,
        authRepository: AuthRepository,
        savedStateHandle: SavedStateHandle,
        recentSessionRegistry: G4RecentSessionRegistry,
    ) : this(
        accessRepository = accessRepository,
        accessChecker = accessChecker,
        authRepository = authRepository,
        savedStateHandle = savedStateHandle,
        recentSessionRegistry = recentSessionRegistry,
        clock = { System.currentTimeMillis() },
    )

    internal constructor(
        accessRepository: G4AccessManagementRepository,
        accessChecker: AccessChecker,
        authRepository: AuthRepository,
        savedStateHandle: SavedStateHandle,
        clock: () -> Long,
    ) : this(
        accessRepository = accessRepository,
        accessChecker = accessChecker,
        authRepository = authRepository,
        savedStateHandle = savedStateHandle,
        recentSessionRegistry = G4RecentSessionRegistry(),
        clock = clock,
    )

    private val routeProfileId: String =
        savedStateHandle.get<String>("profileId") ?: FakeAccessChecker.DEFAULT_PROFILE_ID

    private val _uiState = MutableStateFlow(S02UiState(profileId = routeProfileId))
    val uiState: StateFlow<S02UiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            authRepository.currentSession.collect { session ->
                if (session.isSignedIn && session.uid.isNotBlank()) {
                    recentSessionRegistry.record(session.defaultRole, session.uid)
                    if (session.defaultRole == CareRole.OWNER) {
                        accessRepository.ensureOwnerProfileExists(_uiState.value.profileId)
                    }
                }
                val currentUid = if (session.isSignedIn) session.uid else ""
                _uiState.update {
                    it.copy(
                        currentActorUid = currentUid,
                        currentActorDisplayName = if (session.isSignedIn) session.displayName else "",
                        currentActorRole = if (session.isSignedIn) session.defaultRole else null,
                        quickFillUids = recentSessionRegistry.recentActors.value.byRole.filterValues { uid -> uid != currentUid },
                        careTasksAccessAllowed = null,
                        medicationAccessAllowed = null,
                        feedback = null,
                    )
                }
                refreshGrants()
            }
        }
        viewModelScope.launch {
            recentSessionRegistry.recentActors.collect { actors ->
                val currentUid = _uiState.value.currentActorUid
                _uiState.update {
                    it.copy(quickFillUids = actors.byRole.filterValues { uid -> uid != currentUid })
                }
            }
        }
    }

    /** Reloads grants for the active profile and household from [accessRepository]. */
    fun refreshGrants() {
        viewModelScope.launch {
            val state = _uiState.value
            accessRepository.listGrants(state.profileId, state.householdId).fold(
                onSuccess = { grants ->
                    _uiState.update { it.copy(grants = grants) }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(grants = emptyList(), feedback = mapG4ErrorFeedback(error))
                    }
                },
            )
        }
    }

    fun onInviteeChanged(value: String) = _uiState.update { it.copy(inviteeNameInput = value, feedback = null) }
    fun onPurposeChanged(value: String) = _uiState.update { it.copy(purposeInput = value, feedback = null) }
    fun onHouseholdIdChanged(value: String) {
        _uiState.update { it.copy(householdId = value, feedback = null) }
        refreshGrants()
    }
    fun onRoleSelected(role: CareRole) = _uiState.update { it.copy(selectedRole = role) }
    fun onTtlDaysSelected(days: Int) = _uiState.update { it.copy(ttlDays = days) }
    fun onToggleHealthRead(enabled: Boolean) = _uiState.update { it.copy(includeHealthRead = enabled) }
    fun onToggleMedicationConfirm(enabled: Boolean) = _uiState.update { it.copy(includeMedicationConfirm = enabled) }
    fun onToggleCareTasksHandoff(enabled: Boolean) = _uiState.update { it.copy(includeCareTasksHandoff = enabled) }
    fun onToggleInventoryScope(enabled: Boolean) = _uiState.update { it.copy(includeInventoryScope = enabled) }
    fun onToggleCallPolicy(enabled: Boolean) = _uiState.update { it.copy(includeCallPolicy = enabled) }

    /**
     * Grants scoped access (profile/care scopes, household inventory, and/or CallPolicy) via [accessRepository].
     */
    fun createGrant() {
        val state = _uiState.value
        val granteeId = state.inviteeNameInput.trim()
        val purpose = state.purposeInput.trim()
        val targetHouseholdId = state.householdId.trim()

        if (granteeId.isEmpty() || purpose.isEmpty()) {
            _uiState.update {
                it.copy(feedback = G4FeedbackMessage(R.string.g4_s02_err_missing_fields, isError = true))
            }
            return
        }
        if (state.includeInventoryScope && targetHouseholdId.isEmpty()) {
            _uiState.update {
                it.copy(feedback = G4FeedbackMessage(R.string.g4_s02_err_missing_household, isError = true))
            }
            return
        }
        val hasAnySelection = state.includeHealthRead ||
                state.includeMedicationConfirm ||
                state.includeCareTasksHandoff ||
                state.includeInventoryScope ||
                state.includeCallPolicy
        if (!hasAnySelection) {
            _uiState.update {
                it.copy(feedback = G4FeedbackMessage(R.string.g4_s02_err_no_permission_selected, isError = true))
            }
            return
        }

        viewModelScope.launch {
            val request = CreateGrantRequest(
                profileId = state.profileId,
                householdId = targetHouseholdId,
                granteeAccountId = granteeId,
                role = state.selectedRole,
                purpose = purpose,
                ttlDays = state.ttlDays,
                includeHealthRead = state.includeHealthRead,
                includeMedicationConfirm = state.includeMedicationConfirm,
                includeCareTasksHandoff = state.includeCareTasksHandoff,
                includeInventoryScope = state.includeInventoryScope,
                includeCallPolicy = state.includeCallPolicy,
            )
            accessRepository.createGrant(request, clock()).fold(
                onSuccess = { refreshed ->
                    _uiState.update {
                        it.copy(
                            grants = refreshed,
                            inviteeNameInput = "",
                            purposeInput = "",
                            feedback = G4FeedbackMessage(R.string.g4_s02_msg_grant_created),
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update { it.copy(feedback = mapG4ErrorFeedback(error)) }
                },
            )
        }
    }

    /** Partially revokes a single [CareScope] while keeping remaining scopes and [CallPolicy] intact. */
    fun revokeSingleScope(grantId: String, scope: CareScope) {
        val target = _uiState.value.grants.firstOrNull { it.grantId == grantId } ?: return
        viewModelScope.launch {
            accessRepository.revokeSingleScope(target, scope).fold(
                onSuccess = {
                    val state = _uiState.value
                    val refreshed = accessRepository.listGrants(state.profileId, state.householdId)
                        .getOrDefault(state.grants)
                    _uiState.update {
                        it.copy(
                            grants = refreshed,
                            feedback = G4FeedbackMessage(R.string.g4_s02_msg_scope_revoked),
                        )
                    }
                },
                onFailure = { error ->
                    val state = _uiState.value
                    val refreshed = if (error is ContractError.Conflict || error is ContractError.Expired) {
                        accessRepository.listGrants(state.profileId, state.householdId).getOrDefault(state.grants)
                    } else {
                        state.grants
                    }
                    _uiState.update { it.copy(grants = refreshed, feedback = mapG4ErrorFeedback(error)) }
                },
            )
        }
    }

    /** Revokes only the [CallPolicy] independently of medical data scopes. */
    fun revokeCallPolicyOnly(grant: ProfileGrant) {
        viewModelScope.launch {
            accessRepository.revokeCallPolicyOnly(grant).fold(
                onSuccess = {
                    val state = _uiState.value
                    val refreshed = accessRepository.listGrants(state.profileId, state.householdId)
                        .getOrDefault(state.grants)
                    _uiState.update {
                        it.copy(
                            grants = refreshed,
                            feedback = G4FeedbackMessage(R.string.g4_s02_msg_call_revoked),
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update { it.copy(feedback = mapG4ErrorFeedback(error)) }
                },
            )
        }
    }

    /** Fully revokes a grant (profile or household inventory) and its attached [CallPolicy]. */
    fun revokeFullGrant(grantId: String) {
        val target = _uiState.value.grants.firstOrNull { it.grantId == grantId } ?: return
        viewModelScope.launch {
            accessRepository.revokeFullGrant(target).fold(
                onSuccess = {
                    val state = _uiState.value
                    val refreshed = accessRepository.listGrants(state.profileId, state.householdId)
                        .getOrDefault(state.grants)
                    _uiState.update {
                        it.copy(
                            grants = refreshed,
                            feedback = G4FeedbackMessage(R.string.g4_s02_msg_grant_revoked),
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update { it.copy(feedback = mapG4ErrorFeedback(error)) }
                },
            )
        }
    }

    /**
     * Checks current signed-in actor's backend access on C09 (`CARE_TASKS_HANDOFF`) vs C04 (`MEDICATION`)
     * via [AccessChecker] to demonstrate in-scope vs out-of-scope enforcement for two-account E2E tests.
     */
    fun verifyBackendAccess() {
        val session = authRepository.currentSession.value
        if (!session.isSignedIn || session.uid.isBlank()) {
            _uiState.update {
                it.copy(feedback = G4FeedbackMessage(R.string.g4_common_err_unauthenticated, isError = true))
            }
            return
        }
        val profileId = _uiState.value.profileId
        viewModelScope.launch {
            val careResult = accessChecker.checkAccess(
                actorId = session.uid,
                profileId = profileId,
                scope = CareScope.CARE_TASKS_HANDOFF,
                action = CareAction.READ,
            )
            val medResult = accessChecker.checkAccess(
                actorId = session.uid,
                profileId = profileId,
                scope = CareScope.MEDICATION,
                action = CareAction.READ,
            )
            val nonPolicyError = listOfNotNull(careResult.exceptionOrNull(), medResult.exceptionOrNull())
                .firstOrNull { it !is ContractError.Forbidden && it !is ContractError.Expired }
            _uiState.update {
                it.copy(
                    careTasksAccessAllowed = careResult.isSuccess,
                    medicationAccessAllowed = medResult.isSuccess,
                    feedback = nonPolicyError?.let { err -> mapG4ErrorFeedback(err) },
                )
            }
        }
    }
}

// ============================================================================
// S09: Care Tasks & Append-Only Handoffs (C09)
// ============================================================================

data class S09UiState(
    val profileId: String = FakeAccessChecker.DEFAULT_PROFILE_ID,
    val currentActorDisplayName: String = "",
    val currentActorRole: CareRole? = null,
    val tasks: List<CareTaskItem> = emptyList(),
    val handoffs: List<CareHandoffItem> = emptyList(),
    val supportEvents: List<SupportEventItem> = emptyList(),
    val newTaskTitle: String = "",
    val newTaskAssignee: String = "",
    val newTaskTime: String = "09:00",
    val newHandoffSummary: String = "",
    val newEventTitle: String = "",
    val newEventDetail: String = "",
    val addendumDrafts: Map<String, String> = emptyMap(),
    val feedback: G4FeedbackMessage? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class S09CareTasksHandoffViewModel @Inject constructor(
    private val repository: G4CareRepository,
    private val authRepository: AuthRepository,
    private val accessRepository: G4AccessManagementRepository,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    internal constructor(
        repository: G4CareRepository,
        authRepository: AuthRepository,
        savedStateHandle: SavedStateHandle,
    ) : this(
        repository = repository,
        authRepository = authRepository,
        accessRepository = FakeG4AccessManagementRepository(FakeAccessChecker()),
        savedStateHandle = savedStateHandle,
    )

    private val profileId: String =
        savedStateHandle.get<String>("profileId") ?: FakeAccessChecker.DEFAULT_PROFILE_ID

    private val draftState = MutableStateFlow(S09UiState(profileId = profileId))

    private val sessionKeyFlow = authRepository.currentSession
        .map { if (it.isSignedIn) it.uid else "" }
        .distinctUntilChanged()

    private val tasksFlow = sessionKeyFlow.flatMapLatest {
        flow {
            draftState.update { it.copy(feedback = null) }
            val session = authRepository.currentSession.value
            if (session.isSignedIn && session.defaultRole == CareRole.OWNER) {
                accessRepository.ensureOwnerProfileExists(profileId)
            }
            emitAll(
                repository.observeTasks(profileId).catch { error ->
                    draftState.update { it.copy(feedback = mapG4ErrorFeedback(error)) }
                    emit(emptyList())
                },
            )
        }
    }

    private val handoffsFlow = sessionKeyFlow.flatMapLatest {
        flow {
            val session = authRepository.currentSession.value
            if (session.isSignedIn && session.defaultRole == CareRole.OWNER) {
                accessRepository.ensureOwnerProfileExists(profileId)
            }
            emitAll(
                repository.observeHandoffs(profileId).catch { error ->
                    draftState.update { it.copy(feedback = mapG4ErrorFeedback(error)) }
                    emit(emptyList())
                },
            )
        }
    }

    private val supportEventsFlow = sessionKeyFlow.flatMapLatest {
        flow {
            val session = authRepository.currentSession.value
            if (session.isSignedIn && session.defaultRole == CareRole.OWNER) {
                accessRepository.ensureOwnerProfileExists(profileId)
            }
            emitAll(
                repository.observeSupportEvents(profileId, engagementId = null).catch {
                    emit(emptyList())
                },
            )
        }
    }

    val uiState: StateFlow<S09UiState> = combine(
        tasksFlow,
        handoffsFlow,
        supportEventsFlow,
        authRepository.currentSession,
        draftState,
    ) { tasks, handoffs, supportEvents, session, local ->
        local.copy(
            currentActorDisplayName = if (session.isSignedIn) session.displayName else "",
            currentActorRole = if (session.isSignedIn) session.defaultRole else null,
            tasks = tasks,
            handoffs = handoffs,
            supportEvents = supportEvents,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = S09UiState(profileId = profileId),
    )

    fun onNewTaskTitleChanged(value: String) =
        draftState.update { it.copy(newTaskTitle = value, feedback = null) }

    fun onNewTaskAssigneeChanged(value: String) =
        draftState.update { it.copy(newTaskAssignee = value, feedback = null) }

    fun onNewTaskTimeChanged(value: String) =
        draftState.update { it.copy(newTaskTime = value, feedback = null) }

    fun onNewHandoffSummaryChanged(value: String) =
        draftState.update { it.copy(newHandoffSummary = value, feedback = null) }

    fun onAddendumDraftChanged(handoffId: String, value: String) =
        draftState.update {
            it.copy(addendumDrafts = it.addendumDrafts + (handoffId to value), feedback = null)
        }

    /** Creates and assigns a new care task persisted in [repository]. */
    fun createTask() {
        val draft = draftState.value
        if (draft.newTaskTitle.trim().isEmpty()) {
            draftState.update {
                it.copy(feedback = G4FeedbackMessage(R.string.g4_s09_err_blank_task, isError = true))
            }
            return
        }
        viewModelScope.launch {
            repository.createTask(
                profileId = profileId,
                title = draft.newTaskTitle,
                assigneeName = draft.newTaskAssignee,
                scheduledTimeLabel = draft.newTaskTime,
            ).fold(
                onSuccess = {
                    draftState.update {
                        it.copy(
                            newTaskTitle = "",
                            newTaskAssignee = "",
                            feedback = G4FeedbackMessage(R.string.g4_s09_msg_task_created),
                        )
                    }
                },
                onFailure = { error ->
                    draftState.update {
                        it.copy(feedback = mapG4ErrorFeedback(error, R.string.g4_s09_err_blank_task))
                    }
                },
            )
        }
    }

    fun advanceTask(taskId: String, actorName: String = resolvedActorName("Quỳnh")) {
        viewModelScope.launch {
            repository.advanceTaskStatus(taskId, actorName, profileId).fold(
                onSuccess = {
                    draftState.update { it.copy(feedback = G4FeedbackMessage(R.string.g4_s09_msg_task_updated)) }
                },
                onFailure = { error ->
                    draftState.update { it.copy(feedback = mapG4ErrorFeedback(error)) }
                },
            )
        }
    }

    fun sendNewHandoff(authorName: String = resolvedActorName("Quỳnh")) {
        val summary = draftState.value.newHandoffSummary
        viewModelScope.launch {
            repository.createAndSendHandoff(profileId, authorName, summary, "C09").fold(
                onSuccess = {
                    draftState.update {
                        it.copy(
                            newHandoffSummary = "",
                            feedback = G4FeedbackMessage(R.string.g4_s09_msg_handoff_sent),
                        )
                    }
                },
                onFailure = { error ->
                    draftState.update {
                        it.copy(feedback = mapG4ErrorFeedback(error, R.string.g4_s09_err_blank_note))
                    }
                },
            )
        }
    }

    fun acknowledgeHandoff(handoffId: String, receiverName: String = resolvedActorName("Cô Mai")) {
        viewModelScope.launch {
            repository.acknowledgeHandoff(handoffId, receiverName, profileId).fold(
                onSuccess = {
                    draftState.update { it.copy(feedback = G4FeedbackMessage(R.string.g4_s09_msg_handoff_ack)) }
                },
                onFailure = { error ->
                    draftState.update { it.copy(feedback = mapG4ErrorFeedback(error)) }
                },
            )
        }
    }

    /** Appends an immutable addendum line to an existing handoff without modifying original text. */
    fun appendAddendum(handoffId: String, authorName: String = resolvedActorName("Quỳnh")) {
        val note = draftState.value.addendumDrafts[handoffId].orEmpty()
        viewModelScope.launch {
            repository.appendHandoffAddendum(handoffId, authorName, note, profileId).fold(
                onSuccess = {
                    draftState.update {
                        it.copy(
                            addendumDrafts = it.addendumDrafts - handoffId,
                            feedback = G4FeedbackMessage(R.string.g4_s09_msg_addendum_appended),
                        )
                    }
                },
                onFailure = { error ->
                    draftState.update {
                        it.copy(feedback = mapG4ErrorFeedback(error, R.string.g4_s09_err_blank_note))
                    }
                },
            )
        }
    }

    fun onNewEventTitleChanged(value: String) =
        draftState.update { it.copy(newEventTitle = value, feedback = null) }

    fun onNewEventDetailChanged(value: String) =
        draftState.update { it.copy(newEventDetail = value, feedback = null) }

    /** Appends a C10 community/coordination event visible under C02 permissions. */
    fun postCommunityEvent(actorName: String = resolvedActorName("Quỳnh")) {
        val draft = draftState.value
        if (draft.newEventTitle.trim().isEmpty()) {
            draftState.update {
                it.copy(feedback = G4FeedbackMessage(R.string.g4_c10_err_blank_event, isError = true))
            }
            return
        }
        viewModelScope.launch {
            repository.postSupportEvent(
                profileId = profileId,
                engagementId = null,
                eventType = SupportEventType.COMMUNITY_NOTE,
                title = draft.newEventTitle,
                detail = draft.newEventDetail,
                actorName = actorName,
            ).fold(
                onSuccess = {
                    draftState.update {
                        it.copy(
                            newEventTitle = "",
                            newEventDetail = "",
                            feedback = G4FeedbackMessage(R.string.g4_c10_msg_event_posted),
                        )
                    }
                },
                onFailure = { error ->
                    draftState.update { it.copy(feedback = mapG4ErrorFeedback(error)) }
                },
            )
        }
    }

    private fun resolvedActorName(fallback: String): String {
        val session = authRepository.currentSession.value
        return if (session.isSignedIn && session.displayName.isNotBlank()) session.displayName else fallback
    }
}

// ============================================================================
// S10: Support Engagements & Shift Allocation (C10)
// ============================================================================

/**
 * Day selector option for S10 shift scheduling.
 *
 * @property dowLabel Short Vietnamese weekday label (e.g. "T5", "CN").
 * @property dayNumber Day-of-month display label (e.g. "17").
 * @property isoDate ISO-8601 date included in proposal summaries.
 */
data class S10DayOption(
    val dowLabel: String,
    val dayNumber: String,
    val isoDate: String,
)

/**
 * Dynamic day generator and time-slot options shared between [S10SupportShiftsViewModel] and S10 UI.
 */
object S10ScheduleDefaults {
    const val SCHEDULE_TAG_PREFIX = " · [Lịch đề xuất: "
    val timeSlots: List<String> = listOf("17:30", "18:00", "18:30")

    /**
     * Generates [count] consecutive [S10DayOption] items starting from [startEpochMillis]
     * so proposed dates never point to past days.
     *
     * @param startEpochMillis Reference epoch milliseconds (defaults to current system time).
     * @param count Number of consecutive days to build (defaults to 5).
     * @return Ordered list of upcoming [S10DayOption] entries.
     */
    fun buildDayOptions(
        startEpochMillis: Long = System.currentTimeMillis(),
        count: Int = 5,
    ): List<S10DayOption> {
        val isoFormatter = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val cal = Calendar.getInstance().apply { timeInMillis = startEpochMillis }
        return List(count) { offset ->
            if (offset > 0) cal.add(Calendar.DAY_OF_MONTH, 1)
            val dow = when (cal.get(Calendar.DAY_OF_WEEK)) {
                Calendar.MONDAY -> "T2"
                Calendar.TUESDAY -> "T3"
                Calendar.WEDNESDAY -> "T4"
                Calendar.THURSDAY -> "T5"
                Calendar.FRIDAY -> "T6"
                Calendar.SATURDAY -> "T7"
                else -> "CN"
            }
            S10DayOption(
                dowLabel = dow,
                dayNumber = cal.get(Calendar.DAY_OF_MONTH).toString(),
                isoDate = isoFormatter.format(cal.time),
            )
        }
    }
}

data class S10UiState(
    val profileId: String = FakeAccessChecker.DEFAULT_PROFILE_ID,
    val engagementId: String = FakeAccessChecker.DEFAULT_ENGAGEMENT_ID,
    val engagement: SupportEngagementItem? = null,
    val shifts: List<SupportShiftItem> = emptyList(),
    val supportEvents: List<SupportEventItem> = emptyList(),
    val dayOptions: List<S10DayOption> = S10ScheduleDefaults.buildDayOptions(),
    val selectedDayIndex: Int = 0,
    val selectedTimeIndex: Int = 1,
    val repeatWeekdays: Boolean = true,
    val counterProposalInput: String = "",
    val newHelperNameInput: String = "",
    val newScopeSummaryInput: String = "SUPPORT_SHIFTS (READ, WRITE) · CARE_TASKS_HANDOFF (READ, WRITE)",
    val newPeriodLabelInput: String = "20/12 - 27/12/2026",
    val newEventTitleInput: String = "",
    val newEventDetailInput: String = "",
    val feedback: G4FeedbackMessage? = null,
) {
    val selectedDay: S10DayOption
        get() = dayOptions.getOrElse(selectedDayIndex) {
            dayOptions.firstOrNull() ?: S10ScheduleDefaults.buildDayOptions().first()
        }

    val selectedTime: String
        get() = S10ScheduleDefaults.timeSlots.getOrElse(selectedTimeIndex) {
            S10ScheduleDefaults.timeSlots[1]
        }

    /**
     * Appends the chosen day, time slot, weekday-repeat flag, and optional custom note to the
     * existing base [SupportEngagementItem.scopeSummary] without overwriting original care scopes.
     * Replaces any previously appended schedule tag to keep repeated proposals clean.
     */
    fun buildScheduledProposalSummary(): String {
        val repeatText = if (repeatWeekdays) "Lặp Thứ 2–Thứ 6" else "Một lần"
        val schedulePart = "Ca ${selectedDay.dowLabel} ${selectedDay.dayNumber} (${selectedDay.isoDate}) · $selectedTime · $repeatText"
        val customNote = counterProposalInput.trim()
        val taggedSchedule = if (customNote.isEmpty()) schedulePart else "$schedulePart · $customNote"
        val baseScope = engagement?.scopeSummary
            ?.substringBefore(S10ScheduleDefaults.SCHEDULE_TAG_PREFIX)
            ?.trim()
            .orEmpty()
        return if (baseScope.isEmpty()) {
            taggedSchedule
        } else {
            "$baseScope${S10ScheduleDefaults.SCHEDULE_TAG_PREFIX}$taggedSchedule]"
        }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class S10SupportShiftsViewModel internal constructor(
    private val repository: G4CareRepository,
    private val authRepository: AuthRepository,
    private val accessRepository: G4AccessManagementRepository,
    savedStateHandle: SavedStateHandle,
    clock: () -> Long,
) : ViewModel() {

    @Inject
    constructor(
        repository: G4CareRepository,
        authRepository: AuthRepository,
        accessRepository: G4AccessManagementRepository,
        savedStateHandle: SavedStateHandle,
    ) : this(
        repository = repository,
        authRepository = authRepository,
        accessRepository = accessRepository,
        savedStateHandle = savedStateHandle,
        clock = { System.currentTimeMillis() },
    )

    internal constructor(
        repository: G4CareRepository,
        savedStateHandle: SavedStateHandle,
        clock: () -> Long = { System.currentTimeMillis() },
    ) : this(
        repository = repository,
        authRepository = FakeAuthRepository(SessionCleanupRegistry()),
        accessRepository = FakeG4AccessManagementRepository(FakeAccessChecker()),
        savedStateHandle = savedStateHandle,
        clock = clock,
    )

    private val engagementId: String =
        savedStateHandle.get<String>("engagementId") ?: FakeAccessChecker.DEFAULT_ENGAGEMENT_ID

    private val profileId: String =
        savedStateHandle.get<String>("profileId") ?: FakeAccessChecker.DEFAULT_PROFILE_ID

    private val localState = MutableStateFlow(
        S10UiState(
            profileId = profileId,
            engagementId = engagementId,
            dayOptions = S10ScheduleDefaults.buildDayOptions(clock()),
        ),
    )

    private val sessionKeyFlow = authRepository.currentSession
        .map { if (it.isSignedIn) it.uid else "" }
        .distinctUntilChanged()

    private val engagementFlow = sessionKeyFlow.flatMapLatest {
        flow {
            val session = authRepository.currentSession.value
            if (session.isSignedIn && session.defaultRole == CareRole.OWNER) {
                accessRepository.ensureOwnerProfileExists(profileId)
            }
            emitAll(
                repository.observeEngagement(engagementId, profileId).catch { err ->
                    localState.update { it.copy(feedback = mapG4ErrorFeedback(err)) }
                    emit(null)
                },
            )
        }
    }

    private val shiftsFlow = sessionKeyFlow.flatMapLatest {
        flow {
            val session = authRepository.currentSession.value
            if (session.isSignedIn && session.defaultRole == CareRole.OWNER) {
                accessRepository.ensureOwnerProfileExists(profileId)
            }
            emitAll(
                repository.observeShifts(engagementId, profileId).catch { err ->
                    localState.update { it.copy(feedback = mapG4ErrorFeedback(err)) }
                    emit(emptyList())
                },
            )
        }
    }

    private val supportEventsFlow = sessionKeyFlow.flatMapLatest {
        flow {
            val session = authRepository.currentSession.value
            if (session.isSignedIn && session.defaultRole == CareRole.OWNER) {
                accessRepository.ensureOwnerProfileExists(profileId)
            }
            emitAll(
                repository.observeSupportEvents(profileId, engagementId).catch {
                    emit(emptyList())
                },
            )
        }
    }

    val uiState: StateFlow<S10UiState> = combine(
        engagementFlow,
        shiftsFlow,
        supportEventsFlow,
        localState,
    ) { engagement, shifts, supportEvents, local ->
        local.copy(
            engagement = engagement,
            shifts = shifts,
            supportEvents = supportEvents,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = localState.value,
    )

    /** Updates the selected schedule day index if within valid bounds. */
    fun onSelectDay(index: Int) {
        if (index in localState.value.dayOptions.indices) {
            localState.update { it.copy(selectedDayIndex = index, feedback = null) }
        }
    }

    /** Updates the selected shift start time slot index if within valid bounds. */
    fun onSelectTime(index: Int) {
        if (index in S10ScheduleDefaults.timeSlots.indices) {
            localState.update { it.copy(selectedTimeIndex = index, feedback = null) }
        }
    }

    /** Toggles whether the proposed shift repeats on weekdays (Mon–Fri). */
    fun onToggleRepeatWeekdays(enabled: Boolean) {
        localState.update { it.copy(repeatWeekdays = enabled, feedback = null) }
    }

    fun onCounterProposalChanged(value: String) =
        localState.update { it.copy(counterProposalInput = value, feedback = null) }

    fun onNewHelperNameChanged(value: String) =
        localState.update { it.copy(newHelperNameInput = value, feedback = null) }

    fun onNewScopeSummaryChanged(value: String) =
        localState.update { it.copy(newScopeSummaryInput = value, feedback = null) }

    fun onNewPeriodLabelChanged(value: String) =
        localState.update { it.copy(newPeriodLabelInput = value, feedback = null) }

    fun onNewEventTitleChanged(value: String) =
        localState.update { it.copy(newEventTitleInput = value, feedback = null) }

    fun onNewEventDetailChanged(value: String) =
        localState.update { it.copy(newEventDetailInput = value, feedback = null) }

    /** Creates a new C10 support engagement in Firestore/Fake repository. */
    fun createEngagement() {
        val state = localState.value
        val helper = state.newHelperNameInput.trim()
        val scope = state.newScopeSummaryInput.trim()
        val period = state.newPeriodLabelInput.trim()
        if (helper.isEmpty() || scope.isEmpty() || period.isEmpty()) {
            localState.update {
                it.copy(feedback = G4FeedbackMessage(R.string.g4_s10_err_missing_eng_fields, isError = true))
            }
            return
        }
        viewModelScope.launch {
            val session = authRepository.currentSession.value
            if (session.isSignedIn && session.defaultRole == CareRole.OWNER) {
                accessRepository.ensureOwnerProfileExists(profileId)
            }
            repository.createEngagement(
                engagementId = engagementId,
                helperName = helper,
                scopeSummary = scope,
                periodLabel = period,
                profileId = profileId,
            ).fold(
                onSuccess = {
                    localState.update {
                        it.copy(
                            newHelperNameInput = "",
                            feedback = G4FeedbackMessage(R.string.g4_s10_msg_eng_created),
                        )
                    }
                },
                onFailure = { err ->
                    localState.update { it.copy(feedback = mapG4ErrorFeedback(err)) }
                },
            )
        }
    }

    /** Adds an OPEN 4-hour shift for the currently selected day & start time slot. */
    fun createShiftFromSelectedSchedule() {
        val state = uiState.value
        val startHour = state.selectedTime.substringBefore(":").toIntOrNull()?.coerceIn(0, 23) ?: 18
        val endHour = (startHour + 4).coerceAtMost(24)
        viewModelScope.launch {
            repository.createShift(
                engagementId = engagementId,
                dayLabel = state.selectedDay.isoDate,
                startHour = startHour,
                endHour = endHour,
                profileId = profileId,
            ).fold(
                onSuccess = {
                    localState.update {
                        it.copy(feedback = G4FeedbackMessage(R.string.g4_s10_msg_shift_created))
                    }
                },
                onFailure = { err ->
                    localState.update { it.copy(feedback = mapG4ErrorFeedback(err)) }
                },
            )
        }
    }

    fun acceptProposal(expectedRevision: Long) {
        viewModelScope.launch {
            repository.acceptEngagementProposal(engagementId, expectedRevision, profileId).fold(
                onSuccess = {
                    localState.update { it.copy(feedback = G4FeedbackMessage(R.string.g4_s10_msg_proposal_accepted)) }
                },
                onFailure = { err ->
                    val res = when (err) {
                        is ContractError.Conflict -> R.string.g4_s10_err_stale_revision
                        is ContractError.NotFound -> R.string.g4_common_not_found
                        is ContractError.Forbidden, is ContractError.Expired -> R.string.g4_common_err_forbidden
                        is ContractError.Unauthenticated -> R.string.g4_common_err_unauthenticated
                        else -> R.string.g4_common_err_action_failed
                    }
                    localState.update { it.copy(feedback = G4FeedbackMessage(res, isError = true)) }
                },
            )
        }
    }

    /**
     * Submits a schedule proposal preserving the engagement's base scopes and attaching
     * the selected day, start time, weekday-repeat flag, and optional note.
     */
    fun submitScheduledProposal() {
        val payload = uiState.value.buildScheduledProposalSummary()
        viewModelScope.launch {
            repository.counterProposeEngagement(engagementId, payload, profileId).fold(
                onSuccess = {
                    localState.update {
                        it.copy(
                            counterProposalInput = "",
                            feedback = G4FeedbackMessage(R.string.g4_s10_msg_counter_sent),
                        )
                    }
                },
                onFailure = { err ->
                    val res = when (err) {
                        is ContractError.NotFound -> R.string.g4_common_not_found
                        is ContractError.Unauthenticated -> R.string.g4_common_err_unauthenticated
                        else -> R.string.g4_common_err_action_failed
                    }
                    localState.update {
                        it.copy(feedback = G4FeedbackMessage(res, isError = true))
                    }
                },
            )
        }
    }

    /**
     * Submits a manual counter-proposal requiring non-blank text, enriched with the currently selected schedule.
     */
    fun submitCounterProposal() {
        val text = localState.value.counterProposalInput.trim()
        if (text.isEmpty()) {
            localState.update {
                it.copy(feedback = G4FeedbackMessage(R.string.g4_s10_err_blank_proposal, isError = true))
            }
            return
        }
        submitScheduledProposal()
    }

    fun closeEngagement() {
        viewModelScope.launch {
            repository.closeEngagement(engagementId, profileId).fold(
                onSuccess = {
                    localState.update { it.copy(feedback = G4FeedbackMessage(R.string.g4_s10_msg_closed)) }
                },
                onFailure = { err ->
                    localState.update {
                        it.copy(feedback = mapG4ErrorFeedback(err, R.string.g4_common_not_found))
                    }
                },
            )
        }
    }

    fun claimShift(shiftId: String, helperName: String = resolvedActorName("Cô Mai")) {
        viewModelScope.launch {
            repository.claimShift(shiftId, helperName, engagementId, profileId).fold(
                onSuccess = {
                    localState.update { it.copy(feedback = G4FeedbackMessage(R.string.g4_s10_msg_shift_claimed)) }
                },
                onFailure = { err ->
                    val res = when (err) {
                        is ContractError.Conflict -> R.string.g4_s10_err_shift_overlap
                        is ContractError.NotFound -> R.string.g4_common_not_found
                        is ContractError.Forbidden, is ContractError.Expired -> R.string.g4_common_err_forbidden
                        is ContractError.Unauthenticated -> R.string.g4_common_err_unauthenticated
                        else -> R.string.g4_common_err_action_failed
                    }
                    localState.update { it.copy(feedback = G4FeedbackMessage(res, isError = true)) }
                },
            )
        }
    }

    /** Posts an append-only C10 community/coordination event linked to this engagement. */
    fun postCommunityEvent() {
        val state = localState.value
        if (state.newEventTitleInput.trim().isEmpty()) {
            localState.update {
                it.copy(feedback = G4FeedbackMessage(R.string.g4_c10_err_blank_event, isError = true))
            }
            return
        }
        viewModelScope.launch {
            repository.postSupportEvent(
                profileId = profileId,
                engagementId = engagementId,
                eventType = SupportEventType.COMMUNITY_NOTE,
                title = state.newEventTitleInput,
                detail = state.newEventDetailInput,
                actorName = resolvedActorName("Chủ hồ sơ"),
            ).fold(
                onSuccess = {
                    localState.update {
                        it.copy(
                            newEventTitleInput = "",
                            newEventDetailInput = "",
                            feedback = G4FeedbackMessage(R.string.g4_c10_msg_event_posted),
                        )
                    }
                },
                onFailure = { err ->
                    localState.update { it.copy(feedback = mapG4ErrorFeedback(err)) }
                },
            )
        }
    }

    private fun resolvedActorName(fallback: String): String {
        val session = authRepository.currentSession.value
        return if (session.isSignedIn && session.displayName.isNotBlank()) session.displayName else fallback
    }
}

// ============================================================================
// S22: Shared Care Assets & Mock QR Custody (C22)
// ============================================================================

data class S22UiState(
    val householdId: String = FakeAccessChecker.DEFAULT_HOUSEHOLD_ID,
    val assets: List<CareAssetItem> = emptyList(),
    val qrInput: String = "",
    val conditionNoteInput: String = "",
    val feedback: G4FeedbackMessage? = null,
)

@HiltViewModel
class S22SharedAssetsViewModel @Inject constructor(
    private val repository: G4CareRepository,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val householdId: String =
        savedStateHandle.get<String>("householdId") ?: FakeAccessChecker.DEFAULT_HOUSEHOLD_ID

    private val localState = MutableStateFlow(S22UiState(householdId = householdId))

    val uiState: StateFlow<S22UiState> = combine(
        repository.observeAssets(householdId),
        localState,
    ) { assets, local ->
        local.copy(assets = assets)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = S22UiState(householdId = householdId),
    )

    fun onQrInputChanged(value: String) = localState.update { it.copy(qrInput = value, feedback = null) }
    fun onConditionNoteChanged(value: String) = localState.update { it.copy(conditionNoteInput = value) }

    fun reserveAsset(assetId: String, borrowerName: String, startHour: Int, endHour: Int) {
        viewModelScope.launch {
            repository.reserveAsset(assetId, borrowerName, startHour, endHour).fold(
                onSuccess = {
                    localState.update { it.copy(feedback = G4FeedbackMessage(R.string.g4_s22_msg_reserved)) }
                },
                onFailure = { err ->
                    val res = when (err) {
                        is ContractError.Conflict -> R.string.g4_s22_err_overlap
                        is ContractError.Busy -> R.string.g4_s22_err_unavailable
                        is ContractError.NotFound -> R.string.g4_common_not_found
                        else -> R.string.g4_common_err_action_failed
                    }
                    localState.update { it.copy(feedback = G4FeedbackMessage(res, isError = true)) }
                },
            )
        }
    }

    fun checkInByQr(qrCode: String = localState.value.qrInput, borrowerName: String = "Quỳnh") {
        viewModelScope.launch {
            repository.checkInAssetByQr(qrCode, borrowerName).fold(
                onSuccess = {
                    localState.update {
                        it.copy(qrInput = "", feedback = G4FeedbackMessage(R.string.g4_s22_msg_checked_in))
                    }
                },
                onFailure = { err ->
                    val res = when (err) {
                        is ContractError.NotFound -> R.string.g4_s22_err_qr_not_found
                        is ContractError.Conflict -> R.string.g4_s22_err_already_in_use
                        else -> R.string.g4_s22_err_unavailable
                    }
                    localState.update { it.copy(feedback = G4FeedbackMessage(res, isError = true)) }
                },
            )
        }
    }

    fun returnByQr(
        qrCode: String = localState.value.qrInput,
        needsCheck: Boolean = false,
        outOfService: Boolean = false,
    ) {
        val note = localState.value.conditionNoteInput
        viewModelScope.launch {
            repository.returnAssetByQr(qrCode, note, needsCheck, outOfService).fold(
                onSuccess = {
                    localState.update {
                        it.copy(
                            qrInput = "",
                            conditionNoteInput = "",
                            feedback = G4FeedbackMessage(R.string.g4_s22_msg_returned),
                        )
                    }
                },
                onFailure = {
                    localState.update {
                        it.copy(feedback = G4FeedbackMessage(R.string.g4_s22_err_qr_not_found, isError = true))
                    }
                },
            )
        }
    }
}

// ============================================================================
// S23: Shift Replacement (C23)
// ============================================================================

data class S23UiState(
    val replacement: ShiftReplacementItem? = null,
    val selectedCandidateId: String? = null,
    val handoffNoteInput: String = "",
    val feedback: G4FeedbackMessage? = null,
) {
    /** Currently selected candidate resolved strictly by [selectedCandidateId] from [replacement]. */
    val selectedCandidate: ReplacementCandidate?
        get() = replacement?.candidates?.firstOrNull { it.candidateId == selectedCandidateId }

    /** True when the primary CTA can send/record a replacement offer for [selectedCandidate]. */
    val canSubmitReplacementOffer: Boolean
        get() {
            val req = replacement ?: return false
            if (req.status == ReplacementStatus.REPLACED || req.status == ReplacementStatus.CANCELED) {
                return false
            }
            val candidate = selectedCandidate ?: return false
            return !candidate.hasOverlapConflict && !candidate.offered
        }
}

@HiltViewModel
class S23ShiftReplacementViewModel @Inject constructor(
    private val repository: G4CareRepository,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val requestId: String =
        savedStateHandle.get<String>("requestId") ?: "shift-req-01"

    private val localState = MutableStateFlow(S23UiState())

    val uiState: StateFlow<S23UiState> = combine(
        repository.observeReplacement(requestId),
        localState,
    ) { replacement, local ->
        val matchingExisting = local.selectedCandidateId?.takeIf { id ->
            replacement?.candidates?.any { it.candidateId == id } == true
        }
        val effectiveCandidateId = matchingExisting
            ?: replacement?.candidates?.firstOrNull { !it.hasOverlapConflict }?.candidateId
            ?: replacement?.candidates?.firstOrNull()?.candidateId
        local.copy(
            replacement = replacement,
            selectedCandidateId = effectiveCandidateId,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = S23UiState(),
    )

    /** Selects a candidate by real [candidateId] for the S23 offer action. */
    fun selectCandidate(candidateId: String) {
        localState.update { it.copy(selectedCandidateId = candidateId, feedback = null) }
    }

    /** Updates the optional handoff note draft shown on S23. */
    fun onHandoffNoteChanged(value: String) {
        localState.update { it.copy(handoffNoteInput = value, feedback = null) }
    }

    /**
     * Records a replacement offer strictly for the currently selected candidate without
     * auto-confirming the replacement or falling back to a different candidate.
     */
    fun sendReplacementOfferForSelected() {
        val state = uiState.value
        val req = state.replacement
        if (req == null) {
            localState.update {
                it.copy(feedback = G4FeedbackMessage(R.string.g4_common_not_found, isError = true))
            }
            return
        }
        val candidate = state.selectedCandidate
        if (candidate == null) {
            localState.update {
                it.copy(feedback = G4FeedbackMessage(R.string.g4_s23_err_no_valid_candidate, isError = true))
            }
            return
        }
        recordCandidateOffer(candidate.candidateId, state.handoffNoteInput)
    }

    fun recordCandidateOffer(candidateId: String, handoffNote: String = "") {
        viewModelScope.launch {
            repository.recordCandidateOffer(requestId, candidateId, handoffNote).fold(
                onSuccess = {
                    localState.update {
                        it.copy(
                            handoffNoteInput = "",
                            feedback = G4FeedbackMessage(R.string.g4_s23_msg_offer_recorded),
                        )
                    }
                },
                onFailure = { err ->
                    val res = when (err) {
                        is ContractError.Conflict -> R.string.g4_s23_err_candidate_overlap
                        is ContractError.NotFound -> R.string.g4_common_not_found
                        else -> R.string.g4_common_err_action_failed
                    }
                    localState.update { it.copy(feedback = G4FeedbackMessage(res, isError = true)) }
                },
            )
        }
    }

    fun confirmReplacement(candidateId: String, expectedRevision: Long) {
        viewModelScope.launch {
            repository.confirmReplacement(requestId, candidateId, expectedRevision).fold(
                onSuccess = {
                    localState.update { it.copy(feedback = G4FeedbackMessage(R.string.g4_s23_msg_replaced)) }
                },
                onFailure = { err ->
                    val res = when (err) {
                        is ContractError.Conflict -> R.string.g4_s23_err_stale_or_overlap
                        is ContractError.Forbidden -> R.string.g4_s23_err_offer_required
                        is ContractError.NotFound -> R.string.g4_common_not_found
                        else -> R.string.g4_common_err_action_failed
                    }
                    localState.update { it.copy(feedback = G4FeedbackMessage(res, isError = true)) }
                },
            )
        }
    }

    fun markUnfilled() {
        viewModelScope.launch {
            repository.markReplacementUnfilled(requestId).fold(
                onSuccess = {
                    localState.update { it.copy(feedback = G4FeedbackMessage(R.string.g4_s23_msg_unfilled)) }
                },
                onFailure = {
                    localState.update {
                        it.copy(feedback = G4FeedbackMessage(R.string.g4_common_not_found, isError = true))
                    }
                },
            )
        }
    }

    fun cancelReplacement() {
        viewModelScope.launch {
            repository.cancelReplacement(requestId).fold(
                onSuccess = {
                    localState.update { it.copy(feedback = G4FeedbackMessage(R.string.g4_s23_msg_canceled)) }
                },
                onFailure = {
                    localState.update {
                        it.copy(feedback = G4FeedbackMessage(R.string.g4_common_not_found, isError = true))
                    }
                },
            )
        }
    }
}
