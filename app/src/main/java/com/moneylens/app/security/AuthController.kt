package com.moneylens.app.security

import android.app.KeyguardManager
import android.os.Build
import android.os.SystemClock
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import com.moneylens.app.data.Prefs
import com.moneylens.core.security.LockPolicy
import com.moneylens.core.security.LockPolicy.AuthResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.crypto.Cipher
import javax.crypto.SecretKey

/** Gate for sensitive actions (export, delete, raw SMS, security settings): prompts every time. */
fun interface AuthGate {
    fun require(reason: String, onSuccess: () -> Unit)
}

val LocalAuth = staticCompositionLocalOf<AuthGate> { AuthGate { _, _ -> /* no gate provided: deny */ } }

class AuthController(private val activity: FragmentActivity, private val prefs: Prefs) : AuthGate {

    data class PinRequest(val reason: String, val onResult: (AuthResult) -> Unit)

    var pinRequest by mutableStateOf<PinRequest?>(null)
        private set
    var status by mutableStateOf<String?>(null)
    private var prompting = false

    private val systemAuthenticators: Int =
        if (Build.VERSION.SDK_INT >= 30) BIOMETRIC_STRONG or DEVICE_CREDENTIAL else BIOMETRIC_WEAK or DEVICE_CREDENTIAL

    fun systemUsable(): Boolean = BiometricManager.from(activity).canAuthenticate(systemAuthenticators) == BiometricManager.BIOMETRIC_SUCCESS
    fun strongBiometricEnrolled(): Boolean = BiometricManager.from(activity).canAuthenticate(BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS
    fun deviceSecure(): Boolean = activity.getSystemService(KeyguardManager::class.java)?.isDeviceSecure == true

    /** Unlock the app. Never unlocks on anything but a verified success. */
    fun unlockApp() {
        authenticate("Unlock RupeeThread") { r -> AppLock.unlock(r); status = if (r is AuthResult.Success) null else describe(r) }
    }

    override fun require(reason: String, onSuccess: () -> Unit) {
        authenticate(reason) { r ->
            if (LockPolicy.unlocks(r)) { AppLock.unlock(r); onSuccess() } else { status = describe(r) }
        }
    }

    fun authenticate(reason: String, onResult: (AuthResult) -> Unit) {
        if (prompting) return
        activity.lifecycleScope.launch {
            val pinSet = prefs.snapshot().pinConfigured
            val methods = LockPolicy.availableMethods(systemUsable(), deviceSecure(), pinSet)
            when (methods.firstOrNull()) {
                null -> onResult(AuthResult.Unavailable)
                LockPolicy.Method.APP_PIN -> askPin(reason, onResult)
                else -> systemPrompt(reason, onResult)
            }
        }
    }

    fun askPin(reason: String, onResult: (AuthResult) -> Unit) {
        pinRequest = PinRequest(reason) { r -> pinRequest = null; onResult(r) }
    }

    fun dismissPin() { pinRequest?.onResult?.invoke(AuthResult.Cancelled) }

    /** Verifies an entered PIN with persistent, escalating rate limiting on a clock the user cannot change. */
    suspend fun checkPin(pin: CharArray): AuthResult {
        try {
            val rec = prefs.pinRecord()
            val salt = rec.salt; val verifier = rec.verifier
            if (salt == null || verifier == null) return AuthResult.Unavailable
            if (lockRemainingMs(rec) > 0) return AuthResult.LockedOut
            val ok = withContext(Dispatchers.Default) { runCatching { PinVault.matches(pin, salt, verifier, rec.iterations) }.getOrDefault(false) }
            return if (ok) {
                prefs.setPinFailures(0, 0L, -1, 0L)
                AuthResult.Success(LockPolicy.Method.APP_PIN)
            } else {
                val f = rec.failures + 1
                val d = LockPolicy.pinLockoutMs(f)
                prefs.setPinFailures(f, SystemClock.elapsedRealtime(), Boot.count(activity), d)
                if (d > 0) AuthResult.LockedOut else AuthResult.Failed
            }
        } finally {
            pin.fill('\u0000')
        }
    }

    /** Remaining lockout; re-bases a lockout carried over from before a reboot (or from the old wall-clock format). */
    private suspend fun lockRemainingMs(rec: Prefs.PinRecord): Long {
        val now = SystemClock.elapsedRealtime(); val boot = Boot.count(activity)
        if (rec.lockDurationMs <= 0 && rec.legacyLockedUntil > 0) {
            // Lockout written by v8-v10 (wall clock). Convert conservatively to a full monotonic lockout.
            val d = LockPolicy.pinLockoutMs(rec.failures).coerceAtLeast(LockPolicy.pinLockoutMs(LockPolicy.FREE_PIN_ATTEMPTS))
            prefs.setPinFailures(rec.failures, now, boot, d)
            return d
        }
        if (LockPolicy.pinLockNeedsRebase(rec.lockStartElapsed, rec.lockBoot, rec.lockDurationMs, now, boot)) {
            prefs.setPinFailures(rec.failures, now, boot, rec.lockDurationMs)
            return rec.lockDurationMs
        }
        return LockPolicy.pinLockRemainingMs(rec.lockStartElapsed, rec.lockBoot, rec.lockDurationMs, now, boot)
    }

    suspend fun pinWaitSeconds(): Long = (lockRemainingMs(prefs.pinRecord()) + 999) / 1000

    // ---------------------------------------------------------------- system prompt

    private val authKeyAlias = "moneylens_auth_v1"

    /**
     * A key that can only be used right after a strong biometric or device-credential check, and that
     * Android permanently invalidates if biometric enrolment changes. Using it proves the prompt really
     * succeeded and detects new fingerprints/faces. Returns null where the platform cannot support it.
     */
    private fun authCipher(): Cipher? {
        if (Build.VERSION.SDK_INT < 30 || !deviceSecure()) return null
        return try {
            val ks = Keys.store()
            val key = (ks.getKey(authKeyAlias, null) as? SecretKey) ?: run {
                val gen = javax.crypto.KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
                gen.init(KeyGenParameterSpec.Builder(authKeyAlias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256)
                    .setUserAuthenticationRequired(true)
                    .setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL)
                    .setInvalidatedByBiometricEnrollment(true)
                    .build())
                gen.generateKey()
            }
            Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key) }
        } catch (e: KeyPermanentlyInvalidatedException) {
            runCatching { Keys.store().deleteEntry(authKeyAlias) }
            throw e
        } catch (e: Exception) {
            null
        }
    }

    private fun systemPrompt(reason: String, onResult: (AuthResult) -> Unit, credentialOnly: Boolean = false) {
        var cipher: Cipher? = null
        var authenticators = systemAuthenticators
        var subtitle: String? = null
        if (credentialOnly) {
            authenticators = DEVICE_CREDENTIAL
            subtitle = "Your fingerprint or face settings changed. Confirm with your screen lock."
        } else {
            try {
                cipher = authCipher()
            } catch (e: KeyPermanentlyInvalidatedException) {
                // Enrolment changed: biometrics are not trusted until the screen lock (or app PIN) confirms the user.
                val fallback = LockPolicy.methodsAfterKeyInvalidation(deviceSecure(), pinRequestAllowed())
                when (fallback.firstOrNull()) {
                    LockPolicy.Method.DEVICE_CREDENTIAL -> { systemPrompt(reason, onResult, credentialOnly = true); return }
                    LockPolicy.Method.APP_PIN -> { askPin(reason, onResult); return }
                    else -> { onResult(AuthResult.KeyInvalidated); return }
                }
            }
        }
        prompting = true
        val boundCipher: Cipher? = cipher
        val prompt = BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                prompting = false
                val c = result.cryptoObject?.cipher
                if (boundCipher != null) {
                    // Must be able to use the auth-bound key now; if not, the "success" is not trusted.
                    val proven = runCatching { c?.doFinal(byteArrayOf(1)) != null }.getOrDefault(false)
                    onResult(if (proven) AuthResult.Success(LockPolicy.Method.STRONG_BIOMETRIC_OR_DEVICE_CREDENTIAL) else AuthResult.Failed)
                } else {
                    onResult(AuthResult.Success(if (credentialOnly) LockPolicy.Method.DEVICE_CREDENTIAL else LockPolicy.Method.STRONG_BIOMETRIC_OR_DEVICE_CREDENTIAL))
                }
            }
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                prompting = false
                onResult(mapError(errorCode))
            }
            override fun onAuthenticationFailed() { /* one bad attempt; the prompt stays open */ }
        })
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(reason)
            .apply { subtitle?.let { setSubtitle(it) } }
            .setAllowedAuthenticators(authenticators)
            .setConfirmationRequired(false)
            .build()
        try {
            if (boundCipher != null) prompt.authenticate(info, BiometricPrompt.CryptoObject(boundCipher)) else prompt.authenticate(info)
        } catch (e: Exception) {
            prompting = false
            onResult(AuthResult.Error(-1))
        }
    }

    private var pinKnown = false
    private fun pinRequestAllowed(): Boolean = pinKnown
    /** Called by the Activity whenever settings change, so synchronous paths know whether a PIN exists. */
    fun setPinConfigured(v: Boolean) { pinKnown = v }

    private fun mapError(code: Int): AuthResult = when (code) {
        BiometricPrompt.ERROR_LOCKOUT, BiometricPrompt.ERROR_LOCKOUT_PERMANENT -> AuthResult.LockedOut
        BiometricPrompt.ERROR_USER_CANCELED, BiometricPrompt.ERROR_CANCELED, BiometricPrompt.ERROR_NEGATIVE_BUTTON, BiometricPrompt.ERROR_TIMEOUT -> AuthResult.Cancelled
        BiometricPrompt.ERROR_HW_NOT_PRESENT, BiometricPrompt.ERROR_HW_UNAVAILABLE, BiometricPrompt.ERROR_NO_BIOMETRICS,
        BiometricPrompt.ERROR_NO_DEVICE_CREDENTIAL -> AuthResult.Unavailable
        else -> AuthResult.Error(code)
    }

    fun describe(r: AuthResult): String = when (r) {
        is AuthResult.Success -> "Unlocked"
        AuthResult.Failed -> "Not recognised. Try again."
        AuthResult.Cancelled -> "Cancelled. RupeeThread stays locked."
        AuthResult.LockedOut -> "Too many attempts. Wait, or use another method."
        AuthResult.Unavailable -> "This unlock method is not available on the phone right now. Use your app PIN, or set one up."
        AuthResult.KeyInvalidated -> "Your fingerprint/face settings changed. Confirm with your screen lock or app PIN."
        is AuthResult.Error -> "Authentication error (${r.code}). RupeeThread stays locked."
    }
}

/** Boot counter (Settings.Global.BOOT_COUNT, Android 7+); -1 if the phone does not report it. */
object Boot {
    fun count(context: android.content.Context): Int =
        runCatching { android.provider.Settings.Global.getInt(context.contentResolver, android.provider.Settings.Global.BOOT_COUNT, -1) }.getOrDefault(-1)
}
