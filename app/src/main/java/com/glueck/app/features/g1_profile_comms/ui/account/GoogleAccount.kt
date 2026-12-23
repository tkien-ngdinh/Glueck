package com.glueck.app.features.g1_profile_comms.ui.account

import android.app.Activity
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential

/** The explicit Google button uses the branded account picker. The credential never enters UI state. */
internal suspend fun getGoogleIdToken(activity: Activity): String? {
    val resource = activity.resources.getIdentifier("default_web_client_id", "string", activity.packageName)
    if (resource == 0) return null
    val option = GetSignInWithGoogleOption.Builder(activity.getString(resource)).build()
    val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
    val credential = CredentialManager.create(activity).getCredential(activity, request).credential
    if (credential !is CustomCredential ||
        credential.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
    ) return null
    return GoogleIdTokenCredential.createFrom(credential.data).idToken
}
