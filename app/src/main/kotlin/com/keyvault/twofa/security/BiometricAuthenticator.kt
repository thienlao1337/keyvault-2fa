package com.keyvault.twofa.security

import android.app.KeyguardManager
import android.content.Context
import android.os.Build
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.suspendCancellableCoroutine
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

enum class AuthAvailability { Available, NoDeviceCredential }

sealed interface AuthResult {
    data object Success : AuthResult
    data object Cancelled : AuthResult
    data class Error(val code: Int, val message: String) : AuthResult
}

/**
 * BiometricPrompt with device-credential (PIN / pattern / password) fallback.
 *
 * `BIOMETRIC_STRONG or DEVICE_CREDENTIAL` is not supported on API 28–29, so older devices use
 * `BIOMETRIC_WEAK or DEVICE_CREDENTIAL`. No CryptoObject is involved (the Keystore key is not
 * auth-bound), so the weaker class is acceptable there.
 */
@Singleton
class BiometricAuthenticator @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    private val allowedAuthenticators: Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) BIOMETRIC_STRONG or DEVICE_CREDENTIAL
        else BIOMETRIC_WEAK or DEVICE_CREDENTIAL

    /** Biometrics always require a secure lock screen, so a secure keyguard is the precondition. */
    fun availability(): AuthAvailability {
        val keyguard = context.getSystemService(KeyguardManager::class.java)
        return if (keyguard?.isDeviceSecure == true) AuthAvailability.Available else AuthAvailability.NoDeviceCredential
    }

    suspend fun authenticate(activity: FragmentActivity, title: String, subtitle: String): AuthResult =
        suspendCancellableCoroutine { continuation ->
            val callback = object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    if (continuation.isActive) continuation.resume(AuthResult.Success)
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    if (continuation.isActive) continuation.resume(mapError(errorCode, errString))
                }
                // onAuthenticationFailed (a non-matching finger) is not terminal: the prompt stays up.
            }
            val prompt = BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), callback)
            val info = BiometricPrompt.PromptInfo.Builder()
                .setTitle(title)
                .setSubtitle(subtitle)
                .setAllowedAuthenticators(allowedAuthenticators)
                .build()
            prompt.authenticate(info)
            continuation.invokeOnCancellation { prompt.cancelAuthentication() }
        }

    private fun mapError(code: Int, message: CharSequence): AuthResult = when (code) {
        BiometricPrompt.ERROR_USER_CANCELED,
        BiometricPrompt.ERROR_NEGATIVE_BUTTON,
        BiometricPrompt.ERROR_CANCELED,
        -> AuthResult.Cancelled
        else -> AuthResult.Error(code, message.toString())
    }
}
