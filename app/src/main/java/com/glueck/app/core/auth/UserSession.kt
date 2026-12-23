package com.glueck.app.core.auth

data class UserSession(
    val uid: String,
    val displayName: String,
    val email: String,
    val isSignedIn: Boolean,
    val activeProfileId: String? = null,
    val defaultRole: CareRole = CareRole.OWNER,
    val needsEmailVerification: Boolean = false,
)
