package com.glueck.app.features.g4_care_coordination.ui.access

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.glueck.app.R
import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.contracts.AccessChecker
import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker
import com.glueck.app.features.g4_care_coordination.model.AccessManagementRepository
import com.glueck.app.features.g4_care_coordination.model.AccessSharingSnapshot
import com.glueck.app.features.g4_care_coordination.model.GrantCategory
import com.glueck.app.features.g4_care_coordination.ui.common.g4ErrorMessageRes
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class InviteFormState(
    val inviteeLabel: String = "Bác sĩ / Hỗ trợ mới",
    val inviteeAccountId: String = "fake-helper-custom-01",
    val purpose: String = "Hỗ trợ theo dõi thuốc & chăm sóc",
    val role: CareRole = CareRole.EXTERNAL_HELPER,
    val category: GrantCategory = GrantCategory.MEDICAL_CARE,
    val selectedScopes: Set<CareScope> = setOf(CareScope.MEDICATION, CareScope.CARE_TASKS_HANDOFF),
    val ttlHours: Int? = 168,
    val includeCallPolicy: Boolean = false,
    val submitting: Boolean = false,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class AccessSharingViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val auth: AuthRepository,
    private val accessChecker: AccessChecker,
    private val repository: AccessManagementRepository,
) : ViewModel() {

    private val requestedProfileId: String? = savedState["profileId"]
    private val reload = MutableStateFlow(0)

    private val _state = MutableStateFlow<UiState<AccessSharingSnapshot>>(UiState.Loading)
    val state: StateFlow<UiState<AccessSharingSnapshot>> = _state.asStateFlow()

    private val _form = MutableStateFlow(InviteFormState())
    val form: StateFlow<InviteFormState> = _form.asStateFlow()

    private val _message = MutableStateFlow<Int?>(null)
    val message: StateFlow<Int?> = _message.asStateFlow()

    init {
        viewModelScope.launch {
            auth.currentSession
                .map { Triple(it.isSignedIn, it.uid, it.activeProfileId) }
                .distinctUntilChanged()
                .flatMapLatest { (signedIn, uid, activeProfile) ->
                    if (!signedIn || uid.isBlank()) {
                        kotlinx.coroutines.flow.flowOf(Triple(false, "", null as String?))
                    } else {
                        val events = accessChecker.observeAccessChanged(uid)
                            .map { Unit }
                            .onStart { emit(Unit) }
                        combine(events, reload) { _, _ ->
                            Triple(true, uid, activeProfile)
                        }
                    }
                }
                .collectLatest { (signedIn, uid, activeProfile) ->
                    if (!signedIn) {
                        _state.value = UiState.Error(R.string.g4_error_signed_out)
                        return@collectLatest
                    }
                    loadSnapshot(uid, activeProfile)
                }
        }
    }

    fun retry() = reload.update { it + 1 }

    fun updateForm(
        inviteeLabel: String = _form.value.inviteeLabel,
        inviteeAccountId: String = _form.value.inviteeAccountId,
        purpose: String = _form.value.purpose,
        role: CareRole = _form.value.role,
        category: GrantCategory = _form.value.category,
        ttlHours: Int? = _form.value.ttlHours,
        includeCallPolicy: Boolean = _form.value.includeCallPolicy,
    ) {
        _form.value = _form.value.copy(
            inviteeLabel = inviteeLabel,
            inviteeAccountId = inviteeAccountId,
            purpose = purpose,
            role = role,
            category = category,
            ttlHours = ttlHours,
            includeCallPolicy = includeCallPolicy,
        )
    }

    fun toggleScope(scope: CareScope) {
        val current = _form.value.selectedScopes
        val next = if (scope in current) current - scope else current + scope
        _form.value = _form.value.copy(selectedScopes = next)
    }

    fun submitInviteAndGrant() {
        val session = auth.currentSession.value
        if (!session.isSignedIn || session.uid.isBlank()) {
            _message.value = R.string.g4_error_signed_out
            return
        }
        val currentForm = _form.value
        val targetProfileId = resolveProfileId(session.activeProfileId)
        _form.value = currentForm.copy(submitting = true)

        viewModelScope.launch {
            val scopesMap = currentForm.selectedScopes.associateWith { scope ->
                when (scope) {
                    CareScope.MEDICATION -> setOf(CareAction.READ, CareAction.CONFIRM_INTAKE)
                    CareScope.CARE_TASKS_HANDOFF, CareScope.SUPPORT_SHIFTS -> setOf(CareAction.READ, CareAction.WRITE)
                    else -> setOf(CareAction.READ)
                }
            }
            val result = repository.createInviteAndGrant(
                actorId = session.uid,
                profileId = targetProfileId,
                inviteeAccountId = currentForm.inviteeAccountId,
                inviteeLabel = currentForm.inviteeLabel,
                role = currentForm.role,
                category = currentForm.category,
                purpose = currentForm.purpose,
                scopes = scopesMap,
                ttlHours = currentForm.ttlHours,
                includeCallPolicy = currentForm.includeCallPolicy,
            )
            _form.value = _form.value.copy(submitting = false)
            result.onSuccess {
                _message.value = R.string.g4_s02_grant_created
                retry()
            }.onFailure { err ->
                _message.value = g4ErrorMessageRes(err)
            }
        }
    }

    fun revokeScope(grantId: String, scope: CareScope) {
        val session = auth.currentSession.value
        if (!session.isSignedIn) {
            _message.value = R.string.g4_error_signed_out
            return
        }
        val targetProfileId = resolveProfileId(session.activeProfileId)
        viewModelScope.launch {
            repository.revokeScope(session.uid, targetProfileId, grantId, scope)
                .onSuccess {
                    _message.value = R.string.g4_s02_scope_revoked
                    retry()
                }
                .onFailure { _message.value = g4ErrorMessageRes(it) }
        }
    }

    fun revokeGrant(grantId: String) {
        val session = auth.currentSession.value
        if (!session.isSignedIn) {
            _message.value = R.string.g4_error_signed_out
            return
        }
        val targetProfileId = resolveProfileId(session.activeProfileId)
        viewModelScope.launch {
            repository.revokeGrant(session.uid, targetProfileId, grantId)
                .onSuccess {
                    _message.value = R.string.g4_s02_grant_revoked
                    retry()
                }
                .onFailure { _message.value = g4ErrorMessageRes(it) }
        }
    }

    fun revokeCallPolicy(calleeAccountId: String) {
        val session = auth.currentSession.value
        if (!session.isSignedIn) {
            _message.value = R.string.g4_error_signed_out
            return
        }
        val targetProfileId = resolveProfileId(session.activeProfileId)
        viewModelScope.launch {
            repository.revokeCallPolicy(session.uid, targetProfileId, calleeAccountId)
                .onSuccess {
                    _message.value = R.string.g4_s02_call_revoked
                    retry()
                }
                .onFailure { _message.value = g4ErrorMessageRes(it) }
        }
    }

    private suspend fun loadSnapshot(uid: String, activeProfileId: String?) {
        val targetProfileId = resolveProfileId(activeProfileId)
        repository.loadAccessSnapshot(uid, targetProfileId)
            .onSuccess { snapshot ->
                _state.value = if (snapshot.grants.isEmpty() && snapshot.callPolicies.isEmpty()) {
                    UiState.Empty
                } else {
                    UiState.Success(snapshot)
                }
            }
            .onFailure { err ->
                _state.value = UiState.Error(g4ErrorMessageRes(err))
            }
    }

    private fun resolveProfileId(activeProfileId: String?): String {
        val requested = requestedProfileId?.takeIf { it.isNotBlank() && it != "profile-grandpa-01" }
        return requested ?: activeProfileId ?: FakeAccessChecker.DEFAULT_PROFILE_ID
    }
}
