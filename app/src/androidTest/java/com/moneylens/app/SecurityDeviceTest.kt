package com.moneylens.app

import android.content.ComponentName
import android.content.pm.PackageManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.moneylens.app.data.AppDatabase
import com.moneylens.app.data.FinanceRepository
import com.moneylens.app.data.toLedger
import com.moneylens.app.di.AppGraph
import com.moneylens.app.ingest.SmsReceiver
import com.moneylens.app.security.AppLock
import com.moneylens.app.security.PinVault
import com.moneylens.core.Ledger
import com.moneylens.core.RawSms
import com.moneylens.core.security.BackupCrypto
import com.moneylens.core.security.LockPolicy
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream

@RunWith(AndroidJUnit4::class)
class SecurityDeviceTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private val g = AppGraph.get(ctx)
    private val now = System.currentTimeMillis()

    private fun sms(i: Int, body: String) = RawSms("VM-HDFCBK", body, now - i * 3_600_000L)
    private val corpus = listOf(
        sms(1, "Sent Rs.950.00\nFrom HDFC Bank A/C *1234\nTo GOOGLE PLAY\nOn 15/12/26\nRef 434512345678"),
        sms(2, "Rs.4,50,000.00 credited to HDFC Bank A/c XX1234 on 01-12-26 by NEFT-SALARY ACME TECH PVT LTD. Avl bal Rs 5,12,000.00"),
        sms(3, "Spent Rs.379 On HDFC Bank Card 5678 At BLINKIT On 2026-12-15:10:22:11"),
        sms(4, "Rs.25,000.00 debited from A/c XX1234 on 10-12-26 towards HDFC Bank Credit Card bill payment. Ref 555512345690"),
        sms(5, "Payment of Rs 25,000.00 has been received on your HDFC Bank Credit Card ending 5678 on 10-12-26. Thank you"),
        sms(6, "123456 is your OTP for txn of Rs.2,000.00 at AMAZON on HDFC Bank card ending 5678. Do not share"),
    )

    private fun reset() = runBlocking { g.repo.deleteEverything() }

    @Test fun releaseHasNoInternetPermission() {
        val perms = ctx.packageManager.getPackageInfo(ctx.packageName, PackageManager.GET_PERMISSIONS).requestedPermissions?.toList().orEmpty()
        assertFalse("INTERNET must not be requested", "android.permission.INTERNET" in perms)
    }

    @Test fun smsReceiverOnlyAcceptsSystemSmsBroadcasts() {
        val info = ctx.packageManager.getReceiverInfo(ComponentName(ctx, SmsReceiver::class.java), 0)
        assertEquals("android.permission.BROADCAST_SMS", info.permission)
    }

    @Test fun noUnprotectedExportedComponentsExceptLauncher() {
        val pi = ctx.packageManager.getPackageInfo(ctx.packageName,
            PackageManager.GET_ACTIVITIES or PackageManager.GET_RECEIVERS or PackageManager.GET_SERVICES or PackageManager.GET_PROVIDERS)
        val open = (pi.activities.orEmpty().map { it.name to (it.exported && it.permission == null) } +
            pi.receivers.orEmpty().map { it.name to (it.exported && it.permission == null) } +
            pi.services.orEmpty().map { it.name to (it.exported && it.permission == null) } +
            pi.providers.orEmpty().map { it.name to (it.exported && it.readPermission == null && it.writePermission == null) })
            .filter { it.second }.map { it.first }
            .filterNot { it == "androidx.activity.ComponentActivity" } // added only to debug builds by compose ui-test-manifest
        assertEquals(listOf("com.moneylens.app.ui.MainActivity"), open)
    }

    @Test fun databaseIsEncryptedOnDisk() = runBlocking {
        reset()
        g.ingestion.ingest(corpus, "TEST")
        val file = ctx.getDatabasePath(AppDatabase.NAME)
        val header = file.inputStream().use { i -> ByteArray(16).also { i.read(it) } }
        assertFalse("database file is plaintext SQLite", String(header, Charsets.US_ASCII).startsWith("SQLite format 3"))
        val v = g.db.openHelper.readableDatabase.query("PRAGMA cipher_version").use { c -> if (c.moveToFirst()) c.getString(0) else null }
        assertNotNull("SQLCipher not active", v)
        // The raw file must not contain recognisable SMS text either.
        for (f in listOf(file, java.io.File(file.path + "-wal"), java.io.File(file.path + "-journal")).filter { it.exists() }) {
            val raw = f.readBytes().toString(Charsets.ISO_8859_1)
            assertFalse("plaintext found in ${f.name}", raw.contains("GOOGLE PLAY") || raw.contains("BLINKIT") || raw.contains("ACME"))
        }
    }

    @Test fun ingestionWorksWhileAppIsLocked_andOtpNeverStored() = runBlocking {
        reset()
        AppLock.lock()
        assertFalse(AppLock.unlocked.value)
        val st = g.ingestion.ingest(corpus, "TEST")
        assertTrue("no transactions ingested while locked", st.created >= 4)
        val bodies = g.db.sources().all().mapNotNull { it.body }
        assertFalse("OTP text stored", bodies.any { it.contains("OTP") })
        assertFalse(AppLock.unlocked.value)
    }

    @Test fun lockFailsClosed() {
        AppLock.lock()
        listOf(LockPolicy.AuthResult.Failed, LockPolicy.AuthResult.Cancelled, LockPolicy.AuthResult.LockedOut,
            LockPolicy.AuthResult.Unavailable, LockPolicy.AuthResult.KeyInvalidated, LockPolicy.AuthResult.Error(99)).forEach {
            AppLock.unlock(it); assertFalse("unlocked on $it", AppLock.unlocked.value)
        }
        AppLock.unlock(LockPolicy.AuthResult.Success(LockPolicy.Method.APP_PIN)); assertTrue(AppLock.unlocked.value)
        AppLock.unlock(LockPolicy.AuthResult.Cancelled); assertFalse("a later failure must relock", AppLock.unlocked.value)
        AppLock.unlock(LockPolicy.AuthResult.Success(LockPolicy.Method.APP_PIN))
        AppLock.onBackground(); AppLock.onForeground(timeoutMs = 0L)
        assertFalse("immediate timeout must relock", AppLock.unlocked.value)
    }

    @Test fun pinVaultVerifiesAndRejects() {
        val (salt, verifier, iter) = PinVault.newRecord("482913".toCharArray())
        assertTrue(PinVault.matches("482913".toCharArray(), salt, verifier, iter))
        assertFalse(PinVault.matches("482914".toCharArray(), salt, verifier, iter))
    }

    @Test fun backupRestoreRoundTripPreservesTotals_andDetectsTampering() = runBlocking {
        reset()
        g.ingestion.ingest(corpus, "TEST")
        val id = g.db.transactions().all().first().id
        g.repo.setNotes(id, "my correction")
        val before = g.db.transactions().all().sortedBy { it.id }
        val totalsBefore = Ledger.summarize(before.map { it.toLedger() })
        val pass = "Thane monsoon 2026".toCharArray()
        val file = g.backup.create(pass.copyOf(), iterations = BackupCrypto.MIN_ITERATIONS)
        assertFalse("backup contains plaintext", String(file, Charsets.ISO_8859_1).contains("BLINKIT"))

        try { g.backup.open(file, "wrong passphrase!!".toCharArray()); fail("wrong passphrase accepted") } catch (e: BackupCrypto.BadPassphraseOrTampered) { }
        val tampered = file.copyOf().also { it[it.size / 2] = (it[it.size / 2].toInt() xor 1).toByte() }
        try { g.backup.open(tampered, pass.copyOf()); fail("tampered backup accepted") } catch (e: BackupCrypto.BadPassphraseOrTampered) { }

        g.repo.deleteEverything()
        assertEquals(0, g.db.transactions().all().size)
        val parsed = g.backup.open(file, pass.copyOf())
        assertEquals(before.size, parsed.preview.transactions)
        g.backup.restore(parsed)
        val after = g.db.transactions().all().sortedBy { it.id }
        assertEquals(before, after)                                    // every field, including the manual correction
        assertEquals(totalsBefore, Ledger.summarize(after.map { it.toLedger() }))
        // Re-importing the same SMS after restore must not create duplicates.
        val again = g.ingestion.ingest(corpus, "TEST")
        assertEquals(0, again.created)
    }

    @Test fun csvExportNeutralisesFormulaInjection() = runBlocking {
        reset()
        g.repo.addManual(10000, com.moneylens.core.Direction.DEBIT, "=HYPERLINK(\"http://evil\",\"x\")", "other.shopping",
            com.moneylens.core.EventType.EXPENSE, now, null)
        val out = ByteArrayOutputStream()
        g.repo.exportCsv(out, FinanceRepository.ExportOptions())
        val csv = out.toString()
        assertTrue(csv.contains("'=HYPERLINK"))
        assertFalse(csv.contains(",=HYPERLINK"))
    }
}
