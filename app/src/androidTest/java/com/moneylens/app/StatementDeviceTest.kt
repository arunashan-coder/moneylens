package com.moneylens.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.moneylens.app.di.AppGraph
import com.moneylens.core.Categories
import com.moneylens.core.Direction
import com.moneylens.core.EventType
import com.moneylens.core.Period
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.ZoneId

/** Statement import on the real database: verify, add, undo. All data is synthetic. */
@RunWith(AndroidJUnit4::class)
class StatementDeviceTest {
    private val g = AppGraph.get(InstrumentationRegistry.getInstrumentation().targetContext)

    @Test fun importVerifiesAddsAndUndoesCompletely() = runBlocking {
        g.repo.deleteEverything()
        val day = LocalDate.now().minusDays(10)
        val noon = day.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val known = g.repo.addManual(45_000, Direction.DEBIT, "Sample Grocer", Categories.UNCATEGORISED, EventType.EXPENSE, noon, null)
        val d = day.format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy"))
        val csv = """
            Date,Narration,Withdrawal Amt.,Deposit Amt.,Closing Balance
            $d,UPI-SAMPLE GROCER-123456789012,450.00,,"9,550.00"
            $d,ATM CASH WDL 0001,"2,000.00",,"7,550.00"
            $d,NEFT CR OWN ACCOUNT,,"1,000.00","8,550.00"
        """.trimIndent()
        val before = g.repo.range(Period.LIFETIME.range()).size

        val p = g.repo.previewStatement(csv.toByteArray(), "synthetic.csv", null)
        assertTrue(p.balance.ok)
        assertEquals(1, p.result.matched.size)
        assertEquals(2, p.result.missingFromSms.size)

        val importId = g.repo.commitStatement(p, includeUncertain = true, addLines = p.result.missingFromSms.map { it.index }.toSet())
        val all = g.repo.range(Period.LIFETIME.range())
        assertEquals(before + 2, all.size)
        assertNotNull(all.first { it.id == known }.statementVerifiedAt)
        val added = all.filter { it.source == "STATEMENT" }
        assertEquals(setOf("CASH_WITHDRAWAL", "PEOPLE_RECEIPT"), added.map { it.eventType }.toSet())
        assertTrue(added.all { it.reviewReason == "STATEMENT_ADDED" })

        g.repo.undoStatement(importId)
        val after = g.repo.range(Period.LIFETIME.range())
        assertEquals(before, after.size)
        assertNull(after.first { it.id == known }.statementVerifiedAt)
        g.repo.deleteEverything()
    }
}
