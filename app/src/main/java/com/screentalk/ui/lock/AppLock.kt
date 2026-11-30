package com.screentalk.ui.lock

import android.content.Context
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.screentalk.R

/**
 * When the Jarvis app must ask for fingerprint, face or PIN: on first open, and after it has been
 * in the background for more than [graceMs]. Pure logic; the prompt itself is [prompt].
 */
class AppLockState(private val graceMs: Long = GRACE_MS) {
    private var unlocked = false
    private var backgroundSince = 0L

    fun locked(enabled: Boolean) = enabled && !unlocked

    fun unlock() {
        unlocked = true
    }

    fun onBackground(nowMs: Long) {
        backgroundSince = nowMs
    }

    fun onForeground(nowMs: Long) {
        if (unlocked && backgroundSince > 0 && nowMs - backgroundSince > graceMs) unlocked = false
        backgroundSince = 0
    }

    companion object {
        const val GRACE_MS = 60_000L
    }
}

/** The system fingerprint / face / PIN prompt. */
object AppLock {
    private const val AUTHENTICATORS = BIOMETRIC_WEAK or DEVICE_CREDENTIAL

    /** False when the phone has no screen lock, so there's nothing to unlock with. */
    fun available(context: Context): Boolean =
        BiometricManager.from(context).canAuthenticate(AUTHENTICATORS) == BiometricManager.BIOMETRIC_SUCCESS

    fun prompt(activity: FragmentActivity, onResult: (Boolean) -> Unit) {
        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onResult(true)

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) = onResult(false)
        }
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(activity.getString(R.string.lock_title))
            .setSubtitle(activity.getString(R.string.lock_subtitle))
            .setAllowedAuthenticators(AUTHENTICATORS)
            .build()
        BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), callback).authenticate(info)
    }
}
