package com.moneylens.core

/**
 * An indicative, fully explainable 0–100 "financial health" score for a period. Every point comes from a
 * documented rule below and is shown to the user part by part. It is not a credit score and not advice.
 *
 *  Savings rate (max 45)        ≥30% → 45 · ≥20% → 36 · ≥10% → 24 · ≥0% → 12 · negative → 0
 *  Spending trend (max 20)      vs the comparable previous period: ≤−10% → 20 · within ±10% → 14 · ≤+30% → 7 · more → 0 · no basis → 10
 *  EMI load (max 20)            EMIs ÷ income: ≤20% → 20 · ≤35% → 14 · ≤50% → 6 · more → 0
 *  Data confidence (max 15)     share of spending with a category: ≥90% → 15 · ≥70% → 10 · ≥50% → 5 · less → 0
 *
 * No income recorded in the period → no score (there is nothing to measure savings against).
 */
object FinancialHealth {
    data class Part(val label: String, val points: Int, val max: Int, val detail: String)
    data class Result(val score: Int?, val label: String, val parts: List<Part>, val headline: String)

    fun evaluate(cur: Ledger.Summary, prev: Ledger.Summary?): Result {
        if (cur.incomeMinor <= 0) return Result(null, "Not enough data", emptyList(),
            "No income recorded in this period, so savings can't be measured yet.")
        val rate = cur.savingsRatePercent ?: 0
        val savings = when { rate >= 30 -> 45; rate >= 20 -> 36; rate >= 10 -> 24; rate >= 0 -> 12; else -> 0 }
        val change = changePercent(cur.netExpenseMinor, prev?.netExpenseMinor)
        val trend = when { change == null -> 10; change <= -10 -> 20; change < 10 -> 14; change <= 30 -> 7; else -> 0 }
        val emiPct = (cur.debtServicingMinor * 100 / cur.incomeMinor).toInt()
        val emi = when { emiPct <= 20 -> 20; emiPct <= 35 -> 14; emiPct <= 50 -> 6; else -> 0 }
        val spend = cur.byCategory.filterKeys { Categories.parentOf(it) !in setOf("income", "transfers", "investments") }.values.filter { it > 0 }.sum()
        val uncategorised = cur.byCategory[Categories.UNCATEGORISED]?.coerceAtLeast(0) ?: 0
        val catPct = if (spend <= 0) 100 else ((spend - uncategorised) * 100 / spend).toInt()
        val data = when { catPct >= 90 -> 15; catPct >= 70 -> 10; catPct >= 50 -> 5; else -> 0 }
        val score = savings + trend + emi + data
        val parts = listOf(
            Part("Savings rate", savings, 45, "$rate% of income kept after spending, EMIs and payments to people"),
            Part("Spending trend", trend, 20, change?.let { if (it <= 0) "${-it}% lower than the comparable period" else "$it% higher than the comparable period" } ?: "No comparable period yet"),
            Part("EMI load", emi, 20, "EMIs are $emiPct% of income"),
            Part("Data confidence", data, 15, "$catPct% of spending is categorised"),
        )
        val label = when { score >= 80 -> "Strong"; score >= 65 -> "Good"; score >= 45 -> "Fair"; else -> "Needs attention" }
        val headline = when {
            change != null && change <= -10 -> "Spending is ${-change}% lower than the comparable period."
            change != null && change >= 10 -> "Spending is $change% higher than the comparable period."
            else -> "Savings rate is $rate% this period."
        }
        return Result(score, label, parts, headline)
    }

    /** Percentage change from [before] to [now], or null when there is no meaningful basis. */
    fun changePercent(now: Long, before: Long?): Int? = if (before == null || before <= 0) null else (((now - before) * 100) / before).toInt()
}
