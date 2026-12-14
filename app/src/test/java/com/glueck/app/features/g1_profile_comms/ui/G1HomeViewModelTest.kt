package com.glueck.app.features.g1_profile_comms.ui

import com.glueck.app.R
import com.glueck.app.core.auth.UserSession
import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.features.g1_profile_comms.ui.home.G1HomeViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class G1HomeViewModelTest : G1ViewModelFixture() {
    private class EmailAuth(private val result: Result<UserSession>) : AuthRepository {
        val attempts = mutableListOf<Pair<String, String>>()
        override val currentSession: StateFlow<UserSession> =
            MutableStateFlow(UserSession("", "", "", false))
        override suspend fun signInDemo(role: CareRole) = result
        override suspend fun signInWithEmail(email: String, password: String): Result<UserSession> {
            attempts += email to password
            return result
        }
        override suspend fun setActiveProfile(profileId: String) = Result.success(Unit)
        override suspend fun signOut() = Result.success(Unit)
    }

    private val session = UserSession("uid-1", "A", "a@example.com", true)

    @Test
    fun successfulEmailSignInShowsNoMessageAndForwardsTheCredentials() = runTest(dispatcher) {
        val auth = EmailAuth(Result.success(session))
        val viewModel = G1HomeViewModel(auth)

        viewModel.signInWithEmail("a@example.com", "secret")

        assertEquals(listOf("a@example.com" to "secret"), auth.attempts)
        assertNull(viewModel.emailSignIn.value.messageRes)
        assertFalse(viewModel.emailSignIn.value.busy)
    }

    @Test
    fun wrongPasswordAndOtherFailuresGetTheirOwnMessage() = runTest(dispatcher) {
        val viewModel = G1HomeViewModel(EmailAuth(Result.failure(ContractError.Unauthenticated("bad"))))
        viewModel.signInWithEmail("a@example.com", "bad")
        assertEquals(R.string.g1_home_email_failed, viewModel.emailSignIn.value.messageRes)

        val offline = G1HomeViewModel(EmailAuth(Result.failure(ContractError.Network())))
        offline.signInWithEmail("a@example.com", "x")
        assertEquals(R.string.g1_error_network, offline.emailSignIn.value.messageRes)
    }

    @Test
    fun fakeModeRefusesEmailSignIn() = runTest(dispatcher) {
        val viewModel = G1HomeViewModel(auth)
        viewModel.signInWithEmail("a@example.com", "x")
        assertEquals(R.string.g1_error_forbidden, viewModel.emailSignIn.value.messageRes)
    }
}
