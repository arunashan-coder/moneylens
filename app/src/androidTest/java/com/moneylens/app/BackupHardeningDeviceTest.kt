package com.moneylens.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.moneylens.app.data.AuditEntity
import com.moneylens.app.data.BackupManager
import com.moneylens.app.di.AppGraph
import com.moneylens.app.security.SecretBox
import com.moneylens.core.RawSms
import com.moneylens.core.security.BackupCrypto
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class BackupHardeningDeviceTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private val g = AppGraph.get(ctx)
    private val marker = File(ctx.filesDir, "restore-pending.sealed")
    private val now = System.currentTimeMillis()
    private val sms = listOf(
        RawSms("VM-HDFCBK", "Spent Rs.379 On HDFC Bank Card 5678 At BLINKIT On 2026-12-15:10:22:11", now - 3_600_000),
        RawSms("VM-HDFCBK", "Sent Rs.950.00\nFrom HDFC Bank A/C *1234\nTo GOOGLE PLAY\nOn 15/12/26\nRef 434512345678", now - 7_200_000),
    )

    @Test fun readableHeaderHoldsNoFinancialData() = runBlocking {
        g.repo.deleteEverything(); g.ingestion.ingest(sms, "TEST")
        val file = g.backup.create("header check passphrase".toCharArray(), BackupCrypto.MIN_ITERATIONS)
        assertTrue(g.backup.headerIsMinimal(file))
        val meta = JSONObject(BackupCrypto.readHeader(file).meta)
        assertEquals(BackupManager.HEADER_KEYS, meta.keys().asSequence().toSet())
    }

    @Test fun restoreKeepsAnEncryptedSafetyCopy_rotated() = runBlocking {
        g.repo.deleteEverything(); g.ingestion.ingest(sms, "TEST")
        val pass = "safety copy passphrase".toCharArray()
        val file = g.backup.create(pass.copyOf(), BackupCrypto.MIN_ITERATIONS)
        g.backup.safetyCopies().forEach { it.delete() }
        repeat(BackupManager.SAFETY_KEEP + 2) { g.backup.restore(g.backup.open(file, pass.copyOf()), pass.copyOf()); Thread.sleep(20) }
        val copies = g.backup.safetyCopies()
        assertEquals(BackupManager.SAFETY_KEEP, copies.size)
        // The safety copy opens with the same passphrase and holds the replaced data.
        assertEquals(2, g.backup.open(copies.first().readBytes(), pass.copyOf()).preview.transactions)
        assertFalse(String(copies.first().readBytes(), Charsets.ISO_8859_1).contains("BLINKIT"))
        assertFalse("no restore left half-finished", marker.exists())
    }

    @Test fun interruptedRestore_beforeDatabaseCommit_isDiscarded() = runBlocking {
        g.prefs.setOwnerNames(listOf("Original Owner"))
        marker.writeText(SecretBox.seal(JSONObject().put("id", "never-committed")
            .put("settings", JSONObject().put("ownerNames", JSONArray(listOf("Should Not Apply")))).toString()))
        assertEquals("discarded-not-committed", g.backup.resumePendingRestore())
        assertEquals(listOf("Original Owner"), g.prefs.snapshot().ownerNames)
        assertFalse(marker.exists())
    }

    @Test fun interruptedRestore_afterDatabaseCommit_isCompletedOnNextStart() = runBlocking {
        g.prefs.setOwnerNames(listOf("Original Owner"))
        g.db.logs().insertAudit(listOf(AuditEntity(transactionId = null, action = "RESTORED", detail = "test [restore-id:abc-123]", at = now)))
        marker.writeText(SecretBox.seal(JSONObject().put("id", "abc-123")
            .put("settings", JSONObject().put("ownerNames", JSONArray(listOf("Restored Owner")))).toString()))
        assertEquals("completed", g.backup.resumePendingRestore())
        assertEquals(listOf("Restored Owner"), g.prefs.snapshot().ownerNames)
        assertFalse(marker.exists())
        assertNull(g.backup.resumePendingRestore())
    }

    @Test fun corruptAndOversizedFilesAreRejectedCleanly() = runBlocking {
        val pass = "corruption test phrase".toCharArray()
        g.repo.deleteEverything(); g.ingestion.ingest(sms, "TEST")
        val file = g.backup.create(pass.copyOf(), BackupCrypto.MIN_ITERATIONS)
        val truncated = file.copyOf(file.size - 40)
        val results = listOf(truncated, ByteArray(10), "not a backup at all, just text".toByteArray()).map {
            runCatching { g.backup.open(it, pass.copyOf()) }.exceptionOrNull()?.javaClass?.simpleName
        }
        assertTrue(results.toString(), results.all { it == "BadPassphraseOrTampered" || it == "NotABackup" })
        assertEquals(2, g.db.transactions().all().size) // nothing touched
    }
}
