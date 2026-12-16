package com.moneylens.app.security

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.SystemClock
import com.moneylens.core.security.LockPolicy
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Process-wide lock state. Deliberately held only in memory: it is never written to a Bundle,
 * preferences or disk, so a process that Android kills and recreates always starts LOCKED.
 * Folding/unfolding recreates the Activity but not the process, so it does not relock.
 *
 * Background SMS ingestion does not depend on this state: receivers and workers use the database
 * directly. The lock controls interactive access to the data, not the data's encryption key.
 */
object AppLock {
    private val _unlocked = MutableStateFlow(false)
    val unlocked: StateFlow<Boolean> = _unlocked

    private var backgroundedAt: Long? = null
    private var screenLockedSinceUse = false
    @Volatile var lastAuthAt: Long? = null
        private set
    @Volatile var lastMethod: LockPolicy.Method? = null
        private set

    fun unlock(result: LockPolicy.AuthResult) {
        if (!LockPolicy.unlocks(result)) { lock(); return }  // fail closed
        lastMethod = (result as LockPolicy.AuthResult.Success).method
        lastAuthAt = SystemClock.elapsedRealtime()
        backgroundedAt = null
        screenLockedSinceUse = false
        _unlocked.value = true
    }

    fun lock() { _unlocked.value = false }

    fun onBackground() { if (_unlocked.value) backgroundedAt = SystemClock.elapsedRealtime() }

    fun onForeground(timeoutMs: Long) {
        val away = backgroundedAt?.let { SystemClock.elapsedRealtime() - it }
        if (LockPolicy.mustRelock(away, timeoutMs, screenLockedSinceUse)) lock()
        backgroundedAt = null
        screenLockedSinceUse = false
    }

    /** "Fresh" authentication for sensitive actions: within the last 30 seconds, otherwise prompt again. */
    fun recentlyAuthenticated(windowMs: Long = 30_000L): Boolean =
        lastAuthAt?.let { SystemClock.elapsedRealtime() - it in 0..windowMs } == true

    /** Locks immediately when the phone screen turns off. Registered once from the Application. */
    fun registerScreenOffWatcher(context: Context) {
        val r = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                if (i.action == Intent.ACTION_SCREEN_OFF) { screenLockedSinceUse = true; lock() }
            }
        }
        val filter = IntentFilter(Intent.ACTION_SCREEN_OFF)
        if (android.os.Build.VERSION.SDK_INT >= 33) context.registerReceiver(r, filter, Context.RECEIVER_NOT_EXPORTED)
        else context.registerReceiver(r, filter)
    }
}
