package com.moneylens.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.moneylens.core.security.BackupCrypto
import com.moneylens.app.data.TransactionEntity
import com.moneylens.app.di.AppGraph
import com.moneylens.core.Period
import com.moneylens.core.RawSms
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Statement import on the real encrypted database: verify, add, repeat, overlap, undo, rollback, backup. Synthetic data only. */
@RunWith(AndroidJUnit4::class)
class StatementDeviceTest {
    private val g = AppGraph.get(InstrumentationRegistry.getInstrumentation().targetContext)
    private val day = LocalDate.now().minusDays(10)
    private val d = day.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))
    private val d2 = day.plusDays(1).format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))
    private var account = 0L
    private var smsId = 0L

    private val csvA get() = """
        Date,Narration,Withdrawal Amt.,Deposit Amt.,Closing Balance
        $d,UPI-SAMPLE GROCER-635000000777,450.00,,"9,550.00"
        $d,ATM CASH WDL 0001,"2,000.00",,"7,550.00"
        $d,NEFT CR OWN ACCOUNT,,"1,000.00","8,550.00"
    """.trimIndent()
    /** Overlaps A completely and adds one later row. */
    private val csvB get() = csvA + "\n$d2,POS SAMPLE PHARMACY,\"300.00\",,\"8,250.00\""

    private suspend fun all(): List<TransactionEntity> = g.repo.range(Period.LIFETIME.range())

    @Before fun setUp() = runBlocking {
        g.repo.deleteEverything()
        val at = day.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val sms = "Sent Rs.450.00\nFrom HDFC Bank A/C *4821\nTo SAMPLE GROCER\nOn ${day.format(DateTimeFormatter.ofPattern("dd/MM/yy"))}\nRef 635000000777\nNot You?\nCall 18002586161/SMS BLOCK UPI to 7308080808"
        g.ingestion.ingest(listOf(RawSms("VM-HDFCBK", sms, at)), "TEST")
        account = g.db.accounts().all().first { it.mask == "4821" }.id
        smsId = all().single().id
    }

    @After fun tearDown() = runBlocking { g.repo.deleteEverything() }

    @Test fun importVerifiesAddsAndUndoesCompletely() = runBlocking {
        val p = g.repo.previewStatement(csvA.toByteArray(), "a.csv", account)
        assertTrue(p.canApply)
        assertEquals(1, p.result.confident.size); assertEquals(2, p.result.missingFromSms.size)
        val id = g.repo.commitStatement(p, false, p.result.missingFromSms.map { it.index }.toSet())
        assertEquals(3, all().size)
        assertNotNull(all().first { it.id == smsId }.statementVerifiedAt)
        assertEquals(setOf("CASH_WITHDRAWAL", "PEOPLE_RECEIPT"), all().filter { it.source == "STATEMENT" }.map { it.eventType }.toSet())
        val u = g.repo.undoStatement(id)
        assertEquals(1, u.unverified); assertEquals(2, u.removed)
        assertEquals(listOf(smsId), all().map { it.id })
        assertNull(all().single().statementVerifiedAt)
        assertTrue(g.db.statements().allLinks().isEmpty())
    }

    @Test fun withoutAnAccountNothingCanBeApplied() = runBlocking {
        val p = g.repo.previewStatement(csvA.toByteArray(), "a.csv", null)
        assertFalse(p.canApply); assertTrue(p.result.confident.isEmpty())
        assertTrue(runCatching { g.repo.commitStatement(p, true, p.result.missingFromSms.map { it.index }.toSet()) }.isFailure)
        assertEquals(1, all().size); assertTrue(g.db.statements().all().isEmpty())
    }

    @Test fun theSameFileCannotBeAppliedTwice() = runBlocking {
        val p = g.repo.previewStatement(csvA.toByteArray(), "a.csv", account)
        g.repo.commitStatement(p, false, p.result.missingFromSms.map { it.index }.toSet())
        val again = g.repo.previewStatement(csvA.toByteArray(), "a-copy.csv", account)
        assertNotNull(again.alreadyImported); assertFalse(again.canApply)
        assertTrue(runCatching { g.repo.commitStatement(again, true, again.result.missingFromSms.map { it.index }.toSet()) }.isFailure)
        // Even ignoring the block, a re-read matches everything it added: nothing new would be added.
        assertTrue(again.result.missingFromSms.isEmpty())
        assertEquals(3, all().size)
    }

    @Test fun overlappingStatementsDoNotInflateAndUndoProtectsOtherEvidence() = runBlocking {
        val a = g.repo.previewStatement(csvA.toByteArray(), "a.csv", account)
        val ia = g.repo.commitStatement(a, false, a.result.missingFromSms.map { it.index }.toSet())
        val b = g.repo.previewStatement(csvB.toByteArray(), "b.csv", account)
        assertEquals(1, b.overlapping.size)
        assertEquals(1, b.result.missingFromSms.size)                 // only the genuinely new row
        val ib = g.repo.commitStatement(b, false, b.result.missingFromSms.map { it.index }.toSet())
        assertEquals(4, all().size)
        // Undo A: rows it added are still confirmed by B, so they stay; the SMS record stays verified (by B).
        val ua = g.repo.undoStatement(ia)
        assertEquals(2, ua.keptOtherEvidence); assertEquals(0, ua.removed)
        assertEquals(4, all().size)
        assertEquals(ib, all().first { it.id == smsId }.statementImportId)
        // Undo B: everything that came only from statements goes; the SMS record stays, unverified.
        g.repo.undoStatement(ib)
        assertEquals(listOf(smsId), all().map { it.id })
        assertNull(all().single().statementVerifiedAt)
    }

    @Test fun undoKeepsRecordsYouEdited() = runBlocking {
        val p = g.repo.previewStatement(csvA.toByteArray(), "a.csv", account)
        val id = g.repo.commitStatement(p, false, p.result.missingFromSms.map { it.index }.toSet())
        val atm = all().first { it.eventType == "CASH_WITHDRAWAL" }
        g.repo.recategorise(atm.id, "food.groceries", null, applyToPast = false, rememberForFuture = false)
        val u = g.repo.undoStatement(id)
        assertEquals(1, u.keptEdited); assertEquals(1, u.removed)
        assertEquals(setOf(smsId, atm.id), all().map { it.id }.toSet())
    }

    @Test fun aFailedApplyChangesNothing() = runBlocking {
        val p = g.repo.previewStatement(csvA.toByteArray(), "a.csv", account)
        assertTrue(runCatching { g.repo.commitStatement(p, false, p.result.missingFromSms.map { it.index }.toSet(), failForTest = true) }.isFailure)
        assertEquals(listOf(smsId), all().map { it.id })
        assertNull(all().single().statementVerifiedAt)
        assertTrue(g.db.statements().all().isEmpty()); assertTrue(g.db.statements().allLinks().isEmpty())
    }

    @Test fun legitimateRepeatedRowsAreBothKept() = runBlocking {
        val csv = "Date,Narration,Withdrawal Amt.,Deposit Amt.\n$d,UPI-SAMPLE GROCER-635000000777,450.00,\n$d,POS CHAAYOS,120.00,\n$d,POS CHAAYOS,120.00,\n"
        val p = g.repo.previewStatement(csv.toByteArray(), "c.csv", account)
        assertEquals(1, p.repeatedRows)
        assertEquals(2, p.result.missingFromSms.size)
        g.repo.commitStatement(p, false, p.result.missingFromSms.map { it.index }.toSet())
        assertEquals(2, all().count { it.merchantName?.contains("CHAAYOS") == true })
    }

    @Test fun statementHistoryAndEvidenceSurviveAnEncryptedBackup() = runBlocking {
        val p = g.repo.previewStatement(csvA.toByteArray(), "a.csv", account)
        g.repo.commitStatement(p, false, p.result.missingFromSms.map { it.index }.toSet())
        val links = g.db.statements().allLinks().size
        val pass = "synthetic backup passphrase".toCharArray()
        val file = g.backup.create(pass.copyOf(), BackupCrypto.MIN_ITERATIONS)
        g.repo.deleteEverything()
        g.backup.restore(g.backup.open(file, pass.copyOf()))
        assertEquals(1, g.db.statements().all().size)
        assertEquals(links, g.db.statements().allLinks().size)
        assertEquals(3, all().size)
        assertNotNull(all().first { it.id == smsId }.statementVerifiedAt)
    }
}
