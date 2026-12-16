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
import java.io.OutputStream
import java.time.Instant
import java.time.format.DateTimeFormatter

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
    fun observeRange(r: DateRange): Flow<List<TransactionEntity>> = t.observeRange(r.startMillis(), r.endMillis())
    fun observeRecent(n: Int) = t.observeRecent(n)
    fun observeReview() = t.observeReview()
    fun observeTxn(id: Long) = t.observe(id)
    fun observeSources(id: Long) = db.sources().observeForTransaction(id)
    fun observeAudit(id: Long) = db.logs().observeAudit(id)
    fun observeAccounts() = db.accounts().observeAll()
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
    }

    suspend fun setNotes(id: Long, notes: String) = update(id, "NOTE", "Notes updated") { it.copy(notes = notes.ifBlank { null }) }
    suspend fun setTags(id: Long, tags: String) = update(id, "TAGS", "Tags: $tags") { it.copy(tags = tags) }
    suspend fun setContext(id: Long, ctx: String?) = update(id, "CONTEXT", "Context: ${ctx ?: "none"}") { it.copy(context = ctx) }
    suspend fun setExcluded(id: Long, v: Boolean) = update(id, if (v) "EXCLUDED" else "RESTORED", if (v) "Excluded from reports" else "Included in reports again") { it.copy(excluded = v) }
    suspend fun markReviewed(id: Long) = update(id, "REVIEWED", "Confirmed as correct") { it.copy(reviewReason = null, confidence = maxOf(it.confidence, 90)) }

    /** Duplicate review: merge (hide from totals, keep the record) or confirm both are real. Reversible. */
    suspend fun resolveDuplicate(id: Long, isDuplicate: Boolean) = db.withTransaction {
        val txn = t.get(id) ?: return@withTransaction
        if (isDuplicate) {
            t.update(txn.copy(isLinkedDuplicate = true, reviewReason = null, linkType = "SAME_EVENT", updatedAt = now(), userEdited = true))
            audit(id, "MERGED", "Marked as a duplicate of #${txn.linkedId}; hidden from totals (restorable)")
            txn.linkedId?.let { audit(it, "MERGED_IN", "Transaction #$id merged into this one") }
        } else {
            t.update(txn.copy(reviewReason = null, linkType = "CONFIRMED_DISTINCT", updatedAt = now(), userEdited = true))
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
            db.logs().deleteAllAudit(); db.logs().deleteAllSync()
        }
        prefs.clearAll()
    }

    suspend fun forgetSmsText() = db.sources().clearBodies()

    // ---------- Export ----------
    private val iso = DateTimeFormatter.ISO_OFFSET_DATE_TIME

    private fun time(ms: Long) = Instant.ofEpochMilli(ms).atZone(com.moneylens.core.DateParsing.IST).format(iso)

    private fun csv(s: String?): String {
        val v = s ?: ""
        return if (v.any { it == ',' || it == '"' || it == '\n' }) "\"" + v.replace("\"", "\"\"") + "\"" else v
    }

    suspend fun exportCsv(out: OutputStream): Int {
        val rows = t.all().sortedBy { it.txnTime }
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

    suspend fun exportJson(out: OutputStream): Int {
        val rows = t.all().sortedBy { it.txnTime }
        val accounts = db.accounts().all()
        val root = org.json.JSONObject()
        root.put("format", "moneylens-export-v1")
        root.put("exportedAt", time(now()))
        root.put("accounts", org.json.JSONArray().apply {
            accounts.forEach { a -> put(org.json.JSONObject().apply {
                put("id", a.id); put("institution", a.institution); put("mask", a.mask); put("type", a.type)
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
