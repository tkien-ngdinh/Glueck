package com.glueck.app.core.auth

import kotlinx.coroutines.flow.StateFlow

/**
 * T01 Auth & Session contract owned by G1 (Uyên).
 * Feature packages consume this interface rather than Firebase Auth directly.
 */
interface AuthRepository {
    val currentSession: StateFlow<UserSession>

    suspend fun signInDemo(role: CareRole): Result<UserSession>

    suspend fun setActiveProfile(profileId: String): Result<Unit>

    suspend fun signOut(): Result<Unit>
}
