package com.glueck.app.features.g1_profile_comms.ui.account

import androidx.lifecycle.ViewModel
import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.auth.UserSession
import com.glueck.app.core.contracts.ProfileRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class AccountViewModel @Inject constructor(
    internal val auth: AuthRepository,
    private val profiles: ProfileRepository,
) : ViewModel() {
    suspend fun prepareProfile(session: UserSession): Result<Unit> {
        val profile = profiles.ensurePrimaryProfile(session.displayName)
        return profile.fold(
            onSuccess = { auth.setActiveProfileFor(session.uid, it.profileId) },
            onFailure = { Result.failure(it) },
        )
    }
}
