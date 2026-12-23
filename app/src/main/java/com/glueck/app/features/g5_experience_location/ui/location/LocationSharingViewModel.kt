package com.glueck.app.features.g5_experience_location.ui.location

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.glueck.app.R
import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.contracts.CreateLocationShareRequest
import com.glueck.app.core.contracts.LocationPoint
import com.glueck.app.core.contracts.LocationShareContract
import com.glueck.app.core.contracts.LocationShareMode
import com.glueck.app.core.contracts.LocationShareSession
import com.glueck.app.core.contracts.LocationShareStatus
import com.glueck.app.core.contracts.LocationShareTtl
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g5_experience_location.ui.common.g5ErrorMessageRes
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@HiltViewModel
class LocationSharingViewModel @Inject constructor(
    private val auth: AuthRepository,
    private val locationShareContract: LocationShareContract,
) : ViewModel() {

    private val reload = MutableStateFlow(0)
    private val seq = AtomicLong(1L)

    private val _selectedMode = MutableStateFlow(LocationShareMode.LIVE)
    val selectedMode: StateFlow<LocationShareMode> = _selectedMode.asStateFlow()

    private val _selectedTtl = MutableStateFlow(LocationShareTtl.MINUTES_30)
    val selectedTtl: StateFlow<LocationShareTtl> = _selectedTtl.asStateFlow()

    private val _isEmergencySos = MutableStateFlow(false)
    val isEmergencySos: StateFlow<Boolean> = _isEmergencySos.asStateFlow()

    private val _hasLocationPermission = MutableStateFlow(true)
    val hasLocationPermission: StateFlow<Boolean> = _hasLocationPermission.asStateFlow()

    private val _isGpsEnabled = MutableStateFlow(true)
    val isGpsEnabled: StateFlow<Boolean> = _isGpsEnabled.asStateFlow()

    private val _state = MutableStateFlow<UiState<List<LocationShareSession>>>(UiState.Loading)
    val state: StateFlow<UiState<List<LocationShareSession>>> = _state.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _message = MutableStateFlow<Int?>(null)
    val message: StateFlow<Int?> = _message.asStateFlow()

    private val _isErrorMessage = MutableStateFlow(false)
    val isErrorMessage: StateFlow<Boolean> = _isErrorMessage.asStateFlow()

    init {
        viewModelScope.launch {
            combine(
                auth.currentSession.map { Triple(it.isSignedIn, it.uid, it.activeProfileId) }.distinctUntilChanged(),
                reload,
            ) { session, _ -> session }.collectLatest { (signedIn, uid, activeProfile) ->
                if (!signedIn || uid.isBlank()) {
                    _state.value = UiState.Error(R.string.g5_error_signed_out)
                    return@collectLatest
                }
                load(uid, activeProfile ?: "profile-self-001")
            }
        }
    }

    fun retry() = reload.update { it + 1 }

    /**
     * Silently refreshes visible sessions so S24 reflects live GPS points pushed by
     * [com.glueck.app.features.g5_experience_location.location.LocationForegroundService]
     * or stops triggered from the notification without wiping the screen on transient hiccups.
     */
    fun refreshSilently() {
        val session = auth.currentSession.value
        if (!session.isSignedIn || session.uid.isBlank() || _busy.value) return
        val profileId = session.activeProfileId ?: "profile-self-001"
        viewModelScope.launch {
            locationShareContract.getVisibleSessions(actorId = session.uid, profileId = profileId)
                .onSuccess { list ->
                    val sorted = list.sortedByDescending { it.status == LocationShareStatus.ACTIVE }
                    _state.value = UiState.Success(sorted)
                }
        }
    }

    fun selectMode(mode: LocationShareMode) {
        _selectedMode.value = mode
    }

    fun selectTtl(ttl: LocationShareTtl) {
        _selectedTtl.value = ttl
    }

    fun setEmergencySos(enabled: Boolean) {
        _isEmergencySos.value = enabled
        if (enabled) {
            _selectedMode.value = LocationShareMode.LIVE
        }
    }

    fun updateLocationPermission(granted: Boolean) {
        _hasLocationPermission.value = granted
    }

    fun updateGpsEnabled(enabled: Boolean) {
        _isGpsEnabled.value = enabled
    }

    fun startSharing(
        deviceId: String = "device-demo-01",
        initialPoint: LocationPoint? = null,
        onStarted: ((LocationShareSession) -> Unit)? = null,
    ) {
        if (_busy.value) return
        val session = auth.currentSession.value
        if (!session.isSignedIn || session.uid.isBlank()) {
            _isErrorMessage.value = true
            _message.value = R.string.g5_error_signed_out
            return
        }
        val profileId = session.activeProfileId ?: "profile-self-001"
        val mode = _selectedMode.value
        if (mode == LocationShareMode.SNAPSHOT && initialPoint == null) {
            _isErrorMessage.value = true
            _message.value = R.string.g5_s24_no_point_yet
            return
        }
        _busy.value = true

        viewModelScope.launch {
            locationShareContract.createSession(
                CreateLocationShareRequest(
                    actorId = session.uid,
                    profileId = profileId,
                    deviceId = deviceId,
                    mode = mode,
                    ttl = _selectedTtl.value,
                    initialPoint = initialPoint,
                    isEmergencySos = _isEmergencySos.value,
                ),
            ).onSuccess { created ->
                _isErrorMessage.value = false
                _message.value = R.string.g5_s24_started_ok
                onStarted?.invoke(created)
                retry()
            }.onFailure { err ->
                _isErrorMessage.value = true
                _message.value = g5ErrorMessageRes(err)
            }
            _busy.value = false
        }
    }

    fun simulatePointUpdate(shareId: String) {
        if (_busy.value) return
        val session = auth.currentSession.value
        if (!session.isSignedIn) return
        _busy.value = true
        viewModelScope.launch {
            val nextSeq = seq.incrementAndGet()
            locationShareContract.updatePoint(
                shareId = shareId,
                actorId = session.uid,
                point = LocationPoint(
                    latitude = 10.7626 + (nextSeq % 5) * 0.0008,
                    longitude = 106.6602 + (nextSeq % 5) * 0.0006,
                    accuracyMeters = 8f,
                    capturedAtEpochMillis = System.currentTimeMillis(),
                    sequence = nextSeq,
                ),
            ).onSuccess {
                _isErrorMessage.value = false
                retry()
            }.onFailure { err ->
                _isErrorMessage.value = true
                _message.value = g5ErrorMessageRes(err)
            }
            _busy.value = false
        }
    }

    fun stopSharing(
        shareId: String,
        onStopped: ((actorId: String) -> Unit)? = null,
    ) {
        if (_busy.value) return
        val session = auth.currentSession.value
        if (!session.isSignedIn) return
        _busy.value = true
        viewModelScope.launch {
            locationShareContract.stopSession(shareId = shareId, actorId = session.uid)
                .onSuccess {
                    _isErrorMessage.value = false
                    _message.value = R.string.g5_s24_stopped_ok
                    onStopped?.invoke(session.uid)
                    retry()
                }
                .onFailure { err ->
                    _isErrorMessage.value = true
                    _message.value = g5ErrorMessageRes(err)
                }
            _busy.value = false
        }
    }

    fun showNavigationUnavailable() {
        _isErrorMessage.value = true
        _message.value = R.string.g5_s24_nav_error
    }

    private suspend fun load(uid: String, profileId: String) {
        locationShareContract.getVisibleSessions(actorId = uid, profileId = profileId)
            .onSuccess { list ->
                val sorted = list.sortedByDescending { it.status == LocationShareStatus.ACTIVE }
                _state.value = UiState.Success(sorted)
            }
            .onFailure { _state.value = UiState.Error(g5ErrorMessageRes(it)) }
    }
}
