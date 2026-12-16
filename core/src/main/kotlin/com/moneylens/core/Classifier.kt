package com.moneylens.core

/**
 * Explainable, deterministic classifier. Order of authority (lowest to highest):
 * built-in hints and merchant knowledge -> learned merchant corrections -> user rules.
 */
class Classifier(
    private val settings: Settings = Settings(),
    private val rules: List<Rule> = emptyList(),
    private val merchantOverrides: Map<String, MerchantOverride> = emptyMap(),
) {
    data class Settings(
        val ownerNames: List<String> = emptyList(),
        val familyNames: List<String> = emptyList(),
        val countFamilyTransfersAsExpense: Boolean = false,
        /** Last digits of your own credit cards, detected from your alerts. */
        val ownedCardMasks: Set<String> = emptySet(),
        /** Last digits of your own bank accounts, detected from your alerts. */
        val ownedAccountMasks: Set<String> = emptySet(),
    )

    /** A correction the user asked to remember for all future transactions from a merchant. */
    data class MerchantOverride(val categoryId: String?, val eventType: EventType?, val displayName: String?)

    fun classify(p: ParsedTransaction): Classification {
        val reasons = mutableListOf<String>()
        val raw = p.merchantRaw
        val known = Merchants.recognise(listOfNotNull(raw, p.upiId).joinToString(" ").ifBlank { null })
        var merchantName: String? = raw?.let { Merchants.displayName(it) }
        var cpType = Merchants.counterpartyType(raw, p.upiId)
        // A card payment always goes to a merchant (card networks do not pay individuals), so never call it a person.
        val cardPayment = p.method == PaymentMethod.CARD || p.accountType in setOf(AccountType.CREDIT_CARD, AccountType.DEBIT_CARD, AccountType.CARD_UNKNOWN)
        if (cardPayment && cpType == CounterpartyType.INDIVIDUAL) cpType = CounterpartyType.BUSINESS
        val debit = p.direction == Direction.DEBIT
        val h = p.hints

        var event: EventType = if (debit) EventType.EXPENSE else EventType.INCOME
        var category: String = Categories.defaultFor(event, p.direction)
        var confidence = 40

        fun set(e: EventType, c: String?, conf: Int, why: String) {
            event = e; category = c ?: Categories.defaultFor(e, p.direction); confidence = conf; reasons += why
        }

        val isSelf = raw != null && settings.ownerNames.any { nameMatches(raw, it) }
        val isFamily = raw != null && !isSelf && settings.familyNames.any { nameMatches(raw, it) || raw.lowercase().contains(it.lowercase().trim()) }

        // Money sent to a card or account that is itself one of yours is never spending.
        val toOwnCard = p.mentionedMasks.firstOrNull { it in settings.ownedCardMasks && it != p.accountMask }
        val toOwnAccount = p.mentionedMasks.firstOrNull { it in settings.ownedAccountMasks && it != p.accountMask }

        when {
            debit && Hint.ATM in h -> set(EventType.CASH_WITHDRAWAL, null, 95, "ATM wording: cash moved to your cash wallet, not spent yet")
            !debit && Hint.CARD_PAYMENT_RECEIVED in h -> set(EventType.CARD_SETTLEMENT, null, 90, "Credit card issuer confirmed a bill payment received")
            debit && toOwnCard != null -> set(EventType.CARD_SETTLEMENT, null, 92, "Paid to your own credit card ending $toOwnCard: settles the card, not new spending")
            toOwnAccount != null && p.accountType != AccountType.CREDIT_CARD -> {
                cpType = CounterpartyType.SELF
                set(EventType.INTERNAL_TRANSFER, null, 88, "Moved ${if (debit) "to" else "from"} your own account ending $toOwnAccount")
            }
            debit && Hint.CARD_BILL_PAYMENT in h -> set(EventType.CARD_SETTLEMENT, null, 85, "Debit towards a credit card bill: settles card liability, not new spending")
            !debit && (Hint.REFUND in h || Hint.REVERSAL in h) -> set(EventType.REFUND, null, 90, "Refund or reversal wording")
            !debit && Hint.CASHBACK in h -> set(EventType.INCOME, "income.cashback", 85, "Cashback wording")
            !debit && Hint.SALARY in h -> set(EventType.INCOME, "income.salary", 90, "Salary wording in credit")
            !debit && Hint.LOAN_DISBURSAL in h -> set(EventType.LOAN_DISBURSAL, null, 85, "Loan disbursal wording")
            !debit && Hint.DIVIDEND in h -> set(EventType.INCOME, "income.dividend", 85, "Dividend wording")
            !debit && Hint.INTEREST in h -> set(EventType.INCOME, "income.interest", 80, "Interest credit wording")
            isSelf || Hint.SELF_TRANSFER_WORDING in h -> {
                cpType = CounterpartyType.SELF
                set(EventType.INTERNAL_TRANSFER, null, if (isSelf) 85 else 70,
                    if (isSelf) "Counterparty matches your own name" else "Self-transfer wording")
            }
            !debit && Hint.CASH_DEPOSIT in h -> set(EventType.INTERNAL_TRANSFER, null, 70, "Cash deposit: moved from cash wallet to bank")
            known?.event != null -> set(known.event, known.categoryId, known.confidence, "Recognised ${known.display}")
            Hint.SIP in h || Hint.MUTUAL_FUND in h -> if (debit) set(EventType.INVESTMENT, if (Hint.SIP in h) "investments.sip" else "investments.mutual_funds", 80, "Mutual fund / SIP wording")
                else set(EventType.INCOME, "income.other", 60, "Credit from an investment platform (redemption or payout)")
            debit && Hint.FIXED_DEPOSIT in h -> set(EventType.INVESTMENT, "investments.fd", 80, "Fixed deposit wording")
            debit && (Hint.EMI in h || Hint.LOAN in h) -> set(EventType.DEBT_REPAYMENT, null, 75, "EMI / loan wording")
            debit && Hint.INSURANCE in h -> set(EventType.INSURANCE, null, 80, "Insurance premium wording")
            debit && Hint.TAX in h -> set(EventType.EXPENSE, "commitments.taxes", 80, "Tax payment wording")
            debit && Hint.BANK_CHARGE in h && known == null -> set(EventType.EXPENSE, "commitments.bank_charges", 75, "Bank charge / fee wording")
            isFamily -> if (debit) {
                if (settings.countFamilyTransfersAsExpense) set(EventType.EXPENSE, "family.support", 80, "Matches a family member you listed; counted as household expense per your setting")
                else set(EventType.PEOPLE_TRANSFER, "family.support", 80, "Matches a family member you listed; shown as a household transfer")
            } else set(EventType.PEOPLE_RECEIPT, "income.from_people", 75, "Money from a family member you listed")
            known != null -> set(if (debit) EventType.EXPENSE else EventType.INCOME, if (debit) known.categoryId else "income.other", known.confidence, "Recognised ${known.display}")
            cpType == CounterpartyType.INDIVIDUAL -> if (debit) set(EventType.PEOPLE_TRANSFER, null, 55, "Counterparty looks like a person; could be a shop paid by UPI, please confirm")
                else set(EventType.PEOPLE_RECEIPT, null, 55, "Money received from what looks like a person")
            debit -> set(EventType.EXPENSE, Categories.UNCATEGORISED, 40, "Debit with no recognised merchant")
            else -> set(EventType.INCOME, "income.other", 45, "Credit with no recognised source")
        }
        if (known != null) merchantName = known.display

        // Learned corrections for this merchant
        val key = raw?.let { Merchants.key(it) }
        val override = key?.let { merchantOverrides[it] }
        if (override != null) {
            override.eventType?.let { event = it }
            override.categoryId?.let { category = it }
            override.displayName?.let { merchantName = it }
            confidence = 95
            reasons += "You set this for all transactions from this merchant"
        }

        // User rules (highest authority)
        var context: String? = null
        val tags = mutableSetOf<String>()
        var flag = false
        val facts = Rule.Facts(raw, p.senderId, p.institution, p.accountMask, p.amountMinor, p.direction, p.reference, p.upiId, p.method)
        val applied = mutableSetOf<String>()
        for (rule in rules.sortedBy { it.priority }) {
            if (!rule.matches(facts)) continue
            val a = rule.actions
            if (a.categoryId != null && "cat" !in applied) { category = a.categoryId; applied += "cat" }
            if (a.eventType != null && "evt" !in applied) { event = a.eventType; applied += "evt" }
            if (a.renameMerchant != null && "name" !in applied) { merchantName = a.renameMerchant; applied += "name" }
            if (a.context != null && "ctx" !in applied) { context = a.context; applied += "ctx" }
            tags += a.tags
            if (a.flagForReview) flag = true
            confidence = maxOf(confidence, 95)
            reasons += "Rule \"${rule.name}\" applied"
        }

        if (!p.senderTrusted) {
            confidence = minOf(confidence, 30)
            flag = true
            reasons += "Sender is a phone number, not a registered bank header: possible spoof, please verify"
        }
        if (p.status == TxnStatus.PENDING) reasons += "Message indicates the transaction is pending"
        val needsReview = flag || confidence < 60 || category == Categories.UNCATEGORISED
        return Classification(event, category, merchantName, cpType, confidence, reasons, needsReview, context, tags)
    }

    companion object {
        /** True when counterparty text is the same person as [name] (allowing initials), not merely containing it. */
        fun nameMatches(counterparty: String, name: String): Boolean {
            fun tokens(s: String) = s.lowercase().replace(Regex("""[^a-z ]"""), " ").split(' ').filter { it.isNotBlank() && it !in setOf("mr", "mrs", "ms", "dr", "shri", "smt") }
            val a = tokens(counterparty)
            val b = tokens(name)
            if (a.isEmpty() || b.isEmpty() || a.size != b.size) return false
            if (a.toSet() == b.toSet()) return true
            // allow initials in the same positions or reversed order
            fun compatible(x: List<String>, y: List<String>) = x.indices.all { i ->
                x[i] == y[i] || (x[i].length == 1 && y[i].startsWith(x[i])) || (y[i].length == 1 && x[i].startsWith(y[i]))
            }
            return compatible(a, b) || compatible(a.reversed(), b)
        }
    }
}
