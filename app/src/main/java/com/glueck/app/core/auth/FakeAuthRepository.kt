package com.glueck.app.core.auth

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class FakeAuthRepository @Inject constructor() : AuthRepository {
    private val _currentSession = MutableStateFlow(
        UserSession(
            uid = "fake-user-001",
            displayName = "Glueck Demo",
            email = "demo@glueck.local",
            isSignedIn = false,
            activeProfileId = "profile-self-001",
            defaultRole = CareRole.OWNER,
        ),
    )

    override val currentSession: StateFlow<UserSession> = _currentSession.asStateFlow()

    override suspend fun signInDemo(role: CareRole): Result<UserSession> {
        val updated = _currentSession.value.copy(
            uid = "fake-${role.name.lowercase()}-001",
            displayName = "Demo ${role.name}",
            isSignedIn = true,
            defaultRole = role,
        )
        _currentSession.value = updated
        return Result.success(updated)
    }

    override suspend fun setActiveProfile(profileId: String): Result<Unit> {
        _currentSession.value = _currentSession.value.copy(activeProfileId = profileId)
        return Result.success(Unit)
    }

    override suspend fun signOut(): Result<Unit> {
        _currentSession.value = _currentSession.value.copy(
            isSignedIn = false,
            defaultRole = CareRole.OWNER,
        )
        return Result.success(Unit)
    }
}
