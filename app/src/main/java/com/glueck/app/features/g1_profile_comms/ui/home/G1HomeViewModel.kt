package com.glueck.app.features.g1_profile_comms.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.auth.UserSession
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** Entry screen of the G1 tab: the demo T01 session and the way into the five G1 screens. */
@HiltViewModel
class G1HomeViewModel @Inject constructor(
    private val auth: AuthRepository,
) : ViewModel() {
    val session: StateFlow<UserSession> = auth.currentSession

    fun signIn(role: CareRole) {
        viewModelScope.launch { auth.signInDemo(role) }
    }

    fun signOut() {
        viewModelScope.launch { auth.signOut() }
    }
}
