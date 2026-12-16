package com.moneylens.core.security

/**
 * Pure decision logic for the application lock, kept free of Android types so every rule is unit
 * tested. Core principle: FAIL CLOSED. The only input that ever unlocks is a verified success.
 */
object LockPolicy {

    enum class Method { STRONG_BIOMETRIC_OR_DEVICE_CREDENTIAL, DEVICE_CREDENTIAL, APP_PIN }

    /** Everything the platform or the PIN check can report. */
    sealed class AuthResult {
        data class Success(val method: Method) : AuthResult()
        data object Failed : AuthResult()            // wrong finger / wrong PIN
        data object Cancelled : AuthResult()         // user or system dismissed the prompt
        data object LockedOut : AuthResult()         // too many attempts (temporary or permanent)
        data object Unavailable : AuthResult()       // no hardware, not enrolled, no credential, unsupported status
        data object KeyInvalidated : AuthResult()    // biometric enrolment changed or credential removed
        data class Error(val code: Int) : AuthResult()
    }

    /** The single place that decides whether an authentication outcome unlocks the app. */
    fun unlocks(result: AuthResult): Boolean = result is AuthResult.Success

    /**
     * Which methods can be offered, given what the device reports. If this returns empty, the
     * caller must route the user to set up an app PIN; it must never treat "nothing available"
     * as permission to enter.
     */
    fun availableMethods(strongBiometricOrCredentialUsable: Boolean, deviceSecure: Boolean, pinConfigured: Boolean): List<Method> {
        val out = ArrayList<Method>()
        if (strongBiometricOrCredentialUsable) out += Method.STRONG_BIOMETRIC_OR_DEVICE_CREDENTIAL
        else if (deviceSecure) out += Method.DEVICE_CREDENTIAL
        if (pinConfigured) out += Method.APP_PIN
        return out
    }

    /** After an enrolment change, biometrics alone are no longer trusted until a credential confirms the user. */
    fun methodsAfterKeyInvalidation(deviceSecure: Boolean, pinConfigured: Boolean): List<Method> =
        buildList { if (deviceSecure) add(Method.DEVICE_CREDENTIAL); if (pinConfigured) add(Method.APP_PIN) }

    /** Auto-lock timeout choices in milliseconds; 0 means "lock as soon as the app leaves the screen". */
    val timeoutChoicesMs = listOf(0L, 30_000L, 60_000L, 5 * 60_000L)

    /**
     * Should the app be locked when it comes back to the foreground?
     * @param backgroundedForMs time spent in background (monotonic clock), null if never backgrounded
     * @param screenWasLocked the phone screen was turned off / locked since last use
     */
    fun mustRelock(backgroundedForMs: Long?, timeoutMs: Long, screenWasLocked: Boolean): Boolean {
        if (screenWasLocked) return true
        if (backgroundedForMs == null) return false
        if (backgroundedForMs < 0) return true // clock anomaly: fail closed
        return backgroundedForMs >= timeoutMs
    }

    // ---- App PIN rate limiting --------------------------------------------------------------

    const val FREE_PIN_ATTEMPTS = 5
    private const val BASE_DELAY_MS = 30_000L
    private const val MAX_DELAY_MS = 60 * 60_000L

    /** Lock-out duration after [failures] consecutive wrong PINs: 0 for the first five, then 30 s doubling to 1 h. */
    fun pinLockoutMs(failures: Int): Long {
        if (failures < FREE_PIN_ATTEMPTS) return 0
        val steps = (failures - FREE_PIN_ATTEMPTS).coerceAtMost(10)
        return (BASE_DELAY_MS shl steps).coerceAtMost(MAX_DELAY_MS)
    }

    /**
     * Time left on a PIN lockout, using only the monotonic clock and the boot count.
     * - Same boot: duration minus monotonic time elapsed since the lockout started.
     * - A reboot (different boot count, or the monotonic clock went backwards): the full duration
     *   again, re-based at the first check after the reboot. Conservative by design.
     * The wall clock is never consulted, so changing the date or time cannot shorten a lockout.
     */
    fun pinLockRemainingMs(startElapsed: Long, startBoot: Int, durationMs: Long, nowElapsed: Long, nowBoot: Int): Long {
        if (durationMs <= 0) return 0
        if (startBoot != nowBoot) return durationMs
        val passed = nowElapsed - startElapsed
        if (passed < 0) return durationMs
        return (durationMs - passed).coerceAtLeast(0)
    }

    /** True when a stored lockout must be re-based to "now" (it was started in an earlier boot). */
    fun pinLockNeedsRebase(startElapsed: Long, startBoot: Int, durationMs: Long, nowElapsed: Long, nowBoot: Int): Boolean =
        durationMs > 0 && (startBoot != nowBoot || nowElapsed < startElapsed)

    /**
     * Whether the app PIN may be removed. Removing it must never leave the app with no way to unlock
     * (which would lock the user out), so it is allowed only while the phone has its own screen lock.
     */
    fun canRemovePin(deviceSecure: Boolean): Boolean = deviceSecure

    /** PIN rules: 6 to 12 digits, not all the same digit, not a straight sequence. */
    fun pinProblem(pin: String): String? {
        if (pin.length !in 6..12 || !pin.all { it.isDigit() }) return "Use 6 to 12 digits"
        if (pin.toSet().size == 1) return "Avoid repeating one digit"
        val asc = "01234567890123456789"; val desc = asc.reversed()
        if (asc.contains(pin) || desc.contains(pin)) return "Avoid simple sequences like 123456"
        return null
    }
}
