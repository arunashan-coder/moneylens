package com.moneylens.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.moneylens.app.data.AppDatabase
import com.moneylens.app.data.BackupManager
import com.moneylens.app.di.AppGraph
import com.moneylens.app.ingest.Sync
import com.moneylens.core.Period
import com.moneylens.core.RawSms
import com.moneylens.core.security.BackupCrypto
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The RupeeThread rename changes what users see, never the identities an in-place upgrade depends on.
 * If any of these assertions fails, installing this build over MoneyLens could lose data or require re-setup.
 */
@RunWith(AndroidJUnit4::class)
class BrandContinuityDeviceTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private val g = AppGraph.get(ctx)

    @Test fun upgradeCriticalIdentitiesAreUnchanged() {
        assertEquals("com.moneylens.app", ctx.packageName.removeSuffix(".debug"))
        assertEquals("com.moneylens.app", BuildConfig.APPLICATION_ID.removeSuffix(".debug"))
        assertEquals("moneylens.db", AppDatabase.NAME)
        assertTrue(ctx.getDatabasePath("moneylens.db").path.endsWith("/databases/moneylens.db"))
        assertEquals("moneylens-backup", BackupManager.PAYLOAD_FORMAT)
        assertEquals(listOf("reconcile", "reconcile-periodic", "history-import", "recheck"), listOf(Sync.RECONCILE, Sync.PERIODIC, Sync.IMPORT, Sync.RECHECK))
        // DataStore file and Keystore aliases are private constants; check they exist on disk / in the keystore after use.
        runBlocking { g.prefs.snapshot() }
        assertTrue(java.io.File(ctx.filesDir, "datastore/moneylens_prefs.preferences_pb").exists())
        val ks = java.security.KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        g.db.openHelper.readableDatabase // forces the database key to exist
        assertTrue(ks.containsAlias("moneylens_db_wrap_v1"))
    }

    @Test fun userFacingNameIsRupeeThread() {
        assertEquals("RupeeThread", ctx.getString(R.string.app_name))
        val label = ctx.packageManager.getApplicationLabel(ctx.applicationInfo).toString()
        assertEquals("RupeeThread", label)
        assertFalse(ctx.getString(R.string.widget_name).contains("MoneyLens"))
    }

    /**
     * A backup shaped exactly like one made by MoneyLens 0.11.25 (database schema 1, header "MoneyLens",
     * no statement data), encrypted with the same format, restores in RupeeThread and is labelled as legacy.
     */
    @Test fun legacyMoneyLensBackupRestores() = runBlocking {
        g.repo.deleteEverything()
        val at = System.currentTimeMillis() - 5 * 86_400_000L
        g.ingestion.ingest(listOf(RawSms("VM-HDFCBK", "Rs 1250.00 debited from a/c **4821 on 12-12-26 towards SAMPLE STORE. Not you? Call 18002586161", at)), "TEST")
        val pass = "legacy backup passphrase".toCharArray()
        val current = g.backup.create(pass.copyOf(), BackupCrypto.MIN_ITERATIONS)
        // Rewrite the payload into the schema-1 shape that 0.11.25 wrote.
        val root = JSONObject(String(BackupCrypto.decrypt(current, pass.copyOf()), Charsets.UTF_8))
        root.put("dbVersion", 1); root.put("appVersion", "0.11.25"); root.remove("statementImports"); root.remove("statementLinks")
        val txns = root.getJSONArray("transactions"); val v1 = JSONArray()
        for (i in 0 until txns.length()) v1.put(txns.getJSONObject(i).apply { remove("statementVerifiedAt"); remove("statementImportId") })
        root.put("transactions", v1)
        val meta = JSONObject().put("app", "MoneyLens").put("formatVersion", BackupCrypto.FORMAT_VERSION).put("dbVersion", 1).put("createdAt", "2026-11-30").toString()
        val legacy = BackupCrypto.encrypt(root.toString().toByteArray(Charsets.UTF_8), pass.copyOf(), meta, BackupCrypto.MIN_ITERATIONS)
        val before = g.repo.range(Period.LIFETIME.range()).map { it.amountMinor to it.categoryId }
        g.repo.deleteEverything()

        val parsed = g.backup.open(legacy, pass.copyOf())
        assertTrue(parsed.preview.legacyMoneyLens)
        assertEquals("MoneyLens", parsed.preview.madeBy)
        g.backup.restore(parsed)
        assertEquals(before, g.repo.range(Period.LIFETIME.range()).map { it.amountMinor to it.categoryId })
        assertTrue(g.db.statements().allLinks().isEmpty())
        g.repo.deleteEverything()
    }

    @Test fun newBackupsAreLabelledRupeeThread() = runBlocking {
        val pass = "new backup passphrase".toCharArray()
        val file = g.backup.create(pass.copyOf(), BackupCrypto.MIN_ITERATIONS)
        assertEquals("RupeeThread", JSONObject(BackupCrypto.readHeader(file).meta).getString("app"))
        assertFalse(g.backup.open(file, pass.copyOf()).preview.legacyMoneyLens)
    }
}
