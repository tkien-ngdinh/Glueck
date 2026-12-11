package com.glueck.app.features.g4_care_coordination.ui

import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.glueck.app.R
import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.contracts.AccessChangeReason
import com.glueck.app.core.contracts.CallPolicy
import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.GrantStatus
import com.glueck.app.core.contracts.ProfileGrant
import com.glueck.app.features.g4_care_coordination.data.CareAssetItem
import com.glueck.app.features.g4_care_coordination.data.CareHandoffItem
import com.glueck.app.features.g4_care_coordination.data.CareTaskItem
import com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker
import com.glueck.app.features.g4_care_coordination.data.G4CareRepository
import com.glueck.app.features.g4_care_coordination.data.ShiftReplacementItem
import com.glueck.app.features.g4_care_coordination.data.SupportEngagementItem
import com.glueck.app.features.g4_care_coordination.data.SupportShiftItem
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject

/**
 * Feedback message wrapper carrying string resource IDs so UI remains 100% localized VI/EN.
 */
data class G4FeedbackMessage(
    @param:StringRes val messageRes: Int,
    val isError: Boolean = false,
)

// ============================================================================
// S02: Access Sharing & RBAC (C02) — Decoupled Health Scopes vs Inventory vs CallPolicy
// ============================================================================

data class S02UiState(
    val profileId: String = FakeAccessChecker.DEFAULT_PROFILE_ID,
    val grants: List<ProfileGrant> = emptyList(),
    val inviteeNameInput: String = "",
    val purposeInput: String = "",
    val selectedRole: CareRole = CareRole.FAMILY_CAREGIVER,
    val ttlDays: Int = 7,
    val includeHealthRead: Boolean = true,
    val includeMedicationConfirm: Boolean = true,
    val includeInventoryScope: Boolean = false,
    val includeCallPolicy: Boolean = false,
    val feedback: G4FeedbackMessage? = null,
)

@HiltViewModel
class S02AccessSharingViewModel internal constructor(
    private val fakeAccessChecker: FakeAccessChecker,
    savedStateHandle: SavedStateHandle,
    private val clock: () -> Long,
) : ViewModel() {

    @Inject
    constructor(
        fakeAccessChecker: FakeAccessChecker,
        savedStateHandle: SavedStateHandle,
    ) : this(
        fakeAccessChecker = fakeAccessChecker,
        savedStateHandle = savedStateHandle,
        clock = { System.currentTimeMillis() },
    )

    private val routeProfileId: String =
        savedStateHandle.get<String>("profileId")
            ?.takeIf { it.isNotBlank() && it != "profile-grandpa-01" }
            ?: FakeAccessChecker.DEFAULT_PROFILE_ID

    private val grantSeq = AtomicInteger(10)
    private val _uiState = MutableStateFlow(S02UiState(profileId = routeProfileId))
    val uiState: StateFlow<S02UiState> = _uiState.asStateFlow()

    init {
        refreshGrants()
    }

    fun refreshGrants() {
        viewModelScope.launch {
            val grants = fakeAccessChecker.listGrantsForProfile(_uiState.value.profileId)
            _uiState.update { it.copy(grants = grants) }
        }
    }

    fun onInviteeChanged(value: String) = _uiState.update { it.copy(inviteeNameInput = value, feedback = null) }
    fun onPurposeChanged(value: String) = _uiState.update { it.copy(purposeInput = value, feedback = null) }
    fun onRoleSelected(role: CareRole) = _uiState.update { it.copy(selectedRole = role) }
    fun onTtlDaysSelected(days: Int) = _uiState.update { it.copy(ttlDays = days) }
    fun onToggleHealthRead(enabled: Boolean) = _uiState.update { it.copy(includeHealthRead = enabled) }
    fun onToggleMedicationConfirm(enabled: Boolean) = _uiState.update { it.copy(includeMedicationConfirm = enabled) }
    fun onToggleInventoryScope(enabled: Boolean) = _uiState.update { it.copy(includeInventoryScope = enabled) }
    fun onToggleCallPolicy(enabled: Boolean) = _uiState.update { it.copy(includeCallPolicy = enabled) }

    /**
     * Grants scoped access (and optionally an independent [CallPolicy]) via [FakeAccessChecker].
     */
    fun createGrant() {
        val state = _uiState.value
        val granteeId = state.inviteeNameInput.trim()
        val purpose = state.purposeInput.trim()
        if (granteeId.isEmpty() || purpose.isEmpty()) {
            _uiState.update {
                it.copy(feedback = G4FeedbackMessage(R.string.g4_s02_err_missing_fields, isError = true))
            }
            return
        }

        val scopes = linkedMapOf<CareScope, Set<CareAction>>()
        if (state.includeHealthRead) {
            scopes[CareScope.PROFILE_CORE] = setOf(CareAction.READ)
            scopes[CareScope.EMERGENCY_CARD] = setOf(CareAction.READ)
        }
        if (state.includeMedicationConfirm) {
            scopes[CareScope.MEDICATION] = if (state.selectedRole == CareRole.VIEW_ONLY) {
                setOf(CareAction.READ)
            } else {
                setOf(CareAction.READ, CareAction.CONFIRM_INTAKE)
            }
        }
        if (state.includeInventoryScope) {
            scopes[CareScope.HOUSEHOLD_INVENTORY] = setOf(CareAction.READ)
        }

        if (scopes.isEmpty() && !state.includeCallPolicy) {
            _uiState.update {
                it.copy(feedback = G4FeedbackMessage(R.string.g4_s02_err_no_permission_selected, isError = true))
            }
            return
        }

        viewModelScope.launch {
            val now = clock()
            val expiresAt = if (state.ttlDays > 0) now + state.ttlDays * ONE_DAY_MILLIS else null
            val seq = grantSeq.incrementAndGet()
            val callPolicy = if (state.includeCallPolicy) {
                CallPolicy(
                    policyId = "call-policy-s02-$seq",
                    allowedAudio = true,
                    allowedVideo = true,
                    canInitiate = true,
                    canReceive = true,
                    effectiveFromEpochMillis = now - 1_000L,
                    expiresAtEpochMillis = expiresAt,
                )
            } else {
                null
            }

            val grant = ProfileGrant(
                grantId = "grant-s02-$seq",
                profileId = state.profileId,
                ownerAccountId = FakeAccessChecker.ACTOR_OWNER,
                granteeAccountId = granteeId,
                role = state.selectedRole,
                purpose = purpose,
                scopes = scopes,
                callPolicy = callPolicy,
                status = GrantStatus.ACTIVE,
                effectiveFromEpochMillis = now - 1_000L,
                expiresAtEpochMillis = expiresAt,
                revision = 1L,
                updatedAtEpochMillis = now,
            )
            fakeAccessChecker.upsertGrant(grant, AccessChangeReason.GRANTED)
            val refreshed = fakeAccessChecker.listGrantsForProfile(state.profileId)
            _uiState.update {
                it.copy(
                    grants = refreshed,
                    inviteeNameInput = "",
                    purposeInput = "",
                    feedback = G4FeedbackMessage(R.string.g4_s02_msg_grant_created),
                )
            }
        }
    }

    /** Partially revokes a single [CareScope] while keeping remaining scopes and [CallPolicy] intact. */
    fun revokeSingleScope(grantId: String, scope: CareScope) {
        viewModelScope.launch {
            fakeAccessChecker.revokeScopes(grantId, setOf(scope))
            val refreshed = fakeAccessChecker.listGrantsForProfile(_uiState.value.profileId)
            _uiState.update {
                it.copy(
                    grants = refreshed,
                    feedback = G4FeedbackMessage(R.string.g4_s02_msg_scope_revoked),
                )
            }
        }
    }

    /** Revokes only the [CallPolicy] independently of medical data scopes. */
    fun revokeCallPolicyOnly(grant: ProfileGrant) {
        viewModelScope.launch {
            fakeAccessChecker.revokeCallPolicy(
                callerAccountId = grant.granteeAccountId,
                calleeAccountId = grant.ownerAccountId,
                profileId = grant.profileId,
            )
            val refreshed = fakeAccessChecker.listGrantsForProfile(_uiState.value.profileId)
            _uiState.update {
                it.copy(
                    grants = refreshed,
                    feedback = G4FeedbackMessage(R.string.g4_s02_msg_call_revoked),
                )
            }
        }
    }

    /** Fully revokes a grant and its attached [CallPolicy]. */
    fun revokeFullGrant(grantId: String) {
        viewModelScope.launch {
            fakeAccessChecker.revokeGrant(grantId)
            val refreshed = fakeAccessChecker.listGrantsForProfile(_uiState.value.profileId)
            _uiState.update {
                it.copy(
                    grants = refreshed,
                    feedback = G4FeedbackMessage(R.string.g4_s02_msg_grant_revoked),
                )
            }
        }
    }

    private companion object {
        const val ONE_DAY_MILLIS = 86_400_000L
    }
}

// ============================================================================
// S09: Care Tasks & Append-Only Handoffs (C09)
// ============================================================================

data class S09UiState(
    val profileId: String = FakeAccessChecker.DEFAULT_PROFILE_ID,
    val tasks: List<CareTaskItem> = emptyList(),
    val handoffs: List<CareHandoffItem> = emptyList(),
    val newHandoffSummary: String = "",
    val addendumDrafts: Map<String, String> = emptyMap(),
    val feedback: G4FeedbackMessage? = null,
)

@HiltViewModel
class S09CareTasksHandoffViewModel @Inject constructor(
    private val repository: G4CareRepository,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val profileId: String =
        savedStateHandle.get<String>("profileId")
            ?.takeIf { it.isNotBlank() && it != "profile-grandpa-01" }
            ?: FakeAccessChecker.DEFAULT_PROFILE_ID

    private val draftState = MutableStateFlow(S09UiState(profileId = profileId))

    val uiState: StateFlow<S09UiState> = combine(
        repository.observeTasks(profileId),
        repository.observeHandoffs(profileId),
        draftState,
    ) { tasks, handoffs, local ->
        local.copy(tasks = tasks, handoffs = handoffs)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = S09UiState(profileId = profileId),
    )

    fun onNewHandoffSummaryChanged(value: String) =
        draftState.update { it.copy(newHandoffSummary = value, feedback = null) }

    fun onAddendumDraftChanged(handoffId: String, value: String) =
        draftState.update {
            it.copy(addendumDrafts = it.addendumDrafts + (handoffId to value), feedback = null)
        }

    fun advanceTask(taskId: String, actorName: String = "Quỳnh (Gia đình)") {
        viewModelScope.launch {
            repository.advanceTaskStatus(taskId, actorName).fold(
                onSuccess = {
                    draftState.update { it.copy(feedback = G4FeedbackMessage(R.string.g4_s09_msg_task_updated)) }
                },
                onFailure = {
                    draftState.update {
                        it.copy(feedback = G4FeedbackMessage(R.string.g4_common_err_action_failed, isError = true))
                    }
                },
            )
        }
    }

    fun sendNewHandoff(authorName: String = "Quỳnh (Gia đình)") {
        val summary = draftState.value.newHandoffSummary
        viewModelScope.launch {
            repository.createAndSendHandoff(profileId, authorName, summary, "C09 · Bàn giao mới").fold(
                onSuccess = {
                    draftState.update {
                        it.copy(
                            newHandoffSummary = "",
                            feedback = G4FeedbackMessage(R.string.g4_s09_msg_handoff_sent),
                        )
                    }
                },
                onFailure = {
                    draftState.update {
                        it.copy(feedback = G4FeedbackMessage(R.string.g4_s09_err_blank_note, isError = true))
                    }
                },
            )
        }
    }

    fun acknowledgeHandoff(handoffId: String, receiverName: String = "Cô Mai (Tiếp ca)") {
        viewModelScope.launch {
            repository.acknowledgeHandoff(handoffId, receiverName).onSuccess {
                draftState.update { it.copy(feedback = G4FeedbackMessage(R.string.g4_s09_msg_handoff_ack)) }
            }
        }
    }

    /** Appends an immutable addendum line to an existing handoff without modifying original text. */
    fun appendAddendum(handoffId: String, authorName: String = "Quỳnh (Gia đình)") {
        val note = draftState.value.addendumDrafts[handoffId].orEmpty()
        viewModelScope.launch {
            repository.appendHandoffAddendum(handoffId, authorName, note).fold(
                onSuccess = {
                    draftState.update {
                        it.copy(
                            addendumDrafts = it.addendumDrafts - handoffId,
                            feedback = G4FeedbackMessage(R.string.g4_s09_msg_addendum_appended),
                        )
                    }
                },
                onFailure = {
                    draftState.update {
                        it.copy(feedback = G4FeedbackMessage(R.string.g4_s09_err_blank_note, isError = true))
                    }
                },
            )
        }
    }
}

// ============================================================================
// S10: Support Engagements & Shift Allocation (C10)
// ============================================================================

data class S10UiState(
    val engagement: SupportEngagementItem? = null,
    val shifts: List<SupportShiftItem> = emptyList(),
    val counterProposalInput: String = "",
    val feedback: G4FeedbackMessage? = null,
)

@HiltViewModel
class S10SupportShiftsViewModel @Inject constructor(
    private val repository: G4CareRepository,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val engagementId: String =
        savedStateHandle.get<String>("engagementId")
            ?.takeIf { it.isNotBlank() && it != "eng-01" }
            ?: FakeAccessChecker.DEFAULT_ENGAGEMENT_ID

    private val localState = MutableStateFlow(S10UiState())

    val uiState: StateFlow<S10UiState> = combine(
        repository.observeEngagement(engagementId),
        repository.observeShifts(engagementId),
        localState,
    ) { engagement, shifts, local ->
        local.copy(engagement = engagement, shifts = shifts)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = S10UiState(),
    )

    fun onCounterProposalChanged(value: String) =
        localState.update { it.copy(counterProposalInput = value, feedback = null) }

    fun acceptProposal(expectedRevision: Long) {
        val id = uiState.value.engagement?.engagementId ?: engagementId
        viewModelScope.launch {
            repository.acceptEngagementProposal(id, expectedRevision).fold(
                onSuccess = {
                    localState.update { it.copy(feedback = G4FeedbackMessage(R.string.g4_s10_msg_proposal_accepted)) }
                },
                onFailure = { err ->
                    val res = if (err is ContractError.Conflict) {
                        R.string.g4_s10_err_stale_revision
                    } else {
                        R.string.g4_common_err_action_failed
                    }
                    localState.update { it.copy(feedback = G4FeedbackMessage(res, isError = true)) }
                },
            )
        }
    }

    fun submitCounterProposal() {
        val id = uiState.value.engagement?.engagementId ?: engagementId
        val text = localState.value.counterProposalInput
        viewModelScope.launch {
            repository.counterProposeEngagement(id, text).fold(
                onSuccess = {
                    localState.update {
                        it.copy(
                            counterProposalInput = "",
                            feedback = G4FeedbackMessage(R.string.g4_s10_msg_counter_sent),
                        )
                    }
                },
                onFailure = {
                    localState.update {
                        it.copy(feedback = G4FeedbackMessage(R.string.g4_s10_err_blank_proposal, isError = true))
                    }
                },
            )
        }
    }

    fun closeEngagement() {
        val id = uiState.value.engagement?.engagementId ?: engagementId
        viewModelScope.launch {
            repository.closeEngagement(id).onSuccess {
                localState.update { it.copy(feedback = G4FeedbackMessage(R.string.g4_s10_msg_closed)) }
            }
        }
    }

    fun claimShift(shiftId: String, helperName: String = "Cô Mai") {
        viewModelScope.launch {
            repository.claimShift(shiftId, helperName).fold(
                onSuccess = {
                    localState.update { it.copy(feedback = G4FeedbackMessage(R.string.g4_s10_msg_shift_claimed)) }
                },
                onFailure = { err ->
                    val res = if (err is ContractError.Conflict) {
                        R.string.g4_s10_err_shift_overlap
                    } else {
                        R.string.g4_common_err_action_failed
                    }
                    localState.update { it.copy(feedback = G4FeedbackMessage(res, isError = true)) }
                },
            )
        }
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
        savedStateHandle.get<String>("householdId")
            ?.takeIf { it.isNotBlank() && it != "household-01" }
            ?: FakeAccessChecker.DEFAULT_HOUSEHOLD_ID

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
                    val res = if (err is ContractError.NotFound) {
                        R.string.g4_s22_err_qr_not_found
                    } else {
                        R.string.g4_s22_err_unavailable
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
    val feedback: G4FeedbackMessage? = null,
)

@HiltViewModel
class S23ShiftReplacementViewModel @Inject constructor(
    private val repository: G4CareRepository,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val requestId: String =
        savedStateHandle.get<String>("requestId")?.takeIf { it.isNotBlank() } ?: "shift-req-01"

    private val localState = MutableStateFlow(S23UiState())

    val uiState: StateFlow<S23UiState> = combine(
        repository.observeReplacement(requestId),
        localState,
    ) { replacement, local ->
        local.copy(replacement = replacement)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = S23UiState(),
    )

    fun recordCandidateOffer(candidateId: String) {
        val id = uiState.value.replacement?.requestId ?: requestId
        viewModelScope.launch {
            repository.recordCandidateOffer(id, candidateId).fold(
                onSuccess = {
                    localState.update { it.copy(feedback = G4FeedbackMessage(R.string.g4_s23_msg_offer_recorded)) }
                },
                onFailure = { err ->
                    val res = if (err is ContractError.Conflict) {
                        R.string.g4_s23_err_candidate_overlap
                    } else {
                        R.string.g4_common_err_action_failed
                    }
                    localState.update { it.copy(feedback = G4FeedbackMessage(res, isError = true)) }
                },
            )
        }
    }

    fun confirmReplacement(candidateId: String, expectedRevision: Long) {
        val id = uiState.value.replacement?.requestId ?: requestId
        viewModelScope.launch {
            repository.confirmReplacement(id, candidateId, expectedRevision).fold(
                onSuccess = {
                    localState.update { it.copy(feedback = G4FeedbackMessage(R.string.g4_s23_msg_replaced)) }
                },
                onFailure = { err ->
                    val res = when (err) {
                        is ContractError.Conflict -> R.string.g4_s23_err_stale_or_overlap
                        is ContractError.Forbidden -> R.string.g4_s23_err_offer_required
                        else -> R.string.g4_common_err_action_failed
                    }
                    localState.update { it.copy(feedback = G4FeedbackMessage(res, isError = true)) }
                },
            )
        }
    }

    fun markUnfilled() {
        val id = uiState.value.replacement?.requestId ?: requestId
        viewModelScope.launch {
            repository.markReplacementUnfilled(id).onSuccess {
                localState.update { it.copy(feedback = G4FeedbackMessage(R.string.g4_s23_msg_unfilled)) }
            }
        }
    }

    fun cancelReplacement() {
        val id = uiState.value.replacement?.requestId ?: requestId
        viewModelScope.launch {
            repository.cancelReplacement(id).onSuccess {
                localState.update { it.copy(feedback = G4FeedbackMessage(R.string.g4_s23_msg_canceled)) }
            }
        }
    }
}