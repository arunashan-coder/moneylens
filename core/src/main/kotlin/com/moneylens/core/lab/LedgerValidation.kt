package com.moneylens.core.lab

import com.moneylens.core.EventType
import com.moneylens.core.Ledger
import com.moneylens.core.Money
import com.moneylens.core.ReconcileEffects
import com.moneylens.core.Reconciler
import com.moneylens.core.lab.SyntheticHistory.Truth
import java.io.File
import java.util.Locale

/**
 * Independently reproducible ledger validation: runs a synthetic history (with known ground truth)
 * through the pipeline under a reconciliation policy and compares every reported figure with the truth.
 * Run with `./gradlew :core:ledgerReport` or from LedgerValidationTest. Writes Markdown and JSON.
 */
object LedgerValidation {
    data class Line(val name: String, val definition: String, val truth: Long, val reported: Long) { val diff get() = reported - truth }

    data class Ratio(val ok: Int, val total: Int) {
        val pct: Double? get() = if (total == 0) null else 100.0 * ok / total
        override fun toString() = if (total == 0) "n/a" else "$ok / $total (${String.format(Locale.ROOT, "%.1f", pct)}%)"
    }

    data class Result(
        val policyName: String,
        val lines: List<Line>,
        val events: Int,
        val countedOnce: Int,
        /** Movements with no counted record because no message was recognised. */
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
        // V34 metrics
        val financialMessages: Int = 0,
        val detectedFinancialMessages: Int = 0,
        val nonFinancialMessages: Int = 0,
        val nonFinancialCounted: Int = 0,
        val extracted: Int = 0,
        val amountExact: Ratio = Ratio(0, 0),
        val incorrectlyExtracted: List<String> = emptyList(),
        /** Movements that were recorded but every record of them was excluded or merged away. */
        val incorrectlySuppressed: List<String> = emptyList(),
        val dupTruePositive: Int = 0,
        val dupFalsePositive: Int = 0,
        val dupFalseNegative: Int = 0,
        val provisionalExclusions: Int = 0,
        val provisionalExclusionAmount: Long = 0,
    ) {
        val dupPrecision get() = Ratio(dupTruePositive, dupTruePositive + dupFalsePositive)
        val dupRecall get() = Ratio(dupTruePositive, dupTruePositive + dupFalseNegative)
        val detection get() = Ratio(detectedFinancialMessages, financialMessages)
        val reviewReductionPct get() = if (reviewItems == 0) 0.0 else 100.0 * (reviewItems - reviewGroups) / reviewItems
        val totalsExact get() = lines.all { it.diff == 0L }
    }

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

    private val recognised = setOf(LedgerSimulator.Result.CREATED, LedgerSimulator.Result.LINKED, LedgerSimulator.Result.DUPLICATE_MESSAGE)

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
        val events = h.events.associateBy { it.id }
        val counted = sim.records.filter { !it.excluded && !it.state.isLinkedDuplicate }
        val byEvent = counted.groupBy { it.truthId }
        val allByEvent = sim.records.filter { it.truthId != null }.groupBy { it.truthId }
        val missed = ArrayList<String>(); val double = ArrayList<String>(); val wrong = ArrayList<String>(); val suppressed = ArrayList<String>()
        fun label(e: SyntheticHistory.Event) = "${e.id} (${e.note}, ${Money.format(e.amountMinor)})"
        for (e in h.events) {
            val rs = byEvent[e.id].orEmpty()
            // An own-account transfer legitimately has two records (money out of one account, into the other);
            // it is double counted only if either side appears twice.
            val over = if (e.truth == Truth.OWN_TRANSFER) rs.groupBy { it.parsed.direction }.values.any { it.size > 1 } else rs.size > 1
            when {
                rs.isEmpty() && allByEvent[e.id].isNullOrEmpty() -> missed += label(e)
                rs.isEmpty() -> suppressed += label(e)
                over -> double += "${label(e)} counted ${rs.size}×"
            }
            rs.firstOrNull()?.let { r -> if (r.state.eventType !in expectedTypes(e.truth)) wrong += "${e.id} (${e.note}): ${r.state.eventType.label}" }
        }
        // Message detection: a financial message is recognised if it became a record, was linked to one, or was caught as a re-delivery.
        val outcomes = sim.outcomes.map { it.second }
        val fin = h.messages.indices.filter { h.messages[it].eventId != null }
        val detected = fin.count { outcomes[it] in recognised }
        val nonFin = h.messages.size - fin.size
        val nonFinCounted = sim.records.count { it.truthId == null && !it.excluded && !it.state.isLinkedDuplicate }
        // Extraction: every record created from a financial message, compared with its movement's amount.
        val extractedRecs = sim.records.filter { it.truthId != null }
        val wrongAmount = extractedRecs.filter { r -> events[r.truthId]?.let { r.parsed.amountMinor != it.amountMinor } == true }
            .map { r -> "${r.truthId}: extracted ${Money.format(r.parsed.amountMinor)}, truth ${Money.format(events[r.truthId]!!.amountMinor)}" }
        // Duplicate detection over records of the same movement: n records → n−1 redundant (per direction for own transfers).
        var tp = 0; var fp = 0; var fn = 0
        for ((id, rs) in allByEvent) {
            val e = events[id] ?: continue
            val groups = if (e.truth == Truth.OWN_TRANSFER) rs.groupBy { it.parsed.direction }.values else listOf(rs)
            for (g in groups) {
                val live = g.filter { !it.excluded }
                val redundant = (live.size - 1).coerceAtLeast(0)
                val predicted = live.count { it.state.isLinkedDuplicate }
                tp += minOf(redundant, predicted); fp += (predicted - redundant).coerceAtLeast(0); fn += (redundant - predicted).coerceAtLeast(0)
            }
        }
        // Messages merged before becoming records (same reference, or identical text re-delivered) are correct detections.
        fin.forEach { i -> if (outcomes[i] == LedgerSimulator.Result.LINKED || outcomes[i] == LedgerSimulator.Result.DUPLICATE_MESSAGE) tp++ }
        val provisional = sim.records.filter { it.state.reviewReason == ReconcileEffects.Review.PROBABLE_DUPLICATE && it.state.isLinkedDuplicate }
        val dups = sim.duplicateFlags()
        val groups = sim.reviewGroups()
        return Result(policyName, lines, h.events.size, h.events.size - missed.size - double.size - suppressed.size, missed, double, wrong,
            sim.reviewItems().size, sim.uncategorised().size, dups.size, dups.sumOf { it.parsed.amountMinor }, h.messages.size,
            sim.outcomes.groupingBy { it.second }.eachCount(), sim.reviewItems().groupingBy { it.state.reviewReason ?: "" }.eachCount(), s,
            groups.size, com.moneylens.core.BulkReview.coverage(groups, 10).let { (a, b) -> if (b == 0) 100 else a * 100 / b },
            groups.count { it.suggestion != null },
            fin.size, detected, nonFin, nonFinCounted, extractedRecs.size, Ratio(extractedRecs.size - wrongAmount.size, extractedRecs.size), wrongAmount,
            suppressed, tp, fp, fn, provisional.size, provisional.sumOf { it.parsed.amountMinor })
    }

    data class ScenarioResult(val scenario: DuplicateScenarios.Scenario, val byPolicy: List<Result>) {
        fun ok(r: Result) = r.doubleCounted.isEmpty() && r.missed.isEmpty() && r.incorrectlySuppressed.isEmpty() && r.totalsExact
    }

    fun scenarios(policies: List<Pair<Reconciler.Policy, String>>): List<ScenarioResult> =
        DuplicateScenarios.all().map { sc -> ScenarioResult(sc, policies.map { (p, n) -> run(sc.history, p, n) }) }

    // ------------------------------------------------------------------ reports
    fun markdown(h: SyntheticHistory.History, before: Result, after: Result): String = markdown(listOf(before, after), emptyList())

    fun markdown(results: List<Result>, scenarios: List<ScenarioResult>): String = buildString {
        val cur = results.last()
        appendLine("# Ledger validation report")
        appendLine()
        appendLine("Synthetic six-month history (`SyntheticHistory.generate()`, seed 42): ${cur.messages} SMS describing ${cur.events} real money movements, all invented.")
        appendLine("Every column runs the same messages through the same parser and classifier; only the reconciliation rules differ.")
        appendLine("\"0.11.25\" and \"0.11.33\" reproduce those builds' rules through `Reconciler.Policy`; other changes between builds (for example the classifier refresh fix) are not reproduced, so those columns isolate reconciliation.")
        appendLine()
        appendLine("## Totals against ground truth")
        appendLine()
        appendLine("| Figure | Definition | Truth | " + results.joinToString(" | ") { "${it.policyName} | Error" } + " |")
        appendLine("|---|---|---|" + results.joinToString("") { "---|---|" })
        cur.lines.indices.forEach { i ->
            val a = cur.lines[i]
            appendLine("| ${a.name} | ${a.definition} | ${Money.format(a.truth)} | " + results.joinToString(" | ") { r -> "${Money.format(r.lines[i].reported)} | ${sig(r.lines[i].diff)}" } + " |")
        }
        appendLine()
        appendLine("## Detection, extraction and counting")
        appendLine()
        appendLine("| Measure | " + results.joinToString(" | ") { it.policyName } + " |")
        appendLine("|---|" + results.joinToString("") { "---|" })
        fun row(name: String, f: (Result) -> Any) = appendLine("| $name | " + results.joinToString(" | ") { f(it).toString() } + " |")
        row("True financial movements") { it.events }
        row("Financial messages") { it.financialMessages }
        row("Financial messages recognised") { it.detection }
        row("Non-financial messages (OTP, promotion, scam)") { it.nonFinancialMessages }
        row("Non-financial messages counted as money") { it.nonFinancialCounted }
        row("Transactions extracted (records)") { it.extracted }
        row("Exact amount extraction") { it.amountExact }
        row("Incorrectly extracted amounts") { it.incorrectlyExtracted.size }
        row("Movements counted exactly once") { "${it.countedOnce} / ${it.events}" }
        row("Missed (never recognised)") { it.missed.size }
        row("Double counted") { it.doubleCounted.size }
        row("Incorrectly suppressed (recorded, then excluded)") { it.incorrectlySuppressed.size }
        row("Counted with the wrong type") { it.wrongType.size }
        row("Duplicate detection precision") { it.dupPrecision }
        row("Duplicate detection recall") { it.dupRecall }
        row("Provisionally excluded probable duplicates") { "${it.provisionalExclusions} (${Money.format(it.provisionalExclusionAmount)})" }
        row("Possible-duplicate flags") { "${it.duplicateFlags} (${Money.format(it.duplicateFlagAmount)})" }
        row("Uncategorised spending items") { it.uncategorised }
        row("Individual review decisions") { it.reviewItems }
        row("Grouped review decisions") { it.reviewGroups }
        row("Review workload reduction from grouping") { String.format(Locale.ROOT, "%.1f%%", it.reviewReductionPct) }
        row("Share of items cleared by the 10 largest groups") { "${it.top10Coverage}%" }
        appendLine()
        appendLine("Definitions: a financial message is *recognised* if it became a transaction, was linked to one by reference, or was caught as a re-delivered copy. Duplicate precision/recall count, per movement, the records beyond the first (n − 1, per direction for own-account transfers) as true duplicates; messages merged before becoming records count as correct detections.")
        appendLine()
        appendLine("Review items by reason (${cur.policyName}): " + cur.reviewByReason.entries.sortedByDescending { it.value }.joinToString { "${it.key} ${it.value}" })
        appendLine()
        appendLine("Message outcomes (${cur.policyName}): " + cur.outcomeCounts.entries.joinToString { "${it.key} ${it.value}" })
        if (scenarios.isNotEmpty()) {
            appendLine()
            appendLine("## Duplicate scenarios")
            appendLine()
            appendLine("Each scenario is a small invented history with known truth. ✔ = every movement counted exactly once and all totals exact.")
            appendLine()
            appendLine("| Scenario | Expected | " + scenarios.first().byPolicy.joinToString(" | ") { it.policyName } + " |")
            appendLine("|---|---|" + scenarios.first().byPolicy.joinToString("") { "---|" })
            scenarios.forEach { s ->
                appendLine("| ${s.scenario.name} | ${s.scenario.expectation} | " + s.byPolicy.joinToString(" | ") { r ->
                    if (s.ok(r)) "✔" else "✘ " + listOfNotNull(
                        r.doubleCounted.size.takeIf { it > 0 }?.let { "$it double" }, r.incorrectlySuppressed.size.takeIf { it > 0 }?.let { "$it suppressed" },
                        r.missed.size.takeIf { it > 0 }?.let { "$it missed" }, r.lines.firstOrNull { it.diff != 0L }?.let { "${it.name} ${sig(it.diff)}" }).joinToString(", ")
                } + " |")
            }
        }
        fun list(title: String, xs: List<String>) {
            appendLine(); appendLine("### $title (${xs.size})"); appendLine()
            if (xs.isEmpty()) appendLine("None.") else xs.take(40).forEach { appendLine("- $it") }
            if (xs.size > 40) appendLine("- … ${xs.size - 40} more")
        }
        list("${cur.policyName}: double counted", cur.doubleCounted)
        list("${cur.policyName}: missed", cur.missed)
        list("${cur.policyName}: incorrectly suppressed", cur.incorrectlySuppressed)
        list("${cur.policyName}: wrong type", cur.wrongType)
        list("${cur.policyName}: incorrectly extracted", cur.incorrectlyExtracted)
    }

    fun json(results: List<Result>, scenarios: List<ScenarioResult>): String {
        fun ratio(r: Ratio) = mapOf("ok" to r.ok, "total" to r.total)
        fun one(r: Result) = mapOf(
            "rules" to r.policyName,
            "totals" to r.lines.map { mapOf("figure" to it.name, "truthMinor" to it.truth, "reportedMinor" to it.reported, "errorMinor" to it.diff) },
            "trueMovements" to r.events, "financialMessages" to r.financialMessages, "recognisedMessages" to r.detectedFinancialMessages,
            "nonFinancialMessages" to r.nonFinancialMessages, "nonFinancialCounted" to r.nonFinancialCounted,
            "extracted" to r.extracted, "amountExact" to ratio(r.amountExact), "incorrectlyExtracted" to r.incorrectlyExtracted,
            "countedExactlyOnce" to r.countedOnce, "missed" to r.missed, "doubleCounted" to r.doubleCounted,
            "incorrectlySuppressed" to r.incorrectlySuppressed, "wrongType" to r.wrongType,
            "duplicatePrecision" to ratio(r.dupPrecision), "duplicateRecall" to ratio(r.dupRecall),
            "provisionalExclusions" to r.provisionalExclusions, "provisionalExclusionMinor" to r.provisionalExclusionAmount,
            "possibleDuplicateFlags" to r.duplicateFlags, "uncategorised" to r.uncategorised,
            "individualReviewDecisions" to r.reviewItems, "groupedReviewDecisions" to r.reviewGroups,
            "reviewReductionPct" to r.reviewReductionPct, "reviewByReason" to r.reviewByReason,
        )
        return Json.value(mapOf(
            "history" to "SyntheticHistory.generate(seed=42)",
            "results" to results.map { one(it) },
            "scenarios" to scenarios.map { s -> mapOf("name" to s.scenario.name, "expected" to s.scenario.expectation,
                "results" to s.byPolicy.map { r -> mapOf("rules" to r.policyName, "pass" to s.ok(r), "doubleCounted" to r.doubleCounted.size,
                    "suppressed" to r.incorrectlySuppressed.size, "missed" to r.missed.size) }) },
        ))
    }

    private fun sig(v: Long) = if (v == 0L) "0" else (if (v > 0) "+" else "−") + Money.format(kotlin.math.abs(v))

    val POLICIES = listOf(Reconciler.Policy.V25 to "0.11.25 rules", Reconciler.Policy.V33 to "0.11.33 rules", Reconciler.Policy.CURRENT to "This build")

    fun writeAll(dir: File): String {
        val h = SyntheticHistory.generate()
        val results = POLICIES.map { (p, n) -> run(h, p, n) }
        val sc = scenarios(POLICIES)
        val md = markdown(results, sc)
        dir.mkdirs()
        File(dir, "ledger-validation.md").writeText(md)
        File(dir, "ledger-validation.json").writeText(json(results, sc))
        return md
    }
}

/** `./gradlew :core:ledgerReport` → core/build/reports/ledger/ledger-validation.{md,json} */
object LedgerReportCli {
    @JvmStatic fun main(args: Array<String>) {
        println(LedgerValidation.writeAll(File(args.getOrElse(0) { "core/build/reports/ledger" })))
    }
}
