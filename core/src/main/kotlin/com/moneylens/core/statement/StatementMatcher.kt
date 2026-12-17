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
        val currency: String = "INR",
    )

    enum class Kind { CONFIRMED, SUGGESTED }

    data class Match(val line: StatementLine, val txn: Txn, val confidence: Int, val reasons: List<String>, val kind: Kind = Kind.CONFIRMED)

    data class Result(
        val matched: List<Match>,
        /** Confirmed: may be marked statement-verified. Requires a specific account, an unambiguous pairing and the same currency. */
        val confident: List<Match>,
        /** Suggested: shown to the user, never verified automatically. */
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

    private fun nameHit(t: Txn, l: StatementLine): Boolean {
        val tokens = t.name.uppercase().split(Regex("""[^A-Z0-9]+""")).filter { it.length >= 4 }
        return tokens.isNotEmpty() && tokens.any { l.description.uppercase().contains(it) }
    }

    fun score(l: StatementLine, t: Txn): Pair<Int, List<String>>? {
        if (l.debit != t.debit) return null
        val days = kotlin.math.abs(ChronoUnit.DAYS.between(l.date, t.date))
        if (days > 4) return null
        if (t.currency != "INR") {
            // Foreign-currency payment: the statement shows the converted rupee amount, so amounts cannot be compared.
            if (days > 3 || !nameHit(t, l)) return null
            return 55 to listOf("foreign-currency payment (${t.currency}); rupee amount differs after conversion", "name appears in narration", "$days day(s) apart")
        }
        if (l.amountMinor != t.amountMinor) return null
        val reasons = ArrayList<String>()
        var s = 40; reasons += "same amount and direction"
        val lr = refDigits(l.reference) ?: Regex("""\d{9,}""").find(l.description)?.value
        val tr = refDigits(t.reference)
        if (lr != null && tr != null && (lr.endsWith(tr.takeLast(8)) || tr.endsWith(lr.takeLast(8)))) { s += 45; reasons += "same reference" }
        when (days) {
            0L -> { s += 25; reasons += "same date" }
            1L -> { s += 15; reasons += "1 day apart" }
            else -> { s += 5; reasons += "$days days apart (delayed posting)" }
        }
        if (nameHit(t, l)) { s += 15; reasons += "name appears in narration" }
        return minOf(s, 99) to reasons
    }

    /**
     * @param accountSpecific false when the user chose "Not sure / all accounts": every match is then only a suggestion,
     * because the same amount can legitimately appear in several accounts.
     */
    fun match(lines: List<StatementLine>, txns: List<Txn>, accountSpecific: Boolean = true): Result {
        val from = lines.minOfOrNull { it.date }; val to = lines.maxOfOrNull { it.date }
        val pool = txns.filter { it.countsInTotals }
        val candidates = ArrayList<Match>()
        for (l in lines) for (t in pool) {
            score(l, t)?.let { (sc, r) -> if (sc >= MIN) candidates += Match(l, t, sc, r) }
        }
        val byLine = candidates.groupBy { it.line.index }
        val byTxn = candidates.groupBy { it.txn.id }
        // Greedy one-to-one assignment, best score first; ties broken by date distance then statement order.
        candidates.sortWith(compareByDescending<Match> { it.confidence }
            .thenBy { kotlin.math.abs(ChronoUnit.DAYS.between(it.line.date, it.txn.date)) }.thenBy { it.line.index })
        val usedL = HashSet<Int>(); val usedT = HashSet<String>(); val matched = ArrayList<Match>()
        for (c in candidates) if (c.line.index !in usedL && c.txn.id !in usedT) {
            // Ambiguous: another candidate nearly as strong that is not interchangeable (a different date or payee).
            // Identical rows (same amount, date and payee) are interchangeable, so pairing them either way is equally correct.
            val lineRivals = byLine[c.line.index].orEmpty().filter { m ->
                m.txn.id != c.txn.id && m.confidence >= c.confidence - 10 && (m.txn.date != c.txn.date || m.txn.name != c.txn.name) }
            val txnRivals = byTxn[c.txn.id].orEmpty().filter { m ->
                m.line.index != c.line.index && m.confidence >= c.confidence - 10 && (m.line.date != c.line.date || m.line.description != c.line.description) }
            val rivals = lineRivals + txnRivals
            val confirmed = accountSpecific && c.confidence >= CONFIDENT && rivals.isEmpty() && c.txn.currency == "INR"
            val why = when {
                !accountSpecific -> listOf("no account chosen: same amounts can occur in several accounts")
                rivals.isNotEmpty() -> listOf("another transaction matches almost as well")
                else -> emptyList()
            }
            matched += c.copy(kind = if (confirmed) Kind.CONFIRMED else Kind.SUGGESTED, reasons = c.reasons + why)
            usedL += c.line.index; usedT += c.txn.id
        }
        val missing = lines.filter { it.index !in usedL }
        val notIn = if (from == null || to == null) emptyList() else
            pool.filter { it.id !in usedT && !it.date.isBefore(from) && !it.date.isAfter(to) }
        return Result(matched.sortedBy { it.line.index }, matched.filter { it.kind == Kind.CONFIRMED }, matched.filter { it.kind == Kind.SUGGESTED }, missing, notIn)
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
