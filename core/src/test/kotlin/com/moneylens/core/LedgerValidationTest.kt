package com.moneylens.core

import com.moneylens.core.lab.LedgerValidation
import com.moneylens.core.lab.SyntheticHistory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Acceptance checks on the synthetic six-month history (ground truth known). */
class LedgerValidationTest {
    private val h = SyntheticHistory.generate()
    private val before by lazy { LedgerValidation.run(h, Reconciler.Policy.V25, "0.11.25 rules") }
    private val after by lazy { LedgerValidation.run(h, Reconciler.Policy.CURRENT, "This build") }

    @Test fun writeReport() {
        LedgerValidation.writeAll(File("build/reports/ledger"))
    }

    @Test fun everyDuplicateScenarioCountsEachPaymentExactlyOnce() {
        val failing = LedgerValidation.scenarios(listOf(Reconciler.Policy.CURRENT to "This build"))
            .filter { s -> !s.ok(s.byPolicy.single()) }.map { s -> s.scenario.name + ": " + s.byPolicy.single().let { it.doubleCounted + it.incorrectlySuppressed + it.missed } }
        assertTrue("Scenarios failing: $failing", failing.isEmpty())
    }

    @Test fun nothingRealIsSuppressedAndTotalsAreExact() {
        assertTrue(after.incorrectlySuppressed.toString(), after.incorrectlySuppressed.isEmpty())
        assertTrue(after.lines.filter { it.diff != 0L }.toString(), after.totalsExact)
        assertEquals(0, after.nonFinancialCounted)
    }

    private fun ids(prefix: String) = h.events.filter { it.id.startsWith("$prefix-") }.map { it.id }.toSet()

    @Test fun cardBillsAndOwnTransfersAreNeverDoubleCounted() {
        val critical = ids("cardbill") + ids("own")
        val bad = after.doubleCounted.filter { d -> critical.any { d.startsWith("$it ") } }
        assertTrue("Double counted: $bad", bad.isEmpty())
        val line = { n: String -> after.lines.first { it.name == n } }
        assertEquals(0L, line("Card bills paid").diff)
        assertEquals(0L, line("Own-account transfers").diff)
    }

    @Test fun confirmationsFromFundHousesLendersAndInsurersCountOnce() {
        val critical = ids("sip") + ids("emi") + ids("lic")
        val bad = after.doubleCounted.filter { d -> critical.any { d.startsWith("$it ") } }
        assertTrue("Double counted: $bad", bad.isEmpty())
    }

    @Test fun genuineIdenticalPurchasesAreNotMerged() {
        val coffee = ids("coffee")
        val missed = after.missed.filter { m -> coffee.any { m.startsWith("$it ") } }
        assertTrue("Genuine repeat purchases lost: $missed", missed.isEmpty())
    }

    @Test fun nonTransactionsNeverCount() {
        // OTPs, promotions and the spoofed credit are in the history; none may become counted money.
        assertEquals(h.truthTotal(SyntheticHistory.Truth.INCOME), after.lines.first { it.name == "Income" }.reported)
    }
}
