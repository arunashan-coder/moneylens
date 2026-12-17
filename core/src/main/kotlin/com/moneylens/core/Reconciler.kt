package com.moneylens.core

import kotlin.math.abs

/**
 * Multi-level reconciliation. Level 1 (identical source message) is enforced by a unique
 * fingerprint in the database before this runs. This class decides levels 2-4 and never deletes:
 * uncertain matches are flagged for review, and every decision can be undone in the app.
 */
object Reconciler {

    data class TxnView(
        val id: Long,
        val institution: String?,
        val accountMask: String?,
        val accountType: AccountType,
        val amountMinor: Long,
        val currency: String,
        val direction: Direction,
        val eventType: EventType,
        val merchantKey: String?,
        val reference: String?,
        val txnTime: Long,
        val senderId: String?,
        val isLinkedDuplicate: Boolean = false,
    )

    enum class Level { NEW, SAME_EVENT, PROBABLE_DUPLICATE, TRANSFER_PAIR, CARD_SETTLEMENT_PAIR, REFUND_OF, CONFIRMATION_OF, CONFIRMED_BY }

    /**
     * Reconciliation policy switches. Defaults are the current rules; [V25] reproduces version 0.11.25
     * so the two can be compared on the same data (see LedgerSimulator and the ledger validation report).
     */
    data class Policy(
        /** Link fund-house / broker / insurer / lender confirmations to the bank or card movement they confirm. */
        val confirmationPairs: Boolean = true,
        /** Count strong probable duplicates (confidence ≥ 60) once until the user decides; flagged and reversible. */
        val provisionalSingleCount: Boolean = true,
    ) { companion object { val CURRENT = Policy(); val V25 = Policy(confirmationPairs = false, provisionalSingleCount = false) } }

    /** Confidence at or above which a probable duplicate is counted once until the user decides. */
    const val SINGLE_COUNT_CONFIDENCE = 60

    data class Decision(val level: Level, val otherId: Long?, val explanation: String, val confidence: Int)

    private const val MIN = 60_000L
    private const val DAY = 86_400_000L

    fun fingerprint(sender: String, body: String, receivedAt: Long): String {
        val norm = sender.trim().uppercase().replace(Regex("""^[A-Z]{2}-"""), "") + "|" +
            body.trim().replace(Regex("""\s+"""), " ") + "|" + (receivedAt / 1000)
        val md = java.security.MessageDigest.getInstance("SHA-256")
        return md.digest(norm.toByteArray()).joinToString("") { "%02x".format(it) }
    }

    /** A content-only fingerprint used to catch the same text re-delivered within minutes. */
    fun contentFingerprint(sender: String, body: String): String {
        val norm = sender.trim().uppercase().replace(Regex("""^[A-Z]{2}-"""), "") + "|" + body.trim().replace(Regex("""\s+"""), " ")
        val md = java.security.MessageDigest.getInstance("SHA-256")
        return md.digest(norm.toByteArray()).joinToString("") { "%02x".format(it) }
    }

    private fun sameAccount(a: TxnView, b: TxnView): Boolean =
        a.accountMask != null && a.accountMask == b.accountMask &&
            (a.institution == null || b.institution == null || a.institution == b.institution)

    private fun differentAccount(a: TxnView, b: TxnView): Boolean =
        a.accountMask != null && b.accountMask != null && !(a.accountMask == b.accountMask && a.institution == b.institution)

    private fun similarMerchant(a: String?, b: String?): Boolean {
        if (a == null || b == null) return true // missing information is not evidence of difference
        if (a == b || a.contains(b) || b.contains(a)) return true
        val ta = a.split(' ').filter { it.length > 2 }.toSet()
        val tb = b.split(' ').filter { it.length > 2 }.toSet()
        return ta.intersect(tb).isNotEmpty()
    }

    fun decide(candidate: TxnView, existing: List<TxnView>, policy: Policy = Policy.CURRENT): Decision {
        val pool = existing.filter { it.id != candidate.id && !it.isLinkedDuplicate && it.currency == candidate.currency }

        // Level 2: same reference number and amount => same financial event reported twice.
        if (candidate.reference != null) {
            pool.firstOrNull { it.reference == candidate.reference && it.amountMinor == candidate.amountMinor }?.let { o ->
                if (o.direction == candidate.direction) {
                    return Decision(Level.SAME_EVENT, o.id, "Same reference ${candidate.reference} and amount as an existing transaction: linked as one event", 95)
                }
                if (differentAccount(o, candidate)) {
                    return Decision(Level.TRANSFER_PAIR, o.id, "Opposite direction with the same reference ${candidate.reference} between two of your accounts: own-account transfer", 90)
                }
            }
        }

        val sameAmount = pool.filter { it.amountMinor == candidate.amountMinor }

        // Credit card settlement: the card issuer's "payment received" credit and a bank-account debit of
        // the same amount within 2 days are one event. Works whichever message arrives first, and even
        // when the bank debit wording did not mention the card.
        fun isCardReceipt(v: TxnView) = v.eventType == EventType.CARD_SETTLEMENT && v.direction == Direction.CREDIT &&
            (v.accountType == AccountType.CREDIT_CARD || v.accountType == AccountType.CARD_UNKNOWN)
        fun isBankDebit(v: TxnView) = v.direction == Direction.DEBIT && v.accountType != AccountType.CREDIT_CARD &&
            v.accountType != AccountType.CARD_UNKNOWN && v.eventType !in setOf(EventType.INTERNAL_TRANSFER, EventType.INVESTMENT, EventType.CASH_WITHDRAWAL)
        if (isCardReceipt(candidate)) {
            sameAmount.filter { isBankDebit(it) && abs(it.txnTime - candidate.txnTime) <= 2 * DAY }
                .sortedWith(compareBy({ if (it.eventType == EventType.CARD_SETTLEMENT) 0 else 1 }, { abs(it.txnTime - candidate.txnTime) }))
                .firstOrNull()?.let { o ->
                    return Decision(Level.CARD_SETTLEMENT_PAIR, o.id, "Your card issuer confirmed a payment of the same amount: this bank debit paid your credit card bill", 85)
                }
        }
        if (isBankDebit(candidate)) {
            sameAmount.filter { isCardReceipt(it) && abs(it.txnTime - candidate.txnTime) <= 2 * DAY }
                .minByOrNull { abs(it.txnTime - candidate.txnTime) }?.let { o ->
                    return Decision(Level.CARD_SETTLEMENT_PAIR, o.id, "Matches a credit card payment confirmation for the same amount: this is a card bill payment, not spending", 85)
                }
        }

        // Confirmation pairs: a fund house, broker, insurer or lender confirming a payment that the bank or card
        // also reported. Same amount, same direction, within 3 days, and exactly one side is a confirmation source.
        if (policy.confirmationPairs) {
            fun movement(v: TxnView) = !Institutions.isConfirmationSource(v.institution) && (v.accountMask != null || v.institution != null)
            val candIsConf = Institutions.isConfirmationSource(candidate.institution)
            val match = sameAmount.filter { o ->
                o.direction == candidate.direction && abs(o.txnTime - candidate.txnTime) <= 3 * DAY &&
                    o.eventType !in setOf(EventType.INTERNAL_TRANSFER, EventType.CARD_SETTLEMENT, EventType.CASH_WITHDRAWAL) &&
                    if (candIsConf) movement(o) else (movement(candidate) && Institutions.isConfirmationSource(o.institution))
            }.minByOrNull { abs(it.txnTime - candidate.txnTime) }
            if (match != null) {
                return if (candIsConf) Decision(Level.CONFIRMATION_OF, match.id,
                    "${candidate.institution} confirmed a payment your bank or card already reported: counted once, as ${candidate.eventType.label.lowercase()}", 85)
                else Decision(Level.CONFIRMED_BY, match.id,
                    "Matches a confirmation from ${match.institution} for the same amount: counted once, as ${match.eventType.label.lowercase()}", 85)
            }
        }

        // Refund: credit that matches an earlier debit at the same merchant within 60 days.
        if (candidate.eventType == EventType.REFUND && candidate.direction == Direction.CREDIT) {
            pool.filter { o ->
                o.direction == Direction.DEBIT && o.amountMinor >= candidate.amountMinor &&
                    candidate.txnTime - o.txnTime in 0..60 * DAY &&
                    candidate.merchantKey != null && o.merchantKey != null && similarMerchant(o.merchantKey, candidate.merchantKey)
            }.maxByOrNull { it.txnTime }?.let { o ->
                return Decision(Level.REFUND_OF, o.id, "Refund linked to the earlier purchase at the same merchant", 75)
            }
        }

        // Same direction, same amount, close in time.
        sameAmount.filter { it.direction == candidate.direction }.sortedBy { abs(it.txnTime - candidate.txnTime) }.forEach { o ->
            val dt = abs(o.txnTime - candidate.txnTime)
            val bothRefs = o.reference != null && candidate.reference != null
            if (bothRefs && o.reference != candidate.reference) return@forEach // different references: distinct events
            if (sameAccount(o, candidate) && dt <= 3 * MIN && similarMerchant(o.merchantKey, candidate.merchantKey)) {
                return Decision(Level.PROBABLE_DUPLICATE, o.id,
                    "Same account, amount and merchant within ${dt / 1000}s. Could be a repeated alert or two genuine purchases: please confirm", 70)
            }
            val oneHasNoAccount = o.accountMask == null || candidate.accountMask == null
            if (oneHasNoAccount && dt <= 10 * MIN && o.senderId != candidate.senderId) {
                return Decision(Level.PROBABLE_DUPLICATE, o.id,
                    "Same amount within ${dt / 60000} min from a different sender (e.g. bank and payment app). Possibly the same payment reported twice", 60)
            }
            // Large identical amounts on the same day deserve a second look (e.g. lender and bank both reporting an EMI).
            if (candidate.amountMinor >= 5_000_00 && sameDay(o.txnTime, candidate.txnTime) && !similarMerchantStrict(o.merchantKey, candidate.merchantKey)) {
                return Decision(Level.PROBABLE_DUPLICATE, o.id,
                    "Identical amount on the same day with different descriptions. It may be a duplicate alert, a loan repayment acknowledged by both lender and bank, or two separate payments. Not merged automatically", 45)
            }
        }

        // Level 4: opposite direction between two of your own accounts.
        sameAmount.filter { it.direction != candidate.direction && differentAccount(it, candidate) }
            .minByOrNull { abs(it.txnTime - candidate.txnTime) }
            ?.takeIf { abs(it.txnTime - candidate.txnTime) <= DAY }
            ?.let { o ->
                return Decision(Level.TRANSFER_PAIR, o.id,
                    "A debit and credit of the same amount between two of your accounts within a day: suggested own-account transfer", 65)
            }

        return Decision(Level.NEW, null, "No matching transaction found", 100)
    }

    private fun similarMerchantStrict(a: String?, b: String?): Boolean = a != null && b != null && (a == b)

    private fun sameDay(a: Long, b: Long) = DateParsing.toLocalDate(a) == DateParsing.toLocalDate(b)
}
