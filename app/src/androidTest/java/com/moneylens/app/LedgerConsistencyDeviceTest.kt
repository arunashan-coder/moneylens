package com.moneylens.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.moneylens.app.data.toLedger
import com.moneylens.app.di.AppGraph
import com.moneylens.app.ui.AssistantViewModel
import com.moneylens.core.Ledger
import com.moneylens.core.Period
import com.moneylens.core.Reconciler
import com.moneylens.core.lab.LedgerSimulator
import com.moneylens.core.lab.SyntheticHistory
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class LedgerConsistencyDeviceTest {
    private val g = AppGraph.get(InstrumentationRegistry.getInstrumentation().targetContext)

    /** The real IngestionEngine and the in-memory LedgerSimulator must produce the same ledger. */
    @Test fun realEngineMatchesSimulator() = runBlocking {
        g.repo.deleteEverything()
        g.prefs.setOwnerNames(listOf("Test User"))
        val h = SyntheticHistory.generate(start = LocalDate.of(2026, 6, 1), months = 2)
        g.ingestion.ingest(h.messages.map { it.sms }, "TEST")
        val real = Ledger.summarize(g.repo.range(Period.LIFETIME.range()).map { it.toLedger() })
        val sim = LedgerSimulator(Reconciler.Policy.CURRENT).also { s -> h.messages.forEach { s.ingest(it.sms) } }.summary()
        assertEquals("spending", sim.netExpenseMinor, real.netExpenseMinor)
        assertEquals("income", sim.incomeMinor, real.incomeMinor)
        assertEquals("investments", sim.investmentsMinor, real.investmentsMinor)
        assertEquals("EMIs", sim.debtServicingMinor, real.debtServicingMinor)
        assertEquals("insurance", sim.insuranceMinor, real.insuranceMinor)
        assertEquals("own transfers", sim.internalTransfersMinor, real.internalTransfersMinor)
        assertEquals("card bills", sim.cardSettlementsMinor, real.cardSettlementsMinor)
        assertEquals("to people", sim.peopleTransfersMinor, real.peopleTransfersMinor)
        assertEquals("count", sim.transactionCount, real.transactionCount)
        g.repo.deleteEverything()
    }

    /** Home's "Actual spending" and Ask's answer for the same period use one definition. */
    @Test fun homeAndAskAgreeOnSpending() = runBlocking {
        g.repo.deleteEverything(); g.repo.loadDemo()
        val home = Ledger.summarize(g.repo.range(Period.LAST_6_MONTHS.range()).map { it.toLedger() }).netExpenseMinor
        val ask = AssistantViewModel(g.repo).answerForTest("How much did I spend in the last six months?").totalMinor
        assertEquals(home, ask)
        g.repo.deleteEverything()
    }
}
