package com.glueck.app.core.auth

import com.glueck.app.core.contracts.ContractError
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** Fake T01: test nhanh 5 vai trò ([CareRole]) và đổi `activeProfileId`. */
@Singleton
class FakeAuthRepository @Inject constructor(
    private val cleanupRegistry: SessionCleanupRegistry,
) : AuthRepository {
    private val signedOut = UserSession(
        uid = "",
        displayName = "",
        email = "",
        isSignedIn = false,
        activeProfileId = null,
        defaultRole = CareRole.OWNER,
    )
    private val _currentSession = MutableStateFlow(signedOut)

    override val currentSession: StateFlow<UserSession> = _currentSession.asStateFlow()

    override suspend fun signInDemo(role: CareRole): Result<UserSession> {
        val previous = _currentSession.value
        val newUid = "fake-${role.name.lowercase()}-001"
        if (previous.isSignedIn && previous.uid != newUid) {
            cleanupRegistry.runAll(CleanupReason.ACCOUNT_SWITCH)
        }
        val updated = UserSession(
            uid = newUid,
            displayName = "Demo ${role.name}",
            email = "${role.name.lowercase()}@glueck.local",
            isSignedIn = true,
            activeProfileId = defaultProfileFor(role),
            defaultRole = role,
        )
        _currentSession.value = updated
        return Result.success(updated)
    }

    override suspend fun setActiveProfile(profileId: String): Result<Unit> {
        val session = _currentSession.value
        if (!session.isSignedIn) return Result.failure(ContractError.Unauthenticated())
        _currentSession.value = session.copy(activeProfileId = profileId)
        return Result.success(Unit)
    }

    override suspend fun signOut(): Result<Unit> {
        try {
            cleanupRegistry.runAll(CleanupReason.SIGN_OUT)
        } finally {
            _currentSession.value = signedOut
        }
        return Result.success(Unit)
    }

    private fun defaultProfileFor(role: CareRole) = "profile-self-001".takeIf { role == CareRole.OWNER }
        ?: "profile-${role.name.lowercase()}-001"
}
