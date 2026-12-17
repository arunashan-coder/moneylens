package com.moneylens.app.data

import android.content.Context
import androidx.room.withTransaction
import com.moneylens.app.ingest.IngestionEngine
import com.moneylens.core.Categories
import com.moneylens.core.Category
import com.moneylens.core.DateRange
import com.moneylens.core.Direction
import com.moneylens.core.EventType
import com.moneylens.core.Merchants
import com.moneylens.core.Money
import com.moneylens.core.Rule
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import java.io.OutputStream
import java.time.Instant
import java.time.format.DateTimeFormatter

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class FinanceRepository(
    private val context: Context,
    val db: AppDatabase,
    val prefs: Prefs,
    private val ingestion: IngestionEngine,
) {
    private val t get() = db.transactions()
    private fun now() = System.currentTimeMillis()

    // ---------- Observation ----------
    val settings: Flow<Settings> get() = prefs.settings
    // Each data stream re-queries whenever DataEvents ticks (ingestion, edits, sync, app resume),
    // in addition to Room's own change notifications.
    private fun <T> refreshing(q: () -> Flow<T>): Flow<T> = DataEvents.tick.flatMapLatest { q() }
    fun observeRange(r: DateRange): Flow<List<TransactionEntity>> = refreshing { t.observeRange(r.startMillis(), r.endMillis()) }
    fun observeRecent(n: Int) = refreshing { t.observeRecent(n) }
    fun observeReview() = refreshing { t.observeReview() }
    fun observeTxn(id: Long) = refreshing { t.observe(id) }
    fun observeSources(id: Long) = db.sources().observeForTransaction(id)
    fun observeAudit(id: Long) = db.logs().observeAudit(id)
    fun observeAccounts() = refreshing { db.accounts().observeAll() }
    fun observeAccountTxns(id: Long) = t.observeForAccount(id)
    fun observeCustomCategories() = db.knowledge().observeCategories()
    fun observeStatusCounts() = db.sources().observeStatusCounts()
    fun observeSyncLog() = db.logs().observeSync()
    fun observeUnparsed() = db.sources().observeUnparsed()
    fun observeTxnCount() = t.observeCount()
    fun observeRules() = db.knowledge().observeRules()
    fun observeOverrides() = db.knowledge().observeOverrides()
    suspend fun range(r: DateRange) = t.range(r.startMillis(), r.endMillis())
    suspend fun get(id: Long) = t.get(id)

    fun categories(custom: List<CustomCategoryEntity>): List<Category> =
        Categories.all + custom.map { c -> Category(c.id, c.name, c.parentId, Categories.get(c.parentId)?.groupKind ?: Category.GroupKind.OTHER) }

    fun categoryName(id: String, custom: List<CustomCategoryEntity>): String =
        custom.firstOrNull { it.id == id }?.name ?: Categories.name(id)

    // ---------- Edits (all audited) ----------
    private suspend fun audit(id: Long?, action: String, detail: String) =
        db.logs().audit(AuditEntity(transactionId = id, action = action, detail = detail, at = now()))

    suspend fun countSameMerchant(txn: TransactionEntity): Int =
        txn.merchantKey?.let { t.countByMerchant(it, txn.id) } ?: 0

    /**
     * Changes category and/or nature. Scope: this transaction only, all past ones from the same
     * merchant (not overwriting ones you edited by hand), and/or all future ones (remembered).
     */
    suspend fun recategorise(id: Long, categoryId: String?, eventType: EventType?, applyToPast: Boolean, rememberForFuture: Boolean): Int =
        db.withTransaction {
            val txn = t.get(id) ?: return@withTransaction 0
            var changed = 0
            fun upd(x: TransactionEntity) = x.copy(
                categoryId = categoryId ?: x.categoryId,
                eventType = eventType?.name ?: x.eventType,
                reviewReason = if (x.reviewReason in setOf(ReviewReason.UNCATEGORISED, ReviewReason.LOW_CONFIDENCE)) null else x.reviewReason,
                confidence = 100, userEdited = true, updatedAt = now(),
            )
            t.update(upd(txn)); changed++
            audit(id, "RECATEGORISED", "Category ${Categories.name(txn.categoryId)} → ${Categories.name(categoryId ?: txn.categoryId)}; " +
                "type ${txn.eventType} → ${eventType?.name ?: txn.eventType}")
            val key = txn.merchantKey
            if (applyToPast && key != null) {
                for (o in t.byMerchant(key)) {
                    if (o.id == id || o.userEdited || o.direction != txn.direction) continue
                    t.update(upd(o).copy(userEdited = false)); changed++
                    audit(o.id, "RECATEGORISED_BULK", "Applied from transaction #$id: ${Categories.name(o.categoryId)} → ${Categories.name(categoryId ?: o.categoryId)}")
                }
            }
            if (rememberForFuture && key != null) {
                db.knowledge().upsertOverride(MerchantOverrideEntity(key, txn.merchantName, categoryId ?: txn.categoryId, eventType?.name ?: txn.eventType, now()))
                audit(id, "RULE_LEARNED", "Future transactions from \"${txn.merchantName ?: key}\" will be ${Categories.name(categoryId ?: txn.categoryId)}")
            }
            changed
        }

    // ------------------------------------------------------------------ bulk review (V26)

    /**
     * Applies one decision to a group of transactions in a single step. Every previous value is
     * recorded in the history log under a batch id so [undoBatch] restores them exactly.
     * With [remember], future alerts from the same merchants are categorised the same way.
     */
    suspend fun bulkApply(ids: List<Long>, categoryId: String?, eventType: EventType?, remember: Boolean): Long = db.withTransaction {
        val batch = now()
        val keys = LinkedHashMap<String, String?>()
        for (id in ids) {
            val x = t.get(id) ?: continue
            audit(id, "BULK_PREV", "batch=$batch|cat=${x.categoryId}|ev=${x.eventType}|rr=${x.reviewReason ?: "-"}|ue=${if (x.userEdited) 1 else 0}|conf=${x.confidence}")
            val ev = eventType ?: x.event()
            val cat = categoryId ?: if (eventType != null && eventType != x.event()) Categories.defaultFor(eventType, Direction.valueOf(x.direction)) else x.categoryId
            t.update(x.copy(categoryId = cat, eventType = ev.name,
                reviewReason = if (x.reviewReason in setOf(ReviewReason.UNCATEGORISED, ReviewReason.LOW_CONFIDENCE)) null else x.reviewReason,
                confidence = 100, userEdited = true, updatedAt = now()))
            x.merchantKey?.let { keys[it] = x.merchantName }
        }
        if (remember) for ((key, name) in keys) {
            val prev = db.knowledge().overrides().firstOrNull { it.merchantKey == key }
            audit(null, "BULK_OVERRIDE", "batch=$batch|key=$key|prev=" + (prev?.let { "${it.categoryId ?: ""},${it.eventType ?: ""},${it.displayName ?: ""}" } ?: "none"))
            db.knowledge().upsertOverride(MerchantOverrideEntity(key, prev?.displayName ?: name, categoryId ?: prev?.categoryId, eventType?.name ?: prev?.eventType, now()))
        }
        audit(null, "BULK_APPLIED", "batch=$batch|n=${ids.size}|to=${categoryId?.let { Categories.name(it) } ?: eventType?.label ?: "confirmed"}|remember=$remember")
        DataEvents.bump()
        batch
    }

    /** Marks a group as checked without changing it. Undoable like [bulkApply]. */
    suspend fun bulkConfirm(ids: List<Long>): Long = bulkApply(ids, null, null, false)

    /** Restores every transaction and remembered rule changed by a bulk action. */
    suspend fun undoBatch(batch: Long): Int = db.withTransaction {
        var n = 0
        for (a in db.logs().allAudit().filter { it.detail.startsWith("batch=$batch|") }) {
            val f = a.detail.split('|').mapNotNull { p -> p.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0] to it[1] } }.toMap()
            when (a.action) {
                "BULK_PREV" -> {
                    val id = a.transactionId ?: continue
                    val x = t.get(id) ?: continue
                    t.update(x.copy(categoryId = f["cat"] ?: x.categoryId, eventType = f["ev"] ?: x.eventType,
                        reviewReason = f["rr"]?.takeIf { it != "-" }, userEdited = f["ue"] == "1",
                        confidence = f["conf"]?.toIntOrNull() ?: x.confidence, updatedAt = now()))
                    n++
                }
                "BULK_OVERRIDE" -> {
                    val key = f["key"] ?: continue
                    val prev = f["prev"]
                    if (prev == null || prev == "none") db.knowledge().deleteOverride(key)
                    else { val (c, e, nm) = (prev.split(',', limit = 3) + listOf("", "", "")).take(3)
                        db.knowledge().upsertOverride(MerchantOverrideEntity(key, nm.ifEmpty { null }, c.ifEmpty { null }, e.ifEmpty { null }, now())) }
                }
            }
        }
        audit(null, "BULK_UNDONE", "batch=$batch|restored=$n")
        DataEvents.bump()
        n
    }

    /** What the user has already decided, for bulk-review suggestions. */
    suspend fun reviewKnowledge(): com.moneylens.core.BulkReview.Knowledge {
        val ov = db.knowledge().overrides().associate { o -> o.merchantKey to (o.categoryId to o.eventType?.let { runCatching { EventType.valueOf(it) }.getOrNull() }) }
        val confirmed = t.all().filter { it.userEdited && it.merchantKey != null && it.reviewReason == null }.groupBy { it.merchantKey!! }.mapValues { (_, v) -> v.map { it.categoryId } }
        return com.moneylens.core.BulkReview.Knowledge(ov, confirmed)
    }

    suspend fun renameMerchant(id: Long, name: String, applyToMerchant: Boolean) = db.withTransaction {
        val txn = t.get(id) ?: return@withTransaction
        t.update(txn.copy(merchantName = name, userEdited = true, updatedAt = now()))
        audit(id, "RENAMED", "${txn.merchantName} → $name")
        val key = txn.merchantKey
        if (applyToMerchant && key != null) {
            for (o in t.byMerchant(key)) if (o.id != id) t.update(o.copy(merchantName = name, updatedAt = now()))
            val existing = db.knowledge().overrides().firstOrNull { it.merchantKey == key }
            db.knowledge().upsertOverride(MerchantOverrideEntity(key, name, existing?.categoryId, existing?.eventType, now()))
        }
    }

    suspend fun update(id: Long, action: String, detail: String, change: (TransactionEntity) -> TransactionEntity) = db.withTransaction {
        val txn = t.get(id) ?: return@withTransaction
        t.update(change(txn).copy(updatedAt = now(), userEdited = true))
        audit(id, action, detail)
        DataEvents.bump()
    }

    suspend fun setNotes(id: Long, notes: String) = update(id, "NOTE", "Notes updated") { it.copy(notes = notes.ifBlank { null }) }
    suspend fun setTags(id: Long, tags: String) = update(id, "TAGS", "Tags: $tags") { it.copy(tags = tags) }
    suspend fun setContext(id: Long, ctx: String?) = update(id, "CONTEXT", "Context: ${ctx ?: "none"}") { it.copy(context = ctx) }
    suspend fun setExcluded(id: Long, v: Boolean) = update(id, if (v) "EXCLUDED" else "RESTORED", if (v) "Excluded from reports" else "Included in reports again") { it.copy(excluded = v) }
    suspend fun markReviewed(id: Long) = update(id, "REVIEWED", "Confirmed as correct") {
        val wasHeld = it.reviewReason in setOf(ReviewReason.UNTRUSTED_SENDER, ReviewReason.SUSPECTED_SPAM)
        it.copy(reviewReason = null, confidence = maxOf(it.confidence, 90), excluded = if (wasHeld) false else it.excluded)
    }

    /**
     * Deletes a transaction (e.g. a fake alert). Its source message keeps its fingerprint marked
     * DELETED so a later inbox scan does not add it back. Anything linked to it is unlinked.
     */
    suspend fun deleteTransaction(id: Long) = db.withTransaction {
        val txn = t.get(id) ?: return@withTransaction
        db.sources().markDeleted(id)
        t.detachLinksTo(id)
        t.delete(id)
        audit(null, "DELETED", "Deleted #$id: ${txn.displayName()} ${Money.format(txn.amountMinor, txn.currency)} on ${time(txn.txnTime)}")
        DataEvents.bump()
    }

    data class RecheckReport(val heldAsSpam: Int, val cardSettlements: Int, val ownTransfers: Int, val confirmations: Int = 0, val singleCounted: Int = 0) {
        fun text() = "Re-check complete: $heldAsSpam possible fake alert(s) taken out of totals, $cardSettlements card bill payment(s) and $ownTransfers own-account transfer(s) corrected."
    }

    /**
     * Re-applies the latest rules to transactions you have not edited yourself: removes fake alerts
     * from totals, recognises payments to your own cards/accounts, and pairs card bill payments.
     */
    suspend fun recheckAll(): RecheckReport {
        val classifier = ingestion.classifier()
        var spam = 0; var cards = 0; var transfers = 0; var confirmations = 0; var singleCounted = 0
        val now = now()
        for (x in t.all()) {
            if (x.userEdited || x.source != "SMS" || x.isLinkedDuplicate) continue
            val src = db.sources().primaryFor(x.id) ?: continue
            val body = src.body ?: continue
            val kind = com.moneylens.core.MessageClassifier.classify(body)
            if (kind != com.moneylens.core.MessageKind.TRANSACTION) {
                if (!x.excluded) {
                    t.update(x.copy(excluded = true, reviewReason = ReviewReason.SUSPECTED_SPAM, updatedAt = now,
                        explanation = x.explanation + "\nRe-check: looks like a promotional or fake alert (${kind.name.lowercase()}); not counted until you confirm"))
                    audit(x.id, "HELD_AS_SPAM", "Taken out of totals by re-check")
                    spam++
                }
                continue
            }
            val out = com.moneylens.core.ParserRegistry.process(com.moneylens.core.RawSms(src.sender ?: "", body, src.receivedAt))
            val parsed = (out as? com.moneylens.core.ParserRegistry.Outcome.Transaction)?.parsed ?: continue
            val unverifiable = parsed.institution == null && parsed.accountMask == null && parsed.reference == null
            if ((!parsed.senderTrusted || (unverifiable && parsed.direction == Direction.CREDIT)) && !x.excluded) {
                t.update(x.copy(excluded = true, reviewReason = if (!parsed.senderTrusted) ReviewReason.UNTRUSTED_SENDER else ReviewReason.SUSPECTED_SPAM,
                    updatedAt = now, explanation = x.explanation + "\nRe-check: sender or account could not be verified; not counted until you confirm"))
                spam++
                continue
            }
            val c = classifier.classify(parsed)
            if (c.eventType != x.event() && c.eventType in setOf(EventType.CARD_SETTLEMENT, EventType.INTERNAL_TRANSFER)) {
                t.update(x.copy(eventType = c.eventType.name, categoryId = Categories.defaultFor(c.eventType, parsed.direction), reviewReason = null,
                    updatedAt = now, explanation = x.explanation + "\nRe-check: " + c.reasons.firstOrNull { it.contains("own") }.orEmpty()))
                audit(x.id, "RECHECKED", "Now ${c.eventType.label}")
                if (c.eventType == EventType.CARD_SETTLEMENT) cards++ else transfers++
            }
        }
        // Pair card "payment received" credits with the bank debits that paid them.
        val all = t.all()
        val cardTypes = setOf("CREDIT_CARD", "CARD_UNKNOWN")
        val used = HashSet<Long>()
        for (r in all.filter { it.event() == EventType.CARD_SETTLEMENT && it.direction == "CREDIT" && it.accountType in cardTypes }) {
            val debit = all.filter { d ->
                d.id !in used && d.direction == "DEBIT" && d.accountType !in cardTypes && d.amountMinor == r.amountMinor &&
                    !d.userEdited && !d.isLinkedDuplicate && kotlin.math.abs(d.txnTime - r.txnTime) <= 2 * 86_400_000L &&
                    d.event() !in setOf(EventType.INTERNAL_TRANSFER, EventType.INVESTMENT, EventType.CASH_WITHDRAWAL)
            }.minByOrNull { kotlin.math.abs(it.txnTime - r.txnTime) } ?: continue
            used += debit.id
            if (debit.event() != EventType.CARD_SETTLEMENT) {
                t.update(debit.copy(eventType = EventType.CARD_SETTLEMENT.name, categoryId = "transfers.card_settlement", reviewReason = null,
                    linkedId = r.id, linkType = "CARD_SETTLEMENT_PAIR", updatedAt = now,
                    explanation = debit.explanation + "\nRe-check: your card issuer confirmed a payment of this amount, so this is a card bill payment, not spending"))
                audit(debit.id, "RECHECKED", "Card bill payment (paired with card credit #${r.id})")
                cards++
            }
            if (!r.isLinkedDuplicate) t.update(r.copy(isLinkedDuplicate = true, linkedId = debit.id, linkType = "CARD_SETTLEMENT_PAIR", updatedAt = now))
        }
        // V26: link fund-house, broker, insurer and lender confirmations to the bank/card movement they confirm,
        // so the same money is counted once (this repairs data recorded by earlier versions).
        val fresh = t.all()
        val usedConf = HashSet<Long>()
        for (x in fresh.filter { !it.isLinkedDuplicate && !it.userEdited && it.linkType == null && com.moneylens.core.Institutions.isConfirmationSource(it.institution) }) {
            val m = fresh.filter { o ->
                o.id != x.id && o.id !in usedConf && !o.isLinkedDuplicate && !com.moneylens.core.Institutions.isConfirmationSource(o.institution) &&
                    o.amountMinor == x.amountMinor && o.direction == x.direction && o.currency == x.currency &&
                    kotlin.math.abs(o.txnTime - x.txnTime) <= 3 * 86_400_000L && (o.accountMask != null || o.institution != null) &&
                    o.event() !in setOf(EventType.INTERNAL_TRANSFER, EventType.CARD_SETTLEMENT, EventType.CASH_WITHDRAWAL)
            }.minByOrNull { kotlin.math.abs(it.txnTime - x.txnTime) } ?: continue
            usedConf += m.id
            val d = com.moneylens.core.Reconciler.Decision(com.moneylens.core.Reconciler.Level.CONFIRMATION_OF, m.id,
                "${x.institution} confirmed a payment your bank or card already reported: counted once", 85)
            val out = com.moneylens.core.ReconcileEffects.apply(d, x.toState(), Direction.valueOf(x.direction), m.toState())
            t.update(x.withState(out.candidate).copy(updatedAt = now))
            out.other?.let { t.update(m.withState(it).copy(updatedAt = now)) }
            audit(x.id, "RECHECKED", "Linked as a confirmation of #${m.id}; counted once")
            confirmations++
        }
        // V34: re-evaluate every undecided probable duplicate under the duplicate tiers. Only high-confidence ones
        // (balance unchanged, or a payment-app report paired with one bank alert) stay excluded until you decide;
        // weaker ones excluded by 0.11.33 are counted again and stay flagged. Your own decisions are never changed.
        val again = t.all()
        for (x in again.filter { it.reviewReason == ReviewReason.PROBABLE_DUPLICATE && !it.userEdited }.sortedBy { it.txnTime }) {
            val pool = t.all().filter { it.id != x.id && it.amountMinor == x.amountMinor && kotlin.math.abs(it.txnTime - x.txnTime) <= 3 * 86_400_000L }
            val d = com.moneylens.core.Reconciler.decide(x.toView().copy(isLinkedDuplicate = false), pool.map { it.toView() })
            val exclude = d.level == com.moneylens.core.Reconciler.Level.PROBABLE_DUPLICATE && d.confidence >= com.moneylens.core.Reconciler.SINGLE_COUNT_CONFIDENCE
            val stillPossible = d.level == com.moneylens.core.Reconciler.Level.PROBABLE_DUPLICATE
            if (exclude != x.isLinkedDuplicate || !stillPossible) {
                t.update(x.copy(isLinkedDuplicate = exclude, linkedId = d.otherId ?: x.linkedId, updatedAt = now,
                    reviewReason = if (stillPossible) x.reviewReason else null,
                    explanation = x.explanation + "\nRe-check: " + d.explanation +
                        (if (exclude) " Counted once until you confirm." else if (stillPossible) " Counted until you confirm." else "")))
                audit(x.id, "RECHECKED", if (exclude) "Probable duplicate counted once (reversible)" else if (stillPossible) "Possible duplicate counted again (weak evidence)" else "Not a duplicate: ${d.explanation}")
                if (exclude) singleCounted++
            }
        }
        DataEvents.bump()
        return RecheckReport(spam, cards, transfers, confirmations, singleCounted)
    }

    /** Duplicate review: merge (hide from totals, keep the record) or confirm both are real. Reversible. */
    suspend fun resolveDuplicate(id: Long, isDuplicate: Boolean) = db.withTransaction {
        val txn = t.get(id) ?: return@withTransaction
        if (isDuplicate) {
            t.update(txn.copy(isLinkedDuplicate = true, reviewReason = null, linkType = "SAME_EVENT", updatedAt = now(), userEdited = true))
            audit(id, "MERGED", "Marked as a duplicate of #${txn.linkedId}; hidden from totals (restorable)")
            txn.linkedId?.let { audit(it, "MERGED_IN", "Transaction #$id merged into this one") }
        } else {
            t.update(txn.copy(reviewReason = null, linkType = "CONFIRMED_DISTINCT", isLinkedDuplicate = false, updatedAt = now(), userEdited = true))
            audit(id, "KEPT_SEPARATE", "Confirmed as a separate transaction from #${txn.linkedId}")
        }
    }

    suspend fun unmerge(id: Long) = update(id, "UNMERGED", "Restored as a separate transaction") {
        it.copy(isLinkedDuplicate = false, linkType = null)
    }

    suspend fun resolveTransfer(id: Long, accept: Boolean) = db.withTransaction {
        val txn = t.get(id) ?: return@withTransaction
        if (accept) {
            t.update(txn.copy(eventType = EventType.INTERNAL_TRANSFER.name, categoryId = "transfers.own", reviewReason = null, userEdited = true, updatedAt = now()))
            txn.linkedId?.let { oid -> t.get(oid)?.let { o ->
                t.update(o.copy(eventType = EventType.INTERNAL_TRANSFER.name, categoryId = "transfers.own", linkedId = id, linkType = "TRANSFER_PAIR", reviewReason = null, updatedAt = now()))
                audit(oid, "TRANSFER_CONFIRMED", "Paired with #$id as own-account transfer")
            } }
            audit(id, "TRANSFER_CONFIRMED", "Confirmed own-account transfer")
        } else {
            t.update(txn.copy(reviewReason = null, linkedId = null, linkType = null, userEdited = true, updatedAt = now()))
            audit(id, "TRANSFER_REJECTED", "Not an own-account transfer")
        }
    }

    suspend fun markAsInternalTransfer(id: Long) = update(id, "MARKED_TRANSFER", "Marked as own-account transfer") {
        it.copy(eventType = EventType.INTERNAL_TRANSFER.name, categoryId = "transfers.own", reviewReason = null)
    }

    suspend fun addManual(amountMinor: Long, direction: Direction, merchant: String, categoryId: String, eventType: EventType, time: Long, notes: String?): Long {
        val n = now()
        val id = t.insert(TransactionEntity(
            accountId = null, institution = null, accountMask = null, accountType = "CASH", amountMinor = amountMinor, currency = "INR",
            direction = direction.name, method = "CASH", eventType = eventType.name, categoryId = categoryId, merchantRaw = merchant,
            merchantKey = Merchants.key(merchant), merchantName = merchant, counterpartyType = "UNKNOWN", upiId = null, reference = null,
            txnTime = time, receivedAt = n, balanceMinor = null, status = "CONFIRMED", confidence = 100, explanation = "Entered manually",
            reviewReason = null, linkedId = null, linkType = null, isLinkedDuplicate = false, excluded = false, notes = notes, tags = "",
            context = null, userEdited = true, source = "MANUAL", isDemo = false, senderId = null, parserVersion = 0, createdAt = n, updatedAt = n,
        ))
        audit(id, "CREATED", "Entered manually")
        return id
    }

    // ---------- Statement reconciliation: everything happens on the phone; statement rows are not stored ----------
    data class StatementPreview(
        val label: String,
        val accountId: Long?,
        val creditCard: Boolean,
        val parsed: com.moneylens.core.statement.ParsedStatement,
        val balance: com.moneylens.core.statement.StatementParser.BalanceCheck,
        val repeatedRows: Int,
        val result: com.moneylens.core.statement.StatementMatcher.Result,
        val completeness: com.moneylens.core.statement.StatementCompleteness.Report,
        val facts: com.moneylens.core.statement.StatementCompleteness.Facts,
        val sheet: String,
        val otherSheets: List<String>,
        val fileHash: String,
        /** Set when this exact file is already applied (and not undone): applying again is refused. */
        val alreadyImported: StatementImportEntity?,
        /** Earlier, still-applied imports for this account whose dates overlap this statement. */
        val overlapping: List<StatementImportEntity>,
    ) {
        /** Verification and additions need a specific account; "all accounts" is for discovery only. */
        val canApply get() = accountId != null && alreadyImported == null
    }

    /** Reads and matches a statement without changing anything. */
    suspend fun previewStatement(bytes: ByteArray, fileName: String, accountId: Long?): StatementPreview {
        val sheets = com.moneylens.core.statement.StatementReader.readSheets(bytes, fileName)
        val chosen = com.moneylens.core.statement.StatementParser.choose(sheets)
            ?: throw com.moneylens.core.statement.StatementReader.Unsupported("Couldn't find the Date and Amount columns in any sheet. Check that the file is a transaction statement.")
        val parsed = chosen.parsed
        val account = accountId?.let { id -> db.accounts().all().firstOrNull { it.id == id } }
        val card = account?.type == "CREDIT_CARD" || account?.type == "CARD_UNKNOWN"
        val zone = java.time.ZoneId.systemDefault()
        val from = parsed.from!!.minusDays(4).atStartOfDay(zone).toInstant().toEpochMilli()
        val to = parsed.to!!.plusDays(5).atStartOfDay(zone).toInstant().toEpochMilli()
        val txns = db.statements().txnsBetween(accountId, from, to).map {
            com.moneylens.core.statement.StatementMatcher.Txn(it.id.toString(),
                java.time.Instant.ofEpochMilli(it.txnTime).atZone(zone).toLocalDate(), it.amountMinor,
                it.direction == "DEBIT", it.reference, it.merchantName ?: it.merchantRaw ?: "",
                !it.excluded && !it.isLinkedDuplicate && it.status != "FAILED", it.currency)
        }
        val balance = com.moneylens.core.statement.StatementParser.checkBalances(parsed, card)
        val facts = com.moneylens.core.statement.StatementCompleteness.facts(chosen.rows, parsed)
        val hash = java.security.MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        val overlapping = if (accountId == null) emptyList() else db.statements().all().filter {
            it.undoneAt == null && it.accountId == accountId && it.fileHash != hash &&
                it.fromDay <= parsed.to!!.toEpochDay() && it.toDay >= parsed.from!!.toEpochDay()
        }
        return StatementPreview(fileName, accountId, card, parsed, balance,
            com.moneylens.core.statement.StatementParser.repeatedRows(parsed).size,
            com.moneylens.core.statement.StatementMatcher.match(parsed.lines, txns, accountSpecific = accountId != null),
            com.moneylens.core.statement.StatementCompleteness.evaluate(parsed, balance, facts, account?.mask, card), facts,
            chosen.sheet, chosen.otherSheets, hash, db.statements().activeByHash(hash), overlapping)
    }

    /**
     * Applies a previewed statement in one database transaction: records evidence links for confirmed matches
     * (and suggested ones only if the user ticked them), and adds the chosen missing lines flagged for review.
     * Either everything is applied or nothing is. Returns the import id; [undoStatement] reverses it.
     */
    suspend fun commitStatement(p: StatementPreview, includeUncertain: Boolean, addLines: Set<Int>, failForTest: Boolean = false): Long = db.withTransaction {
        require(p.accountId != null) { "Choose the account this statement belongs to before applying it." }
        require(db.statements().activeByHash(p.fileHash) == null) { "This file has already been applied." }
        val n = now()
        val zone = java.time.ZoneId.systemDefault()
        val account = db.accounts().all().firstOrNull { it.id == p.accountId }
        val verify = (p.result.confident + if (includeUncertain) p.result.uncertain.filter { it.txn.currency == "INR" } else emptyList())
        val toAdd = p.result.missingFromSms.filter { it.index in addLines }
        val importId = db.statements().insert(StatementImportEntity(accountId = p.accountId, label = p.label, importedAt = n,
            fromDay = p.parsed.from!!.toEpochDay(), toDay = p.parsed.to!!.toEpochDay(), lines = p.parsed.lines.size,
            matched = verify.size, added = toAdd.size, debitsMinor = p.parsed.debitsMinor, creditsMinor = p.parsed.creditsMinor,
            balanceOk = if (p.balance.checked == 0) null else p.balance.ok, fileHash = p.fileHash, sheetName = p.sheet,
            completeness = p.completeness.verdict.name, openingMinor = p.facts.opening, closingMinor = p.facts.closing))
        val ids = verify.map { it.txn.id.toLong() }
        db.statements().markVerified(ids, n, importId)
        val links = ArrayList<StatementLinkEntity>()
        ids.forEach { links += StatementLinkEntity(importId = importId, transactionId = it, kind = "VERIFIED", at = n) }
        for ((k, l) in toAdd.withIndex()) {
            if (failForTest && k == toAdd.size - 1) throw IllegalStateException("Simulated failure while applying a statement")
            val type = com.moneylens.core.statement.StatementGuess.type(l)
            val id = t.insert(TransactionEntity(
                accountId = p.accountId, institution = account?.institution, accountMask = account?.mask, accountType = account?.type ?: "UNKNOWN",
                amountMinor = l.amountMinor, currency = "INR", direction = if (l.debit) "DEBIT" else "CREDIT", method = "STATEMENT",
                eventType = type.name, categoryId = com.moneylens.core.Categories.UNCATEGORISED, merchantRaw = l.description,
                merchantKey = Merchants.key(l.description), merchantName = l.description.take(60), counterpartyType = "UNKNOWN", upiId = null,
                reference = l.reference, txnTime = l.date.atTime(12, 0).atZone(zone).toInstant().toEpochMilli(), receivedAt = n,
                balanceMinor = l.balanceMinor, status = "CONFIRMED", confidence = 70,
                explanation = "Added from statement \"${p.label}\" (no matching SMS was found). Type guessed from the narration: ${type.label}.",
                reviewReason = "STATEMENT_ADDED", linkedId = null, linkType = null, isLinkedDuplicate = false, excluded = false, notes = null,
                tags = "", context = null, userEdited = false, source = "STATEMENT", isDemo = false, senderId = null, parserVersion = 0,
                createdAt = n, updatedAt = n, statementVerifiedAt = n, statementImportId = importId,
            ))
            links += StatementLinkEntity(importId = importId, transactionId = id, kind = "ADDED", at = n)
            audit(id, "CREATED", "From statement import $importId")
        }
        db.statements().insertLinks(links)
        audit(null, "STATEMENT_IMPORT", "import=$importId lines=${p.parsed.lines.size} verified=${verify.size} added=${toAdd.size} completeness=${p.completeness.verdict}")
        DataEvents.bump()
        importId
    }

    data class UndoReport(val unverified: Int, val removed: Int, val keptEdited: Int, val keptOtherEvidence: Int)

    /**
     * Reverses one import. Touches only what this import did: its own evidence links, and transactions it created.
     * A transaction this import created is kept if another statement also confirms it (provenance moves to that
     * statement) or if you edited it (it is kept as your record). SMS-derived and manual records are never deleted.
     */
    suspend fun undoStatement(importId: Long): UndoReport = db.withTransaction {
        val imp = db.statements().get(importId) ?: return@withTransaction UndoReport(0, 0, 0, 0)
        if (imp.undoneAt != null) return@withTransaction UndoReport(0, 0, 0, 0)
        var unverified = 0; var removed = 0; var keptEdited = 0; var keptOther = 0
        val mine = db.statements().linksOf(importId)
        db.statements().deleteLinks(importId)
        for (l in mine) {
            val txn = db.statements().txn(l.transactionId) ?: continue
            val remaining = db.statements().linksFor(txn.id).sortedBy { it.at }
            when {
                remaining.isNotEmpty() -> {
                    // Another statement still confirms it: keep it, with that statement as its evidence.
                    val first = remaining.first()
                    db.statements().setEvidence(txn.id, first.at, first.importId)
                    if (l.kind == "ADDED") keptOther++
                }
                txn.source == "STATEMENT" && !txn.userEdited -> {
                    db.statements().unlinkFrom(txn.id); db.statements().deleteTxn(txn.id); removed++
                    audit(null, "STATEMENT_UNDONE", "Removed #${txn.id}: it came only from statements that are now undone")
                }
                txn.source == "STATEMENT" -> {
                    db.statements().setEvidence(txn.id, null, null); keptEdited++
                    audit(txn.id, "STATEMENT_UNDONE", "Kept: you edited this record, which came from a statement now undone")
                }
                else -> { db.statements().setEvidence(txn.id, null, null); unverified++ }
            }
        }
        db.statements().update(imp.copy(undoneAt = now()))
        audit(null, "STATEMENT_UNDONE", "import=$importId unverified=$unverified removed=$removed keptEdited=$keptEdited keptOtherEvidence=$keptOther")
        DataEvents.bump()
        UndoReport(unverified, removed, keptEdited, keptOther)
    }

    fun statementImports() = db.statements().observe()

    suspend fun renameAccount(a: AccountEntity, name: String) = db.accounts().update(a.copy(displayName = name.ifBlank { null }))
    suspend fun setAccountType(a: AccountEntity, type: String) = db.accounts().update(a.copy(type = type, userConfirmedType = true))

    suspend fun addCustomCategory(parentId: String, name: String): String {
        val id = "$parentId.custom_" + name.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')
        db.knowledge().insertCategory(CustomCategoryEntity(id, name.trim(), parentId))
        return id
    }

    suspend fun addMerchantRule(name: String, merchantContains: String, categoryId: String, eventType: EventType?) {
        db.knowledge().insertRule(RuleEntity(name = name, priority = 100,
            conditions = Rule.encodeConditions(listOf(Rule.Condition(Rule.Field.MERCHANT, Rule.Op.CONTAINS, merchantContains))),
            categoryId = categoryId, eventType = eventType?.name, renameMerchant = null, context = null, tags = "",
            flagForReview = false, enabled = true, createdAt = now()))
    }

    suspend fun deleteRule(id: Long) = db.knowledge().deleteRule(id)
    suspend fun deleteOverride(key: String) = db.knowledge().deleteOverride(key)

    // ---------- Demo data: clearly labelled, isolated, removable ----------
    suspend fun loadDemo() {
        ingestion.ingest(DemoData.messages(), "DEMO")
    }

    suspend fun removeDemo() = db.withTransaction {
        db.transactions().deleteDemo(); db.sources().deleteDemo(); db.accounts().deleteDemo()
    }

    suspend fun deleteEverything() {
        db.withTransaction {
            db.transactions().deleteAll(); db.sources().deleteAll(); db.accounts().deleteAll()
            db.knowledge().deleteAllOverrides(); db.knowledge().deleteAllRules()
            db.logs().deleteAllAudit(); db.logs().deleteAllSync(); db.statements().deleteAll(); db.statements().deleteAllLinks()
        }
        prefs.clearAll()
    }

    suspend fun forgetSmsText() = db.sources().clearBodies()

    // ---------- Export ----------
    private val iso = DateTimeFormatter.ISO_OFFSET_DATE_TIME

    private fun time(ms: Long) = Instant.ofEpochMilli(ms).atZone(com.moneylens.core.DateParsing.IST).format(iso)

    private fun csv(s: String?): String = com.moneylens.core.security.ExportSafety.csvField(s)

    /**
     * What a plaintext export may contain. Defaults are the minimum: no SMS text, no references,
     * UPI IDs or account digits, no inbox audit.
     */
    data class ExportOptions(
        val range: DateRange? = null,
        val includeSmsText: Boolean = false,
        val includeIdentifiers: Boolean = false,
        val includeInboxAudit: Boolean = false,
    )

    private suspend fun exportRows(o: ExportOptions): List<TransactionEntity> =
        t.all().filter { o.range == null || o.range.contains(it.txnTime) }.sortedBy { it.txnTime }.map {
            if (o.includeIdentifiers) it
            else it.copy(reference = null, upiId = null, accountMask = null, senderId = null,
                merchantRaw = if (o.includeSmsText) it.merchantRaw else null, explanation = "")
        }

    suspend fun exportCsv(out: OutputStream, o: ExportOptions = ExportOptions()): Int {
        val rows = exportRows(o)
        val custom = db.knowledge().categories()
        out.bufferedWriter().use { w ->
            w.write("id,date,amount,currency,direction,type,category,merchant,institution,account,method,reference,status,excluded,duplicate,notes,tags,context,source,confidence\n")
            for (r in rows) {
                w.write(listOf(
                    r.id.toString(), time(r.txnTime), Money.format(r.amountMinor, r.currency, true).replace("₹", "").replace(",", ""),
                    r.currency, r.direction, r.event().label, categoryName(r.categoryId, custom), r.displayName(), r.institution,
                    r.accountMask?.let { "XX$it" }, r.method, r.reference, r.status, r.excluded.toString(), r.isLinkedDuplicate.toString(),
                    r.notes, r.tags, r.context, r.source, r.confidence.toString(),
                ).joinToString(",") { csv(it) })
                w.write("\n")
            }
        }
        return rows.size
    }

    /**
     * Excel workbook: Transactions, Bank SMS (what MoneyLens stored and how it read each one),
     * Accounts, and optionally an Inbox audit of every message from business senders with the
     * verdict MoneyLens gives it today. Personal messages (from phone numbers) are never exported;
     * OTP texts are hidden.
     */
    suspend fun exportXlsx(out: OutputStream, inbox: com.moneylens.app.ingest.SmsInbox?, o: ExportOptions = ExportOptions(), progress: (String) -> Unit = {}): Int {
        val rows = exportRows(o)
        val custom = db.knowledge().categories()
        val accounts = db.accounts().all().associateBy { it.id }
        val byId = rows.associateBy { it.id }
        val date = DateTimeFormatter.ofPattern("yyyy-MM-dd")
        val clock = DateTimeFormatter.ofPattern("HH:mm")
        fun d(ms: Long) = Instant.ofEpochMilli(ms).atZone(com.moneylens.core.DateParsing.IST).format(date)
        fun c(ms: Long) = Instant.ofEpochMilli(ms).atZone(com.moneylens.core.DateParsing.IST).format(clock)
        XlsxWriter(out).use { x ->
            progress("Writing transactions")
            x.startSheet("Transactions", listOf("ID", "Date", "Time", "Amount", "Currency", "Direction", "Nature", "Category", "Category group",
                "Merchant", "As written in SMS", "Institution", "Account", "Account name", "Account type", "Method", "Reference", "UPI ID",
                "Counted in totals", "Review flag", "Linked to", "Link type", "Notes", "Tags", "Context", "Confidence %", "Source", "Explanation"),
                listOf(7, 11, 7, 12, 8, 9, 22, 24, 22, 26, 30, 18, 9, 18, 14, 10, 16, 22, 9, 22, 9, 18, 20, 14, 12, 9, 8, 60))
            for (r in rows) {
                val counted = !r.excluded && !r.isLinkedDuplicate && r.status != "FAILED"
                x.row(x.text(r.id, d(r.txnTime), c(r.txnTime), XlsxWriter.amount(r.amountMinor), r.currency,
                    if (r.direction == "DEBIT") "Out" else "In", r.event().label, categoryName(r.categoryId, custom),
                    Categories.name(Categories.parentOf(r.categoryId)), r.displayName(), r.merchantRaw, r.institution,
                    r.accountMask?.let { "XX$it" }, r.accountId?.let { accounts[it]?.displayName }, r.accountType, r.method, r.reference, r.upiId,
                    if (counted) "Yes" else "No", r.reviewReason?.let { ReviewReason.label(it) }, r.linkedId, r.linkType,
                    r.notes, r.tags, r.context, r.confidence, r.source, r.explanation.replace("\n", " | ")))
            }
            if (o.includeSmsText) {
            progress("Writing bank messages")
            x.startSheet("Bank SMS", listOf("Received date", "Time", "Sender", "RupeeThread verdict", "Message type", "Transaction ID",
                "Amount", "Direction", "Nature", "Merchant", "Message text", "Note"),
                listOf(11, 7, 12, 14, 14, 9, 12, 9, 22, 24, 90, 40))
            for (m in db.sources().allStored()) {
                val tx = m.transactionId?.let { byId[it] }
                x.row(x.text(d(m.receivedAt), c(m.receivedAt), m.sender, verdict(m.status), m.kind.lowercase(), m.transactionId,
                    tx?.let { XlsxWriter.amount(it.amountMinor) }, tx?.let { if (it.direction == "DEBIT") "Out" else "In" },
                    tx?.event()?.label, tx?.displayName(), m.body ?: "(text not kept: retention setting)", m.note))
            }
            }
            x.startSheet("Accounts", listOf("Institution", "Account", "Type", "Name", "Last reported balance", "Balance date", "First seen", "Last seen"),
                listOf(22, 10, 18, 20, 16, 12, 12, 12))
            for (a in accounts.values.sortedBy { it.institution }) {
                x.row(x.text(a.institution, if (o.includeIdentifiers) "XX${a.mask}" else "(hidden)", a.type, a.displayName, a.lastBalanceMinor?.let { XlsxWriter.amount(it) },
                    a.lastBalanceAt?.let { d(it) }, d(a.firstSeen), d(a.lastSeen)))
            }
            if (inbox != null && o.includeSmsText && o.includeInboxAudit && inbox.hasReadPermission()) {
                progress("Reading SMS inbox")
                x.startSheet("Inbox audit", listOf("Received date", "Time", "Sender", "What RupeeThread sees", "In RupeeThread?", "Amount", "Direction",
                    "Merchant / counterparty", "Account", "Reference", "Message text"),
                    listOf(11, 7, 12, 22, 12, 12, 9, 26, 9, 16, 90))
                var n = 0
                inbox.read(0L, 500) { batch ->
                    for (sms in batch) {
                        val s0 = sms.sender.replace(" ", "")
                        if (Regex("""^\+?\d{8,14}$""").matches(s0)) continue // personal: never exported
                        val o = com.moneylens.core.ParserRegistry.process(sms)
                        val (what, p) = when (o) {
                            is com.moneylens.core.ParserRegistry.Outcome.Transaction -> "Transaction" to o.parsed
                            is com.moneylens.core.ParserRegistry.Outcome.Ignored -> (when (o.kind) {
                                com.moneylens.core.MessageKind.OTP -> "OTP (skipped)"
                                com.moneylens.core.MessageKind.PROMOTIONAL -> "Promotional / possible fake (skipped)"
                                com.moneylens.core.MessageKind.REQUEST -> "Payment request (skipped)"
                                else -> "Not financial (skipped)"
                            }) to null
                            is com.moneylens.core.ParserRegistry.Outcome.Info -> "Info: ${o.kind.name.lowercase()}" to null
                            is com.moneylens.core.ParserRegistry.Outcome.Unparsed -> "Not understood" to null
                        }
                        val fp = com.moneylens.core.Reconciler.fingerprint(sms.sender, sms.body, sms.receivedAt)
                        val known = db.sources().exists(fp) || db.sources().findContent(
                            com.moneylens.core.Reconciler.contentFingerprint(sms.sender, sms.body), sms.receivedAt - 15 * 60_000, sms.receivedAt + 15 * 60_000) != null
                        val body = if (o is com.moneylens.core.ParserRegistry.Outcome.Ignored && o.kind == com.moneylens.core.MessageKind.OTP) "(OTP text hidden)"
                            else com.moneylens.app.ingest.Redactor.redact(sms.body)
                        x.row(x.text(d(sms.receivedAt), c(sms.receivedAt), sms.sender, what, if (known) "Yes" else "No",
                            p?.let { XlsxWriter.amount(it.amountMinor) }, p?.let { if (it.direction == Direction.DEBIT) "Out" else "In" },
                            p?.merchantRaw, p?.accountMask?.let { "XX$it" }, p?.reference, body))
                        n++
                    }
                    progress("Inbox audit: $n messages")
                    true
                }
            }
        }
        return rows.size
    }

    private fun verdict(status: String) = when (status) {
        "PARSED" -> "Transaction"
        "LINKED" -> "Same payment as another alert"
        "DUPLICATE" -> "Exact duplicate"
        "INFO" -> "Information only"
        "UNPARSED" -> "Not understood"
        "DELETED" -> "Deleted by you"
        else -> status.lowercase()
    }

    suspend fun exportJson(out: OutputStream, o: ExportOptions = ExportOptions()): Int {
        val rows = exportRows(o)
        val accounts = db.accounts().all()
        val root = org.json.JSONObject()
        root.put("format", "moneylens-export-v1")
        root.put("exportedAt", time(now()))
        root.put("accounts", org.json.JSONArray().apply {
            accounts.forEach { a -> put(org.json.JSONObject().apply {
                put("id", a.id); put("institution", a.institution); put("mask", if (o.includeIdentifiers) a.mask else "hidden"); put("type", a.type)
                put("name", a.displayName ?: org.json.JSONObject.NULL); put("lastReportedBalanceMinor", a.lastBalanceMinor ?: org.json.JSONObject.NULL)
            }) }
        })
        root.put("transactions", org.json.JSONArray().apply {
            rows.forEach { r -> put(org.json.JSONObject().apply {
                put("id", r.id); put("time", time(r.txnTime)); put("amountMinor", r.amountMinor); put("currency", r.currency)
                put("direction", r.direction); put("eventType", r.eventType); put("categoryId", r.categoryId)
                put("merchant", r.displayName()); put("merchantRaw", r.merchantRaw ?: org.json.JSONObject.NULL)
                put("institution", r.institution ?: org.json.JSONObject.NULL); put("accountMask", r.accountMask ?: org.json.JSONObject.NULL)
                put("accountId", r.accountId ?: org.json.JSONObject.NULL); put("method", r.method); put("reference", r.reference ?: org.json.JSONObject.NULL)
                put("status", r.status); put("excluded", r.excluded); put("linkedDuplicate", r.isLinkedDuplicate)
                put("linkedId", r.linkedId ?: org.json.JSONObject.NULL); put("linkType", r.linkType ?: org.json.JSONObject.NULL)
                put("notes", r.notes ?: org.json.JSONObject.NULL); put("tags", r.tags); put("context", r.context ?: org.json.JSONObject.NULL)
                put("source", r.source); put("confidence", r.confidence); put("explanation", r.explanation)
            }) }
        })
        out.bufferedWriter().use { it.write(root.toString(2)) }
        return rows.size
    }
}
