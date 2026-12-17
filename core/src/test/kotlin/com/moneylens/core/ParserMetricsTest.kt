package com.moneylens.core

import com.moneylens.core.lab.ParserEvaluation
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Runs every Parser Lab fixture through the real pipeline, writes the precision/recall report to
 * build/reports/parser/parser-metrics.md, and fails on:
 *  - any non-transaction (OTP, promo, spam, reminder, failed payment…) recorded as a transaction;
 *  - any fixture listed in parser-fixtures/baseline.txt that no longer passes (regression).
 */
class ParserMetricsTest {
    private val dir = File(javaClass.classLoader.getResource("parser-fixtures")!!.toURI())
    private val received = Corpus.t(2026, 12, 1, 10, 0)
    private val report by lazy { ParserEvaluation.run(ParserEvaluation.loadDir(dir), received) }

    @Test fun writeReport() {
        val md = ParserEvaluation.markdown(report)
        File("build/reports/parser").mkdirs()
        File("build/reports/parser/parser-metrics.md").writeText(md)
        File("build/reports/parser/parser-metrics.json").writeText(ParserEvaluation.json(report))
        File("build/reports/parser/baseline-candidate.txt").writeText(ParserEvaluation.baselineOf(report))
        println(md)
        println("---- BASELINE CANDIDATE ----")
        print(ParserEvaluation.baselineOf(report))
        println("---- END BASELINE ----")
    }

    @Test fun noFalsePositives() {
        val holdout = ParserEvaluation.run(ParserEvaluation.loadDir(File(javaClass.classLoader.getResource("parser-holdout")!!.toURI())), received)
        val fp = (report.results + holdout.results).filter { !it.fixture.expectsTransaction && it.detected }
        assertTrue("Non-transactions recorded as transactions: " + fp.joinToString { it.fixture.id }, fp.isEmpty())
    }

    @Test fun noRegressionsAgainstBaseline() {
        val f = File(dir, "baseline.txt")
        if (!f.exists()) return
        val base = f.readLines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }.toSet()
        val reg = ParserEvaluation.regressions(report, base)
        assertTrue("Parser regressions:\n" + reg.joinToString("\n") { "${it.fixture.id}: ${it.problems}" }, reg.isEmpty())
    }
}
