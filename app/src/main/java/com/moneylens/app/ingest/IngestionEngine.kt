package com.moneylens.app.ingest

import androidx.room.withTransaction
import com.moneylens.app.data.AccountEntity
import com.moneylens.app.data.AppDatabase
import com.moneylens.app.data.AuditEntity
import com.moneylens.app.data.Prefs
import com.moneylens.app.data.ReviewReason
import com.moneylens.app.data.SourceMessageEntity
import com.moneylens.app.data.SyncLogEntity
import com.moneylens.app.data.TransactionEntity
import com.moneylens.app.data.toView
import com.moneylens.core.AccountType
import com.moneylens.core.Categories
import com.moneylens.core.Classifier
import com.moneylens.core.Direction
import com.moneylens.core.EventType
import com.moneylens.core.MessageKind
import com.moneylens.core.Merchants
import com.moneylens.core.ParsedTransaction
import com.moneylens.core.ParserRegistry
import com.moneylens.core.RawSms
import com.moneylens.core.Reconciler
import com.moneylens.core.Rule
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The single path every message takes:
 * detect -> extract -> duplicate check -> classify -> reconcile -> store (one DB transaction).
 * Serialised with a mutex so simultaneous arrivals cannot race each other into duplicates.
 */
class IngestionEngine(private val db: AppDatabase, private val prefs: Prefs) {

    data class Stats(
        var scanned: Int = 0, var created: Int = 0, var linked: Int = 0, var duplicates: Int = 0,
        var alreadyKnown: Int = 0, var ignored: Int = 0, var info: Int = 0, var failed: Int = 0, var flagged: Int = 0,
    ) {
        fun summary(): String = "Scanned $scanned, new transactions $created, linked to existing $linked, " +
            "duplicates suppressed $duplicates, flagged for review $flagged, not understood $failed, " +
            "non-transaction messages $ignored, already processed $alreadyKnown"
    }

    private val mutex = Mutex()
    private val day = 86_400_000L

    suspend fun classifier(): Classifier {
        val s = prefs.snapshot()
        val k = db.knowledge()
        val rules = k.rules().map { r ->
            Rule(
                id = r.id, name = r.name, priority = r.priority,
                conditions = Rule.decodeConditions(r.conditions),
                actions = Rule.Actions(
                    categoryId = r.categoryId,
                    eventType = r.eventType?.let { runCatching { EventType.valueOf(it) }.getOrNull() },
                    renameMerchant = r.renameMerchant, context = r.context,
                    tags = r.tags.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet(),
                    flagForReview = r.flagForReview,
                ),
                enabled = r.enabled,
            )
        }
        val overrides = k.overrides().associate { o ->
            o.merchantKey to Classifier.MerchantOverride(o.categoryId, o.eventType?.let { runCatching { EventType.valueOf(it) }.getOrNull() }, o.displayName)
        }
        val accts = db.accounts().all()
        val cardTypes = setOf(AccountType.CREDIT_CARD.name, AccountType.CARD_UNKNOWN.name)
        return Classifier(Classifier.Settings(
            ownerNames = s.ownerNames, familyNames = s.familyNames, countFamilyTransfersAsExpense = s.countFamilyAsExpense,
            ownedCardMasks = accts.filter { it.type in cardTypes }.map { it.mask }.toSet(),
            ownedAccountMasks = accts.filter { it.type !in cardTypes }.map { it.mask }.toSet(),
        ), rules, overrides)
    }

    suspend fun ingest(
        messages: List<RawSms>,
        origin: String,
        onNewTransaction: (suspend (TransactionEntity) -> Unit)? = null,
        log: Boolean = true,
    ): Stats = mutex.withLock {
        val stats = Stats()
        val classifier = classifier()
        val keepText = prefs.snapshot().keepSmsText
        for (sms in messages) {
            stats.scanned++
            try {
                val created = processOne(sms, origin, classifier, keepText, stats)
                if (created != null) onNewTransaction?.invoke(created)
            } catch (e: Exception) {
                stats.failed++
                prefs.setLastError("Ingestion error: ${e.javaClass.simpleName}")
            }
        }
        if (stats.created + stats.linked > 0) com.moneylens.app.data.DataEvents.bump()
        if (log && (stats.scanned > 0)) {
            db.logs().sync(SyncLogEntity(at = System.currentTimeMillis(), kind = origin, scanned = stats.scanned, created = stats.created,
                linked = stats.linked, duplicates = stats.duplicates, ignored = stats.ignored, failed = stats.failed, message = null))
        }
        stats
    }

    private suspend fun processOne(sms: RawSms, origin: String, classifier: Classifier, keepText: Boolean, stats: Stats): TransactionEntity? {
        val fp = Reconciler.fingerprint(sms.sender, sms.body, sms.receivedAt)
        if (db.sources().exists(fp)) { stats.alreadyKnown++; return null }
        val now = System.currentTimeMillis()
        val outcome = ParserRegistry.process(sms)
        fun source(kind: MessageKind, status: String, body: String?, hash: String?, sender: String?, txnId: Long? = null, note: String? = null) =
            SourceMessageEntity(fingerprint = fp, contentHash = hash, sender = sender, receivedAt = sms.receivedAt, kind = kind.name,
                body = if (keepText) body?.let { Redactor.redact(it) } else null, status = status,
                parserVersion = ParserRegistry.currentVersion, transactionId = txnId, note = note, origin = origin, createdAt = now)

        when (outcome) {
            is ParserRegistry.Outcome.Ignored -> {
                // Only a hash is kept so re-scans skip it; no sender, no text.
                db.sources().insert(source(outcome.kind, "IGNORED", null, null, null))
                stats.ignored++
                return null
            }
            is ParserRegistry.Outcome.Info -> {
                db.withTransaction {
                    db.sources().insert(source(outcome.kind, "INFO", sms.body, null, sms.sender))
                    val bal = outcome.balanceMinor
                    val mask = outcome.accountMask
                    if (bal != null && mask != null && outcome.kind == MessageKind.BALANCE) {
                        val inst = outcome.institution ?: "Unknown institution"
                        db.accounts().findByMask(inst, mask).firstOrNull()?.let { a ->
                            if ((a.lastBalanceAt ?: 0L) <= sms.receivedAt) db.accounts().update(a.copy(lastBalanceMinor = bal, lastBalanceAt = sms.receivedAt))
                        }
                    }
                }
                stats.info++
                return null
            }
            is ParserRegistry.Outcome.Unparsed -> {
                db.sources().insert(source(outcome.kind, "UNPARSED", sms.body, null, sms.sender, note = outcome.reason))
                stats.failed++
                return null
            }
            is ParserRegistry.Outcome.Transaction -> Unit
        }
        val parsed = (outcome as ParserRegistry.Outcome.Transaction).parsed
        val hash = Reconciler.contentFingerprint(sms.sender, sms.body)

        return db.withTransaction {
            // Same text re-delivered (receiver + inbox scan, or carrier resend) within 15 minutes.
            val twin = db.sources().findContent(hash, sms.receivedAt - 15 * 60_000, sms.receivedAt + 15 * 60_000)
            if (twin != null) {
                db.sources().insert(source(MessageKind.TRANSACTION, "DUPLICATE", sms.body, hash, sms.sender, twin.transactionId, "Identical message already processed"))
                stats.duplicates++
                return@withTransaction null
            }
            val c = classifier.classify(parsed)
            val account = upsertAccount(parsed, now)
            val merchantKey = parsed.merchantRaw?.let { Merchants.key(it) }
            var txn = TransactionEntity(
                accountId = account?.id, institution = parsed.institution, accountMask = parsed.accountMask,
                accountType = (account?.type ?: parsed.accountType.name), amountMinor = parsed.amountMinor, currency = parsed.currency,
                direction = parsed.direction.name, method = parsed.method.name, eventType = c.eventType.name, categoryId = c.categoryId,
                merchantRaw = parsed.merchantRaw, merchantKey = merchantKey, merchantName = c.merchantName ?: fallbackName(parsed),
                counterpartyType = c.counterpartyType.name, upiId = parsed.upiId, reference = parsed.reference,
                txnTime = parsed.txnTime, receivedAt = parsed.receivedAt, balanceMinor = parsed.balanceMinor,
                status = parsed.status.name, confidence = c.confidence,
                explanation = (parsed.trace + c.reasons).joinToString("\n"),
                reviewReason = null, linkedId = null, linkType = null, isLinkedDuplicate = false, excluded = false,
                notes = null, tags = c.tags.joinToString(","), context = c.context, userEdited = false,
                source = if (origin == "DEMO") "DEMO" else "SMS", isDemo = origin == "DEMO", senderId = parsed.senderId,
                parserVersion = parsed.parserVersion, createdAt = now, updatedAt = now,
            )

            val candidates = db.transactions().sameAmount(parsed.amountMinor, parsed.txnTime - 3 * day, parsed.txnTime + 3 * day).toMutableList()
            if (c.eventType == EventType.REFUND && merchantKey != null) {
                candidates += db.transactions().debitsAtMerchant(merchantKey, parsed.txnTime - 60 * day, parsed.txnTime)
            }
            val decision = Reconciler.decide(txn.toView(), candidates.distinctBy { it.id }.map { it.toView() })
            val other = decision.otherId?.let { id -> candidates.firstOrNull { it.id == id } }
            val note = "Reconciliation: ${decision.explanation}"

            when (decision.level) {
                Reconciler.Level.SAME_EVENT -> {
                    // Attach this message to the existing transaction; fill gaps without overwriting user edits.
                    if (other != null) {
                        val enriched = other.copy(
                            merchantRaw = other.merchantRaw ?: parsed.merchantRaw,
                            merchantKey = other.merchantKey ?: merchantKey,
                            merchantName = if (other.userEdited) other.merchantName else (other.merchantName ?: txn.merchantName),
                            upiId = other.upiId ?: parsed.upiId,
                            explanation = other.explanation + "\nAlso reported by ${parsed.senderId}",
                            updatedAt = now,
                        )
                        db.transactions().update(enriched)
                        db.sources().insert(source(MessageKind.TRANSACTION, "LINKED", sms.body, hash, sms.sender, other.id, decision.explanation))
                        audit(other.id, "LINKED_SOURCE", decision.explanation)
                        stats.linked++
                    }
                    return@withTransaction null
                }
                Reconciler.Level.PROBABLE_DUPLICATE -> {
                    txn = txn.copy(reviewReason = ReviewReason.PROBABLE_DUPLICATE, linkedId = decision.otherId, linkType = "PROBABLE_DUPLICATE",
                        explanation = txn.explanation + "\n" + note)
                }
                Reconciler.Level.TRANSFER_PAIR -> {
                    if (decision.confidence >= 85 && other != null) {
                        txn = txn.copy(eventType = EventType.INTERNAL_TRANSFER.name, categoryId = "transfers.own", linkedId = other.id,
                            linkType = "TRANSFER_PAIR", explanation = txn.explanation + "\n" + note)
                        if (!other.userEdited) db.transactions().update(other.copy(eventType = EventType.INTERNAL_TRANSFER.name,
                            categoryId = "transfers.own", reviewReason = null, updatedAt = now, explanation = other.explanation + "\n" + note))
                    } else {
                        txn = txn.copy(reviewReason = ReviewReason.TRANSFER_SUGGESTED, linkedId = decision.otherId, linkType = "TRANSFER_PAIR",
                            explanation = txn.explanation + "\n" + note)
                    }
                }
                Reconciler.Level.CARD_SETTLEMENT_PAIR -> if (other != null) {
                    // Count the settlement once: the card-side confirmation is linked to the bank debit,
                    // and the bank debit is labelled a card bill payment (not spending).
                    if (parsed.direction == Direction.CREDIT) {
                        txn = txn.copy(isLinkedDuplicate = true, linkedId = other.id, linkType = "CARD_SETTLEMENT_PAIR", explanation = txn.explanation + "\n" + note)
                        if (!other.userEdited) db.transactions().update(other.copy(eventType = EventType.CARD_SETTLEMENT.name,
                            categoryId = "transfers.card_settlement", reviewReason = null, updatedAt = now,
                            explanation = other.explanation + "\n" + note))
                    } else {
                        txn = txn.copy(eventType = EventType.CARD_SETTLEMENT.name, categoryId = "transfers.card_settlement",
                            linkType = "CARD_SETTLEMENT_PAIR", explanation = txn.explanation + "\n" + note)
                    }
                }
                Reconciler.Level.REFUND_OF -> if (other != null) {
                    txn = txn.copy(linkedId = other.id, linkType = "REFUND_OF",
                        categoryId = if (other.categoryId != Categories.UNCATEGORISED) other.categoryId else txn.categoryId,
                        explanation = txn.explanation + "\n" + note)
                }
                Reconciler.Level.NEW -> Unit
            }
            // Unverifiable alerts are kept for you to see but NOT counted until you confirm them.
            val unverifiable = parsed.institution == null && parsed.accountMask == null && parsed.reference == null
            if (!parsed.senderTrusted || (unverifiable && parsed.direction == Direction.CREDIT)) {
                txn = txn.copy(excluded = true, reviewReason = if (!parsed.senderTrusted) ReviewReason.UNTRUSTED_SENDER else ReviewReason.SUSPECTED_SPAM,
                    explanation = txn.explanation + "\nNot counted in totals until you confirm it: " +
                        (if (!parsed.senderTrusted) "sent from a phone number, not a bank" else "no bank, account number or reference could be identified"))
            }
            if (txn.reviewReason == null) {
                txn = txn.copy(reviewReason = when {
                    !parsed.senderTrusted -> ReviewReason.UNTRUSTED_SENDER
                    txn.categoryId == Categories.UNCATEGORISED && txn.eventType == EventType.EXPENSE.name -> ReviewReason.UNCATEGORISED
                    c.needsReview || c.confidence < 60 -> ReviewReason.LOW_CONFIDENCE
                    else -> null
                })
            }
            if (txn.reviewReason != null) stats.flagged++
            val id = db.transactions().insert(txn)
            if (decision.level == Reconciler.Level.CARD_SETTLEMENT_PAIR && parsed.direction == Direction.DEBIT && other != null) {
                db.transactions().update(other.copy(isLinkedDuplicate = true, linkedId = id, linkType = "CARD_SETTLEMENT_PAIR", updatedAt = now,
                    explanation = other.explanation + "\n" + note))
            }
            if (decision.level == Reconciler.Level.TRANSFER_PAIR && decision.confidence >= 85 && other != null && !other.userEdited) {
                db.transactions().get(other.id)?.let { db.transactions().update(it.copy(linkedId = id, linkType = "TRANSFER_PAIR")) }
            }
            db.sources().insert(source(MessageKind.TRANSACTION, "PARSED", sms.body, hash, sms.sender, id))
            audit(id, "CREATED", "From ${parsed.senderId} via ${origin.lowercase()}; ${c.eventType.label}, ${Categories.name(txn.categoryId)}, confidence ${c.confidence}%")
            if (account != null && parsed.balanceMinor != null && (account.lastBalanceAt ?: 0L) <= parsed.txnTime) {
                db.accounts().update(account.copy(lastBalanceMinor = parsed.balanceMinor, lastBalanceAt = parsed.txnTime, lastSeen = maxOf(account.lastSeen, parsed.txnTime)))
            } else if (account != null && parsed.availableCreditMinor != null) {
                db.accounts().update(account.copy(availableCreditMinor = parsed.availableCreditMinor, lastSeen = maxOf(account.lastSeen, parsed.txnTime)))
            }
            stats.created++
            txn.copy(id = id)
        }
    }

    private fun fallbackName(p: ParsedTransaction): String? = when {
        p.hints.contains(com.moneylens.core.Hint.ATM) -> "ATM cash withdrawal"
        p.hints.contains(com.moneylens.core.Hint.CARD_PAYMENT_RECEIVED) -> "Card payment received"
        p.institution != null && (p.hints.contains(com.moneylens.core.Hint.EMI) || p.hints.contains(com.moneylens.core.Hint.LOAN) ||
            p.hints.contains(com.moneylens.core.Hint.INSURANCE)) -> p.institution
        else -> null
    }

    /**
     * Accounts are keyed by institution + masked digits + type, so the same last four digits at
     * two banks (or a card and an account at one bank) are never merged.
     */
    private suspend fun upsertAccount(p: ParsedTransaction, now: Long): AccountEntity? {
        val mask = p.accountMask ?: return null
        val inst = p.institution ?: "Unknown institution"
        val dao = db.accounts()
        val existing = dao.findByMask(inst, mask)
        // Prefer an account whose type the user confirmed, then an exact type match.
        val type = p.accountType.name
        existing.firstOrNull { it.userConfirmedType }?.let { return it }
        existing.firstOrNull { it.type == type }?.let { return it }
        // Card of unknown type matches an existing credit/debit card with the same digits.
        if (p.accountType == AccountType.CARD_UNKNOWN) existing.firstOrNull { it.type.contains("CARD") }?.let { return it }
        if (p.accountType == AccountType.CREDIT_CARD) existing.firstOrNull { it.type == AccountType.CARD_UNKNOWN.name }?.let { a ->
            val upgraded = a.copy(type = AccountType.CREDIT_CARD.name); dao.update(upgraded); return upgraded
        }
        val fresh = AccountEntity(institution = inst, mask = mask, type = type, displayName = null, lastBalanceMinor = null,
            lastBalanceAt = null, availableCreditMinor = null, firstSeen = p.txnTime, lastSeen = p.txnTime)
        val id = dao.insert(fresh)
        return if (id > 0) fresh.copy(id = id) else dao.find(inst, mask, type)
    }

    private suspend fun audit(txnId: Long?, action: String, detail: String) =
        db.logs().audit(AuditEntity(transactionId = txnId, action = action, detail = detail, at = System.currentTimeMillis()))
}

/** Removes things that should never sit in storage even inside a financial alert. */
object Redactor {
    private val longDigits = Regex("""\b\d{11,}\b""")           // full account / card numbers if a bank ever sends them
    private val phone = Regex("""(?<!\d)(\+?91[\s-]?)?[6-9]\d{9}(?!\d)""")
    private val otpLike = Regex("""(?i)\b(otp|code)\D{0,12}\d{4,8}\b""")

    fun redact(body: String): String {
        var s = otpLike.replace(body) { m -> m.value.replace(Regex("""\d"""), "•") }
        s = phone.replace(s) { m -> "•".repeat(m.value.length - 4) + m.value.takeLast(4) }
        s = longDigits.replace(s) { m -> if (m.value.length in 12..16 && looksLikeReference(body, m.range.first)) m.value else "•".repeat(m.value.length - 4) + m.value.takeLast(4) }
        return s
    }

    private fun looksLikeReference(body: String, at: Int): Boolean {
        val before = body.substring(maxOf(0, at - 12), at).lowercase()
        return before.contains("ref") || before.contains("upi") || before.contains("utr") || before.contains("rrn") || before.contains("/")
    }
}
