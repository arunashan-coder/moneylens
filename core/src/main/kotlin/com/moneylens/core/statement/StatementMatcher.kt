package com.moneylens.core.statement

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Matches statement lines to transactions recorded from SMS for one account.
 * One statement line matches at most one transaction and vice versa (greedy by score, best first).
 * Nothing is merged: matching only marks a transaction "statement verified" or proposes a missing one.
 */
object StatementMatcher {
    data class Txn(
        val id: String,
        val date: LocalDate,
        val amountMinor: Long,
        val debit: Boolean,
        val reference: String?,
        val name: String,
        val countsInTotals: Boolean,
    )

    data class Match(val line: StatementLine, val txn: Txn, val confidence: Int, val reasons: List<String>)

    data class Result(
        val matched: List<Match>,
        /** Strong enough to accept in one tap. */
        val confident: List<Match>,
        /** Plausible but the user should look. */
        val uncertain: List<Match>,
        /** In the statement, no SMS-based record: candidates to add. */
        val missingFromSms: List<StatementLine>,
        /** Recorded from SMS in the statement period, not in the statement: possible duplicates or another account. */
        val notInStatement: List<Txn>,
    ) {
        val coveragePercent: Int get() {
            val total = matched.size + missingFromSms.size
            return if (total == 0) 0 else matched.size * 100 / total
        }
    }

    const val CONFIDENT = 80
    const val MIN = 50

    private fun refDigits(s: String?) = s?.filter { it.isDigit() }?.takeIf { it.length >= 6 }

    fun score(l: StatementLine, t: Txn): Pair<Int, List<String>>? {
        if (l.amountMinor != t.amountMinor || l.debit != t.debit) return null
        val days = kotlin.math.abs(ChronoUnit.DAYS.between(l.date, t.date))
        if (days > 4) return null
        val reasons = ArrayList<String>()
        var s = 40; reasons += "same amount and direction"
        val lr = refDigits(l.reference) ?: Regex("""\d{9,}""").find(l.description)?.value
        val tr = refDigits(t.reference)
        if (lr != null && tr != null && (lr.endsWith(tr.takeLast(8)) || tr.endsWith(lr.takeLast(8)))) { s += 45; reasons += "same reference" }
        when (days) {
            0L -> { s += 25; reasons += "same date" }
            1L -> { s += 15; reasons += "1 day apart" }
            else -> { s += 5; reasons += "$days days apart" }
        }
        val tokens = t.name.uppercase().split(Regex("""[^A-Z0-9]+""")).filter { it.length >= 4 }
        if (tokens.isNotEmpty() && tokens.any { l.description.uppercase().contains(it) }) { s += 15; reasons += "name appears in narration" }
        return minOf(s, 99) to reasons
    }

    fun match(lines: List<StatementLine>, txns: List<Txn>): Result {
        val from = lines.minOfOrNull { it.date }; val to = lines.maxOfOrNull { it.date }
        val pool = txns.filter { it.countsInTotals }
        val candidates = ArrayList<Match>()
        val byAmount = pool.groupBy { it.amountMinor }
        for (l in lines) for (t in byAmount[l.amountMinor].orEmpty()) {
            score(l, t)?.let { (sc, r) -> if (sc >= MIN) candidates += Match(l, t, sc, r) }
        }
        // Greedy one-to-one assignment, best score first; ties broken by date distance then statement order.
        candidates.sortWith(compareByDescending<Match> { it.confidence }
            .thenBy { kotlin.math.abs(ChronoUnit.DAYS.between(it.line.date, it.txn.date)) }.thenBy { it.line.index })
        val usedL = HashSet<Int>(); val usedT = HashSet<String>(); val matched = ArrayList<Match>()
        for (c in candidates) if (c.line.index !in usedL && c.txn.id !in usedT) { matched += c; usedL += c.line.index; usedT += c.txn.id }
        val missing = lines.filter { it.index !in usedL }
        val notIn = if (from == null || to == null) emptyList() else
            pool.filter { it.id !in usedT && !it.date.isBefore(from) && !it.date.isAfter(to) }
        return Result(matched.sortedBy { it.line.index }, matched.filter { it.confidence >= CONFIDENT }, matched.filter { it.confidence < CONFIDENT }, missing, notIn)
    }
}

/** First guess of what a statement line is, used only for lines the user chooses to add. Always flagged for review. */
object StatementGuess {
    fun type(l: StatementLine): com.moneylens.core.EventType {
        val d = l.description.uppercase()
        fun has(vararg w: String) = w.any { d.contains(it) }
        return if (l.debit) when {
            has("ATM", "CASH WDL", "NWD", "CASH WITHDRAWAL") -> com.moneylens.core.EventType.CASH_WITHDRAWAL
            has("CREDIT CARD", "CC PAYMENT", "CARD PAYMENT", "CCPAY", "BILLDESK CARD") -> com.moneylens.core.EventType.CARD_SETTLEMENT
            has("MUTUAL FUND", "SIP", "CAMS", "KFIN", "ZERODHA", "GROWW") -> com.moneylens.core.EventType.INVESTMENT
            has("EMI", "LOAN") -> com.moneylens.core.EventType.DEBT_REPAYMENT
            has("LIC ", "INSURANCE", "PREMIUM") -> com.moneylens.core.EventType.INSURANCE
            else -> com.moneylens.core.EventType.EXPENSE
        } else when {
            has("SALARY", "SAL CREDIT", "PAYROLL", "INTEREST", "INT.PD", "DIVIDEND") -> com.moneylens.core.EventType.INCOME
            has("REFUND", "REVERSAL", "REV-") -> com.moneylens.core.EventType.REFUND
            // Other credits are not assumed to be income: they may be transfers between your own accounts.
            else -> com.moneylens.core.EventType.PEOPLE_RECEIPT
        }
    }
}
