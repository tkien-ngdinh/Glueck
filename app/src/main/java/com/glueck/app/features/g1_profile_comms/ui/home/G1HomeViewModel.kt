package com.glueck.app.features.g1_profile_comms.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.auth.CareRole
import com.glueck.app.R
import com.glueck.app.core.auth.UserSession
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.features.g1_profile_comms.ui.common.errorMessageRes
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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

    private val _emailSignIn = MutableStateFlow(EmailSignInState())
    val emailSignIn: StateFlow<EmailSignInState> = _emailSignIn.asStateFlow()

    /** Real account sign-in through T01. The password is passed on and never kept in the state. */
    fun signInWithEmail(email: String, password: String) {
        if (_emailSignIn.value.busy) return
        _emailSignIn.value = EmailSignInState(busy = true)
        viewModelScope.launch {
            val failure = auth.signInWithEmail(email, password).exceptionOrNull()
            _emailSignIn.value = EmailSignInState(
                messageRes = failure?.let {
                    if (it is ContractError.Unauthenticated) R.string.g1_home_email_failed else errorMessageRes(it)
                },
            )
        }
    }

    fun signOut() {
        viewModelScope.launch { auth.signOut() }
    }
}

/** Outcome of the email form: [messageRes] is set after a failed attempt. */
data class EmailSignInState(val busy: Boolean = false, val messageRes: Int? = null)
