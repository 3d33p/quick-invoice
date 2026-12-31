package app.quickinvoice

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.hardware.biometrics.BiometricManager.Authenticators
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Asks for a fingerprint, face or the phone's own PIN before showing the app.
 * It belongs to this phone, so it isn't part of the backup.
 */
class AppLock(context: Context) {
    private val prefs = context.getSharedPreferences("lock", Context.MODE_PRIVATE)
    private val keyguard = context.getSystemService(KeyguardManager::class.java)

    var enabled by mutableStateOf(prefs.getBoolean("enabled", false))
        private set
    var locked by mutableStateOf(enabled)
        private set

    private var leftAt: Long? = null
    private var asking: CancellationSignal? = null

    /** The prompt opens by itself once per visit. After that the user taps Unlock. */
    private var asked = false

    /** Without any screen lock on the phone, there is nothing to ask for and nothing to protect. */
    private val available get() = keyguard.isDeviceSecure

    fun onStart() {
        val away = SystemClock.elapsedRealtime() - (leftAt ?: return)
        if (enabled && asking == null && away > GRACE_MILLIS) locked = true
    }

    fun onResume(activity: Activity) {
        if (Build.VERSION.SDK_INT >= 33) activity.setRecentsScreenshotEnabled(!enabled)
        if (!locked) return
        if (!available) locked = false else if (!asked && asking == null) unlock(activity)
    }

    fun onStop() {
        // Typing the PIN is a screen of its own, which also stops the app.
        if (asking != null) return
        leftAt = SystemClock.elapsedRealtime()
        asked = false
    }

    fun unlock(activity: Activity) {
        asked = true
        ask(activity, "Unlock Quick Invoice") { locked = false }
    }

    /** Both directions need the user to confirm. Returns false if the phone has no screen lock. */
    fun toggle(activity: Activity): Boolean {
        if (!available) return false
        ask(activity, if (enabled) "Turn off app lock" else "Turn on app lock") {
            enabled = !enabled
            prefs.edit().putBoolean("enabled", enabled).apply()
            if (Build.VERSION.SDK_INT >= 33) activity.setRecentsScreenshotEnabled(!enabled)
        }
        return true
    }

    private fun ask(activity: Activity, title: String, onSuccess: () -> Unit) {
        asking?.cancel()
        val signal = CancellationSignal()
        asking = signal
        val prompt = BiometricPrompt.Builder(activity).setTitle(title).apply {
            if (Build.VERSION.SDK_INT >= 30) {
                setAllowedAuthenticators(Authenticators.BIOMETRIC_WEAK or Authenticators.DEVICE_CREDENTIAL)
            } else {
                @Suppress("DEPRECATION")
                setDeviceCredentialAllowed(true)
            }
        }.build()
        prompt.authenticate(signal, activity.mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                if (asking === signal) asking = null
                onSuccess()
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                if (asking === signal) asking = null
            }
        })
    }

    private companion object {
        /** Long enough to look at a PDF or pick a file and come back without unlocking again. */
        const val GRACE_MILLIS = 60_000L
    }
}
