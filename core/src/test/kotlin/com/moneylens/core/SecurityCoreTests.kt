package com.moneylens.core

import com.moneylens.core.security.BackupCrypto
import com.moneylens.core.security.ExportSafety
import com.moneylens.core.security.LockPolicy
import com.moneylens.core.security.LockPolicy.AuthResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class LockPolicyTest {
    @Test fun onlySuccessUnlocks_failClosedForEveryOtherOutcome() {
        val notSuccess = listOf(AuthResult.Failed, AuthResult.Cancelled, AuthResult.LockedOut, AuthResult.Unavailable,
            AuthResult.KeyInvalidated, AuthResult.Error(-1), AuthResult.Error(0), AuthResult.Error(Int.MAX_VALUE))
        notSuccess.forEach { assertFalse("$it must not unlock", LockPolicy.unlocks(it)) }
        LockPolicy.Method.values().forEach { assertTrue(LockPolicy.unlocks(AuthResult.Success(it))) }
    }

    @Test fun noAvailableMethodMeansSetupNotEntry() {
        assertTrue(LockPolicy.availableMethods(strongBiometricOrCredentialUsable = false, deviceSecure = false, pinConfigured = false).isEmpty())
        assertEquals(listOf(LockPolicy.Method.APP_PIN), LockPolicy.availableMethods(false, false, true))
        assertEquals(listOf(LockPolicy.Method.DEVICE_CREDENTIAL), LockPolicy.availableMethods(false, true, false))
    }

    @Test fun enrolmentChangeExcludesBiometrics() {
        val m = LockPolicy.methodsAfterKeyInvalidation(deviceSecure = true, pinConfigured = true)
        assertFalse(LockPolicy.Method.STRONG_BIOMETRIC_OR_DEVICE_CREDENTIAL in m)
        assertTrue(LockPolicy.methodsAfterKeyInvalidation(false, false).isEmpty())
    }

    @Test fun relockRules() {
        assertTrue(LockPolicy.mustRelock(null, 60_000, screenWasLocked = true))
        assertTrue(LockPolicy.mustRelock(0, 0, false))          // "immediately"
        assertFalse(LockPolicy.mustRelock(10_000, 60_000, false))
        assertTrue(LockPolicy.mustRelock(60_000, 60_000, false))
        assertTrue(LockPolicy.mustRelock(-5, 60_000, false))     // clock anomaly fails closed
        assertFalse(LockPolicy.mustRelock(null, 60_000, false))
    }

    @Test fun pinLockoutIgnoresWallClockChanges() {
        val d = 60_000L
        // Same boot: only monotonic time counts. 10 s passed -> 50 s left, whatever the date says.
        assertEquals(50_000L, LockPolicy.pinLockRemainingMs(1_000, 7, d, 11_000, 7))
        assertEquals(0L, LockPolicy.pinLockRemainingMs(1_000, 7, d, 61_000, 7))
        // Monotonic clock went backwards (reboot without boot count): full duration again.
        assertEquals(d, LockPolicy.pinLockRemainingMs(50_000, -1, d, 2_000, -1))
        assertTrue(LockPolicy.pinLockNeedsRebase(50_000, -1, d, 2_000, -1))
        // Different boot: full duration again, re-based.
        assertEquals(d, LockPolicy.pinLockRemainingMs(1_000, 7, d, 999_999, 8))
        assertTrue(LockPolicy.pinLockNeedsRebase(1_000, 7, d, 999_999, 8))
        assertFalse(LockPolicy.pinLockNeedsRebase(1_000, 7, d, 2_000, 7))
        // No lockout recorded.
        assertEquals(0L, LockPolicy.pinLockRemainingMs(0, -1, 0, 5, -1))
        // The API has no wall-clock parameter at all: there is nothing a date change can influence.
    }

    @Test fun lastUnlockMethodCannotBeRemoved() {
        assertFalse(LockPolicy.canRemovePin(deviceSecure = false))
        assertTrue(LockPolicy.canRemovePin(deviceSecure = true))
    }

    @Test fun pinRateLimitingEscalates() {
        assertEquals(0L, LockPolicy.pinLockoutMs(4))
        assertEquals(30_000L, LockPolicy.pinLockoutMs(5))
        assertEquals(60_000L, LockPolicy.pinLockoutMs(6))
        assertEquals(3_600_000L, LockPolicy.pinLockoutMs(40))
    }

    @Test fun weakPinsRejected() {
        assertTrue(LockPolicy.pinProblem("1234") != null)
        assertTrue(LockPolicy.pinProblem("111111") != null)
        assertTrue(LockPolicy.pinProblem("123456") != null)
        assertTrue(LockPolicy.pinProblem("654321") != null)
        assertTrue(LockPolicy.pinProblem("12a456") != null)
        assertNull(LockPolicy.pinProblem("482913"))
    }
}

class BackupCryptoTest {
    private val pass = "correct horse battery".toCharArray()
    private val body = ("{\"transactions\":[" + (1..500).joinToString(",") { "{\"id\":$it,\"amountMinor\":${it * 100}}" } + "]}").toByteArray()

    @Test fun roundTrip() {
        val file = BackupCrypto.encrypt(body, pass.copyOf(), "{\"app\":\"test\"}", iterations = BackupCrypto.MIN_ITERATIONS)
        assertTrue(BackupCrypto.decrypt(file, pass.copyOf()).contentEquals(body))
        assertEquals("{\"app\":\"test\"}", BackupCrypto.readHeader(file).meta)
    }

    @Test fun uniqueSaltAndNonceEveryTime() {
        val a = BackupCrypto.encrypt(body, pass.copyOf(), "m", iterations = BackupCrypto.MIN_ITERATIONS)
        val b = BackupCrypto.encrypt(body, pass.copyOf(), "m", iterations = BackupCrypto.MIN_ITERATIONS)
        assertFalse(a.contentEquals(b))
    }

    @Test fun wrongPassphraseRejected() {
        val file = BackupCrypto.encrypt(body, pass.copyOf(), "m", iterations = BackupCrypto.MIN_ITERATIONS)
        try { BackupCrypto.decrypt(file, "wrong passphrase!".toCharArray()); fail("decrypted with wrong passphrase") }
        catch (e: BackupCrypto.BadPassphraseOrTampered) { }
    }

    @Test fun tamperingAnywhereIsDetected() {
        val file = BackupCrypto.encrypt(body, pass.copyOf(), "{\"app\":\"test\"}", iterations = BackupCrypto.MIN_ITERATIONS)
        // flip a byte in the body, in the metadata, and at the very end (auth tag)
        val headerMetaPos = file.indexOfFirst { it == '{'.code.toByte() }
        for (pos in listOf(file.size / 2, headerMetaPos + 2, file.size - 1)) {
            val t = file.copyOf(); t[pos] = (t[pos].toInt() xor 0x01).toByte()
            try { BackupCrypto.decrypt(t, pass.copyOf()); fail("tampering at $pos not detected") }
            catch (e: BackupCrypto.BadPassphraseOrTampered) { }
        }
        // truncated file
        try { BackupCrypto.decrypt(file.copyOf(20), pass.copyOf()); fail("truncation not detected") }
        catch (e: Exception) { assertTrue(e is BackupCrypto.NotABackup || e is BackupCrypto.BadPassphraseOrTampered) }
    }

    @Test fun lowIterationHeaderRejected() {
        val file = BackupCrypto.encrypt(body, pass.copyOf(), "m", iterations = BackupCrypto.MIN_ITERATIONS)
        val t = file.copyOf(); t[8] = 0; t[9] = 0; t[10] = 0; t[11] = 1 // iterations = 1
        try { BackupCrypto.decrypt(t, pass.copyOf()); fail("accepted weakened parameters") } catch (e: BackupCrypto.NotABackup) { }
    }

    @Test fun notABackup() {
        try { BackupCrypto.readHeader("hello world, not a backup file at all".toByteArray()); fail() } catch (e: BackupCrypto.NotABackup) { }
    }

    @Test fun passphraseRules() {
        assertTrue(BackupCrypto.passphraseProblem("short".toCharArray()) != null)
        assertTrue(BackupCrypto.passphraseProblem("aaaaaaaaaaaa".toCharArray()) != null)
        assertNull(BackupCrypto.passphraseProblem("Thane monsoon 2026".toCharArray()))
    }
}

class BackupLimitsTest {
    private val pass = "correct horse battery".toCharArray()

    @Test fun decompressionBombIsRefused() {
        val big = ByteArray(5 * 1024 * 1024) // compresses to a few KB
        val file = BackupCrypto.encrypt(big, pass.copyOf(), "{}", iterations = 100_000)
        assertTrue(file.size < 100_000)
        try { BackupCrypto.decrypt(file, pass.copyOf(), maxPlainBytes = 1024 * 1024); fail("should refuse") } catch (e: BackupCrypto.TooLarge) { }
        assertEquals(big.size, BackupCrypto.decrypt(file, pass.copyOf()).size)
    }

    @Test fun oversizedFileIsRefusedBeforeDecryption() {
        val huge = ByteArray((BackupCrypto.MAX_FILE_BYTES + 1).toInt())
        "MLBK".toByteArray().copyInto(huge)
        try { BackupCrypto.decrypt(huge, pass.copyOf()); fail("should refuse") } catch (e: BackupCrypto.TooLarge) { }
    }

    @Test fun passphraseStrengthGuide() {
        assertEquals(BackupCrypto.Strength.WEAK, BackupCrypto.passphraseStrength("short".toCharArray()))
        assertEquals(BackupCrypto.Strength.WEAK, BackupCrypto.passphraseStrength("1234567890".toCharArray()))
        assertEquals(BackupCrypto.Strength.FAIR, BackupCrypto.passphraseStrength("Monsoon2026x".toCharArray()))
        assertEquals(BackupCrypto.Strength.STRONG, BackupCrypto.passphraseStrength("tea at thane station before nine".toCharArray()))
    }
}

class ExportSafetyTest {
    @Test fun formulaTriggersAreNeutralised() {
        val evil = listOf("=HYPERLINK(\"http://x\",\"Click\")", "+91-cmd|' /C calc'!A0", "-2+3", "@SUM(A1:A9)", "\t=1+1", "\r=1", " =1+1", "＝1+1")
        evil.forEach { assertTrue("not neutralised: $it", ExportSafety.cell(it)!!.startsWith("'")) }
        assertEquals("Blinkit", ExportSafety.cell("Blinkit"))
        assertEquals("\"'=1+1,2\"", ExportSafety.csvField("=1+1,2"))
        assertEquals("plain", ExportSafety.csvField("plain"))
    }
}

class SmsHardeningTest {
    @Test fun hugeMessagesAreRejectedQuickly() {
        val big = "Rs.100 debited from A/c XX1234 " + "a".repeat(200_000) + " at " + "x@".repeat(50_000)
        val t0 = System.nanoTime()
        val out = ParserRegistry.process(RawSms("VM-HDFCBK", big, Corpus.received))
        assertTrue(out is ParserRegistry.Outcome.Ignored)
        assertTrue((System.nanoTime() - t0) < 500_000_000L)
    }

    @Test fun pathologicalInputsWithinLimitStayFast() {
        val tricky = listOf(
            "Rs." + "1,".repeat(600) + " debited from A/c XX1234",
            "Rs.100 debited from A/c XX1234 to " + "a ".repeat(900),
            "Rs.100 debited " + "x".repeat(1_900),
            "Rs.100 credited 😀�\u0000‮ to A/c XX1234 from " + "\uD800".repeat(50),
        )
        for (m in tricky) {
            val t0 = System.nanoTime()
            ParserRegistry.process(RawSms("VM-HDFCBK", m, Corpus.received))
            assertTrue("slow on: ${m.take(40)}", (System.nanoTime() - t0) < 1_000_000_000L)
        }
    }
}
