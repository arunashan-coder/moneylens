package com.moneylens.app.data

import com.moneylens.core.AccountType
import com.moneylens.core.Direction
import com.moneylens.core.EventType
import com.moneylens.core.Ledger
import com.moneylens.core.Reconciler
import com.moneylens.core.TxnStatus

fun TransactionEntity.direction(): Direction = Direction.valueOf(direction)
fun TransactionEntity.event(): EventType = runCatching { EventType.valueOf(eventType) }.getOrDefault(EventType.EXPENSE)
fun TransactionEntity.accType(): AccountType = runCatching { AccountType.valueOf(accountType) }.getOrDefault(AccountType.UNKNOWN)
fun TransactionEntity.txnStatus(): TxnStatus = runCatching { TxnStatus.valueOf(status) }.getOrDefault(TxnStatus.CONFIRMED)
fun TransactionEntity.displayName(): String = merchantName ?: merchantRaw ?: when (event()) {
    EventType.CASH_WITHDRAWAL -> "Cash withdrawal"
    EventType.CARD_SETTLEMENT -> "Credit card payment"
    else -> institution ?: "Unknown"
}
fun TransactionEntity.tagSet(): Set<String> = tags.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
fun TransactionEntity.accountKey(): String? = accountMask?.let { "${institution ?: "?"}|$it" }

fun TransactionEntity.toLedger(): Ledger.Entry = Ledger.Entry(
    id = id,
    eventType = event(),
    direction = direction(),
    amountMinor = amountMinor,
    categoryId = categoryId,
    accountKey = accountKey(),
    accountType = accType(),
    excluded = excluded,
    isLinkedDuplicate = isLinkedDuplicate,
    status = txnStatus(),
    currency = currency,
)

fun TransactionEntity.toView(): Reconciler.TxnView = Reconciler.TxnView(
    id = id,
    institution = institution,
    accountMask = accountMask,
    accountType = accType(),
    amountMinor = amountMinor,
    currency = currency,
    direction = direction(),
    eventType = event(),
    merchantKey = merchantKey,
    reference = reference,
    txnTime = txnTime,
    senderId = senderId,
    isLinkedDuplicate = isLinkedDuplicate,
    balanceMinor = balanceMinor,
    linkedId = linkedId,
)

object ReviewReason {
    const val PROBABLE_DUPLICATE = "PROBABLE_DUPLICATE"
    const val TRANSFER_SUGGESTED = "TRANSFER_SUGGESTED"
    const val UNCATEGORISED = "UNCATEGORISED"
    const val LOW_CONFIDENCE = "LOW_CONFIDENCE"
    const val UNTRUSTED_SENDER = "UNTRUSTED_SENDER"
    const val SUSPECTED_SPAM = "SUSPECTED_SPAM"

    fun label(r: String?): String = when (r) {
        PROBABLE_DUPLICATE -> "Possible duplicate"
        TRANSFER_SUGGESTED -> "Possible own-account transfer"
        UNCATEGORISED -> "Needs a category"
        LOW_CONFIDENCE -> "Please confirm"
        UNTRUSTED_SENDER -> "Unverified sender: not counted"
        SUSPECTED_SPAM -> "Possible fake alert: not counted"
        else -> "Review"
    }
}

/** Bumped after every ingestion/edit so every screen re-reads, as a backstop to Room's own change tracking. */
object DataEvents {
    val tick = kotlinx.coroutines.flow.MutableStateFlow(0L)
    fun bump() { tick.value = System.nanoTime() }
}

fun TransactionEntity.toState() = com.moneylens.core.ReconcileEffects.State(
    eventType = runCatching { com.moneylens.core.EventType.valueOf(eventType) }.getOrDefault(com.moneylens.core.EventType.EXPENSE), categoryId = categoryId,
    reviewReason = reviewReason, linkedId = linkedId, linkType = linkType, isLinkedDuplicate = isLinkedDuplicate, userEdited = userEdited,
)

fun TransactionEntity.withState(s: com.moneylens.core.ReconcileEffects.State): TransactionEntity { val note = s.note; return copy(
    eventType = s.eventType.name, categoryId = s.categoryId, reviewReason = s.reviewReason, linkedId = s.linkedId, linkType = s.linkType,
    isLinkedDuplicate = s.isLinkedDuplicate, explanation = if (note != null && !explanation.endsWith(note)) explanation + "\n" + note else explanation,
) }
