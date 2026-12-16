package com.moneylens.core

/**
 * Lightweight double-entry ledger. Each transaction produces balanced postings
 * (sum of postings is always zero). Reports are computed from event types so that
 * transfers, card settlements and investments are never mistaken for spending.
 */
object Ledger {

    data class Entry(
        val id: Long,
        val eventType: EventType,
        val direction: Direction,
        val amountMinor: Long,
        val categoryId: String,
        val accountKey: String?,          // e.g. "HDFC Bank|1234"
        val accountType: AccountType,
        val excluded: Boolean = false,
        val isLinkedDuplicate: Boolean = false,
        val status: TxnStatus = TxnStatus.CONFIRMED,
        val currency: String = "INR",
    )

    data class Posting(val account: String, val amountMinor: Long)

    /** Asset/liability account the money actually moved through. */
    private fun ownAccount(e: Entry): String {
        val k = e.accountKey ?: "Unidentified account"
        return when (e.accountType) {
            AccountType.CREDIT_CARD -> "Liability:Card:$k"
            AccountType.LOAN -> "Liability:Loan:$k"
            AccountType.CASH -> "Asset:Cash"
            else -> "Asset:Bank:$k"
        }
    }

    fun postings(e: Entry): List<Posting> {
        if (e.isLinkedDuplicate || e.status == TxnStatus.FAILED || e.status == TxnStatus.REVERSED) return emptyList()
        val own = ownAccount(e)
        val a = e.amountMinor
        // Own-account movement: debit reduces own (negative), credit increases own (positive).
        val ownSigned = if (e.direction == Direction.DEBIT) -a else a
        val counter = when (e.eventType) {
            EventType.EXPENSE -> if (e.direction == Direction.DEBIT) "Expense:${e.categoryId}" else "Income:${e.categoryId}"
            EventType.INCOME, EventType.PEOPLE_RECEIPT -> "Income:${e.categoryId}"
            EventType.INTERNAL_TRANSFER -> "Clearing:OwnTransfers"
            EventType.CARD_SETTLEMENT -> "Clearing:CardSettlement"
            EventType.INVESTMENT -> "Asset:Investments:${e.categoryId}"
            EventType.DEBT_REPAYMENT -> "Liability:LoanRepayments:${e.categoryId}"
            EventType.INSURANCE -> "Expense:${e.categoryId}"
            EventType.REFUND -> "Expense:Refunds"
            EventType.CASH_WITHDRAWAL -> "Asset:Cash"
            EventType.PEOPLE_TRANSFER -> "Transfers:People:${e.categoryId}"
            EventType.LOAN_DISBURSAL -> "Liability:LoansTaken"
        }
        return listOf(Posting(own, ownSigned), Posting(counter, -ownSigned))
    }

    data class Summary(
        val cashInflowMinor: Long,
        val cashOutflowMinor: Long,
        val incomeMinor: Long,
        val genuineExpenseMinor: Long,
        val refundsMinor: Long,
        val investmentsMinor: Long,
        val debtServicingMinor: Long,
        val insuranceMinor: Long,
        val internalTransfersMinor: Long,
        val cardSettlementsMinor: Long,
        val cashWithdrawalsMinor: Long,
        val peopleTransfersMinor: Long,
        val peopleReceiptsMinor: Long,
        val loanDisbursalsMinor: Long,
        val byCategory: Map<String, Long>,
        val transactionCount: Int,
    ) {
        /** Spending net of refunds, including insurance premiums. */
        val netExpenseMinor: Long get() = genuineExpenseMinor + insuranceMinor - refundsMinor
        /** External cash movement: inflow minus outflow, excluding own-account and card settlement shuffles. */
        val netExternalCashFlowMinor: Long get() = cashInflowMinor - cashOutflowMinor
        /** Savings rate as a percentage of income (null when income is zero). */
        val savingsRatePercent: Int? get() =
            if (incomeMinor <= 0) null else (((incomeMinor - netExpenseMinor - debtServicingMinor - peopleTransfersMinor) * 100) / incomeMinor).toInt()
    }

    fun summarize(entries: List<Entry>, baseCurrency: String = "INR"): Summary {
        var inflow = 0L; var outflow = 0L; var income = 0L; var expense = 0L; var refunds = 0L
        var invest = 0L; var debt = 0L; var insurance = 0L; var internal = 0L; var card = 0L
        var cash = 0L; var people = 0L; var peopleIn = 0L; var loans = 0L
        val byCat = HashMap<String, Long>()
        var count = 0
        for (e in entries) {
            if (e.excluded || e.isLinkedDuplicate || e.status == TxnStatus.FAILED || e.status == TxnStatus.REVERSED) continue
            if (e.currency != baseCurrency) continue // foreign currency shown separately until converted
            count++
            val a = e.amountMinor
            val external = e.eventType !in setOf(EventType.INTERNAL_TRANSFER, EventType.CARD_SETTLEMENT, EventType.CASH_WITHDRAWAL)
            // Card purchases are outflows of the card (liability), counted as spending; the later
            // settlement is not counted again.
            if (external) { if (e.direction == Direction.DEBIT) { outflow += a } else { inflow += a } }
            when (e.eventType) {
                EventType.EXPENSE -> { if (e.direction == Direction.DEBIT) { expense += a; byCat.merge(e.categoryId, a, Long::plus) } else { income += a } }
                EventType.INCOME -> { income += a }
                EventType.PEOPLE_RECEIPT -> { peopleIn += a }
                EventType.REFUND -> { refunds += a; byCat.merge(e.categoryId, -a, Long::plus) }
                EventType.INVESTMENT -> { if (e.direction == Direction.DEBIT) { invest += a } else { invest -= a } }
                EventType.DEBT_REPAYMENT -> { debt += a }
                EventType.INSURANCE -> { insurance += a; byCat.merge(e.categoryId, a, Long::plus) }
                EventType.INTERNAL_TRANSFER -> { if (e.direction == Direction.DEBIT) internal += a }
                EventType.CARD_SETTLEMENT -> { if (e.direction == Direction.DEBIT) card += a }
                EventType.CASH_WITHDRAWAL -> { cash += a }
                EventType.PEOPLE_TRANSFER -> { people += a }
                EventType.LOAN_DISBURSAL -> { loans += a }
            }
        }
        return Summary(inflow, outflow, income, expense, refunds, invest, debt, insurance, internal, card, cash, people, peopleIn, loans, byCat, count)
    }

    /** Sum of all postings across entries; must be zero for a consistent ledger. */
    fun trialBalance(entries: List<Entry>): Long = entries.flatMap { postings(it) }.sumOf { it.amountMinor }
}
