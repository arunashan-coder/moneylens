package com.moneylens.app

import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.moneylens.app.di.AppGraph
import com.moneylens.app.security.AppLock
import com.moneylens.app.security.AuthController
import com.moneylens.app.security.PinVault
import com.moneylens.app.ui.MainActivity
import com.moneylens.core.security.LockPolicy
import com.moneylens.core.security.LockPolicy.AuthResult
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Authentication regression tests that drive the real MainActivity. The emulator has no screen
 * lock and no enrolled biometrics, which is exactly the "nothing available" case that failed open
 * in version 7.
 */
@RunWith(AndroidJUnit4::class)
class AuthRegressionDeviceTest {
    @get:Rule val compose = createEmptyComposeRule()

    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx = inst.targetContext
    private val prefs = AppGraph.get(ctx).prefs

    private val lockedText = "RupeeThread is locked"
    private val appText = "Transactions" // navigation label that exists only inside the unlocked app

    @Before fun setUp() = runBlocking {
        MainActivity.introShownThisProcess = true
        prefs.setOnboardingDone(true)
        prefs.setSecuritySetupDone(true)
        prefs.setTourDone(true)
        prefs.clearPin()
        AppLock.lock()
    }

    @After fun tearDown() = runBlocking { prefs.clearPin(); AppLock.lock() }

    private fun visible(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    private fun waitFor(text: String) = compose.waitUntil(10_000) { visible(text) }

    private fun assertLockedUi() {
        waitFor(lockedText)
        assertFalse("financial UI must not be composed while locked", visible(appText))
    }

    @Test fun nothingAvailable_appStaysLocked() {
        ActivityScenario.launch(MainActivity::class.java).use { sc ->
            assertLockedUi()
            // Ask the real controller to authenticate: with no biometrics, screen lock or PIN it must report Unavailable.
            val latch = CountDownLatch(1)
            var result: AuthResult? = null
            sc.onActivity { a -> AuthController(a, prefs).authenticate("test") { r -> result = r; AppLock.unlock(r); latch.countDown() } }
            assertTrue(latch.await(10, TimeUnit.SECONDS))
            assertEquals(AuthResult.Unavailable, result)
            assertFalse(AppLock.unlocked.value)
            assertLockedUi()
            assertTrue(visible("No screen lock or app PIN is available on this phone. Set a screen lock in Android Settings, then return. Your data stays encrypted and locked."))
        }
    }

    @Test fun everyFailureOutcome_keepsLockScreen() {
        ActivityScenario.launch(MainActivity::class.java).use {
            for (r in listOf(AuthResult.Failed, AuthResult.Cancelled, AuthResult.LockedOut, AuthResult.Unavailable, AuthResult.KeyInvalidated, AuthResult.Error(7))) {
                inst.runOnMainSync { AppLock.unlock(r) }
                assertLockedUi()
            }
        }
    }

    @Test fun unlockedApp_survivesFoldStyleRecreation_lockedAppStaysLocked() {
        ActivityScenario.launch(MainActivity::class.java).use { sc ->
            inst.runOnMainSync { AppLock.unlock(AuthResult.Success(LockPolicy.Method.APP_PIN)) }
            waitFor(appText)
            sc.recreate() // configuration change, like folding/unfolding
            waitFor(appText)
            inst.runOnMainSync { AppLock.lock() }
            assertLockedUi()
            sc.recreate()
            assertLockedUi()
        }
    }

    /**
     * Regression test for the version 7 process-death bypass. A fresh process starts with the
     * in-memory lock closed; the Activity is then restored from its saved Bundle. Version 7 stored
     * "unlocked" in that Bundle and reopened unlocked. Here: unlock, then close the lock as a new
     * process would, then restore the Activity from its saved state.
     */
    @Test fun restoredActivityState_neverUnlocks() {
        ActivityScenario.launch(MainActivity::class.java).use { sc ->
            inst.runOnMainSync { AppLock.unlock(AuthResult.Success(LockPolicy.Method.APP_PIN)) }
            waitFor(appText)
            inst.runOnMainSync { AppLock.lock() }
            sc.recreate()
            assertLockedUi()
            assertFalse(AppLock.unlocked.value)
        }
    }

    @Test fun launchIntentsCannotSkipTheLock() {
        val intents = listOf(
            Intent(ctx, MainActivity::class.java).putExtra("route", "security").putExtra("unlocked", true),
            Intent(Intent.ACTION_VIEW, Uri.parse("moneylens://transactions")).setClass(ctx, MainActivity::class.java),
            Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        )
        for (i in intents) ActivityScenario.launch<MainActivity>(i).use { assertLockedUi() }
    }

    @Test fun backgroundTimeoutAndScreenOffRelock() {
        ActivityScenario.launch(MainActivity::class.java).use { sc ->
            inst.runOnMainSync { AppLock.unlock(AuthResult.Success(LockPolicy.Method.APP_PIN)) }
            waitFor(appText)
            // Timeout 0 = lock as soon as the app leaves the screen.
            inst.runOnMainSync { AppLock.onBackground(); AppLock.onForeground(0L) }
            assertLockedUi()
            // Screen turning off locks immediately, even with a long timeout.
            inst.runOnMainSync { AppLock.unlock(AuthResult.Success(LockPolicy.Method.APP_PIN)) }
            waitFor(appText)
            shell("input keyevent KEYCODE_SLEEP")
            Thread.sleep(1_500)
            shell("input keyevent KEYCODE_WAKEUP")
            shell("wm dismiss-keyguard")
            Thread.sleep(1_500)
            assertFalse("screen off must lock", AppLock.unlocked.value)
            sc.recreate()
            assertLockedUi()
        }
    }

    @Test fun wrongPins_rateLimited_andCorrectPinRefusedDuringLockout() {
        val good = "482916".toCharArray()
        runBlocking { val r = PinVault.newRecord(good.copyOf()); prefs.setPin(r.first, r.second, r.third) }
        ActivityScenario.launch(MainActivity::class.java).use { sc ->
            lateinit var auth: AuthController
            sc.onActivity { a -> auth = AuthController(a, prefs) }
            runBlocking {
                repeat(LockPolicy.FREE_PIN_ATTEMPTS - 1) { assertEquals(AuthResult.Failed, auth.checkPin("111111".toCharArray())) }
                assertEquals(AuthResult.LockedOut, auth.checkPin("111111".toCharArray()))
                // Even the correct PIN is refused while locked out.
                assertEquals(AuthResult.LockedOut, auth.checkPin(good.copyOf()))
                assertTrue(auth.pinWaitSeconds() in 1..30)
            }
            assertLockedUi()
        }
    }

    /**
     * Moves the phone clock forward 2 hours during a PIN lockout. Needs the shell to be allowed to
     * set the time (true on the CI emulators); otherwise the test is reported as skipped, not passed.
     */
    @Test fun changingSystemTime_doesNotShortenPinLockout() {
        val good = "736251".toCharArray()
        runBlocking { val r = PinVault.newRecord(good.copyOf()); prefs.setPin(r.first, r.second, r.third) }
        ActivityScenario.launch(MainActivity::class.java).use { sc ->
            lateinit var auth: AuthController
            sc.onActivity { a -> auth = AuthController(a, prefs) }
            runBlocking { repeat(LockPolicy.FREE_PIN_ATTEMPTS) { auth.checkPin("111111".toCharArray()) } }
            val before = System.currentTimeMillis()
            shell("settings put global auto_time 0")
            shell("cmd alarm set-time ${before + 2 * 3_600_000L}")
            Thread.sleep(1_000)
            val moved = System.currentTimeMillis() - before > 3_600_000L
            try {
                assumeTrue("emulator did not allow changing the clock", moved)
                runBlocking {
                    assertEquals(AuthResult.LockedOut, auth.checkPin(good.copyOf()))
                    assertTrue(auth.pinWaitSeconds() > 0)
                }
            } finally {
                shell("cmd alarm set-time ${System.currentTimeMillis() - (if (moved) 2 * 3_600_000L else 0L)}")
                shell("settings put global auto_time 1")
            }
        }
    }

    private fun shell(cmd: String) {
        inst.uiAutomation.executeShellCommand(cmd).use { pfd ->
            android.os.ParcelFileDescriptor.AutoCloseInputStream(pfd).use { it.readBytes() }
        }
    }
}

/** Any screen composed without the real controller (for example, by a future navigation mistake) must deny sensitive actions. */
@RunWith(AndroidJUnit4::class)
class AuthGateDefaultDeviceTest {
    @get:Rule val compose = androidx.compose.ui.test.junit4.createComposeRule()

    @Test fun missingAuthGate_deniesSensitiveActions() {
        var ran = false
        compose.setContent {
            val gate = com.moneylens.app.security.LocalAuth.current
            androidx.compose.runtime.LaunchedEffect(Unit) { gate.require("Export") { ran = true } }
        }
        compose.waitForIdle()
        assertFalse("export/backup/delete must not run without authentication", ran)
    }
}
