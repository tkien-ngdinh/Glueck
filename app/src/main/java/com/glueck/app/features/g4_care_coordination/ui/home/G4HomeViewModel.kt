package com.glueck.app.features.g4_care_coordination.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.auth.UserSession
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

@HiltViewModel
class G4HomeViewModel @Inject constructor(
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
