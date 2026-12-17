package com.moneylens.core.lab

import com.moneylens.core.AccountType
import com.moneylens.core.Categories
import com.moneylens.core.Classifier
import com.moneylens.core.Direction
import com.moneylens.core.EventType
import com.moneylens.core.Ledger
import com.moneylens.core.Merchants
import com.moneylens.core.ParsedTransaction
import com.moneylens.core.ParserRegistry
import com.moneylens.core.RawSms
import com.moneylens.core.ReconcileEffects
import com.moneylens.core.Reconciler
import kotlin.math.abs

/**
 * Runs SMS through the same pipeline as the app's IngestionEngine, in memory:
 * parse → classify → reconcile ([Reconciler.decide]) → apply ([ReconcileEffects.apply]) → review flag.
 * Used for the ledger validation report and the synthetic-history tests. The decision and effect code is
 * shared with the app; the storage steps (fingerprints, candidate windows, unverifiable-alert holding)
 * mirror IngestionEngine and are cross-checked by an instrumented test on the real engine.
 */
class LedgerSimulator(
    private val policy: Reconciler.Policy = Reconciler.Policy.CURRENT,
    private val ownerNames: List<String> = listOf("Test User"),
    private val familyNames: List<String> = emptyList(),
) {
    data class Record(
        val id: Long,
        val sms: RawSms,
        val parsed: ParsedTransaction,
        var state: ReconcileEffects.State,
        var excluded: Boolean,
        val confidence: Int,
        val merchantKey: String?,
        val truthId: String?,
        val individual: Boolean = false,
    ) {
        fun view() = Reconciler.TxnView(id, parsed.institution, parsed.accountMask, parsed.accountType, parsed.amountMinor, parsed.currency,
            parsed.direction, state.eventType, merchantKey, parsed.reference, parsed.txnTime, parsed.senderId, state.isLinkedDuplicate,
            parsed.balanceMinor, state.linkedId)
        fun entry() = Ledger.Entry(id, state.eventType, parsed.direction, parsed.amountMinor, state.categoryId,
            parsed.institution?.let { "$it|${parsed.accountMask}" } ?: parsed.accountMask, parsed.accountType,
            excluded = excluded, isLinkedDuplicate = state.isLinkedDuplicate, status = parsed.status, currency = parsed.currency)
    }

    enum class Result { CREATED, LINKED, DUPLICATE_MESSAGE, IGNORED, INFO, UNPARSED }

    val records = ArrayList<Record>()
    val outcomes = ArrayList<Pair<RawSms, Result>>()
    private val exactSeen = HashSet<String>()
    private val contentSeen = HashMap<String, MutableList<Long>>()
    private var nextId = 1L
    private val cardMasks = HashSet<String>()
    private val accountMasks = HashSet<String>()
    private val day = 86_400_000L

    private fun classifier() = Classifier(Classifier.Settings(ownerNames = ownerNames, familyNames = familyNames,
        ownedCardMasks = cardMasks.toSet(), ownedAccountMasks = accountMasks.toSet()))

    fun ingest(sms: RawSms, truthId: String? = null): Result {
        val r = ingestInner(sms, truthId)
        outcomes += sms to r
        return r
    }

    private fun ingestInner(sms: RawSms, truthId: String?): Result {
        if (!exactSeen.add(Reconciler.fingerprint(sms.sender, sms.body, sms.receivedAt))) return Result.DUPLICATE_MESSAGE
        val out = ParserRegistry.process(sms)
        val parsed = when (out) {
            is ParserRegistry.Outcome.Ignored -> return Result.IGNORED
            is ParserRegistry.Outcome.Info -> return Result.INFO
            is ParserRegistry.Outcome.Unparsed -> return Result.UNPARSED
            is ParserRegistry.Outcome.Transaction -> out.parsed
        }
        val hash = Reconciler.contentFingerprint(sms.sender, sms.body)
        val times = contentSeen.getOrPut(hash) { ArrayList() }
        if (times.any { abs(it - sms.receivedAt) <= 15 * 60_000 }) return Result.DUPLICATE_MESSAGE
        times += sms.receivedAt

        val c = classifier().classify(parsed)
        // Mirrors the app: every account seen becomes "yours"; card types are cards, everything else accounts.
        parsed.accountMask?.let { m -> if (parsed.accountType in setOf(AccountType.CREDIT_CARD, AccountType.CARD_UNKNOWN)) cardMasks += m else accountMasks += m }
        val merchantKey = parsed.merchantRaw?.let { Merchants.key(it) }
        val id = nextId++
        var state = ReconcileEffects.State(c.eventType, c.categoryId, null, null, null, false)
        val rec = Record(id, sms, parsed, state, false, c.confidence, merchantKey, truthId, c.counterpartyType == com.moneylens.core.CounterpartyType.INDIVIDUAL)

        val candidates = records.filter { it.parsed.amountMinor == parsed.amountMinor && abs(it.parsed.txnTime - parsed.txnTime) <= 3 * day }.toMutableList()
        if (c.eventType == EventType.REFUND && merchantKey != null) {
            candidates += records.filter { it.parsed.direction == Direction.DEBIT && it.merchantKey == merchantKey && it.parsed.txnTime in (parsed.txnTime - 60 * day)..parsed.txnTime }
        }
        val pool = candidates.distinctBy { it.id }
        val decision = Reconciler.decide(rec.view(), pool.map { it.view() }, policy)
        val other = decision.otherId?.let { oid -> pool.firstOrNull { it.id == oid } }
        if (decision.level == Reconciler.Level.SAME_EVENT) return Result.LINKED

        val o = ReconcileEffects.apply(decision, state, parsed.direction, other?.state, policy)
        state = o.candidate
        o.other?.let { if (other != null) other.state = it }
        var excluded = false
        val unverifiable = parsed.institution == null && parsed.accountMask == null && parsed.reference == null
        if (!parsed.senderTrusted || (unverifiable && parsed.direction == Direction.CREDIT)) {
            excluded = true
            state = state.copy(reviewReason = if (!parsed.senderTrusted) ReconcileEffects.Review.UNTRUSTED_SENDER else ReconcileEffects.Review.SUSPECTED_SPAM)
        }
        if (!state.isLinkedDuplicate || state.reviewReason != null)
            state = state.copy(reviewReason = ReconcileEffects.reviewFlag(state.reviewReason, parsed.senderTrusted, state.categoryId, state.eventType, c.needsReview, c.confidence))
        rec.state = state; rec.excluded = excluded
        records += rec
        if (o.linkOtherToNew && other != null) other.state = other.state.copy(linkedId = id)
        return Result.CREATED
    }

    fun summary(): Ledger.Summary = Ledger.summarize(records.map { it.entry() })
    fun summary(from: Long, to: Long): Ledger.Summary = Ledger.summarize(records.filter { it.parsed.txnTime in from until to }.map { it.entry() })

    // ---- review statistics (what the user is asked to look at)
    fun reviewItems() = records.filter { it.state.reviewReason != null }
    fun uncategorised() = records.filter { !it.excluded && !it.state.isLinkedDuplicate && it.state.categoryId == Categories.UNCATEGORISED && it.state.eventType == EventType.EXPENSE }
    fun reviewGroups(): List<com.moneylens.core.BulkReview.Group> = com.moneylens.core.BulkReview.group(reviewItems().map { r ->
        com.moneylens.core.BulkReview.Item(r.id, r.parsed.merchantRaw ?: r.parsed.institution ?: "Unknown", r.merchantKey, r.parsed.upiId, r.parsed.senderId,
            r.state.eventType, r.state.categoryId, r.parsed.direction, r.parsed.amountMinor, r.state.reviewReason ?: "", r.individual)
    })
    fun duplicateFlags() = records.filter { it.state.reviewReason == ReconcileEffects.Review.PROBABLE_DUPLICATE }
}
