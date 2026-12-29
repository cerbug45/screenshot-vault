package com.baris.screenshotvault.core.security

import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import javax.crypto.Cipher
import android.app.KeyguardManager
import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.activity.result.ActivityResultLauncher
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.baris.screenshotvault.R

/**
 * Asks Android to verify the person. Create it in onCreate, every time, so that a prompt that is open during
 * rotation reports to the new activity.
 *
 * [confirmCredential] must pass RESULT_OK to [AppLock.authSucceeded] and anything else to [AppLock.authFailed].
 */
class DeviceAuthenticator(
    private val activity: FragmentActivity,
    private val appLock: AppLock,
    private val confirmCredential: ActivityResultLauncher<Intent>,
) {
    private val keyguard = activity.getSystemService(KeyguardManager::class.java)

    private val prompt = BiometricPrompt(
        activity,
        ContextCompat.getMainExecutor(activity),
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                appLock.authSucceeded()
            }

            // Nothing is retried here: the person asks again with a button.
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                appLock.authFailed(
                    when (errorCode) {
                        BiometricPrompt.ERROR_USER_CANCELED,
                        BiometricPrompt.ERROR_NEGATIVE_BUTTON,
                        BiometricPrompt.ERROR_CANCELED,
                        -> null
                        BiometricPrompt.ERROR_LOCKOUT,
                        BiometricPrompt.ERROR_LOCKOUT_PERMANENT,
                        -> LockError.TOO_MANY_ATTEMPTS
                        else -> LockError.FAILED
                    },
                )
            }
        },
    )

    fun refreshDeviceSecurity() = appLock.onDeviceSecurity(keyguard.isDeviceSecure)

    /** Runs [action] once the person has shown to be the owner. Without a screen lock there is nobody to tell apart. */
    fun confirm(action: () -> Unit) {
        refreshDeviceSecurity()
        if (keyguard.isDeviceSecure) authenticate(LockAction.Run(action)) else action()
    }

    fun authenticate(action: LockAction) {
        refreshDeviceSecurity()
        if (!keyguard.isDeviceSecure) return
        // BIOMETRIC_STRONG with DEVICE_CREDENTIAL is not supported on API 28 and 29; WEAK is.
        val allowed = BIOMETRIC_WEAK or DEVICE_CREDENTIAL
        if (BiometricManager.from(activity).canAuthenticate(allowed) != BiometricManager.BIOMETRIC_SUCCESS) {
            useScreenLock(action)
            return
        }
        appLock.request(action)
        try {
            prompt.authenticate(
                BiometricPrompt.PromptInfo.Builder()
                    .setTitle(activity.getString(R.string.lock_prompt_title))
                    // With DEVICE_CREDENTIAL allowed there must be no negative button.
                    .setAllowedAuthenticators(allowed)
                    .build(),
            )
        } catch (_: IllegalArgumentException) {
            useScreenLock(action)
        }
    }

    /** The system's PIN, pattern or password screen, for when the biometric prompt can't be used. */
    fun useScreenLock(action: LockAction) {
        appLock.request(action)
        @Suppress("DEPRECATION")
        val intent = keyguard.createConfirmDeviceCredentialIntent(activity.getString(R.string.lock_prompt_title), null)
        if (intent == null) {
            appLock.authFailed(LockError.FAILED)
            refreshDeviceSecurity()
            return
        }
        try {
            confirmCredential.launch(intent)
        } catch (_: ActivityNotFoundException) {
            appLock.authFailed(LockError.FAILED)
        }
    }
}

/** Create it in onCreate, like [DeviceAuthenticator]. A prompt open during rotation is closed without a result. */
class ActivityBiometricGate(private val activity: FragmentActivity) : BiometricGate {
    override fun isAvailable(): Boolean =
        BiometricManager.from(activity).canAuthenticate(BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS

    override fun release(cipher: Cipher, title: String, onResult: (Cipher?) -> Unit) {
        val prompt = BiometricPrompt(
            activity,
            ContextCompat.getMainExecutor(activity),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onResult(result.cryptoObject?.cipher)
                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) = onResult(null)
            },
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setNegativeButtonText(activity.getString(R.string.cancel))
            .setAllowedAuthenticators(BIOMETRIC_STRONG)
            .build()
        prompt.authenticate(info, BiometricPrompt.CryptoObject(cipher))
    }
}
