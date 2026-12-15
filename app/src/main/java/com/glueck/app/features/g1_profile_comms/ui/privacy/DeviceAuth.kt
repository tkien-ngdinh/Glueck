package com.glueck.app.features.g1_profile_comms.ui.privacy

import android.os.Build
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

enum class DeviceAuthResult { SUCCESS, CANCELLED, UNAVAILABLE }

/**
 * Asks the device (fingerprint/face, or the screen lock where the OS allows both) before C16 notes open.
 * Android 9-10 cannot combine biometrics with the screen lock, so there it is biometrics only.
 */
fun authenticateDevice(
    activity: FragmentActivity,
    title: String,
    subtitle: String,
    negative: String,
    onResult: (DeviceAuthResult) -> Unit,
) {
    val withCredential = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
    val authenticators = if (withCredential) BIOMETRIC_STRONG or DEVICE_CREDENTIAL else BIOMETRIC_WEAK
    if (BiometricManager.from(activity).canAuthenticate(authenticators) != BiometricManager.BIOMETRIC_SUCCESS) {
        onResult(DeviceAuthResult.UNAVAILABLE)
        return
    }
    val prompt = BiometricPrompt(
        activity,
        ContextCompat.getMainExecutor(activity),
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) =
                onResult(DeviceAuthResult.SUCCESS)

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) =
                onResult(DeviceAuthResult.CANCELLED)
        },
    )
    val info = BiometricPrompt.PromptInfo.Builder()
        .setTitle(title)
        .setSubtitle(subtitle)
        .setAllowedAuthenticators(authenticators)
        .apply { if (!withCredential) setNegativeButtonText(negative) }
        .build()
    prompt.authenticate(info)
}
