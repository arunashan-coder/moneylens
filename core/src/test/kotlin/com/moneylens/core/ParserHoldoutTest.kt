package com.moneylens.core

import com.moneylens.core.lab.ParserEvaluation
import org.junit.Test
import java.io.File

/**
 * Holdout set: synthetic SMS written separately from the tuning fixtures and not used to adjust parsers.
 * Report only: results are published as measured, pass or fail. The one hard requirement shared with the
 * tuning set (no non-transaction counted as money) is enforced in ParserMetricsTest for both sets.
 */
class ParserHoldoutTest {
    @Test fun writeHoldoutReport() {
        val dir = File(javaClass.classLoader.getResource("parser-holdout")!!.toURI())
        val report = ParserEvaluation.run(ParserEvaluation.loadDir(dir), Corpus.t(2026, 12, 15, 10, 0))
        val md = ParserEvaluation.markdown(report, "Parser holdout set (not used for tuning)")
        File("build/reports/parser").mkdirs()
        File("build/reports/parser/parser-holdout.md").writeText(md)
        File("build/reports/parser/parser-holdout.json").writeText(ParserEvaluation.json(report))
        println(md)
    }
}
