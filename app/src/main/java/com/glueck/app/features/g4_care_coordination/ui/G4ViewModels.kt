package com.glueck.app.features.g4_care_coordination.ui

import androidx.annotation.StringRes
import android.os.Build
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.glueck.app.R
import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.auth.FakeAuthRepository
import com.glueck.app.core.auth.SessionCleanupRegistry
import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.contracts.AccessChecker
import com.glueck.app.core.contracts.ProfileRepository
import kotlinx.coroutines.flow.flowOf
import com.glueck.app.features.g4_care_coordination.data.C23AccessSyncSummary
import com.glueck.app.features.g4_care_coordination.data.C23ShiftReplacementLogic
import com.glueck.app.features.g4_care_coordination.data.ShiftStatus
import com.glueck.app.features.g4_care_coordination.data.CareAssetStatus
import com.glueck.app.features.g4_care_coordination.data.C10ClosureBackendClient
import com.glueck.app.core.contracts.DocumentContentSource
import com.glueck.app.core.contracts.DocumentRepository
import com.glueck.app.core.contracts.DocumentType
import com.glueck.app.core.contracts.NewDocument
import com.glueck.app.features.g4_care_coordination.data.C22ConditionPhotoLogic
import com.glueck.app.features.g4_care_coordination.data.ConditionReportPhase
import java.io.ByteArrayInputStream
import com.glueck.app.core.contracts.HealthTimelineQuery
import com.glueck.app.core.contracts.MedicationSummaryProvider
import com.glueck.app.core.contracts.SourceRef
import com.glueck.app.core.contracts.SourceType
import com.glueck.app.core.contracts.TimelineAdapter
import com.glueck.app.core.contracts.TimelineEvent
import com.glueck.app.features.g4_care_coordination.data.C09CareCoordinationLogic
import com.glueck.app.features.g4_care_coordination.data.CareTaskStatus
import com.glueck.app.features.g4_care_coordination.data.ContactAttemptChannel
import com.glueck.app.features.g4_care_coordination.data.ContactAttemptItem
import com.glueck.app.features.g4_care_coordination.data.ContactAttemptOutcome
import com.glueck.app.features.g4_care_coordination.data.FollowUpEventItem
import com.glueck.app.features.g4_care_coordination.data.HandoffSourceKind
import com.glueck.app.features.g4_care_coordination.data.HandoffSourceOption
import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.GrantStatus
import com.glueck.app.core.contracts.ProfileGrant
import com.glueck.app.core.contracts.PushEventPayload
import com.glueck.app.core.contracts.PushEventType
import com.glueck.app.core.contracts.PushGenericTitleKey
import com.glueck.app.features.g4_care_coordination.data.C22QrCodec
import com.glueck.app.features.g4_care_coordination.data.C22ScannedCode
import com.glueck.app.features.g4_care_coordination.data.CareAssetItem
import com.glueck.app.features.g4_care_coordination.data.DevicePairTokenItem
import com.glueck.app.features.g4_care_coordination.data.DevicePairTokenStatus
import com.glueck.app.features.g4_care_coordination.data.PairedDeviceItem
import com.glueck.app.features.g4_care_coordination.data.PairedDeviceStatus
import com.glueck.app.features.g4_care_coordination.data.CareHandoffItem
import com.glueck.app.features.g4_care_coordination.data.CareTaskItem
import com.glueck.app.features.g4_care_coordination.data.AccessAuditAction
import com.glueck.app.features.g4_care_coordination.data.AccessAuditEntry
import com.glueck.app.features.g4_care_coordination.data.CreateGrantRequest
import com.glueck.app.features.g4_care_coordination.data.EngagementClosureMode
import com.glueck.app.features.g4_care_coordination.data.G4ClosureSideEffectsCoordinator
import com.glueck.app.features.g4_care_coordination.data.NoOpC10ClosureBackendClient
import com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker
import com.glueck.app.features.g4_care_coordination.data.FakeG4AccessManagementRepository
import com.glueck.app.features.g4_care_coordination.data.G4AccessManagementRepository
import com.glueck.app.features.g4_care_coordination.data.G4RecentSessionRegistry
import com.glueck.app.features.g4_care_coordination.data.C10ShiftLockLogic
import com.glueck.app.features.g4_care_coordination.data.G4CareRepository
import com.glueck.app.features.g4_care_coordination.data.GlueckBackendPushDispatcher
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
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.async
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.UUID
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

enum class S02AuditFilter { ALL, GRANTED, REVOKED }

data class S02UiState(
    val profileId: String = FakeAccessChecker.DEFAULT_PROFILE_ID,
    val householdId: String = FakeAccessChecker.DEFAULT_HOUSEHOLD_ID,
    val currentActorUid: String = "",
    val currentActorDisplayName: String = "",
    val currentActorRole: CareRole? = null,
    val grants: List<ProfileGrant> = emptyList(),
    val auditEntries: List<AccessAuditEntry> = emptyList(),
    val auditLoading: Boolean = false,
    val auditLoadError: G4FeedbackMessage? = null,
    val auditFilter: S02AuditFilter = S02AuditFilter.ALL,
    val selectedEngagementId: String? = null,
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
) {
    val filteredAuditEntries: List<AccessAuditEntry>
        get() = when (auditFilter) {
            S02AuditFilter.ALL -> auditEntries
            S02AuditFilter.GRANTED -> auditEntries.filter {
                it.action == AccessAuditAction.GRANT_CREATED || it.action == AccessAuditAction.GRANT_UPDATED
            }
            S02AuditFilter.REVOKED -> auditEntries.filter {
                it.action == AccessAuditAction.SCOPE_REVOKED ||
                    it.action == AccessAuditAction.CALL_POLICY_REVOKED ||
                    it.action == AccessAuditAction.GRANT_REVOKED ||
                    it.action == AccessAuditAction.DEVICE_REVOKED ||
                    it.action == AccessAuditAction.ENGAGEMENT_CLOSED ||
                    it.action == AccessAuditAction.GRANT_EXPIRED
            }
        }
}

@HiltViewModel
class S02AccessSharingViewModel internal constructor(
    private val accessRepository: G4AccessManagementRepository,
    private val accessChecker: AccessChecker,
    private val authRepository: AuthRepository,
    savedStateHandle: SavedStateHandle,
    private val recentSessionRegistry: G4RecentSessionRegistry,
    private val backendPushDispatcher: GlueckBackendPushDispatcher? = null,
    private val clock: () -> Long,
) : ViewModel() {

    @Inject
    constructor(
        accessRepository: G4AccessManagementRepository,
        accessChecker: AccessChecker,
        authRepository: AuthRepository,
        savedStateHandle: SavedStateHandle,
        recentSessionRegistry: G4RecentSessionRegistry,
        backendPushDispatcher: GlueckBackendPushDispatcher,
    ) : this(
        accessRepository = accessRepository,
        accessChecker = accessChecker,
        authRepository = authRepository,
        savedStateHandle = savedStateHandle,
        recentSessionRegistry = recentSessionRegistry,
        backendPushDispatcher = backendPushDispatcher,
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
                refreshAuditLogs()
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
                engagementId = if (state.selectedRole == CareRole.EXTERNAL_HELPER) state.selectedEngagementId else null,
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
                    notifyAccessChangedPush(state.profileId, granteeId)
                    refreshAuditLogs()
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
                    notifyAccessChangedPush(target.profileId, target.granteeAccountId)
                    refreshAuditLogs()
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
    private fun notifyAccessChangedPush(profileId: String, granteeAccountId: String) {
        val dispatcher = backendPushDispatcher ?: return
        if (profileId.isBlank() || granteeAccountId.isBlank()) return
        viewModelScope.launch {
            dispatcher.dispatchPushEvent(
                recipientAccountIds = listOf(granteeAccountId),
                payload = PushEventPayload(
                    eventId = "evt-access-${UUID.randomUUID()}",
                    type = PushEventType.ACCESS_CHANGED,
                    targetRouteId = profileId,
                    genericTitleKey = PushGenericTitleKey.ACCESS_CHANGED,
                    occurredAtEpochMillis = clock(),
                    profileId = profileId,
                ),
            )
        }
    }

    fun selectAuditFilter(filter: S02AuditFilter) {
        _uiState.update { it.copy(auditFilter = filter) }
    }

    fun selectEngagementBinding(engagementId: String?) {
        _uiState.update { it.copy(selectedEngagementId = engagementId?.trim()?.takeIf { id -> id.isNotEmpty() }) }
    }

    fun refreshAuditLogs() {
        val state = _uiState.value
        _uiState.update { it.copy(auditLoading = true, auditLoadError = null) }
        viewModelScope.launch {
            accessRepository.listAccessAudits(state.profileId, state.householdId).fold(
                onSuccess = { entries ->
                    _uiState.update {
                        it.copy(
                            auditEntries = entries,
                            auditLoading = false,
                            auditLoadError = null,
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            auditLoading = false,
                            auditLoadError = mapG4ErrorFeedback(err, R.string.g4_s02_audit_err_load),
                        )
                    }
                },
            )
        }
    }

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

data class S09OverdueTaskItem(
    val task: CareTaskItem,
    val overdueMinutes: Long,
    val followUpNotified: Boolean,
)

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
    val contactAttempts: List<ContactAttemptItem> = emptyList(),
    val followUpEvents: List<FollowUpEventItem> = emptyList(),
    val overdueTasks: List<S09OverdueTaskItem> = emptyList(),
    val availableHandoffSources: List<HandoffSourceOption> = emptyList(),
    val selectedHandoffSourceIds: Set<String> = emptySet(),
    val newContactName: String = "",
    val newContactSummary: String = "",
    val canWrite: Boolean = true,
    val clockEpochMillis: Long = System.currentTimeMillis(),
) {
    /** Selected real sources in display order for live handoff preview. */
    val selectedHandoffSources: List<HandoffSourceOption>
        get() = availableHandoffSources.filter { it.sourceId in selectedHandoffSourceIds }

    /** Computed preview `(sourceReference, previewBody)` shown before sending a handoff. */
    val handoffPreview: Pair<String, String>
        get() = C09CareCoordinationLogic.buildHandoffPreview(selectedHandoffSources, newHandoffSummary)
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class S09CareTasksHandoffViewModel internal constructor(
    private val repository: G4CareRepository,
    private val authRepository: AuthRepository?,
    private val accessRepository: G4AccessManagementRepository,
    private val accessChecker: AccessChecker?,
    private val medicationSummaryProvider: MedicationSummaryProvider?,
    private val healthTimelineQuery: HealthTimelineQuery?,
    private val timelineAdapter: TimelineAdapter?,
    private val backendPushDispatcher: GlueckBackendPushDispatcher?,
    savedStateHandle: SavedStateHandle,
    private val clock: () -> Long = System::currentTimeMillis,
) : ViewModel() {

    @Inject
    constructor(
        repository: G4CareRepository,
        authRepository: AuthRepository,
        accessRepository: G4AccessManagementRepository,
        accessChecker: AccessChecker,
        medicationSummaryProvider: MedicationSummaryProvider,
        healthTimelineQuery: HealthTimelineQuery,
        timelineAdapter: TimelineAdapter,
        backendPushDispatcher: GlueckBackendPushDispatcher,
        savedStateHandle: SavedStateHandle,
    ) : this(
        repository = repository,
        authRepository = authRepository,
        accessRepository = accessRepository,
        accessChecker = accessChecker,
        medicationSummaryProvider = medicationSummaryProvider,
        healthTimelineQuery = healthTimelineQuery,
        timelineAdapter = timelineAdapter,
        backendPushDispatcher = backendPushDispatcher,
        savedStateHandle = savedStateHandle,
        clock = System::currentTimeMillis,
    )

    internal constructor(
        repository: G4CareRepository,
        authRepository: AuthRepository,
        accessRepository: G4AccessManagementRepository,
        savedStateHandle: SavedStateHandle,
    ) : this(
        repository = repository,
        authRepository = authRepository,
        accessRepository = accessRepository,
        accessChecker = null,
        medicationSummaryProvider = null,
        healthTimelineQuery = null,
        timelineAdapter = null,
        backendPushDispatcher = null,
        savedStateHandle = savedStateHandle,
        clock = System::currentTimeMillis,
    )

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

    private val draftState = MutableStateFlow(S09UiState(profileId = profileId, clockEpochMillis = clock()))
    private val externalSourcesState = MutableStateFlow<List<HandoffSourceOption>>(emptyList())
    private val canWriteState = MutableStateFlow(true)

    private val sessionKeyFlow = (authRepository?.currentSession ?: MutableStateFlow(null))
        .map { if (it?.isSignedIn == true) it.uid else "" }
        .distinctUntilChanged()

    private val tasksFlow = sessionKeyFlow.flatMapLatest {
        flow {
            draftState.update { it.copy(feedback = null) }
            val session = authRepository?.currentSession?.value
            if (session?.isSignedIn == true && session.defaultRole == CareRole.OWNER) {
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
            val session = authRepository?.currentSession?.value
            if (session?.isSignedIn == true && session.defaultRole == CareRole.OWNER) {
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

    private val contactAttemptsFlow = sessionKeyFlow.flatMapLatest {
        repository.observeContactAttempts(profileId).catch { emit(emptyList()) }
    }

    private val followUpEventsFlow = sessionKeyFlow.flatMapLatest {
        repository.observeFollowUpEvents(profileId).catch { emit(emptyList()) }
    }

    private val activeHelperEngagementId = MutableStateFlow<String?>(null)

    private val supportEventsFlow = sessionKeyFlow.flatMapLatest { uid ->
        flow {
            val session = authRepository?.currentSession?.value
            if (session?.isSignedIn == true && session.defaultRole == CareRole.OWNER) {
                accessRepository.ensureOwnerProfileExists(profileId)
            }
            val scopedEngagementId = resolveScopedEngagementId(uid)
            activeHelperEngagementId.value = scopedEngagementId
            emitAll(
                repository.observeSupportEvents(profileId, engagementId = scopedEngagementId).catch {
                    emit(emptyList())
                },
            )
        }
    }

    init {
        viewModelScope.launch {
            sessionKeyFlow.collect {
                refreshPermissionsAndSources()
            }
        }
    }

    /** Refreshes write authorization and read-only cross-domain handoff sources (C04 + C07) in parallel. */
    fun refreshPermissionsAndSources() {
        viewModelScope.launch {
            val session = authRepository?.currentSession?.value
            val actorId = if (authRepository == null) {
                FakeAccessChecker.ACTOR_OWNER
            } else {
                session?.takeIf { it.isSignedIn }?.uid.orEmpty()
            }
            if (session?.isSignedIn == true && session.defaultRole == CareRole.OWNER) {
                accessRepository.ensureOwnerProfileExists(profileId)
            }
            val isOwner = if (authRepository == null || actorId.isBlank()) {
                false
            } else {
                runCatching { repository.isProfileOwner(profileId) }.getOrDefault(false)
            }
            val scopedEng = activeHelperEngagementId.value ?: resolveScopedEngagementId(actorId)
            if (scopedEng != null && activeHelperEngagementId.value == null) {
                activeHelperEngagementId.value = scopedEng
            }
            val now = clock()
            val (writeAllowed, loaded) = coroutineScope {
                val writeDeferred = async {
                    when {
                        session?.isSignedIn == true && session.defaultRole == CareRole.VIEW_ONLY -> false
                        authRepository != null && isOwner -> true
                        accessChecker != null -> runCatching {
                            accessChecker.checkAccess(
                                actorId = actorId,
                                profileId = profileId,
                                scope = CareScope.CARE_TASKS_HANDOFF,
                                action = CareAction.WRITE,
                                engagementId = scopedEng,
                            ).isSuccess
                        }.getOrDefault(false)
                        else -> true
                    }
                }
                val medDeferred = async {
                    medicationSummaryProvider?.let { provider ->
                        runCatching { provider.currentMedications(profileId).getOrNull() }.getOrNull()
                    }
                }
                val healthDeferred = async {
                    healthTimelineQuery?.let { query ->
                        runCatching {
                            query.healthTimeline(
                                profileId = profileId,
                                fromInclusiveEpochMillis = now - 48L * 3_600_000L,
                                untilExclusiveEpochMillis = now + 3_600_000L,
                            ).getOrNull()
                        }.getOrNull()
                    }
                }
                val loadedSources = mutableListOf<HandoffSourceOption>()
                val firstMed = medDeferred.await()?.items?.firstOrNull()
                if (firstMed != null) {
                    val strength = firstMed.product.strengthText?.takeIf { it.isNotBlank() }?.let { " $it" }.orEmpty()
                    val takenLabel = firstMed.lastRecordedIntake?.let { intake ->
                        "${C09CareCoordinationLogic.formatHourMinute(intake.recordedAtEpochMillis)} · Đã xác nhận uống"
                    } ?: (firstMed.doseText?.takeIf { it.isNotBlank() } ?: "Đang dùng theo hồ sơ C04")
                    val refId = firstMed.lastRecordedIntake?.occurrenceId ?: firstMed.medicationId
                    loadedSources += HandoffSourceOption(
                        sourceId = "c04:${firstMed.medicationId}",
                        kind = HandoffSourceKind.MEDICATION_C04,
                        title = "Thuốc C04 (chỉ đọc)",
                        subtitle = "${firstMed.product.displayName}$strength · $takenLabel",
                        referenceCode = "C04 #$refId",
                        readOnlyBadge = true,
                    )
                }
                val snap = healthDeferred.await()
                val latest = snap?.entries?.take(2).orEmpty()
                if (latest.isNotEmpty()) {
                    val summaryLine = latest.joinToString(" · ") { entry ->
                        val unit = entry.unit?.takeIf { it.isNotBlank() }?.let { " $it" }.orEmpty()
                        "${entry.label} ${entry.recordedValue}$unit"
                    }
                    val revTag = snap?.revision?.let { "v$it" } ?: latest.first().source.sourceId.take(8)
                    loadedSources += HandoffSourceOption(
                        sourceId = "c07:${latest.first().source.sourceId}",
                        kind = HandoffSourceKind.HEALTH_SUMMARY_C07,
                        title = "Chỉ số sức khỏe C07",
                        subtitle = "$summaryLine · ${C09CareCoordinationLogic.formatHourMinute(latest.first().occurredAtEpochMillis)}",
                        referenceCode = "C07 #$revTag",
                        readOnlyBadge = false,
                    )
                }
                writeDeferred.await() to loadedSources
            }
            canWriteState.value = writeAllowed
            externalSourcesState.value = loaded
            // Do not auto-select C04/C07 sources; user must explicitly review & pick them in the preview sheet.
        }
    }

    private suspend fun resolveScopedEngagementId(uid: String): String? {
        if (uid.isBlank()) return null
        val grants = accessRepository.listGrants(profileId, "").getOrDefault(emptyList())
        val activeGrant = grants.firstOrNull {
            it.granteeAccountId == uid &&
                it.profileId == profileId &&
                it.status == GrantStatus.ACTIVE &&
                !it.engagementId.isNullOrBlank()
        }
        return activeGrant?.engagementId
    }

    private val coreStreamsFlow = combine(
        tasksFlow,
        handoffsFlow,
        supportEventsFlow,
        contactAttemptsFlow,
        followUpEventsFlow,
    ) { tasks, handoffs, supportEvents, contacts, followUps ->
        S09StreamsBundle(tasks, handoffs, supportEvents, contacts, followUps)
    }

    private val metaStreamsFlow = combine(
        externalSourcesState,
        canWriteState,
        authRepository?.currentSession ?: MutableStateFlow(null),
        draftState,
    ) { extSources, canWrite, session, local ->
        S09MetaBundle(extSources, canWrite, session, local)
    }

    val uiState: StateFlow<S09UiState> = combine(
        coreStreamsFlow,
        metaStreamsFlow,
    ) { streams, meta ->
        val now = clock()
        val contactSources = streams.contacts.take(2).map { attempt ->
            HandoffSourceOption(
                sourceId = "contact:${attempt.attemptId}",
                kind = HandoffSourceKind.CONTACT_ATTEMPT,
                title = "Nhật ký liên hệ",
                subtitle = "${attempt.contactedName} · ${attempt.recordedAtLabel} · ${attempt.summary}",
                referenceCode = "Contact #${attempt.attemptId.takeLast(6)}",
                readOnlyBadge = attempt.isSystemMetadata,
            )
        }
        val combinedSources = buildList {
            meta.externalSources.filter { it.kind == HandoffSourceKind.MEDICATION_C04 }.forEach(::add)
            contactSources.forEach(::add)
            meta.externalSources.filter { it.kind == HandoffSourceKind.HEALTH_SUMMARY_C07 }.forEach(::add)
        }
        val notifiedIds = streams.followUps.map { it.eventId }.toSet()
        val overdue = streams.tasks.mapNotNull { task ->
            val mins = C09CareCoordinationLogic.computeOverdueMinutes(task, now) ?: return@mapNotNull null
            val expectedEventId = C09CareCoordinationLogic.buildFollowUpEventId(task.taskId, now)
            S09OverdueTaskItem(
                task = task,
                overdueMinutes = mins,
                followUpNotified = expectedEventId in notifiedIds,
            )
        }
        val validSourceIds = combinedSources.map { it.sourceId }.toSet()
        meta.local.copy(
            currentActorDisplayName = if (meta.session?.isSignedIn == true) meta.session.displayName else "",
            currentActorRole = if (meta.session?.isSignedIn == true) meta.session.defaultRole else null,
            tasks = streams.tasks,
            handoffs = streams.handoffs,
            supportEvents = streams.supportEvents,
            contactAttempts = streams.contacts,
            followUpEvents = streams.followUps,
            overdueTasks = overdue,
            availableHandoffSources = combinedSources,
            selectedHandoffSourceIds = meta.local.selectedHandoffSourceIds.intersect(validSourceIds),
            canWrite = meta.canWrite,
            clockEpochMillis = now,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = S09UiState(profileId = profileId, clockEpochMillis = clock()),
    )

    fun onNewTaskTitleChanged(value: String) =
        draftState.update { it.copy(newTaskTitle = value, feedback = null) }

    fun onNewTaskAssigneeChanged(value: String) =
        draftState.update { it.copy(newTaskAssignee = value, feedback = null) }

    fun onNewTaskTimeChanged(value: String) =
        draftState.update { it.copy(newTaskTime = value, feedback = null) }

    fun onNewHandoffSummaryChanged(value: String) =
        draftState.update { it.copy(newHandoffSummary = value, feedback = null) }

    fun onToggleHandoffSource(sourceId: String) =
        draftState.update { current ->
            val next = if (sourceId in current.selectedHandoffSourceIds) {
                current.selectedHandoffSourceIds - sourceId
            } else {
                current.selectedHandoffSourceIds + sourceId
            }
            current.copy(selectedHandoffSourceIds = next, feedback = null)
        }

    fun onNewContactNameChanged(value: String) =
        draftState.update { it.copy(newContactName = value, feedback = null) }

    fun onNewContactSummaryChanged(value: String) =
        draftState.update { it.copy(newContactSummary = value, feedback = null) }

    fun onAddendumDraftChanged(handoffId: String, value: String) =
        draftState.update {
            it.copy(addendumDrafts = it.addendumDrafts + (handoffId to value), feedback = null)
        }

    /** Records an append-only C09 contact attempt and selects it for handoff reference. */
    fun recordContactAttempt(
        channel: ContactAttemptChannel = ContactAttemptChannel.PHONE_CALL,
        outcome: ContactAttemptOutcome = ContactAttemptOutcome.CONNECTED,
        actorName: String = resolvedActorName("Người chăm sóc"),
    ) {
        if (!canWriteState.value) {
            draftState.update { it.copy(feedback = G4FeedbackMessage(R.string.g4_common_err_forbidden, isError = true)) }
            return
        }
        val draft = draftState.value
        if (draft.newContactSummary.trim().isEmpty()) {
            draftState.update { it.copy(feedback = G4FeedbackMessage(R.string.g4_s09_err_blank_note, isError = true)) }
            return
        }
        viewModelScope.launch {
            repository.recordContactAttempt(
                profileId = profileId,
                channel = channel,
                outcome = outcome,
                contactedName = draft.newContactName,
                summary = draft.newContactSummary,
                actorName = actorName,
                isSystemMetadata = false,
            ).fold(
                onSuccess = { attempt ->
                    draftState.update {
                        it.copy(
                            newContactName = "",
                            newContactSummary = "",
                            selectedHandoffSourceIds = it.selectedHandoffSourceIds + "contact:${attempt.attemptId}",
                            feedback = G4FeedbackMessage(R.string.g4_s09_msg_contact_recorded),
                        )
                    }
                },
                onFailure = { error ->
                    draftState.update { it.copy(feedback = mapG4ErrorFeedback(error)) }
                },
            )
        }
    }

    /** Creates and assigns a new care task persisted in [repository]. */
    fun createTask() {
        if (!canWriteState.value) {
            draftState.update { it.copy(feedback = G4FeedbackMessage(R.string.g4_common_err_forbidden, isError = true)) }
            return
        }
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

    fun advanceTask(taskId: String, actorName: String = resolvedActorName("Người chăm sóc")) {
        if (!canWriteState.value) {
            draftState.update { it.copy(feedback = G4FeedbackMessage(R.string.g4_common_err_forbidden, isError = true)) }
            return
        }
        viewModelScope.launch {
            repository.advanceTaskStatus(taskId, actorName, profileId).fold(
                onSuccess = { updated ->
                    draftState.update { it.copy(feedback = G4FeedbackMessage(R.string.g4_s09_msg_task_updated)) }
                    if (updated.status == CareTaskStatus.DONE) {
                        publishCareTimelineBestEffort(
                            sourceId = updated.taskId,
                            sourceRevision = clock().coerceAtLeast(2L),
                            summary = "Hoàn thành việc chăm sóc: ${updated.title}",
                        )
                    }
                },
                onFailure = { error ->
                    draftState.update { it.copy(feedback = mapG4ErrorFeedback(error)) }
                },
            )
        }
    }

    /**
     * Triggers an idempotent C09-T06 follow-up escalation for an overdue unresponded task and
     * dispatches a Zero-PHI T02b push (`HELP_REQUEST_UNCLAIMED`) to the profile point-of-contact.
     */
    fun triggerTaskFollowUp(taskId: String) {
        if (!canWriteState.value) {
            draftState.update { it.copy(feedback = G4FeedbackMessage(R.string.g4_common_err_forbidden, isError = true)) }
            return
        }
        val state = uiState.value
        val overdueItem = state.overdueTasks.firstOrNull { it.task.taskId == taskId }
            ?: state.tasks.firstOrNull { it.taskId == taskId }?.let { task ->
                val mins = C09CareCoordinationLogic.computeOverdueMinutes(task, clock()) ?: return
                S09OverdueTaskItem(task = task, overdueMinutes = mins, followUpNotified = false)
            }
            ?: return
        val now = clock()
        val eventId = C09CareCoordinationLogic.buildFollowUpEventId(overdueItem.task.taskId, now)
        viewModelScope.launch {
            repository.recordTaskFollowUpEvent(
                profileId = profileId,
                taskId = overdueItem.task.taskId,
                taskTitle = overdueItem.task.title,
                assigneeName = overdueItem.task.assigneeName,
                overdueMinutes = overdueItem.overdueMinutes,
                eventId = eventId,
            ).fold(
                onSuccess = { recorded ->
                    if (recorded.newlyCreated) {
                        dispatchFollowUpPushBestEffort(recorded.event)
                        draftState.update {
                            it.copy(feedback = G4FeedbackMessage(R.string.g4_s09_msg_followup_sent))
                        }
                    } else {
                        draftState.update {
                            it.copy(feedback = G4FeedbackMessage(R.string.g4_s09_msg_followup_already_sent))
                        }
                    }
                },
                onFailure = { error ->
                    draftState.update { it.copy(feedback = mapG4ErrorFeedback(error)) }
                },
            )
        }
    }

    fun sendNewHandoff(authorName: String = resolvedActorName("Người chăm sóc")) {
        if (!canWriteState.value) {
            draftState.update { it.copy(feedback = G4FeedbackMessage(R.string.g4_common_err_forbidden, isError = true)) }
            return
        }
        val currentUi = uiState.value
        val selectedSources = currentUi.selectedHandoffSources
        val (sourceRef, builtSummary) = C09CareCoordinationLogic.buildHandoffPreview(
            selectedSources = selectedSources,
            customNote = draftState.value.newHandoffSummary,
        )
        val finalSummary = builtSummary.ifBlank { draftState.value.newHandoffSummary.trim() }
        val attachedIds = selectedSources.map { it.sourceId }
        viewModelScope.launch {
            repository.createAndSendHandoff(
                profileId = profileId,
                authorName = authorName,
                summary = finalSummary,
                sourceReference = sourceRef,
                attachedSourceIds = attachedIds,
            ).fold(
                onSuccess = { created ->
                    draftState.update {
                        it.copy(
                            newHandoffSummary = "",
                            feedback = G4FeedbackMessage(R.string.g4_s09_msg_handoff_sent),
                        )
                    }
                    publishCareTimelineBestEffort(
                        sourceId = created.handoffId,
                        sourceRevision = 1L,
                        summary = "Bàn giao chăm sóc ($sourceRef): ${created.summary.take(120)}",
                    )
                },
                onFailure = { error ->
                    draftState.update {
                        it.copy(feedback = mapG4ErrorFeedback(error, R.string.g4_s09_err_blank_note))
                    }
                },
            )
        }
    }

    fun acknowledgeHandoff(handoffId: String, receiverName: String = resolvedActorName("Người tiếp ca")) {
        if (!canWriteState.value) {
            draftState.update { it.copy(feedback = G4FeedbackMessage(R.string.g4_common_err_forbidden, isError = true)) }
            return
        }
        viewModelScope.launch {
            repository.acknowledgeHandoff(handoffId, receiverName, profileId).fold(
                onSuccess = { acked ->
                    draftState.update { it.copy(feedback = G4FeedbackMessage(R.string.g4_s09_msg_handoff_ack)) }
                    publishCareTimelineBestEffort(
                        sourceId = acked.handoffId,
                        sourceRevision = clock().coerceAtLeast(2L),
                        summary = "Đã xác nhận bàn giao bởi ${acked.acknowledgedBy ?: receiverName}",
                    )
                },
                onFailure = { error ->
                    draftState.update { it.copy(feedback = mapG4ErrorFeedback(error)) }
                },
            )
        }
    }

    /** Appends an immutable addendum line to an existing handoff without modifying original text. */
    fun appendAddendum(handoffId: String, authorName: String = resolvedActorName("Người chăm sóc")) {
        if (!canWriteState.value) {
            draftState.update { it.copy(feedback = G4FeedbackMessage(R.string.g4_common_err_forbidden, isError = true)) }
            return
        }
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
    fun postCommunityEvent(actorName: String = resolvedActorName("Người chăm sóc")) {
        if (!canWriteState.value) {
            draftState.update { it.copy(feedback = G4FeedbackMessage(R.string.g4_common_err_forbidden, isError = true)) }
            return
        }
        val draft = draftState.value
        if (draft.newEventTitle.trim().isEmpty()) {
            draftState.update {
                it.copy(feedback = G4FeedbackMessage(R.string.g4_c10_err_blank_event, isError = true))
            }
            return
        }
        viewModelScope.launch {
            val uid = authRepository?.currentSession?.value?.uid.orEmpty()
            val scopedEngagementId = activeHelperEngagementId.value ?: resolveScopedEngagementId(uid)
            repository.postSupportEvent(
                profileId = profileId,
                engagementId = scopedEngagementId,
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

    private suspend fun dispatchFollowUpPushBestEffort(event: FollowUpEventItem) {
        val dispatcher = backendPushDispatcher ?: return
        val sessionUid = authRepository?.currentSession?.value?.takeIf { it.isSignedIn }?.uid.orEmpty()
        val grants = runCatching { accessRepository.listGrants(profileId, "").getOrDefault(emptyList()) }
            .getOrDefault(emptyList())
        val recipients = buildSet {
            grants.firstOrNull { it.profileId == profileId }?.ownerAccountId
                ?.takeIf { it.isNotBlank() }
                ?.let(::add)
            grants.forEach { grant ->
                val active = grant.profileId == profileId && grant.status == GrantStatus.ACTIVE
                val hasScope = CareScope.CARE_TASKS_HANDOFF in grant.scopes || CareScope.SUPPORT_SHIFTS in grant.scopes
                if (active && hasScope && grant.granteeAccountId.isNotBlank()) {
                    add(grant.granteeAccountId)
                }
            }
            if (isEmpty() && authRepository == null) add(FakeAccessChecker.ACTOR_OWNER)
            if (size > 1 && sessionUid.isNotBlank()) remove(sessionUid)
        }.take(20)
        if (recipients.isEmpty()) return
        runCatching {
            dispatcher.dispatchPushEvent(
                recipientAccountIds = recipients,
                payload = PushEventPayload(
                    eventId = event.eventId,
                    type = PushEventType.HELP_REQUEST_UNCLAIMED,
                    targetRouteId = event.taskId,
                    genericTitleKey = PushGenericTitleKey.HELP_REQUEST,
                    occurredAtEpochMillis = clock(),
                    profileId = profileId,
                    engagementId = activeHelperEngagementId.value,
                ),
            )
        }
    }

    private suspend fun publishCareTimelineBestEffort(
        sourceId: String,
        sourceRevision: Long,
        summary: String,
    ) {
        val adapter = timelineAdapter ?: return
        runCatching {
            adapter.publish(
                TimelineEvent(
                    targetId = profileId,
                    scope = CareScope.CARE_TASKS_HANDOFF,
                    source = SourceRef(SourceType.CARE_TASK, sourceId),
                    sourceRevision = sourceRevision,
                    timestampUtcEpochMillis = clock(),
                    summary = summary.take(160),
                    engagementId = activeHelperEngagementId.value,
                ),
            )
        }
    }

    private fun resolvedActorName(fallback: String): String {
        val session = authRepository?.currentSession?.value
        return if (session?.isSignedIn == true && session.displayName.isNotBlank()) session.displayName else fallback
    }

    private data class S09StreamsBundle(
        val tasks: List<CareTaskItem>,
        val handoffs: List<CareHandoffItem>,
        val supportEvents: List<SupportEventItem>,
        val contacts: List<ContactAttemptItem>,
        val followUps: List<FollowUpEventItem>,
    )

    private data class S09MetaBundle(
        val externalSources: List<HandoffSourceOption>,
        val canWrite: Boolean,
        val session: com.glueck.app.core.auth.UserSession?,
        val local: S09UiState,
    )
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
    const val DEFAULT_SCOPE_LABEL = "Hỗ trợ theo ca và bàn giao chăm sóc"
    val timeSlots: List<String> = listOf("17:30", "18:00", "18:30")

    /**
     * Generates [count] consecutive [S10DayOption] items starting from [startEpochMillis]
     * so proposed dates never point to past days.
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

    /**
     * Builds a dynamic 7-day period label starting from [startEpochMillis] (e.g. "21/12 - 28/12/2026").
     */
    fun buildDefaultPeriodLabel(startEpochMillis: Long = System.currentTimeMillis()): String {
        val startFmt = SimpleDateFormat("dd/MM", Locale.US)
        val endFmt = SimpleDateFormat("dd/MM/yyyy", Locale.US)
        val startCal = Calendar.getInstance().apply { timeInMillis = startEpochMillis }
        val endCal = Calendar.getInstance().apply {
            timeInMillis = startEpochMillis
            add(Calendar.DAY_OF_MONTH, 7)
        }
        return "${startFmt.format(startCal.time)} - ${endFmt.format(endCal.time)}"
    }
}

data class S10UiState(
    val profileId: String = FakeAccessChecker.DEFAULT_PROFILE_ID,
    val engagementId: String = FakeAccessChecker.DEFAULT_ENGAGEMENT_ID,
    val engagements: List<SupportEngagementItem> = emptyList(),
    val engagement: SupportEngagementItem? = null,
    val shifts: List<SupportShiftItem> = emptyList(),
    val supportEvents: List<SupportEventItem> = emptyList(),
    val currentActorUid: String = "",
    val currentActorSide: String = "",
    val loadError: G4FeedbackMessage? = null,
    val showCreateEngagementForm: Boolean = false,
    val dayOptions: List<S10DayOption> = S10ScheduleDefaults.buildDayOptions(),
    val selectedDayIndex: Int = 0,
    val selectedTimeIndex: Int = 1,
    val repeatWeekdays: Boolean = true,
    val counterProposalInput: String = "",
    val newHelperNameInput: String = "",
    val newScopeSummaryInput: String = S10ScheduleDefaults.DEFAULT_SCOPE_LABEL,
    val newPeriodLabelInput: String = S10ScheduleDefaults.buildDefaultPeriodLabel(),
    val newEventTitleInput: String = "",
    val newEventDetailInput: String = "",
    val callDisconnectPending: Boolean = false,
    val callDisconnectFailed: Boolean = false,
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

    /** True when the signed-in user is the profile owner or the currently assigned helper of [shift]. */
    fun canRequestReplacementFor(shift: SupportShiftItem): Boolean {
        if (shift.status != com.glueck.app.features.g4_care_coordination.data.ShiftStatus.CLAIMED) return false
        if (engagement?.status == com.glueck.app.features.g4_care_coordination.data.EngagementStatus.CLOSED) return false
        if (currentActorUid.isBlank()) return true
        val isOwner = currentActorSide == "OWNER_SIDE" ||
            (engagement?.ownerAccountId?.isNotBlank() == true && engagement.ownerAccountId == currentActorUid)
        return isOwner || shift.assignedHelperUid == currentActorUid
    }

    /** True when the signed-in user is on the opposite party allowed to accept the pending proposal. */
    val canCurrentActorAcceptProposal: Boolean
        get() {
            val eng = engagement ?: return false
            val hasPending = eng.status == com.glueck.app.features.g4_care_coordination.data.EngagementStatus.PROPOSED ||
                !eng.pendingScopeSummary.isNullOrBlank()
            if (!hasPending) return false
            if (eng.lastProposedSide.isNotBlank() && currentActorSide.isNotBlank()) {
                return eng.lastProposedSide != currentActorSide
            }
            if (eng.lastProposedByAccountId.isBlank() || currentActorUid.isBlank()) return true
            return eng.lastProposedByAccountId != currentActorUid
        }

    /**
     * Appends the chosen day, time slot, weekday-repeat flag, and optional custom note to the
     * existing base [SupportEngagementItem.scopeSummary] without overwriting original care scopes.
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
    private val backendPushDispatcher: GlueckBackendPushDispatcher? = null,
    private val closureCoordinator: G4ClosureSideEffectsCoordinator = G4ClosureSideEffectsCoordinator(
        closureBackendClient = NoOpC10ClosureBackendClient,
        pushDispatcher = backendPushDispatcher,
        appScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO),
        clock = { System.currentTimeMillis() },
    ),
    private val clock: () -> Long,
) : ViewModel() {

    @Inject
    constructor(
        repository: G4CareRepository,
        authRepository: AuthRepository,
        accessRepository: G4AccessManagementRepository,
        savedStateHandle: SavedStateHandle,
        backendPushDispatcher: GlueckBackendPushDispatcher,
        closureCoordinator: G4ClosureSideEffectsCoordinator,
    ) : this(
        repository = repository,
        authRepository = authRepository,
        accessRepository = accessRepository,
        savedStateHandle = savedStateHandle,
        backendPushDispatcher = backendPushDispatcher,
        closureCoordinator = closureCoordinator,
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
        backendPushDispatcher = null,
        clock = clock,
    )

    private val initialEngagementId: String =
        savedStateHandle.get<String>("engagementId") ?: FakeAccessChecker.DEFAULT_ENGAGEMENT_ID

    private val profileId: String =
        savedStateHandle.get<String>("profileId") ?: FakeAccessChecker.DEFAULT_PROFILE_ID

    private val selectedEngagementId = MutableStateFlow(initialEngagementId)

    private val localState = MutableStateFlow(
        S10UiState(
            profileId = profileId,
            engagementId = initialEngagementId,
            dayOptions = S10ScheduleDefaults.buildDayOptions(clock()),
            newPeriodLabelInput = S10ScheduleDefaults.buildDefaultPeriodLabel(clock()),
        ),
    )

    init {
        viewModelScope.launch {
            combine(selectedEngagementId, closureCoordinator.stateByEngagement) { engId, map ->
                map[engId]
            }.collect { fx ->
                localState.update {
                    it.copy(
                        callDisconnectPending = fx?.disconnectingCalls == true,
                        callDisconnectFailed = fx?.callDisconnectFailed == true,
                    )
                }
            }
        }
    }

    private val sessionKeyFlow = authRepository.currentSession
        .map { if (it.isSignedIn) it.uid else "" }
        .distinctUntilChanged()

    private val engagementsFlow = sessionKeyFlow.flatMapLatest { uid ->
        flow {
            localState.update { it.copy(loadError = null) }
            val session = authRepository.currentSession.value
            if (session.isSignedIn && session.defaultRole == CareRole.OWNER) {
                accessRepository.ensureOwnerProfileExists(profileId)
            }
            val helperScopedEngId = resolveHelperEngagementId(uid)
            if (!helperScopedEngId.isNullOrBlank()) {
                selectedEngagementId.value = helperScopedEngId
            }
            emitAll(
                repository.observeEngagements(profileId, helperScopedEngId)
                    .onEach { list ->
                        localState.update { it.copy(loadError = null) }
                        if (list.isNotEmpty() && list.none { it.engagementId == selectedEngagementId.value }) {
                            selectedEngagementId.value = list.first().engagementId
                        }
                    }
                    .catch { err ->
                        val errFeedback = mapG4ErrorFeedback(err, R.string.g4_s10_err_load_failed)
                        localState.update { it.copy(loadError = errFeedback, feedback = errFeedback) }
                        emit(emptyList())
                    },
            )
        }
    }

    private val activeContextFlow = combine(sessionKeyFlow, selectedEngagementId) { uid, engId ->
        uid to engId
    }.distinctUntilChanged()

    private val engagementFlow = activeContextFlow.flatMapLatest { (_, engId) ->
        flow {
            val session = authRepository.currentSession.value
            if (session.isSignedIn && session.defaultRole == CareRole.OWNER) {
                accessRepository.ensureOwnerProfileExists(profileId)
            }
            emitAll(
                repository.observeEngagement(engId, profileId).catch { err ->
                    val errFeedback = mapG4ErrorFeedback(err, R.string.g4_s10_err_load_failed)
                    localState.update { it.copy(loadError = errFeedback, feedback = errFeedback) }
                    emit(null)
                },
            )
        }
    }

    private val shiftsFlow = activeContextFlow.flatMapLatest { (_, engId) ->
        flow {
            val session = authRepository.currentSession.value
            if (session.isSignedIn && session.defaultRole == CareRole.OWNER) {
                accessRepository.ensureOwnerProfileExists(profileId)
            }
            emitAll(
                repository.observeShifts(engId, profileId).catch { err ->
                    val errFeedback = mapG4ErrorFeedback(err, R.string.g4_s10_err_load_failed)
                    localState.update { it.copy(loadError = errFeedback, feedback = errFeedback) }
                    emit(emptyList())
                },
            )
        }
    }

    private val supportEventsFlow = activeContextFlow.flatMapLatest { (_, engId) ->
        flow {
            val session = authRepository.currentSession.value
            if (session.isSignedIn && session.defaultRole == CareRole.OWNER) {
                accessRepository.ensureOwnerProfileExists(profileId)
            }
            emitAll(
                repository.observeSupportEvents(profileId, engId).catch {
                    emit(emptyList())
                },
            )
        }
    }

    val uiState: StateFlow<S10UiState> = combine(
        engagementsFlow,
        engagementFlow,
        shiftsFlow,
        supportEventsFlow,
        combine(authRepository.currentSession, selectedEngagementId, localState) { session, engId, local ->
            Triple(session, engId, local)
        },
    ) { engagements, engagement, shifts, supportEvents, (session, engId, local) ->
        val resolvedEngagement = engagement ?: engagements.firstOrNull { it.engagementId == engId }
        local.copy(
            engagementId = engId,
            engagements = engagements,
            engagement = resolvedEngagement,
            shifts = shifts,
            supportEvents = supportEvents,
            currentActorUid = if (session.isSignedIn) session.uid else "",
            currentActorSide = if (session.isSignedIn) C10ShiftLockLogic.sideForRole(session.defaultRole) else "",
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = localState.value,
    )

    private suspend fun resolveHelperEngagementId(uid: String): String? {
        if (uid.isBlank()) return null
        val grants = accessRepository.listGrants(profileId, "").getOrDefault(emptyList())
        return grants.firstOrNull {
            it.granteeAccountId == uid &&
                it.profileId == profileId &&
                it.status == GrantStatus.ACTIVE &&
                !it.engagementId.isNullOrBlank()
        }?.engagementId
    }

    /** Switches the active engagement displayed on S10. */
    fun selectEngagement(engagementId: String) {
        if (engagementId.isBlank()) return
        selectedEngagementId.value = engagementId
        localState.update {
            it.copy(
                engagementId = engagementId,
                showCreateEngagementForm = false,
                feedback = null,
            )
        }
    }

    /** Shows or hides the form to create a new support engagement (even when an earlier one is CLOSED). */
    fun setShowCreateEngagementForm(show: Boolean) {
        localState.update {
            it.copy(
                showCreateEngagementForm = show,
                newPeriodLabelInput = if (show && it.newPeriodLabelInput.isBlank()) {
                    S10ScheduleDefaults.buildDefaultPeriodLabel(clock())
                } else {
                    it.newPeriodLabelInput
                },
                feedback = null,
            )
        }
    }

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

    /** Creates a brand-new C10 support engagement with a unique ID and selects it immediately. */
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
        val newEngagementId = "eng-${UUID.randomUUID().toString().take(8)}"
        viewModelScope.launch {
            val session = authRepository.currentSession.value
            if (session.isSignedIn && session.defaultRole == CareRole.OWNER) {
                accessRepository.ensureOwnerProfileExists(profileId)
            }
            repository.createEngagement(
                engagementId = newEngagementId,
                helperName = helper,
                scopeSummary = scope,
                periodLabel = period,
                profileId = profileId,
            ).fold(
                onSuccess = { created ->
                    selectedEngagementId.value = created.engagementId
                    localState.update {
                        it.copy(
                            engagementId = created.engagementId,
                            showCreateEngagementForm = false,
                            newHelperNameInput = "",
                            newPeriodLabelInput = S10ScheduleDefaults.buildDefaultPeriodLabel(clock()),
                            feedback = G4FeedbackMessage(R.string.g4_s10_msg_eng_created),
                        )
                    }
                    notifySyncHintPush(created.engagementId)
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
        val engId = state.engagement?.engagementId ?: state.engagementId
        val startHour = state.selectedTime.substringBefore(":").toIntOrNull()?.coerceIn(0, 23) ?: 18
        val endHour = (startHour + 4).coerceAtMost(24)
        viewModelScope.launch {
            repository.createShift(
                engagementId = engId,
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
        val engId = uiState.value.engagement?.engagementId ?: selectedEngagementId.value
        val session = authRepository.currentSession.value.takeIf { it.isSignedIn }
        val actorUid = session?.uid
        val actorSide = session?.let { C10ShiftLockLogic.sideForRole(it.defaultRole) }
        viewModelScope.launch {
            repository.acceptEngagementProposal(engId, expectedRevision, profileId, actorUid, actorSide).fold(
                onSuccess = {
                    localState.update { it.copy(feedback = G4FeedbackMessage(R.string.g4_s10_msg_proposal_accepted)) }
                    notifySyncHintPush(engId)
                },
                onFailure = { err ->
                    val res = when {
                        err is ContractError.Conflict -> R.string.g4_s10_err_stale_revision
                        err is ContractError.NotFound -> R.string.g4_common_not_found
                        err is ContractError.Forbidden && err.message?.contains("self-approve", ignoreCase = true) == true ->
                            R.string.g4_s10_err_self_approve
                        err is ContractError.Forbidden || err is ContractError.Expired -> R.string.g4_common_err_forbidden
                        err is ContractError.Unauthenticated -> R.string.g4_common_err_unauthenticated
                        else -> R.string.g4_common_err_action_failed
                    }
                    localState.update { it.copy(feedback = G4FeedbackMessage(res, isError = true)) }
                },
            )
        }
    }

    /**
     * Submits a schedule proposal preserving the engagement's base scopes and verifying
     * optimistic [SupportEngagementItem.proposalRevision] to prevent overwriting newer revisions.
     */
    fun submitScheduledProposal() {
        val snapshot = uiState.value
        val eng = snapshot.engagement
        val engId = eng?.engagementId ?: selectedEngagementId.value
        val payload = snapshot.buildScheduledProposalSummary()
        val session = authRepository.currentSession.value.takeIf { it.isSignedIn }
        val actorUid = session?.uid
        val actorSide = session?.let { C10ShiftLockLogic.sideForRole(it.defaultRole) }
        viewModelScope.launch {
            repository.counterProposeEngagement(
                engagementId = engId,
                updatedScopeSummary = payload,
                profileId = profileId,
                expectedRevision = eng?.proposalRevision,
                actorUid = actorUid,
                actorSide = actorSide,
            ).fold(
                onSuccess = {
                    localState.update {
                        it.copy(
                            counterProposalInput = "",
                            feedback = G4FeedbackMessage(R.string.g4_s10_msg_counter_sent),
                        )
                    }
                    notifySyncHintPush(engId)
                },
                onFailure = { err ->
                    val res = when (err) {
                        is ContractError.Conflict -> R.string.g4_s10_err_stale_revision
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

    fun closeEngagement(mode: EngagementClosureMode = EngagementClosureMode.COMPLETED) {
        val engId = uiState.value.engagement?.engagementId ?: selectedEngagementId.value
        val currentEng = uiState.value.engagement
        viewModelScope.launch {
            // Snapshot sync recipients before closing so app-scoped coordinator survives ViewModel teardown (Item 3).
            val session = authRepository.currentSession.value
            val syncRecipients = runCatching {
                resolveSyncHintRecipients(engId, currentEng, session.uid)
            }.getOrDefault(emptyList())

            repository.closeOrCancelEngagement(engId, profileId, mode).fold(
                onSuccess = { result ->
                    val msgRes = if (mode == EngagementClosureMode.CANCELED) {
                        R.string.g4_s10_msg_canceled
                    } else {
                        R.string.g4_s10_msg_closed
                    }
                    localState.update { it.copy(feedback = G4FeedbackMessage(msgRes)) }
                    val accessTargets = result.revokedHelperUids.filter { it.isNotBlank() && it != session.uid }
                    closureCoordinator.dispatchPostClosure(
                        profileId = profileId,
                        engagementId = engId,
                        revokedHelperUids = accessTargets,
                        syncRecipients = syncRecipients,
                    )
                },
                onFailure = { err ->
                    localState.update {
                        it.copy(feedback = mapG4ErrorFeedback(err, R.string.g4_common_not_found))
                    }
                },
            )
        }
    }

    /** Retries C11 call disconnect on Render if the previous post-closure attempt failed. */
    fun retryCallDisconnect() {
        val engId = uiState.value.engagement?.engagementId ?: selectedEngagementId.value
        closureCoordinator.retryCallDisconnect(profileId, engId)
    }

    private suspend fun resolveSyncHintRecipients(
        engagementId: String,
        currentEng: SupportEngagementItem?,
        currentUid: String,
    ): List<String> {
        if (currentUid.isBlank()) return emptyList()
        val grants = accessRepository.listGrants(profileId, "").getOrDefault(emptyList())
        return buildSet {
            val ownerUid = currentEng?.ownerAccountId?.takeIf { it.isNotBlank() }
                ?: grants.firstOrNull { it.profileId == profileId }?.ownerAccountId
            if (!ownerUid.isNullOrBlank()) add(ownerUid)
            grants.forEach { grant ->
                val active = grant.profileId == profileId && grant.status == GrantStatus.ACTIVE
                val sameEng = grant.engagementId == null || grant.engagementId == engagementId
                val hasScope = CareScope.SUPPORT_SHIFTS in grant.scopes ||
                    CareScope.CARE_TASKS_HANDOFF in grant.scopes
                if (active && sameEng && hasScope && grant.granteeAccountId.isNotBlank()) {
                    add(grant.granteeAccountId)
                }
            }
            remove(currentUid)
        }.take(20)
    }

    private fun notifyAccessRevokedOnClosure(engagementId: String, helperUids: List<String>) {
        val dispatcher = backendPushDispatcher ?: return
        val session = authRepository.currentSession.value
        val targets = helperUids.filter { it.isNotBlank() && it != session.uid }.distinct().take(20)
        if (targets.isEmpty()) return
        viewModelScope.launch {
            dispatcher.dispatchPushEvent(
                recipientAccountIds = targets,
                payload = PushEventPayload(
                    eventId = "evt-c10-close-${UUID.randomUUID()}",
                    type = PushEventType.ACCESS_CHANGED,
                    targetRouteId = profileId,
                    genericTitleKey = PushGenericTitleKey.ACCESS_CHANGED,
                    occurredAtEpochMillis = clock(),
                    profileId = profileId,
                    engagementId = engagementId,
                ),
            )
        }
    }

    fun claimShift(shiftId: String, helperName: String = resolvedActorName("Cô Mai")) {
        val engId = uiState.value.engagement?.engagementId ?: selectedEngagementId.value
        viewModelScope.launch {
            repository.claimShift(shiftId, helperName, engId, profileId).fold(
                onSuccess = {
                    localState.update { it.copy(feedback = G4FeedbackMessage(R.string.g4_s10_msg_shift_claimed)) }
                    notifySyncHintPush(engId)
                },
                onFailure = { err ->
                    val res = when {
                        err is ContractError.Conflict && err.message == C10ShiftLockLogic.CONFLICT_OVERLAP ->
                            R.string.g4_s10_err_shift_overlap
                        err is ContractError.Conflict -> R.string.g4_s10_err_shift_already_claimed
                        err is ContractError.NotFound -> R.string.g4_common_not_found
                        err is ContractError.Forbidden || err is ContractError.Expired -> R.string.g4_common_err_forbidden
                        err is ContractError.Unauthenticated -> R.string.g4_common_err_unauthenticated
                        else -> R.string.g4_common_err_action_failed
                    }
                    localState.update { it.copy(feedback = G4FeedbackMessage(res, isError = true)) }
                },
            )
        }
    }

    /** Posts an append-only C10 community/coordination event linked to the active engagement. */
    fun postCommunityEvent() {
        val state = localState.value
        val engId = uiState.value.engagement?.engagementId ?: selectedEngagementId.value
        if (state.newEventTitleInput.trim().isEmpty()) {
            localState.update {
                it.copy(feedback = G4FeedbackMessage(R.string.g4_c10_err_blank_event, isError = true))
            }
            return
        }
        viewModelScope.launch {
            repository.postSupportEvent(
                profileId = profileId,
                engagementId = engId,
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

    /**
     * Creates a real C23 shift replacement request from a CLAIMED C10 shift using verified
     * active helper accounts from C02 grants, then invokes [onCreated] with the new requestId.
     */
    fun requestShiftReplacement(
        shift: SupportShiftItem,
        onCreated: (String) -> Unit,
    ) {
        val currentEng = uiState.value.engagement
        viewModelScope.launch {
            val session = authRepository.currentSession.value
            val grants = accessRepository.listGrants(profileId, "").getOrDefault(emptyList())
            val origUid = shift.assignedHelperUid.orEmpty()
            val candidates = buildList<ReplacementCandidate> {
                grants.forEach { grant ->
                    val active = grant.profileId == profileId && grant.status == GrantStatus.ACTIVE
                    val sameEng = grant.engagementId == null || grant.engagementId == shift.engagementId
                    val canShift = CareScope.SUPPORT_SHIFTS in grant.scopes
                    val uid = grant.granteeAccountId
                    if (active && sameEng && canShift && uid.isNotBlank() && uid != origUid && uid != session.uid) {
                        add(
                            ReplacementCandidate(
                                candidateId = "cand-${uid.take(12)}",
                                displayName = if (uid == currentEng?.acceptedByAccountId && currentEng.helperName.isNotBlank()) currentEng.helperName else "Người hỗ trợ · ${uid.take(8)}",
                                hasOverlapConflict = false,
                                offered = false,
                                accountId = uid,
                                invited = true,
                            ),
                        )
                    }
                }
                val ownerUid = currentEng?.ownerAccountId?.takeIf { it.isNotBlank() }
                    ?: grants.firstOrNull { it.profileId == profileId }?.ownerAccountId
                if (isEmpty() && !ownerUid.isNullOrBlank() && ownerUid != origUid && ownerUid != session.uid) {
                    add(
                        ReplacementCandidate(
                            candidateId = "cand-owner",
                            displayName = "Chủ hồ sơ",
                            hasOverlapConflict = false,
                            offered = false,
                            accountId = ownerUid,
                            invited = true,
                        ),
                    )
                }
            }.distinctBy { it.accountId }

            if (candidates.isEmpty()) {
                localState.update {
                    it.copy(feedback = G4FeedbackMessage(R.string.g4_c23_err_no_replacement_candidates, isError = true))
                }
                return@launch
            }

            repository.createReplacementRequest(
                profileId = profileId,
                engagementId = shift.engagementId,
                shiftId = shift.shiftId,
                shiftTimeLabel = "${shift.dayLabel} · ${shift.timeWindowLabel()}",
                originalHelperName = shift.assignedHelperName ?: resolvedActorName("Người hỗ trợ"),
                reason = "Cần người hỗ trợ thay ca",
                handoffNote = "",
                scopePreview = currentEng?.scopeSummary ?: "Hỗ trợ theo ca và bàn giao chăm sóc",
                pendingTasksCount = 0,
                candidates = candidates,
                shiftDayLabel = shift.dayLabel,
                shiftStartHour = shift.startHour,
                shiftEndHour = shift.endHour,
                originalHelperUid = origUid,
            ).fold(
                onSuccess = { created ->
                    notifySyncHintPush(shift.engagementId)
                    onCreated(created.requestId)
                },
                onFailure = { err ->
                    localState.update { it.copy(feedback = mapG4ErrorFeedback(err)) }
                },
            )
        }
    }

    private fun notifySyncHintPush(engagementId: String) {
        val dispatcher = backendPushDispatcher ?: return
        val session = authRepository.currentSession.value
        if (!session.isSignedIn || session.uid.isBlank()) return
        val currentEng = uiState.value.engagement
        viewModelScope.launch {
            val grants = accessRepository.listGrants(profileId, "").getOrDefault(emptyList())
            val recipients = buildSet {
                val ownerUid = currentEng?.ownerAccountId?.takeIf { it.isNotBlank() }
                    ?: grants.firstOrNull { it.profileId == profileId }?.ownerAccountId
                if (!ownerUid.isNullOrBlank()) add(ownerUid)
                grants.forEach { grant ->
                    val active = grant.profileId == profileId && grant.status == GrantStatus.ACTIVE
                    val sameEng = grant.engagementId == null || grant.engagementId == engagementId
                    val hasScope = CareScope.SUPPORT_SHIFTS in grant.scopes ||
                        CareScope.CARE_TASKS_HANDOFF in grant.scopes
                    if (active && sameEng && hasScope && grant.granteeAccountId.isNotBlank()) {
                        add(grant.granteeAccountId)
                    }
                }
                remove(session.uid)
            }.take(20)
            if (recipients.isEmpty()) return@launch
            dispatcher.dispatchPushEvent(
                recipientAccountIds = recipients,
                payload = PushEventPayload(
                    eventId = "evt-c10-${UUID.randomUUID()}",
                    type = PushEventType.SYNC_HINT,
                    targetRouteId = engagementId,
                    genericTitleKey = PushGenericTitleKey.SYNC_HINT,
                    occurredAtEpochMillis = clock(),
                    profileId = profileId,
                    engagementId = engagementId,
                ),
            )
        }
    }

    private fun resolvedActorName(fallback: String): String {
        val session = authRepository.currentSession.value
        return if (session.isSignedIn && session.displayName.isNotBlank()) session.displayName else fallback
    }
}

// ============================================================================
// S22: Shared Care Assets, ConditionReport Photos & QR Custody (C22)
// ============================================================================

data class S22UiState(
    val householdId: String = FakeAccessChecker.DEFAULT_HOUSEHOLD_ID,
    val assets: List<CareAssetItem> = emptyList(),
    val selectedAssetId: String? = null,
    val activePairToken: DevicePairTokenItem? = null,
    val pairedDevices: List<PairedDeviceItem> = emptyList(),
    val lastPairedDeviceId: String? = null,
    val isCurrentDeviceRevoked: Boolean = false,
    val canCreatePairToken: Boolean = true,
    val canWrite: Boolean = true,
    val qrInput: String = "",
    val conditionNoteInput: String = "",
    val pendingPhotoBytes: ByteArray? = null,
    val pendingPhotoAssetId: String? = null,
    val pendingPhotoMimeType: String = "image/jpeg",
    val isUploadingPhoto: Boolean = false,
    val loadedPhotos: Map<String, ByteArray> = emptyMap(),
    val feedback: G4FeedbackMessage? = null,
) {
    /** Currently selected shared care asset, falling back to the first asset in the household. */
    val selectedAsset: CareAssetItem?
        get() = assets.firstOrNull { it.assetId == selectedAssetId } ?: assets.firstOrNull()
}

@HiltViewModel
class S22SharedAssetsViewModel internal constructor(
    private val repository: G4CareRepository,
    private val authRepository: AuthRepository?,
    private val accessRepository: G4AccessManagementRepository?,
    private val accessChecker: AccessChecker?,
    private val documentRepository: DocumentRepository?,
    private val timelineAdapter: TimelineAdapter?,
    private val backendPushDispatcher: GlueckBackendPushDispatcher?,
    savedStateHandle: SavedStateHandle,
    private val clock: () -> Long = System::currentTimeMillis,
) : ViewModel() {

    @Inject
    constructor(
        repository: G4CareRepository,
        authRepository: AuthRepository,
        accessRepository: G4AccessManagementRepository,
        accessChecker: AccessChecker,
        documentRepository: DocumentRepository,
        timelineAdapter: TimelineAdapter,
        backendPushDispatcher: GlueckBackendPushDispatcher,
        savedStateHandle: SavedStateHandle,
    ) : this(
        repository = repository,
        authRepository = authRepository,
        accessRepository = accessRepository,
        accessChecker = accessChecker,
        documentRepository = documentRepository,
        timelineAdapter = timelineAdapter,
        backendPushDispatcher = backendPushDispatcher,
        savedStateHandle = savedStateHandle,
        clock = System::currentTimeMillis,
    )

    internal constructor(
        repository: G4CareRepository,
        authRepository: AuthRepository?,
        accessRepository: G4AccessManagementRepository?,
        backendPushDispatcher: GlueckBackendPushDispatcher?,
        savedStateHandle: SavedStateHandle,
        clock: () -> Long = System::currentTimeMillis,
    ) : this(
        repository = repository,
        authRepository = authRepository,
        accessRepository = accessRepository,
        accessChecker = null,
        documentRepository = null,
        timelineAdapter = null,
        backendPushDispatcher = backendPushDispatcher,
        savedStateHandle = savedStateHandle,
        clock = clock,
    )

    constructor(
        repository: G4CareRepository,
        savedStateHandle: SavedStateHandle,
    ) : this(
        repository = repository,
        authRepository = null,
        accessRepository = null,
        accessChecker = null,
        documentRepository = null,
        timelineAdapter = null,
        backendPushDispatcher = null,
        savedStateHandle = savedStateHandle,
        clock = System::currentTimeMillis,
    )

    private val householdId: String =
        savedStateHandle.get<String>("householdId") ?: FakeAccessChecker.DEFAULT_HOUSEHOLD_ID

    private val localState = MutableStateFlow(S22UiState(householdId = householdId))
    private val streamRefreshTrigger = MutableStateFlow(0)
    private val expiryTick = MutableStateFlow(0)

    private val sessionKeyFlow = (authRepository?.currentSession ?: MutableStateFlow(null))
        .map { it?.uid.orEmpty() }
        .distinctUntilChanged()

    private val activeStreamKeyFlow = combine(sessionKeyFlow, streamRefreshTrigger) { uid, tick ->
        uid to tick
    }

    init {
        viewModelScope.launch {
            var lastUid: String? = null
            sessionKeyFlow.collect { uid ->
                if (lastUid != null && lastUid != uid) {
                    localState.update {
                        it.copy(
                            pendingPhotoBytes = null,
                            loadedPhotos = emptyMap(),
                            lastPairedDeviceId = null,
                            isCurrentDeviceRevoked = false,
                            feedback = null,
                        )
                    }
                }
                lastUid = uid
            }
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private val assetsFlow = activeStreamKeyFlow.flatMapLatest {
        repository.observeAssets(householdId).catch { emit(emptyList()) }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private val pairTokenFlow = activeStreamKeyFlow.flatMapLatest {
        repository.observeActivePairToken(householdId).catch { emit(null) }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private val pairedDevicesFlow = activeStreamKeyFlow.flatMapLatest {
        repository.observePairedDevices(householdId).catch { emit(emptyList()) }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private val permissionsFlow = activeStreamKeyFlow.flatMapLatest {
        flow {
            val isOwner = if (authRepository == null) true else repository.isHouseholdOwner(householdId)
            val session = authRepository?.currentSession?.value
            val actorId = if (authRepository == null) {
                FakeAccessChecker.ACTOR_OWNER
            } else {
                session?.takeIf { it.isSignedIn }?.uid.orEmpty()
            }
            val canWrite = when {
                session?.isSignedIn == true && session.defaultRole == CareRole.VIEW_ONLY -> false
                authRepository != null && isOwner -> true
                accessChecker != null -> runCatching {
                    accessChecker.checkAccess(
                        actorId = actorId,
                        profileId = householdId,
                        scope = CareScope.SHARED_ASSETS,
                        action = CareAction.WRITE,
                    ).isSuccess
                }.getOrDefault(false)
                else -> true
            }
            emit(isOwner to canWrite)
        }
    }

    private val permissionsAndLocalFlow = combine(permissionsFlow, localState) { perms, local ->
        Triple(perms.first, perms.second, local)
    }

    val uiState: StateFlow<S22UiState> = combine(
        assetsFlow,
        pairTokenFlow,
        pairedDevicesFlow,
        expiryTick,
        permissionsAndLocalFlow,
    ) { assets, activePairToken, pairedDevices, _, permsAndLocal ->
        val (canCreateToken, canWrite, local) = permsAndLocal
        val nowMillis = clock()
        val sessionUid = authRepository?.currentSession?.value?.takeIf { it.isSignedIn }?.uid
        val trackedDevice = local.lastPairedDeviceId?.let { id ->
            pairedDevices.firstOrNull { it.deviceId == id }
        }
        val selfDevices = if (!sessionUid.isNullOrBlank()) {
            pairedDevices.filter { it.pairedAccountId == sessionUid && it.ownerAccountId != sessionUid }
        } else {
            emptyList()
        }
        val revokedNow = (trackedDevice?.status == PairedDeviceStatus.REVOKED) ||
            (selfDevices.isNotEmpty() && selfDevices.all { it.status == PairedDeviceStatus.REVOKED })
        val liveToken = activePairToken?.takeIf {
            it.status == DevicePairTokenStatus.ACTIVE && it.expiresAtEpochMillis > nowMillis
        }
        val resolvedSelectedId = local.selectedAssetId?.takeIf { selId ->
            assets.any { it.assetId == selId }
        } ?: assets.firstOrNull()?.assetId
        local.copy(
            assets = assets,
            selectedAssetId = resolvedSelectedId,
            activePairToken = liveToken,
            pairedDevices = pairedDevices,
            isCurrentDeviceRevoked = revokedNow,
            canCreatePairToken = canCreateToken,
            canWrite = canWrite,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = S22UiState(householdId = householdId),
    )

    /** Re-evaluates active pairing token expiration against [clock] without an infinite ticker. */
    fun refreshPairTokenExpiry() = expiryTick.update { it + 1 }

    /** Selects the active shared care asset displayed on S22 (drives dynamic QR & ConditionReport). */
    fun selectAsset(assetId: String) {
        val shownAssetId = uiState.value.selectedAsset?.assetId
        localState.update { current ->
            val activeId = current.selectedAssetId ?: shownAssetId
            val switching = (activeId != null && activeId != assetId) ||
                (current.pendingPhotoAssetId != null && current.pendingPhotoAssetId != assetId)
            current.copy(
                selectedAssetId = assetId,
                conditionNoteInput = if (switching) "" else current.conditionNoteInput,
                pendingPhotoBytes = if (switching) null else current.pendingPhotoBytes,
                pendingPhotoAssetId = if (switching) null else current.pendingPhotoAssetId,
                feedback = null,
            )
        }
    }

    fun onQrInputChanged(value: String) {
        val trimmed = value.trim()
        val matched = uiState.value.assets.firstOrNull { it.qrCode.equals(trimmed, ignoreCase = true) }
        val shownAssetId = uiState.value.selectedAsset?.assetId
        localState.update { current ->
            val activeId = current.selectedAssetId ?: shownAssetId
            val switchingAsset = matched != null && (
                (activeId != null && matched.assetId != activeId) ||
                    (current.pendingPhotoAssetId != null && current.pendingPhotoAssetId != matched.assetId)
                )
            current.copy(
                qrInput = value,
                selectedAssetId = if (switchingAsset) matched!!.assetId else current.selectedAssetId,
                conditionNoteInput = if (switchingAsset) "" else current.conditionNoteInput,
                pendingPhotoBytes = if (switchingAsset) null else current.pendingPhotoBytes,
                pendingPhotoAssetId = if (switchingAsset) null else current.pendingPhotoAssetId,
                feedback = null,
            )
        }
    }
    fun onConditionNoteChanged(value: String) = localState.update { it.copy(conditionNoteInput = value) }

    /** Stages a validated condition photo (from camera or gallery) to be uploaded on check-in/return. */
    fun attachPendingConditionPhoto(bytes: ByteArray, mimeType: String = "image/jpeg") {
        if (!uiState.value.canWrite) {
            localState.update { it.copy(feedback = G4FeedbackMessage(R.string.g4_common_err_forbidden, isError = true)) }
            return
        }
        val validated = C22ConditionPhotoLogic.validatePhotoPayload(bytes, mimeType)
        validated.fold(
            onSuccess = { cleanMime ->
                localState.update {
                    it.copy(
                        pendingPhotoBytes = bytes,
                        pendingPhotoAssetId = uiState.value.selectedAsset?.assetId,
                        pendingPhotoMimeType = cleanMime,
                        feedback = G4FeedbackMessage(R.string.g4_c22_msg_photo_attached),
                    )
                }
            },
            onFailure = {
                localState.update {
                    it.copy(feedback = G4FeedbackMessage(R.string.g4_c22_err_photo_invalid, isError = true))
                }
            },
        )
    }

    /** Clears the staged condition photo before submission. */
    fun clearPendingConditionPhoto() {
        localState.update { it.copy(pendingPhotoBytes = null, pendingPhotoAssetId = null) }
    }

    /**
     * Loads a previously uploaded `ConditionReport` photo from C01 `DocumentRepository`
     * (via Render Supabase Storage Proxy in FIREBASE mode) and caches its bytes in UI state.
     */
    fun loadConditionPhoto(documentId: String) {
        val repo = documentRepository ?: return
        if (documentId.isBlank() || localState.value.loadedPhotos.containsKey(documentId)) return
        viewModelScope.launch {
            repo.openContent(documentId).fold(
                onSuccess = { stream ->
                    val bytes = runCatching { stream.use { it.readBytes() } }.getOrNull()
                    if (bytes != null && bytes.isNotEmpty()) {
                        localState.update { state ->
                            val updated = LinkedHashMap(state.loadedPhotos)
                            updated[documentId] = bytes
                            while (updated.size > MAX_CACHED_CONDITION_PHOTOS) {
                                val oldestKey = updated.keys.firstOrNull() ?: break
                                updated.remove(oldestKey)
                            }
                            state.copy(loadedPhotos = updated)
                        }
                    }
                },
                onFailure = { /* Keep thumbnail placeholder when unauthorized or offline */ },
            )
        }
    }

    /** Creates a new single-use QR device-pairing token valid for 15 minutes. */
    fun generatePairToken() {
        viewModelScope.launch {
            repository.createPairToken(householdId = householdId, ttlMinutes = 15).fold(
                onSuccess = {
                    localState.update {
                        it.copy(feedback = G4FeedbackMessage(R.string.g4_c22_msg_token_created))
                    }
                },
                onFailure = { err ->
                    localState.update { it.copy(feedback = mapG4ErrorFeedback(err)) }
                },
            )
        }
    }

    /**
     * Routes a scanned CameraX/ML Kit barcode or manually entered code to either:
     * - C22 device pairing ('GLUECK-PAIR|...' or 'GLK-PAIR-...')
     * - Shared care asset QR check-in ('GLUECK-ASSET-...' or asset code)
     */
    fun handleScannedOrManualCode(rawCode: String) {
        when (val parsed = C22QrCodec.parseQrCode(rawCode)) {
            is C22ScannedCode.PairToken,
            is C22ScannedCode.ManualPairCode,
            -> pairDeviceByQr(rawCode)

            is C22ScannedCode.AssetCode -> {
                onQrInputChanged(parsed.qrCode)
                checkInByQr(qrCode = parsed.qrCode, borrowerName = resolvedActorName("Thành viên"))
            }

            C22ScannedCode.Invalid -> {
                localState.update {
                    it.copy(feedback = G4FeedbackMessage(R.string.g4_c22_err_invalid_qr, isError = true))
                }
            }
        }
    }

    /** Atomically pairs this Android device via a single-use QR pairing token. */
    fun pairDeviceByQr(
        rawQrPayload: String,
        deviceName: String = resolvedDeviceModelName(),
        pairedDisplayName: String = resolvedActorName("Người hỗ trợ"),
    ) {
        viewModelScope.launch {
            repository.pairDeviceByQr(
                rawQrPayload = rawQrPayload,
                deviceName = deviceName,
                pairedDisplayName = pairedDisplayName,
                fallbackHouseholdId = householdId,
            ).fold(
                onSuccess = { paired ->
                    localState.update {
                        it.copy(
                            lastPairedDeviceId = paired.deviceId,
                            isCurrentDeviceRevoked = false,
                            feedback = G4FeedbackMessage(R.string.g4_c22_msg_device_paired),
                        )
                    }
                    streamRefreshTrigger.update { it + 1 }
                },
                onFailure = { err ->
                    val res = when (err) {
                        is ContractError.Expired -> R.string.g4_c22_err_token_expired
                        is ContractError.Conflict -> R.string.g4_c22_err_token_used
                        is ContractError.NotFound -> R.string.g4_s22_err_qr_not_found
                        is ContractError.Forbidden -> R.string.g4_common_err_forbidden
                        is ContractError.Unauthenticated -> R.string.g4_common_err_unauthenticated
                        else -> R.string.g4_common_err_action_failed
                    }
                    localState.update { it.copy(feedback = G4FeedbackMessage(res, isError = true)) }
                },
            )
        }
    }

    /** Remotely revokes a paired device via Render '/devices/revoke' (with Firestore fallback) and T02b push. */
    fun revokeDevice(deviceId: String, reason: String = "Thu hồi quyền truy cập từ xa") {
        val targetDevice = uiState.value.pairedDevices.firstOrNull { it.deviceId == deviceId }
        viewModelScope.launch {
            repository.revokePairedDevice(householdId, deviceId, reason).fold(
                onSuccess = { revoked ->
                    localState.update {
                        it.copy(feedback = G4FeedbackMessage(R.string.g4_c22_msg_device_revoked))
                    }
                    notifyAccessRevokedPush(targetDevice?.pairedAccountId ?: revoked.pairedAccountId, deviceId)
                },
                onFailure = { err ->
                    localState.update { it.copy(feedback = mapG4ErrorFeedback(err)) }
                },
            )
        }
    }

    fun reserveAsset(
        assetId: String,
        borrowerName: String = resolvedActorName("Thành viên"),
        startHour: Int,
        endHour: Int,
    ) {
        if (!uiState.value.canWrite) {
            localState.update { it.copy(feedback = G4FeedbackMessage(R.string.g4_common_err_forbidden, isError = true)) }
            return
        }
        viewModelScope.launch {
            repository.reserveAsset(assetId, borrowerName, startHour, endHour, householdId).fold(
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

    fun checkInByQr(
        qrCode: String = localState.value.qrInput.ifBlank { uiState.value.selectedAsset?.qrCode.orEmpty() },
        borrowerName: String = resolvedActorName("Thành viên"),
    ) {
        if (!uiState.value.canWrite) {
            localState.update { it.copy(feedback = G4FeedbackMessage(R.string.g4_common_err_forbidden, isError = true)) }
            return
        }
        if (localState.value.isUploadingPhoto) return
        val effectiveQr = qrCode.trim()
        val matchedAsset = uiState.value.assets.firstOrNull { it.qrCode.equals(effectiveQr, ignoreCase = true) }
        val stagedOwnerId = localState.value.pendingPhotoAssetId
        val matchesTarget = matchedAsset != null && (stagedOwnerId == null || stagedOwnerId == matchedAsset.assetId)
        val note = if (matchesTarget) localState.value.conditionNoteInput else ""
        val stagedBytes = if (matchesTarget) localState.value.pendingPhotoBytes else null
        val stagedMime = localState.value.pendingPhotoMimeType

        viewModelScope.launch {
            var uploadedDocId: String? = null
            var uploadedSha: String? = null
            val canUploadBeforeCheckIn = stagedBytes != null &&
                documentRepository != null &&
                matchedAsset != null &&
                matchedAsset.status != CareAssetStatus.IN_USE
            if (canUploadBeforeCheckIn) {
                localState.update { it.copy(isUploadingPhoto = true) }
                val upload = try {
                    uploadConditionPhoto(matchedAsset!!, ConditionReportPhase.CHECK_IN, stagedBytes!!, stagedMime)
                } finally {
                    localState.update { it.copy(isUploadingPhoto = false) }
                }
                val doc = upload.getOrElse { err ->
                    localState.update { it.copy(feedback = mapG4ErrorFeedback(err, R.string.g4_c22_err_photo_upload)) }
                    return@launch
                }
                uploadedDocId = doc.documentId
                uploadedSha = doc.checksumSha256
            }

            repository.checkInAssetByQr(
                qrCode = effectiveQr,
                borrowerName = borrowerName,
                householdId = householdId,
                conditionNote = note,
                photoDocumentId = uploadedDocId,
                photoChecksumSha256 = uploadedSha,
            ).fold(
                onSuccess = { updated ->
                    val nextCache = if (uploadedDocId != null && stagedBytes != null) {
                        localState.value.loadedPhotos + (uploadedDocId to stagedBytes)
                    } else {
                        localState.value.loadedPhotos
                    }
                    localState.update {
                        it.copy(
                            qrInput = "",
                            conditionNoteInput = "",
                            pendingPhotoBytes = null,
                            pendingPhotoAssetId = null,
                            loadedPhotos = nextCache,
                            feedback = G4FeedbackMessage(R.string.g4_s22_msg_checked_in),
                        )
                    }
                    publishAssetTimelineBestEffort(
                        asset = updated,
                        phase = ConditionReportPhase.CHECK_IN,
                        summary = "Nhận thiết bị ${updated.name} (${C22ConditionPhotoLogic.shortAssetCode(updated.qrCode)}) bởi $borrowerName",
                    )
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
        qrCode: String = localState.value.qrInput.ifBlank { uiState.value.selectedAsset?.qrCode.orEmpty() },
        needsCheck: Boolean = false,
        outOfService: Boolean = false,
    ) {
        if (!uiState.value.canWrite) {
            localState.update { it.copy(feedback = G4FeedbackMessage(R.string.g4_common_err_forbidden, isError = true)) }
            return
        }
        if (localState.value.isUploadingPhoto) return
        val effectiveQr = qrCode.trim()
        val matchedAsset = uiState.value.assets.firstOrNull { it.qrCode.equals(effectiveQr, ignoreCase = true) }
        val stagedOwnerId = localState.value.pendingPhotoAssetId
        val matchesTarget = matchedAsset != null && (stagedOwnerId == null || stagedOwnerId == matchedAsset.assetId)
        val note = if (matchesTarget) localState.value.conditionNoteInput else ""
        val stagedBytes = if (matchesTarget) localState.value.pendingPhotoBytes else null
        val stagedMime = localState.value.pendingPhotoMimeType
        val allowedStatus = matchedAsset == null || if (outOfService) {
            matchedAsset.status == CareAssetStatus.IN_USE || matchedAsset.status == CareAssetStatus.AVAILABLE
        } else {
            matchedAsset.status == CareAssetStatus.IN_USE
        }
        if (!allowedStatus) {
            localState.update {
                it.copy(feedback = G4FeedbackMessage(R.string.g4_s22_err_not_in_use, isError = true))
            }
            return
        }

        viewModelScope.launch {
            var uploadedDocId: String? = null
            var uploadedSha: String? = null
            if (stagedBytes != null && documentRepository != null && matchedAsset != null) {
                localState.update { it.copy(isUploadingPhoto = true) }
                val upload = try {
                    uploadConditionPhoto(matchedAsset, ConditionReportPhase.RETURN, stagedBytes, stagedMime)
                } finally {
                    localState.update { it.copy(isUploadingPhoto = false) }
                }
                val doc = upload.getOrElse { err ->
                    localState.update { it.copy(feedback = mapG4ErrorFeedback(err, R.string.g4_c22_err_photo_upload)) }
                    return@launch
                }
                uploadedDocId = doc.documentId
                uploadedSha = doc.checksumSha256
            }

            repository.returnAssetByQr(
                qrCode = effectiveQr,
                conditionNote = note,
                needsCheck = needsCheck,
                outOfService = outOfService,
                householdId = householdId,
                photoDocumentId = uploadedDocId,
                photoChecksumSha256 = uploadedSha,
            ).fold(
                onSuccess = { updated ->
                    val nextCache = if (uploadedDocId != null && stagedBytes != null) {
                        localState.value.loadedPhotos + (uploadedDocId to stagedBytes)
                    } else {
                        localState.value.loadedPhotos
                    }
                    localState.update {
                        it.copy(
                            qrInput = "",
                            conditionNoteInput = "",
                            pendingPhotoBytes = null,
                            pendingPhotoAssetId = null,
                            loadedPhotos = nextCache,
                            feedback = G4FeedbackMessage(R.string.g4_s22_msg_returned),
                        )
                    }
                    publishAssetTimelineBestEffort(
                        asset = updated,
                        phase = ConditionReportPhase.RETURN,
                        summary = "Trả thiết bị ${updated.name} (${updated.status.name})",
                    )
                },
                onFailure = { err ->
                    val res = when (err) {
                        is ContractError.NotFound -> R.string.g4_s22_err_qr_not_found
                        is ContractError.Conflict -> R.string.g4_s22_err_not_in_use
                        else -> R.string.g4_s22_err_unavailable
                    }
                    localState.update {
                        it.copy(feedback = G4FeedbackMessage(res, isError = true))
                    }
                },
            )
        }
    }

    private suspend fun uploadConditionPhoto(
        asset: CareAssetItem,
        phase: ConditionReportPhase,
        bytes: ByteArray,
        mimeType: String,
    ) = run {
        val repo = documentRepository!!
        val docId = C22ConditionPhotoLogic.buildConditionPhotoDocumentId(
            assetId = asset.assetId,
            phase = phase,
            suffix = UUID.randomUUID().toString().replace("-", "").take(12),
        )
        val phaseLabel = if (phase == ConditionReportPhase.CHECK_IN) "Nhận" else "Trả"
        repo.addDocument(
            request = NewDocument(
                documentId = docId,
                targetId = householdId,
                scope = CareScope.SHARED_ASSETS,
                type = DocumentType.ASSET_CONDITION_PHOTO,
                title = "${asset.name} · $phaseLabel",
                mimeType = mimeType,
                engagementId = null,
            ),
            content = DocumentContentSource { ByteArrayInputStream(bytes) },
        ).also { result ->
            result.getOrNull()?.let { doc ->
                runCatching {
                    repo.link(doc.documentId, SourceRef(SourceType.ASSET_HANDOVER, asset.assetId))
                }
            }
        }
    }

    private suspend fun publishAssetTimelineBestEffort(
        asset: CareAssetItem,
        phase: ConditionReportPhase,
        summary: String,
    ) {
        val adapter = timelineAdapter ?: return
        val reportId = asset.conditionReports.lastOrNull()?.reportId ?: "${clock()}"
        runCatching {
            adapter.publish(
                TimelineEvent(
                    targetId = householdId,
                    scope = CareScope.SHARED_ASSETS,
                    source = SourceRef(SourceType.ASSET_HANDOVER, "${asset.assetId}-$reportId"),
                    sourceRevision = 1L,
                    timestampUtcEpochMillis = clock(),
                    summary = summary.take(160),
                    engagementId = null,
                ),
            )
        }
    }

    private fun notifyAccessRevokedPush(pairedAccountId: String, deviceId: String) {
        val dispatcher = backendPushDispatcher ?: return
        val session = authRepository?.currentSession?.value ?: return
        if (!session.isSignedIn || session.uid.isBlank()) return
        if (pairedAccountId.isBlank() || pairedAccountId == session.uid) return
        val profileId = session.activeProfileId ?: FakeAccessChecker.DEFAULT_PROFILE_ID
        viewModelScope.launch {
            dispatcher.dispatchPushEvent(
                recipientAccountIds = listOf(pairedAccountId),
                payload = PushEventPayload(
                    eventId = "evt-c22-revoke-${deviceId}-${UUID.randomUUID()}",
                    type = PushEventType.ACCESS_CHANGED,
                    targetRouteId = profileId,
                    genericTitleKey = PushGenericTitleKey.ACCESS_CHANGED,
                    occurredAtEpochMillis = clock(),
                    profileId = profileId,
                ),
            )
        }
    }

    private fun resolvedActorName(fallback: String): String {
        val session = authRepository?.currentSession?.value
        return if (session != null && session.isSignedIn && session.displayName.isNotBlank()) {
            session.displayName
        } else {
            fallback
        }
    }

    companion object {
        private const val MAX_CACHED_CONDITION_PHOTOS = 12
    }

    private fun resolvedDeviceModelName(): String {
        val model = runCatching { Build.MODEL?.trim() }.getOrNull().orEmpty()
        return if (model.isNotEmpty() && !model.equals("unknown", ignoreCase = true)) {
            model.take(80)
        } else {
            "Android Device"
        }
    }
}

// ============================================================================
// S23: Shift Replacement (C23 · Synced with C10, C02, C09, C11 & Timeline)
// ============================================================================

data class S23UiState(
    val replacement: ShiftReplacementItem? = null,
    val replacements: List<ShiftReplacementItem> = emptyList(),
    val selectedCandidateId: String? = null,
    val currentAccountUid: String? = null,
    val isProfileOwner: Boolean = true,
    val canWrite: Boolean = true,
    val profileDisplayName: String = "",
    val pendingTasks: List<CareTaskItem> = emptyList(),
    val oldHelperHasOtherClaimedShifts: Boolean = false,
    val lastAccessSync: C23AccessSyncSummary? = null,
    val handoffNoteInput: String = "",
    val feedback: G4FeedbackMessage? = null,
) {
    /** True when the signed-in user is the profile owner or original requester allowed to manage the request. */
    val canManageReplacement: Boolean
        get() {
            if (!canWrite) return false
            val uid = currentAccountUid?.takeIf { it.isNotBlank() } ?: return true
            val req = replacement ?: return false
            return isProfileOwner || req.createdByAccountId == uid
        }

    /** True when the signed-in user may confirm the currently offered candidate (never self-confirm). */
    val canConfirmCandidateOffer: Boolean
        get() {
            if (!canWrite) return false
            val uid = currentAccountUid?.takeIf { it.isNotBlank() } ?: return true
            val req = replacement ?: return false
            return canManageReplacement && req.offeredCandidateUid != uid
        }

    /** True when the signed-in user may decline/withdraw the pending offer (requester/owner or offered candidate). */
    val canDeclineCandidateOffer: Boolean
        get() {
            if (!canWrite) return false
            val uid = currentAccountUid?.takeIf { it.isNotBlank() } ?: return true
            val req = replacement ?: return false
            return canManageReplacement || req.offeredCandidateUid == uid
        }

    /** True when the signed-in user may record an acceptance offer for [candidate]. */
    fun canAcceptAsCandidate(candidate: ReplacementCandidate): Boolean {
        if (!canWrite || candidate.hasOverlapConflict || candidate.offered) return false
        val uid = currentAccountUid?.takeIf { it.isNotBlank() } ?: return true
        val req = replacement ?: return false
        return candidate.accountId == uid &&
            uid != req.createdByAccountId &&
            uid != req.originalHelperUid
    }

    /** Currently selected candidate resolved strictly by [selectedCandidateId] from [replacement]. */
    val selectedCandidate: ReplacementCandidate?
        get() = replacement?.candidates?.firstOrNull { it.candidateId == selectedCandidateId }

    /** True when the signed-in user IS the invited candidate who can accept the replacement offer. */
    val isCurrentUserCandidate: Boolean
        get() {
            val uid = currentAccountUid?.takeIf { it.isNotBlank() } ?: return false
            val req = replacement ?: return false
            return req.candidates.any { it.accountId == uid && !it.hasOverlapConflict } &&
                uid != req.createdByAccountId &&
                uid != req.originalHelperUid
        }

    /** True when the primary CTA can send an invitation or record an offer for [selectedCandidate]. */
    val canSubmitReplacementOffer: Boolean
        get() {
            if (!canWrite) return false
            val req = replacement ?: return false
            if (req.status == ReplacementStatus.REPLACED || req.status == ReplacementStatus.CANCELED) {
                return false
            }
            val candidate = selectedCandidate ?: return false
            return !candidate.hasOverlapConflict && !candidate.offered
        }

    /** True when the replacement includes medication intake confirmation in its shift-scoped C02 grant. */
    val includesMedicationConfirmScope: Boolean
        get() = replacement?.scopePreview?.let { C23ShiftReplacementLogic.scopeSummaryIncludesMedication(it) } == true
}

@HiltViewModel
class S23ShiftReplacementViewModel internal constructor(
    private val repository: G4CareRepository,
    private val authRepository: AuthRepository?,
    private val accessRepository: G4AccessManagementRepository?,
    private val accessChecker: AccessChecker?,
    private val profileRepository: ProfileRepository?,
    private val timelineAdapter: TimelineAdapter?,
    private val closureBackendClient: C10ClosureBackendClient?,
    private val backendPushDispatcher: GlueckBackendPushDispatcher?,
    savedStateHandle: SavedStateHandle,
    private val clock: () -> Long = System::currentTimeMillis,
) : ViewModel() {

    @Inject
    constructor(
        repository: G4CareRepository,
        authRepository: AuthRepository,
        accessRepository: G4AccessManagementRepository,
        accessChecker: AccessChecker,
        profileRepository: ProfileRepository,
        timelineAdapter: TimelineAdapter,
        closureBackendClient: C10ClosureBackendClient,
        backendPushDispatcher: GlueckBackendPushDispatcher,
        savedStateHandle: SavedStateHandle,
    ) : this(
        repository = repository,
        authRepository = authRepository,
        accessRepository = accessRepository,
        accessChecker = accessChecker,
        profileRepository = profileRepository,
        timelineAdapter = timelineAdapter,
        closureBackendClient = closureBackendClient,
        backendPushDispatcher = backendPushDispatcher,
        savedStateHandle = savedStateHandle,
        clock = System::currentTimeMillis,
    )

    internal constructor(
        repository: G4CareRepository,
        authRepository: AuthRepository?,
        accessRepository: G4AccessManagementRepository?,
        backendPushDispatcher: GlueckBackendPushDispatcher?,
        savedStateHandle: SavedStateHandle,
        clock: () -> Long = System::currentTimeMillis,
    ) : this(
        repository = repository,
        authRepository = authRepository,
        accessRepository = accessRepository,
        accessChecker = null,
        profileRepository = null,
        timelineAdapter = null,
        closureBackendClient = null,
        backendPushDispatcher = backendPushDispatcher,
        savedStateHandle = savedStateHandle,
        clock = clock,
    )

    constructor(
        repository: G4CareRepository,
        savedStateHandle: SavedStateHandle,
    ) : this(
        repository = repository,
        authRepository = null,
        accessRepository = null,
        accessChecker = null,
        profileRepository = null,
        timelineAdapter = null,
        closureBackendClient = null,
        backendPushDispatcher = null,
        savedStateHandle = savedStateHandle,
        clock = System::currentTimeMillis,
    )

    private val profileId: String =
        savedStateHandle.get<String>("profileId") ?: FakeAccessChecker.DEFAULT_PROFILE_ID

    private val initialRequestId: String =
        savedStateHandle.get<String>("requestId") ?: "shift-req-01"

    private val selectedRequestId = MutableStateFlow(initialRequestId)
    private val localState = MutableStateFlow(S23UiState())

    private val sessionKeyFlow = (authRepository?.currentSession ?: MutableStateFlow(null))
        .map { it?.uid.orEmpty() }
        .distinctUntilChanged()

    @OptIn(ExperimentalCoroutinesApi::class)
    private val replacementsFlow = sessionKeyFlow.flatMapLatest { uid ->
        flow {
            val scopedEngagementId = resolveScopedEngagementId(uid)
            emitAll(
                repository.observeReplacements(profileId, scopedEngagementId).catch { error ->
                    localState.update { it.copy(feedback = mapG4ErrorFeedback(error)) }
                    emit(emptyList())
                },
            )
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private val activeReplacementFlow = selectedRequestId.flatMapLatest { reqId ->
        repository.observeReplacement(reqId, profileId).catch { emit(null) }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private val pendingTasksFlow = sessionKeyFlow.flatMapLatest {
        repository.observeTasks(profileId)
            .map { tasks -> tasks.filter { it.status != CareTaskStatus.DONE } }
            .catch { emit(emptyList()) }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private val engagementShiftsFlow = activeReplacementFlow.flatMapLatest { req ->
        val engId = req?.engagementId?.takeIf { it.isNotBlank() }
        if (engId == null) {
            flowOf(emptyList())
        } else {
            repository.observeShifts(engId, profileId).catch { emit(emptyList()) }
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private val actorMetaFlow = sessionKeyFlow.flatMapLatest { uid ->
        flow {
            val owner = if (authRepository == null || uid.isBlank()) true else repository.isProfileOwner(profileId)
            val session = authRepository?.currentSession?.value
            val actorId = if (authRepository == null) {
                FakeAccessChecker.ACTOR_OWNER
            } else {
                session?.takeIf { it.isSignedIn }?.uid.orEmpty()
            }
            val scopedEng = resolveScopedEngagementId(uid)
            val canWrite = when {
                session?.isSignedIn == true && session.defaultRole == CareRole.VIEW_ONLY -> false
                authRepository != null && owner -> true
                accessChecker != null -> runCatching {
                    accessChecker.checkAccess(
                        actorId = actorId,
                        profileId = profileId,
                        scope = CareScope.SUPPORT_SHIFTS,
                        action = CareAction.WRITE,
                        engagementId = scopedEng,
                    ).isSuccess
                }.getOrDefault(false)
                else -> true
            }
            val profileName = profileRepository?.let { repo ->
                runCatching { repo.profile(profileId).getOrNull()?.displayName }.getOrNull()
            }.orEmpty()
            emit(S23ActorMeta(uid = uid, isOwner = owner, canWrite = canWrite, profileName = profileName))
        }
    }

    private val coreDataFlow = combine(
        activeReplacementFlow,
        replacementsFlow,
        pendingTasksFlow,
        engagementShiftsFlow,
    ) { directReplacement, allReplacements, pendingTasks, engShifts ->
        S23CoreBundle(directReplacement, allReplacements, pendingTasks, engShifts)
    }

    val uiState: StateFlow<S23UiState> = combine(
        coreDataFlow,
        actorMetaFlow,
        localState,
    ) { core, meta, local ->
        val replacement = core.directReplacement
        val matchingExisting = local.selectedCandidateId?.takeIf { id ->
            replacement?.candidates?.any { it.candidateId == id } == true
        }
        val effectiveCandidateId = matchingExisting
            ?: replacement?.candidates?.firstOrNull { !it.hasOverlapConflict }?.candidateId
            ?: replacement?.candidates?.firstOrNull()?.candidateId

        val oldUid = replacement?.originalHelperUid?.takeIf { it.isNotBlank() }
        val oldName = replacement?.originalHelperName.orEmpty()
        val hasOtherClaimedShifts = replacement != null && core.engagementShifts.any { shift ->
            if (shift.shiftId == replacement.shiftId || shift.status != ShiftStatus.CLAIMED) {
                false
            } else if (oldUid != null && !shift.assignedHelperUid.isNullOrBlank()) {
                shift.assignedHelperUid == oldUid
            } else {
                oldName.isNotBlank() && shift.assignedHelperName.equals(oldName, ignoreCase = true)
            }
        }

        local.copy(
            replacement = replacement,
            replacements = core.allReplacements,
            selectedCandidateId = effectiveCandidateId,
            currentAccountUid = meta.uid.ifBlank { null },
            isProfileOwner = meta.isOwner,
            canWrite = meta.canWrite,
            profileDisplayName = meta.profileName,
            pendingTasks = core.pendingTasks,
            oldHelperHasOtherClaimedShifts = hasOtherClaimedShifts,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = S23UiState(),
    )

    private suspend fun resolveScopedEngagementId(uid: String): String? {
        if (uid.isBlank() || accessRepository == null) return null
        val grants = accessRepository.listGrants(profileId, "").getOrDefault(emptyList())
        return grants.firstOrNull {
            it.granteeAccountId == uid &&
                it.profileId == profileId &&
                it.status == GrantStatus.ACTIVE &&
                !it.engagementId.isNullOrBlank()
        }?.engagementId
    }

    /** Explicitly switches to a replacement request selected by the user. */
    fun selectReplacement(requestId: String) {
        if (requestId.isBlank()) return
        selectedRequestId.value = requestId
        localState.update { it.copy(selectedCandidateId = null, feedback = null) }
    }

    /** Selects a candidate by real [candidateId] for the S23 offer action. */
    fun selectCandidate(candidateId: String) {
        localState.update { it.copy(selectedCandidateId = candidateId, feedback = null) }
    }

    /** Updates the optional handoff note draft shown on S23. */
    fun onHandoffNoteChanged(value: String) {
        localState.update { it.copy(handoffNoteInput = value, feedback = null) }
    }

    /**
     * In two-party Firestore mode:
     * - If caller is the requester/owner inviting another real account -> sends invitation (keeps OPEN) + T02b push.
     * - If caller is the candidate account (or isolated FAKE unit test) -> records candidate acceptance (OFFER_RECEIVED).
     */
    fun sendReplacementOfferForSelected() {
        val state = uiState.value
        if (!state.canWrite) {
            localState.update { it.copy(feedback = G4FeedbackMessage(R.string.g4_common_err_forbidden, isError = true)) }
            return
        }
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
        val uid = authRepository?.currentSession?.value?.takeIf { it.isSignedIn }?.uid
        val isTwoPartyInvite = authRepository != null &&
            candidate.accountId.isNotBlank() &&
            uid != null &&
            candidate.accountId != uid
        if (isTwoPartyInvite) {
            inviteSelectedCandidate(req.requestId, candidate, state.handoffNoteInput)
        } else {
            recordCandidateOffer(candidate.candidateId, state.handoffNoteInput)
        }
    }

    private fun inviteSelectedCandidate(
        requestId: String,
        candidate: ReplacementCandidate,
        handoffNote: String,
    ) {
        viewModelScope.launch {
            repository.inviteCandidate(requestId, candidate.candidateId, handoffNote, profileId).fold(
                onSuccess = { updated ->
                    localState.update {
                        it.copy(
                            handoffNoteInput = "",
                            feedback = G4FeedbackMessage(R.string.g4_c23_msg_invite_sent),
                        )
                    }
                    notifyShiftReplacementPush(
                        eventType = PushEventType.HELP_REQUEST_CLAIMED,
                        titleKey = PushGenericTitleKey.HELP_REQUEST,
                        requestId = updated.requestId,
                        engagementId = updated.engagementId,
                        explicitRecipientUid = candidate.accountId,
                    )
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

    fun recordCandidateOffer(candidateId: String, handoffNote: String = "") {
        if (!uiState.value.canWrite) {
            localState.update { it.copy(feedback = G4FeedbackMessage(R.string.g4_common_err_forbidden, isError = true)) }
            return
        }
        val activeReqId = uiState.value.replacement?.requestId ?: selectedRequestId.value
        viewModelScope.launch {
            repository.recordCandidateOffer(activeReqId, candidateId, handoffNote, profileId).fold(
                onSuccess = { updated ->
                    localState.update {
                        it.copy(
                            handoffNoteInput = "",
                            feedback = G4FeedbackMessage(R.string.g4_s23_msg_offer_recorded),
                        )
                    }
                    notifyShiftReplacementPush(
                        eventType = PushEventType.HELP_REQUEST_CLAIMED,
                        titleKey = PushGenericTitleKey.HELP_REQUEST,
                        requestId = updated.requestId,
                        engagementId = updated.engagementId,
                    )
                },
                onFailure = { err ->
                    val res = when (err) {
                        is ContractError.Conflict -> R.string.g4_s23_err_candidate_overlap
                        is ContractError.Forbidden -> R.string.g4_common_err_forbidden
                        is ContractError.NotFound -> R.string.g4_common_not_found
                        else -> R.string.g4_common_err_action_failed
                    }
                    localState.update { it.copy(feedback = G4FeedbackMessage(res, isError = true)) }
                },
            )
        }
    }

    /** Declines a candidate's replacement offer and notifies the counterpart via T02b. */
    fun declineCandidateOffer(candidateId: String) {
        if (!uiState.value.canWrite) {
            localState.update { it.copy(feedback = G4FeedbackMessage(R.string.g4_common_err_forbidden, isError = true)) }
            return
        }
        val activeReqId = uiState.value.replacement?.requestId ?: selectedRequestId.value
        viewModelScope.launch {
            repository.declineCandidateOffer(activeReqId, candidateId, profileId).fold(
                onSuccess = { updated ->
                    localState.update {
                        it.copy(feedback = G4FeedbackMessage(R.string.g4_c23_msg_offer_declined))
                    }
                    notifyShiftReplacementPush(
                        eventType = PushEventType.HELP_REQUEST_UNCLAIMED,
                        titleKey = PushGenericTitleKey.HELP_REQUEST,
                        requestId = updated.requestId,
                        engagementId = updated.engagementId,
                    )
                },
                onFailure = { err ->
                    localState.update { it.copy(feedback = mapG4ErrorFeedback(err)) }
                },
            )
        }
    }

    /**
     * Atomically confirms a C23 shift replacement, generates a C09 handoff with unfinished tasks,
     * grants shift-bounded C02 access (no historical health scopes) to the incoming helper,
     * revokes the departing helper's C11 call policy when no other shifts remain, and publishes to Timeline.
     */
    fun confirmReplacement(candidateId: String, expectedRevision: Long) {
        val currentState = uiState.value
        if (!currentState.canWrite) {
            localState.update { it.copy(feedback = G4FeedbackMessage(R.string.g4_common_err_forbidden, isError = true)) }
            return
        }
        val activeReqId = currentState.replacement?.requestId ?: selectedRequestId.value
        val pendingTitles = currentState.pendingTasks.map { it.title }
        val revokeOldCallPolicy = !currentState.oldHelperHasOtherClaimedShifts

        viewModelScope.launch {
            repository.confirmReplacement(
                requestId = activeReqId,
                candidateId = candidateId,
                expectedRevision = expectedRevision,
                profileId = profileId,
                pendingTaskTitles = pendingTitles,
            ).fold(
                onSuccess = { updated ->
                    val newHelperUid = updated.confirmedReplacementUid
                        ?.takeIf { it.isNotBlank() }
                        ?: updated.candidates.firstOrNull { it.candidateId == candidateId }?.accountId.orEmpty()
                    val oldHelperUid = updated.originalHelperUid.takeIf { it.isNotBlank() }
                    val (windowStart, windowEnd) = C23ShiftReplacementLogic.computeShiftWindowEpochMillis(
                        dayLabel = updated.shiftDayLabel,
                        startHour = updated.shiftStartHour,
                        endHour = updated.shiftEndHour,
                        fallbackNowMillis = clock(),
                    )
                    val syncResult = if (accessRepository != null && newHelperUid.isNotBlank()) {
                        accessRepository.syncShiftReplacementAccess(
                            profileId = profileId,
                            engagementId = updated.engagementId,
                            oldHelperUid = oldHelperUid,
                            newHelperUid = newHelperUid,
                            shiftEffectiveFromEpochMillis = windowStart,
                            shiftExpiresAtEpochMillis = windowEnd,
                            includeMedicationConfirm = C23ShiftReplacementLogic.scopeSummaryIncludesMedication(updated.scopePreview),
                            revokeOldHelperCallPolicy = revokeOldCallPolicy,
                        )
                    } else {
                        null
                    }
                    val syncSummary = syncResult?.getOrNull()
                    val currentUid = authRepository?.currentSession?.value?.takeIf { it.isSignedIn }?.uid
                    val accessSyncWarning = syncResult != null && (
                        syncResult.isFailure || (newHelperUid != currentUid && syncSummary?.grantSynced != true)
                    )

                    // Disconnect ONLY departing helper's C11 calls if they have no remaining shifts in this engagement
                    if (revokeOldCallPolicy && !oldHelperUid.isNullOrBlank() && oldHelperUid != newHelperUid) {
                        val engId = updated.engagementId?.takeIf { it.isNotBlank() }
                        if (engId != null) {
                            runCatching {
                                closureBackendClient?.revokeEngagementCalls(
                                    profileId = profileId,
                                    engagementId = engId,
                                    targetAccountId = oldHelperUid,
                                )
                            }
                        }
                        dispatchCallRevokedPushBestEffort(
                            oldHelperUid = oldHelperUid,
                            requestId = updated.requestId,
                            engagementId = updated.engagementId,
                        )
                    }

                    publishReplacementTimelineBestEffort(updated)

                    val feedbackMsg = when {
                        updated.handoffSyncWarning ->
                            G4FeedbackMessage(R.string.g4_c23_msg_replaced_handoff_warning, isError = true)
                        accessSyncWarning ->
                            G4FeedbackMessage(R.string.g4_c23_msg_replaced_access_warning, isError = true)
                        else ->
                            G4FeedbackMessage(R.string.g4_s23_msg_replaced)
                    }
                    localState.update {
                        it.copy(
                            lastAccessSync = syncSummary,
                            feedback = feedbackMsg,
                        )
                    }
                    notifyShiftReplacementPush(
                        eventType = PushEventType.SYNC_HINT,
                        titleKey = PushGenericTitleKey.SYNC_HINT,
                        requestId = updated.requestId,
                        engagementId = updated.engagementId,
                    )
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
        if (!uiState.value.canWrite) {
            localState.update { it.copy(feedback = G4FeedbackMessage(R.string.g4_common_err_forbidden, isError = true)) }
            return
        }
        val activeReqId = uiState.value.replacement?.requestId ?: selectedRequestId.value
        viewModelScope.launch {
            repository.markReplacementUnfilled(activeReqId, profileId).fold(
                onSuccess = { updated ->
                    localState.update { it.copy(feedback = G4FeedbackMessage(R.string.g4_s23_msg_unfilled)) }
                    notifyShiftReplacementPush(
                        eventType = PushEventType.HELP_REQUEST_UNCLAIMED,
                        titleKey = PushGenericTitleKey.HELP_REQUEST,
                        requestId = updated.requestId,
                        engagementId = updated.engagementId,
                    )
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
        if (!uiState.value.canWrite) {
            localState.update { it.copy(feedback = G4FeedbackMessage(R.string.g4_common_err_forbidden, isError = true)) }
            return
        }
        val activeReqId = uiState.value.replacement?.requestId ?: selectedRequestId.value
        viewModelScope.launch {
            repository.cancelReplacement(activeReqId, profileId).fold(
                onSuccess = { updated ->
                    localState.update { it.copy(feedback = G4FeedbackMessage(R.string.g4_s23_msg_canceled)) }
                    notifyShiftReplacementPush(
                        eventType = PushEventType.SYNC_HINT,
                        titleKey = PushGenericTitleKey.SYNC_HINT,
                        requestId = updated.requestId,
                        engagementId = updated.engagementId,
                    )
                },
                onFailure = {
                    localState.update {
                        it.copy(feedback = G4FeedbackMessage(R.string.g4_common_not_found, isError = true))
                    }
                },
            )
        }
    }

    private suspend fun publishReplacementTimelineBestEffort(updated: ShiftReplacementItem) {
        val adapter = timelineAdapter ?: return
        val replacementName = updated.confirmedReplacementName.orEmpty().ifBlank { "Người hỗ trợ mới" }
        runCatching {
            adapter.publish(
                TimelineEvent(
                    targetId = profileId,
                    scope = CareScope.CARE_TASKS_HANDOFF,
                    source = SourceRef(SourceType.CARE_TASK, "c23-${updated.requestId}"),
                    sourceRevision = updated.revision,
                    timestampUtcEpochMillis = clock(),
                    summary = "Thay ca ${updated.shiftTimeLabel}: ${updated.originalHelperName} → $replacementName".take(160),
                    engagementId = updated.engagementId,
                ),
            )
        }
    }

    private suspend fun dispatchCallRevokedPushBestEffort(
        oldHelperUid: String,
        requestId: String,
        engagementId: String?,
    ) {
        val dispatcher = backendPushDispatcher ?: return
        val sessionUid = authRepository?.currentSession?.value?.takeIf { it.isSignedIn }?.uid
        if (oldHelperUid == sessionUid) return
        runCatching {
            dispatcher.dispatchPushEvent(
                recipientAccountIds = listOf(oldHelperUid),
                payload = PushEventPayload(
                    eventId = "evt-c23-callrev-${requestId}-${UUID.randomUUID()}",
                    type = PushEventType.CALL_REVOKED,
                    targetRouteId = requestId,
                    genericTitleKey = PushGenericTitleKey.CALL_REVOKED,
                    occurredAtEpochMillis = clock(),
                    profileId = profileId,
                    engagementId = engagementId,
                ),
            )
        }
    }

    private fun notifyShiftReplacementPush(
        eventType: PushEventType,
        titleKey: PushGenericTitleKey,
        requestId: String,
        engagementId: String?,
        explicitRecipientUid: String? = null,
    ) {
        val dispatcher = backendPushDispatcher ?: return
        val session = authRepository?.currentSession?.value ?: return
        val accRepo = accessRepository ?: return
        if (!session.isSignedIn || session.uid.isBlank()) return
        viewModelScope.launch {
            val recipients = if (!explicitRecipientUid.isNullOrBlank() && explicitRecipientUid != session.uid) {
                listOf(explicitRecipientUid)
            } else {
                val grants = accRepo.listGrants(profileId, "").getOrDefault(emptyList())
                buildSet {
                    grants.firstOrNull { it.profileId == profileId }?.ownerAccountId
                        ?.takeIf { it.isNotBlank() }
                        ?.let { add(it) }
                    grants.forEach { grant ->
                        val active = grant.profileId == profileId && grant.status == GrantStatus.ACTIVE
                        val sameEng = engagementId.isNullOrBlank() || grant.engagementId == null || grant.engagementId == engagementId
                        val hasScope = CareScope.SUPPORT_SHIFTS in grant.scopes ||
                            CareScope.CARE_TASKS_HANDOFF in grant.scopes
                        if (active && sameEng && hasScope && grant.granteeAccountId.isNotBlank()) {
                            add(grant.granteeAccountId)
                        }
                    }
                    remove(session.uid)
                }.take(20)
            }
            if (recipients.isEmpty()) return@launch
            dispatcher.dispatchPushEvent(
                recipientAccountIds = recipients,
                payload = PushEventPayload(
                    eventId = "evt-c23-${requestId}-${UUID.randomUUID()}",
                    type = eventType,
                    targetRouteId = requestId,
                    genericTitleKey = titleKey,
                    occurredAtEpochMillis = clock(),
                    profileId = profileId,
                    engagementId = engagementId,
                ),
            )
        }
    }

    private data class S23ActorMeta(
        val uid: String,
        val isOwner: Boolean,
        val canWrite: Boolean,
        val profileName: String,
    )

    private data class S23CoreBundle(
        val directReplacement: ShiftReplacementItem?,
        val allReplacements: List<ShiftReplacementItem>,
        val pendingTasks: List<CareTaskItem>,
        val engagementShifts: List<SupportShiftItem>,
    )
}
