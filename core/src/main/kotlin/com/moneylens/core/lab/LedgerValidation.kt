package com.moneylens.core.lab

import com.moneylens.core.EventType
import com.moneylens.core.Ledger
import com.moneylens.core.Money
import com.moneylens.core.Reconciler
import com.moneylens.core.lab.SyntheticHistory.Truth
import java.io.File

/**
 * Independently reproducible ledger validation: runs a synthetic history (with known ground truth)
 * through the pipeline under a reconciliation policy and compares every reported total with the truth.
 * Run with `./gradlew :core:ledgerReport` or from LedgerValidationTest.
 */
object LedgerValidation {
    data class Line(val name: String, val definition: String, val truth: Long, val reported: Long) { val diff get() = reported - truth }

    data class Result(
        val policyName: String,
        val lines: List<Line>,
        val events: Int,
        val countedOnce: Int,
        val missed: List<String>,
        val doubleCounted: List<String>,
        val wrongType: List<String>,
        val reviewItems: Int,
        val uncategorised: Int,
        val duplicateFlags: Int,
        val duplicateFlagAmount: Long,
        val messages: Int,
        val outcomeCounts: Map<LedgerSimulator.Result, Int>,
        val reviewByReason: Map<String, Int>,
        val summary: Ledger.Summary,
        val reviewGroups: Int = 0,
        val top10Coverage: Int = 0,
        val groupsWithSuggestion: Int = 0,
    )

    /** How each truth kind should be classified. */
    private fun expectedTypes(t: Truth): Set<EventType> = when (t) {
        Truth.SPEND -> setOf(EventType.EXPENSE)
        Truth.INCOME -> setOf(EventType.INCOME)
        Truth.INVEST -> setOf(EventType.INVESTMENT)
        Truth.EMI -> setOf(EventType.DEBT_REPAYMENT)
        Truth.INSURANCE -> setOf(EventType.INSURANCE)
        Truth.OWN_TRANSFER -> setOf(EventType.INTERNAL_TRANSFER)
        Truth.CARD_BILL -> setOf(EventType.CARD_SETTLEMENT)
        Truth.PEOPLE -> setOf(EventType.PEOPLE_TRANSFER)
        Truth.REFUND -> setOf(EventType.REFUND)
    }

    fun run(h: SyntheticHistory.History, policy: Reconciler.Policy, policyName: String): Result {
        val sim = LedgerSimulator(policy)
        h.messages.forEach { sim.ingest(it.sms, it.eventId) }
        val s = sim.summary()
        val lines = listOf(
            Line("Spending", "EXPENSE debits + INSURANCE − REFUND (Ledger.Summary.netExpenseMinor)", h.truthSpending(), s.netExpenseMinor),
            Line("Income", "INCOME + income-category credits", h.truthTotal(Truth.INCOME), s.incomeMinor),
            Line("Investments", "INVESTMENT debits − redemptions", h.truthTotal(Truth.INVEST), s.investmentsMinor),
            Line("Loans & EMIs", "DEBT_REPAYMENT", h.truthTotal(Truth.EMI), s.debtServicingMinor),
            Line("Insurance", "INSURANCE (also inside Spending)", h.truthTotal(Truth.INSURANCE), s.insuranceMinor),
            Line("Own-account transfers", "INTERNAL_TRANSFER debit side", h.truthTotal(Truth.OWN_TRANSFER), s.internalTransfersMinor),
            Line("Card bills paid", "CARD_SETTLEMENT debit side", h.truthTotal(Truth.CARD_BILL), s.cardSettlementsMinor),
            Line("To people", "PEOPLE_TRANSFER", h.truthTotal(Truth.PEOPLE), s.peopleTransfersMinor),
            Line("Refunds", "REFUND", h.truthTotal(Truth.REFUND), s.refundsMinor),
        )
        val counted = sim.records.filter { !it.excluded && !it.state.isLinkedDuplicate }
        val byEvent = counted.groupBy { it.truthId }
        val missed = ArrayList<String>(); val double = ArrayList<String>(); val wrong = ArrayList<String>()
        for (e in h.events) {
            val rs = byEvent[e.id].orEmpty()
            // An own-account transfer legitimately has two records (money out of one account, into the other);
            // it is double counted only if either side appears twice.
            val over = if (e.truth == Truth.OWN_TRANSFER) rs.groupBy { it.parsed.direction }.values.any { it.size > 1 } else rs.size > 1
            when {
                rs.isEmpty() -> missed += "${e.id} (${e.note}, ${Money.format(e.amountMinor)})"
                over -> double += "${e.id} (${e.note}, ${Money.format(e.amountMinor)}) counted ${rs.size}×"
            }
            rs.firstOrNull()?.let { r -> if (r.state.eventType !in expectedTypes(e.truth)) wrong += "${e.id} (${e.note}): ${r.state.eventType.label}" }
        }
        val dups = sim.duplicateFlags()
        return Result(policyName, lines, h.events.size, h.events.size - missed.size - double.size, missed, double, wrong,
            sim.reviewItems().size, sim.uncategorised().size, dups.size, dups.sumOf { it.parsed.amountMinor }, h.messages.size,
            sim.outcomes.groupingBy { it.second }.eachCount(), sim.reviewItems().groupingBy { it.state.reviewReason ?: "" }.eachCount(), s,
            sim.reviewGroups().size, sim.reviewGroups().let { g -> com.moneylens.core.BulkReview.coverage(g, 10).let { (a, b) -> if (b == 0) 100 else a * 100 / b } },
            sim.reviewGroups().count { it.suggestion != null })
    }

    fun markdown(h: SyntheticHistory.History, before: Result, after: Result): String = buildString {
        appendLine("# Ledger validation report")
        appendLine()
        appendLine("Synthetic six-month history (`SyntheticHistory.generate()`, seed 42): ${after.messages} SMS describing ${after.events} real money movements, all invented.")
        appendLine("Ground truth is known for every movement. \"${before.policyName}\" reproduces the 0.11.25 reconciliation rules; \"${after.policyName}\" is this build.")
        appendLine()
        appendLine("## Totals against ground truth")
        appendLine()
        appendLine("| Figure | Definition | Truth | ${before.policyName} | Error | ${after.policyName} | Error |")
        appendLine("|---|---|---|---|---|---|---|")
        before.lines.zip(after.lines).forEach { (b, a) ->
            appendLine("| ${a.name} | ${a.definition} | ${Money.format(a.truth)} | ${Money.format(b.reported)} | ${sig(b.diff)} | ${Money.format(a.reported)} | ${sig(a.diff)} |")
        }
        appendLine()
        appendLine("## Each money movement counted exactly once")
        appendLine()
        appendLine("| Measure | ${before.policyName} | ${after.policyName} |")
        appendLine("|---|---|---|")
        appendLine("| Movements counted exactly once | ${before.countedOnce} / ${before.events} | ${after.countedOnce} / ${after.events} |")
        appendLine("| Double counted | ${before.doubleCounted.size} | ${after.doubleCounted.size} |")
        appendLine("| Missed (not counted) | ${before.missed.size} | ${after.missed.size} |")
        appendLine("| Counted with the wrong type | ${before.wrongType.size} | ${after.wrongType.size} |")
        appendLine("| Items asking for review | ${before.reviewItems} | ${after.reviewItems} |")
        appendLine("| Uncategorised spending items | ${before.uncategorised} | ${after.uncategorised} |")
        appendLine("| Review decisions after grouping (bulk review) | ${before.reviewGroups} | ${after.reviewGroups} |")
        appendLine("| Share of review items cleared by the 10 largest groups | ${before.top10Coverage}% | ${after.top10Coverage}% |")
        appendLine("| Groups with a suggested answer | ${before.groupsWithSuggestion} | ${after.groupsWithSuggestion} |")
        appendLine("| Possible-duplicate flags | ${before.duplicateFlags} (${Money.format(before.duplicateFlagAmount)}) | ${after.duplicateFlags} (${Money.format(after.duplicateFlagAmount)}) |")
        appendLine()
        appendLine("Review items by reason (${after.policyName}): " + after.reviewByReason.entries.sortedByDescending { it.value }.joinToString { "${it.key} ${it.value}" })
        appendLine()
        appendLine("Message outcomes (${after.policyName}): " + after.outcomeCounts.entries.joinToString { "${it.key} ${it.value}" })
        fun list(title: String, xs: List<String>) {
            appendLine(); appendLine("### $title (${xs.size})"); appendLine()
            if (xs.isEmpty()) appendLine("None.") else xs.take(40).forEach { appendLine("- $it") }
            if (xs.size > 40) appendLine("- … ${xs.size - 40} more")
        }
        list("${after.policyName}: double counted", after.doubleCounted)
        list("${after.policyName}: missed", after.missed)
        list("${after.policyName}: wrong type", after.wrongType)
        list("${before.policyName}: double counted", before.doubleCounted)
    }

    private fun sig(v: Long) = if (v == 0L) "0" else (if (v > 0) "+" else "−") + Money.format(kotlin.math.abs(v))
}

/** `./gradlew :core:ledgerReport` → core/build/reports/ledger/ledger-validation.md */
object LedgerReportCli {
    @JvmStatic fun main(args: Array<String>) {
        val h = SyntheticHistory.generate()
        val before = LedgerValidation.run(h, Reconciler.Policy.V25, "0.11.25 rules")
        val after = LedgerValidation.run(h, Reconciler.Policy.CURRENT, "V26 rules")
        val md = LedgerValidation.markdown(h, before, after)
        val out = File(args.getOrElse(0) { "core/build/reports/ledger/ledger-validation.md" })
        out.parentFile?.mkdirs(); out.writeText(md); println(md)
    }
}
