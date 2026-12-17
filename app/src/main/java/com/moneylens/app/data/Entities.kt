package com.moneylens.app.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Every financial SMS (and a content-free fingerprint of every non-financial SMS seen) is recorded
 * here so ingestion is idempotent: the unique fingerprint makes re-reading the inbox harmless.
 * Non-financial messages keep only their hash; their text and sender are never stored.
 */
@Entity(
    tableName = "source_messages",
    indices = [Index(value = ["fingerprint"], unique = true), Index("contentHash"), Index("transactionId"), Index("receivedAt")],
)
data class SourceMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val fingerprint: String,
    val contentHash: String?,
    val sender: String?,
    val receivedAt: Long,
    val kind: String,
    val body: String?,
    val status: String,           // PARSED, LINKED, DUPLICATE, IGNORED, INFO, UNPARSED
    val parserVersion: Int,
    val transactionId: Long?,
    val note: String?,
    val origin: String,           // RECEIVER, RECONCILE, IMPORT, DEMO
    val createdAt: Long,
)

@Entity(tableName = "accounts", indices = [Index(value = ["institution", "mask", "type"], unique = true)])
data class AccountEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val institution: String,
    val mask: String,
    val type: String,
    val displayName: String?,
    val lastBalanceMinor: Long?,
    val lastBalanceAt: Long?,
    val availableCreditMinor: Long?,
    val firstSeen: Long,
    val lastSeen: Long,
    val userConfirmedType: Boolean = false,
    val isDemo: Boolean = false,
)

@Entity(
    tableName = "transactions",
    indices = [Index("txnTime"), Index("accountId"), Index("merchantKey"), Index("reference"), Index("linkedId"), Index("categoryId"), Index("amountMinor")],
)
data class TransactionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val accountId: Long?,
    val institution: String?,
    val accountMask: String?,
    val accountType: String,
    val amountMinor: Long,
    val currency: String,
    val direction: String,
    val method: String,
    val eventType: String,
    val categoryId: String,
    val merchantRaw: String?,
    val merchantKey: String?,
    val merchantName: String?,
    val counterpartyType: String,
    val upiId: String?,
    val reference: String?,
    val txnTime: Long,
    val receivedAt: Long,
    val balanceMinor: Long?,
    val status: String,
    val confidence: Int,
    val explanation: String,
    val reviewReason: String?,     // null = nothing to review
    val linkedId: Long?,
    val linkType: String?,
    val isLinkedDuplicate: Boolean,
    val excluded: Boolean,
    val notes: String?,
    val tags: String,
    val context: String?,
    val userEdited: Boolean,
    val source: String,            // SMS, MANUAL, DEMO
    val isDemo: Boolean,
    val senderId: String?,
    val parserVersion: Int,
    val createdAt: Long,
    val updatedAt: Long,
    /** Schema v2: when a bank/card statement line confirmed this transaction. */
    val statementVerifiedAt: Long? = null,
    /** Schema v2: the statement import that verified (or, with source STATEMENT, created) this transaction; lets an import be undone. */
    val statementImportId: Long? = null,
)

/** "Remember this for all future transactions from this merchant." */
@Entity(tableName = "merchant_overrides")
data class MerchantOverrideEntity(
    @PrimaryKey val merchantKey: String,
    val displayName: String?,
    val categoryId: String?,
    val eventType: String?,
    val createdAt: Long,
)

@Entity(tableName = "rules")
data class RuleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val priority: Int,
    val conditions: String,
    val categoryId: String?,
    val eventType: String?,
    val renameMerchant: String?,
    val context: String?,
    val tags: String,
    val flagForReview: Boolean,
    val enabled: Boolean,
    val createdAt: Long,
)

@Entity(tableName = "custom_categories")
data class CustomCategoryEntity(
    @PrimaryKey val id: String,
    val name: String,
    val parentId: String,
)

@Entity(tableName = "audit_log", indices = [Index("transactionId")])
data class AuditEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val transactionId: Long?,
    val action: String,
    val detail: String,
    val at: Long,
)

@Entity(tableName = "sync_log", indices = [Index("at")])
data class SyncLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val at: Long,
    val kind: String,
    val scanned: Int,
    val created: Int,
    val linked: Int,
    val duplicates: Int,
    val ignored: Int,
    val failed: Int,
    val message: String?,
)

/** Schema v2. One row per statement file imported. Only totals are kept: statement rows themselves are not stored. */
@Entity(tableName = "statement_imports", indices = [Index("accountId")])
data class StatementImportEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val accountId: Long?,
    val label: String,
    val importedAt: Long,
    val fromDay: Long,
    val toDay: Long,
    val lines: Int,
    val matched: Int,
    val added: Int,
    val debitsMinor: Long,
    val creditsMinor: Long,
    /** null = statement had no running balance; true/false = balance check result. */
    val balanceOk: Boolean?,
    val undoneAt: Long? = null,
    /** Schema v3: SHA-256 of the file, so the same file cannot be applied twice. */
    val fileHash: String? = null,
    val sheetName: String? = null,
    /** Schema v3: StatementCompleteness.Verdict name. VERIFIED_COMPLETE only when the statement's own figures agree. */
    val completeness: String? = null,
    val openingMinor: Long? = null,
    val closingMinor: Long? = null,
)

/**
 * Schema v3. Evidence that a statement import verified (VERIFIED) or created (ADDED) a transaction.
 * One row per import and transaction, so undoing one import never removes another statement's evidence.
 */
@Entity(tableName = "statement_links", indices = [Index("importId"), Index("transactionId")])
data class StatementLinkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val importId: Long,
    val transactionId: Long,
    val kind: String,
    val at: Long,
)
