package com.moneylens.core

/**
 * What a reconciliation decision does to the new transaction and to the one it matched.
 * Pure and shared: the app's IngestionEngine and the LedgerSimulator both call [apply], so the
 * rules used in tests and reports are exactly the rules used on the phone.
 */
object ReconcileEffects {
    object Review {
        const val PROBABLE_DUPLICATE = "PROBABLE_DUPLICATE"
        const val TRANSFER_SUGGESTED = "TRANSFER_SUGGESTED"
        const val UNCATEGORISED = "UNCATEGORISED"
        const val LOW_CONFIDENCE = "LOW_CONFIDENCE"
        const val UNTRUSTED_SENDER = "UNTRUSTED_SENDER"
        const val SUSPECTED_SPAM = "SUSPECTED_SPAM"
    }

    /** The fields reconciliation may change. */
    data class State(
        val eventType: EventType,
        val categoryId: String,
        val reviewReason: String?,
        val linkedId: Long?,
        val linkType: String?,
        val isLinkedDuplicate: Boolean,
        val userEdited: Boolean = false,
        val note: String? = null,
    )

    data class Outcome(
        /** SAME_EVENT: do not create a record; attach the message to the matched one. */
        val attachToOther: Boolean,
        val candidate: State,
        /** New state for the matched record, or null to leave it unchanged. */
        val other: State?,
        /** After inserting the candidate, point the matched record's link at the new id. */
        val linkOtherToNew: Boolean,
    )

    /** Event types a confirmation may give to a generic bank movement. */
    private val specific = setOf(EventType.INVESTMENT, EventType.INSURANCE, EventType.DEBT_REPAYMENT, EventType.LOAN_DISBURSAL)

    fun apply(d: Reconciler.Decision, cand: State, candDirection: Direction, other: State?, policy: Reconciler.Policy = Reconciler.Policy.CURRENT): Outcome {
        val note = "Reconciliation: ${d.explanation}"
        val none = Outcome(false, cand, null, false)
        return when (d.level) {
            Reconciler.Level.NEW -> none
            Reconciler.Level.SAME_EVENT -> Outcome(true, cand, null, false)
            Reconciler.Level.PROBABLE_DUPLICATE -> {
                val single = policy.provisionalSingleCount && d.confidence >= Reconciler.SINGLE_COUNT_CONFIDENCE
                Outcome(false, cand.copy(reviewReason = Review.PROBABLE_DUPLICATE, linkedId = d.otherId, linkType = "PROBABLE_DUPLICATE",
                    isLinkedDuplicate = single,
                    note = note + if (single) "\nCounted once until you confirm whether these are two separate payments." else "\nCounted until you decide."), null, false)
            }
            Reconciler.Level.TRANSFER_PAIR ->
                if (d.confidence >= 85 && other != null) Outcome(false,
                    cand.copy(eventType = EventType.INTERNAL_TRANSFER, categoryId = "transfers.own", linkedId = d.otherId, linkType = "TRANSFER_PAIR", note = note),
                    if (!other.userEdited) other.copy(eventType = EventType.INTERNAL_TRANSFER, categoryId = "transfers.own", reviewReason = null, note = note) else null,
                    !other.userEdited)
                else Outcome(false, cand.copy(reviewReason = Review.TRANSFER_SUGGESTED, linkedId = d.otherId, linkType = "TRANSFER_PAIR", note = note), null, false)
            Reconciler.Level.CARD_SETTLEMENT_PAIR -> if (other == null) none else if (candDirection == Direction.CREDIT) Outcome(false,
                // The card-side confirmation is linked to the bank debit; the bank debit becomes a card bill payment.
                cand.copy(isLinkedDuplicate = true, linkedId = d.otherId, linkType = "CARD_SETTLEMENT_PAIR", note = note),
                if (!other.userEdited) other.copy(eventType = EventType.CARD_SETTLEMENT, categoryId = "transfers.card_settlement", reviewReason = null, note = note) else null,
                false)
            else Outcome(false,
                cand.copy(eventType = EventType.CARD_SETTLEMENT, categoryId = "transfers.card_settlement", linkType = "CARD_SETTLEMENT_PAIR", note = note),
                other.copy(isLinkedDuplicate = true, linkType = "CARD_SETTLEMENT_PAIR", note = note), true)
            Reconciler.Level.REFUND_OF -> if (other == null) none else Outcome(false,
                cand.copy(linkedId = d.otherId, linkType = "REFUND_OF", categoryId = if (other.categoryId != Categories.UNCATEGORISED) other.categoryId else cand.categoryId, note = note),
                null, false)
            Reconciler.Level.CONFIRMATION_OF -> if (other == null) none else Outcome(false,
                // The confirmation is kept for reference but not counted; the bank/card movement takes its meaning.
                cand.copy(isLinkedDuplicate = true, linkedId = d.otherId, linkType = "CONFIRMATION", reviewReason = null, note = note),
                if (!other.userEdited && cand.eventType in specific) other.copy(eventType = cand.eventType, categoryId = cand.categoryId,
                    reviewReason = if (other.reviewReason in setOf(Review.UNCATEGORISED, Review.LOW_CONFIDENCE)) null else other.reviewReason, note = note) else other.copy(note = note),
                false)
            Reconciler.Level.CONFIRMED_BY -> if (other == null) none else Outcome(false,
                if (other.eventType in specific) cand.copy(eventType = other.eventType, categoryId = other.categoryId, linkedId = d.otherId, linkType = "CONFIRMED_BY", note = note)
                else cand.copy(linkedId = d.otherId, linkType = "CONFIRMED_BY", note = note),
                other.copy(isLinkedDuplicate = true, linkType = "CONFIRMATION", reviewReason = null, note = note),
                true)
        }
    }

    /** Review flag for a record that reconciliation did not flag. */
    fun reviewFlag(current: String?, senderTrusted: Boolean, categoryId: String, eventType: EventType, needsReview: Boolean, confidence: Int): String? = current ?: when {
        !senderTrusted -> Review.UNTRUSTED_SENDER
        categoryId == Categories.UNCATEGORISED && eventType == EventType.EXPENSE -> Review.UNCATEGORISED
        needsReview || confidence < 60 -> Review.LOW_CONFIDENCE
        else -> null
    }
}
