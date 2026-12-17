package com.moneylens.app

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.services.storage.TestStorage
import com.moneylens.app.di.AppGraph
import com.moneylens.app.security.AppLock
import com.moneylens.app.ui.MainActivity
import com.moneylens.core.security.LockPolicy
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Captures preview screenshots of the main screens using clearly labelled DEMO data only
 * (never real financial data). Saved through Test Storage; CI publishes them for review.
 * Not an assertion test: it passes as long as the screens render.
 */
@RunWith(AndroidJUnit4::class)
class UiPreviewTour {
    @get:Rule val compose = createEmptyComposeRule()
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val g = AppGraph.get(inst.targetContext)
    private val storage = TestStorage()

    private fun shell(cmd: String) {
        inst.uiAutomation.executeShellCommand(cmd).use { pfd -> android.os.ParcelFileDescriptor.AutoCloseInputStream(pfd).use { it.readBytes() } }
    }

    private fun shot(name: String) {
        compose.waitForIdle()
        Thread.sleep(700) // let entry animations settle
        compose.waitForIdle()
        val bmp = compose.onRoot().captureToImage().asAndroidBitmap()
        storage.openOutputFile("shots/$name.png").use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** Swipe within the content area (not starting on the navigation bar). */
    private fun scroll() {
        compose.onRoot().performTouchInput {
            swipe(androidx.compose.ui.geometry.Offset(centerX, height * 0.72f), androidx.compose.ui.geometry.Offset(centerX, height * 0.12f), 500)
        }
        compose.waitForIdle()
    }

    private fun tab(route: String) { compose.onNodeWithTag("nav_$route").performClick(); compose.waitForIdle() }

    private fun tour(prefix: String) {
        tab("home"); shot("${prefix}_1_home")
        scroll(); shot("${prefix}_2_home_scrolled")
        tab("transactions"); shot("${prefix}_3_transactions")
        tab("accounts"); shot("${prefix}_4_accounts")
        tab("insights"); shot("${prefix}_5_insights")
        scroll(); shot("${prefix}_6_insights_scrolled")
        tab("assistant"); shot("${prefix}_7_ask")
        val q = "How much did I spend on fuel in the last six months?"
        compose.onAllNodesWithText(q).fetchSemanticsNodes().takeIf { it.isNotEmpty() }?.let {
            compose.onAllNodesWithText(q)[0].performClick(); Thread.sleep(800); shot("${prefix}_8_ask_answer")
        }
    }

    @Test fun captureMainScreens() {
        MainActivity.introShownThisProcess = true
        runBlocking {
            g.repo.deleteEverything()
            g.repo.loadDemo()
            g.prefs.setOnboardingDone(true)
            g.prefs.setSecuritySetupDone(true)
            g.prefs.setTourDone(true)
            g.prefs.setScreenshotProtection(false) // test device only, so the preview can be captured
        }
        try {
            for ((mode, label) in listOf("DARK" to "dark", "LIGHT" to "light")) {
                runBlocking { g.prefs.setThemeMode(mode) }
                ActivityScenario.launch(MainActivity::class.java).use {
                    inst.runOnMainSync { AppLock.unlock(LockPolicy.AuthResult.Success(LockPolicy.Method.APP_PIN)) }
                    compose.waitUntil(10_000) { compose.onAllNodesWithText("Home").fetchSemanticsNodes().isNotEmpty() }
                    tour("phone_$label")
                }
            }
            // Unfolded (large screen) layout.
            runBlocking { g.prefs.setThemeMode("DARK") }
            shell("wm size 2208x1840"); shell("wm density 420")
            ActivityScenario.launch(MainActivity::class.java).use {
                inst.runOnMainSync { AppLock.unlock(LockPolicy.AuthResult.Success(LockPolicy.Method.APP_PIN)) }
                compose.waitUntil(10_000) { compose.onAllNodesWithText("Home").fetchSemanticsNodes().isNotEmpty() }
                tab("home"); shot("unfolded_dark_1_home")
                tab("transactions"); shot("unfolded_dark_3_transactions")
                tab("insights"); shot("unfolded_dark_5_insights")
            }
        } finally {
            shell("wm size reset"); shell("wm density reset"); shell("cmd uimode night no")
            runBlocking { g.prefs.setScreenshotProtection(true); g.prefs.setThemeMode("DARK"); g.repo.deleteEverything() }
            AppLock.lock()
        }
    }
}
