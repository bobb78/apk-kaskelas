package com.example.security

import android.content.Context
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

data class AppLockSettings(
    val lockEnabled: Boolean = false,
    val biometricEnabled: Boolean = true,
    val lockOnBackground: Boolean = true,
    val hasPin: Boolean = false,
    val pinLength: Int = 4
)

object KasSecurityManager {

    private const val PREFS_NAME = "kas_security_prefs"
    private const val KEY_LOCK_ENABLED = "lock_enabled"
    private const val KEY_BIOMETRIC_ENABLED = "biometric_enabled"
    private const val KEY_LOCK_ON_BG = "lock_on_background"
    private const val KEY_PIN_HASH = "pin_hash"
    private const val KEY_PIN_SALT = "pin_salt"
    private const val KEY_PIN_LENGTH = "pin_length"
    private const val EXTERNAL_FLOW_TIMEOUT_MS = 5 * 60 * 1000L

    @Volatile
    private var externalFlowActive: Boolean = false

    @Volatile
    private var externalFlowStartedAtMillis: Long = 0L

    @Volatile
    private var suppressedStopObserved: Boolean = false

    fun beginExternalFlow(nowMillis: Long = System.currentTimeMillis()) {
        externalFlowStartedAtMillis = nowMillis
        suppressedStopObserved = false
        externalFlowActive = true
    }

    fun endExternalFlow() {
        externalFlowActive = false
        suppressedStopObserved = false
        externalFlowStartedAtMillis = 0L
    }

    fun onLifecycleResumed(nowMillis: Long = System.currentTimeMillis()) {
        if (!externalFlowActive) return
        val elapsed = nowMillis - externalFlowStartedAtMillis
        if (suppressedStopObserved || elapsed > 1500L || elapsed < 0L) {
            endExternalFlow()
        }
    }

    fun shouldSuppressAutoLock(nowMillis: Long = System.currentTimeMillis()): Boolean {
        if (!externalFlowActive) return false
        val elapsed = nowMillis - externalFlowStartedAtMillis
        if (elapsed < 0L || elapsed > EXTERNAL_FLOW_TIMEOUT_MS) {
            endExternalFlow()
            return false
        }
        suppressedStopObserved = true
        return true
    }

    fun getSettings(context: Context): AppLockSettings {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val hasPin = !prefs.getString(KEY_PIN_HASH, null).isNullOrBlank()
        return AppLockSettings(
            lockEnabled = prefs.getBoolean(KEY_LOCK_ENABLED, false) && hasPin,
            biometricEnabled = prefs.getBoolean(KEY_BIOMETRIC_ENABLED, true),
            lockOnBackground = prefs.getBoolean(KEY_LOCK_ON_BG, true),
            hasPin = hasPin,
            pinLength = prefs.getInt(KEY_PIN_LENGTH, 4).coerceIn(4, 6)
        )
    }

    fun setPin(context: Context, pin: String, enableLockImmediately: Boolean = true): Boolean {
        val clean = pin.trim()
        if (clean.length !in 4..6 || !clean.all { it.isDigit() }) return false
        val salt = generateSalt()
        val hash = hashPin(clean, salt)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PIN_SALT, salt)
            .putString(KEY_PIN_HASH, hash)
            .putInt(KEY_PIN_LENGTH, clean.length)
            .putBoolean(KEY_LOCK_ENABLED, enableLockImmediately)
            .apply()
        return true
    }

    fun verifyPin(context: Context, pin: String): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val savedHash = prefs.getString(KEY_PIN_HASH, null) ?: return false
        val savedSalt = prefs.getString(KEY_PIN_SALT, null) ?: return false
        val candidateHash = hashPin(pin.trim(), savedSalt)
        return MessageDigest.isEqual(
            savedHash.toByteArray(Charsets.UTF_8),
            candidateHash.toByteArray(Charsets.UTF_8)
        )
    }

    fun setLockEnabled(context: Context, enabled: Boolean) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val hasPin = !prefs.getString(KEY_PIN_HASH, null).isNullOrBlank()
        prefs.edit()
            .putBoolean(KEY_LOCK_ENABLED, enabled && hasPin)
            .apply()
    }

    fun setBiometricEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_BIOMETRIC_ENABLED, enabled)
            .apply()
    }

    fun setLockOnBackground(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_LOCK_ON_BG, enabled)
            .apply()
    }

    fun clearSecurity(context: Context) {
        endExternalFlow()
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .apply()
    }

    fun isBiometricAvailable(context: Context): Boolean {
        val manager = BiometricManager.from(context)
        val result = manager.canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_WEAK or
                BiometricManager.Authenticators.BIOMETRIC_STRONG
        )
        return result == BiometricManager.BIOMETRIC_SUCCESS
    }

    fun authenticateWithBiometric(
        activity: FragmentActivity,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val executor = ContextCompat.getMainExecutor(activity)
        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                super.onAuthenticationSucceeded(result)
                onSuccess()
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                super.onAuthenticationError(errorCode, errString)
                if (errorCode != BiometricPrompt.ERROR_NEGATIVE_BUTTON &&
                    errorCode != BiometricPrompt.ERROR_USER_CANCELED
                ) {
                    onError(errString.toString())
                }
            }

            override fun onAuthenticationFailed() {
                super.onAuthenticationFailed()
                onError("Sidik jari tidak cocok. Coba lagi atau gunakan PIN.")
            }
        }

        val prompt = BiometricPrompt(activity, executor, callback)
        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Buka Kunci Kas Kelas")
            .setSubtitle("Gunakan sidik jari atau biometrik untuk membuka catatan kas")
            .setNegativeButtonText("Gunakan PIN")
            .setConfirmationRequired(false)
            .build()
        prompt.authenticate(promptInfo)
    }

    private fun generateSalt(): String {
        val bytes = ByteArray(16)
        SecureRandom().nextBytes(bytes)
        return Base64.getEncoder().encodeToString(bytes)
    }

    private fun hashPin(pin: String, salt: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val bytes = digest.digest("$salt:$pin".toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }
}
