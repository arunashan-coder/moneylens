package com.moneylens.app.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import java.io.File
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class StatusCount(val status: String, val n: Int)

@Dao
interface SourceDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(e: SourceMessageEntity): Long

    @Query("SELECT EXISTS(SELECT 1 FROM source_messages WHERE fingerprint = :fp)")
    suspend fun exists(fp: String): Boolean

    @Query("SELECT * FROM source_messages WHERE contentHash = :hash AND receivedAt BETWEEN :from AND :to LIMIT 1")
    suspend fun findContent(hash: String, from: Long, to: Long): SourceMessageEntity?

    @Query("SELECT * FROM source_messages WHERE transactionId = :txnId ORDER BY receivedAt")
    fun observeForTransaction(txnId: Long): Flow<List<SourceMessageEntity>>

    @Query("SELECT status, COUNT(*) AS n FROM source_messages GROUP BY status")
    fun observeStatusCounts(): Flow<List<StatusCount>>

    @Query("SELECT * FROM source_messages WHERE status = 'UNPARSED' ORDER BY receivedAt DESC LIMIT 200")
    fun observeUnparsed(): Flow<List<SourceMessageEntity>>

    @Query("UPDATE source_messages SET transactionId = :txnId WHERE id = :id")
    suspend fun setTransaction(id: Long, txnId: Long)

    @Query("DELETE FROM source_messages WHERE origin = 'DEMO'")
    suspend fun deleteDemo()

    @Query("DELETE FROM source_messages")
    suspend fun deleteAll()

    @Query("UPDATE source_messages SET body = NULL")
    suspend fun clearBodies()

    @Query("SELECT * FROM source_messages WHERE transactionId = :txnId AND status = 'PARSED' LIMIT 1")
    suspend fun primaryFor(txnId: Long): SourceMessageEntity?

    /** Keeps the fingerprint (so a re-scan never re-adds it) but detaches it from the deleted transaction. */
    @Query("UPDATE source_messages SET status = 'DELETED', transactionId = NULL WHERE transactionId = :txnId")
    suspend fun markDeleted(txnId: Long)

    @Query("SELECT * FROM source_messages WHERE status != 'IGNORED' ORDER BY receivedAt")
    suspend fun allStored(): List<SourceMessageEntity>

    @Query("SELECT * FROM source_messages ORDER BY id")
    suspend fun all(): List<SourceMessageEntity>

    @Insert
    suspend fun insertAll(list: List<SourceMessageEntity>)
}

@Dao
interface TransactionDao {
    @Insert
    suspend fun insert(t: TransactionEntity): Long

    @Update
    suspend fun update(t: TransactionEntity)

    @Query("SELECT * FROM transactions WHERE id = :id")
    suspend fun get(id: Long): TransactionEntity?

    @Query("SELECT * FROM transactions WHERE id = :id")
    fun observe(id: Long): Flow<TransactionEntity?>

    @Query("SELECT * FROM transactions WHERE txnTime >= :from AND txnTime < :to ORDER BY txnTime DESC")
    fun observeRange(from: Long, to: Long): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions WHERE txnTime >= :from AND txnTime < :to ORDER BY txnTime DESC")
    suspend fun range(from: Long, to: Long): List<TransactionEntity>

    @Query("SELECT * FROM transactions ORDER BY txnTime DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions WHERE reviewReason IS NOT NULL AND isLinkedDuplicate = 0 ORDER BY txnTime DESC")
    fun observeReview(): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions WHERE amountMinor = :amount AND txnTime BETWEEN :from AND :to")
    suspend fun sameAmount(amount: Long, from: Long, to: Long): List<TransactionEntity>

    @Query("SELECT * FROM transactions WHERE direction = 'DEBIT' AND merchantKey = :key AND txnTime BETWEEN :from AND :to")
    suspend fun debitsAtMerchant(key: String, from: Long, to: Long): List<TransactionEntity>

    @Query("SELECT * FROM transactions WHERE merchantKey = :key")
    suspend fun byMerchant(key: String): List<TransactionEntity>

    @Query("SELECT COUNT(*) FROM transactions WHERE merchantKey = :key AND id != :exceptId")
    suspend fun countByMerchant(key: String, exceptId: Long): Int

    @Query("SELECT * FROM transactions WHERE accountId = :accountId ORDER BY txnTime DESC")
    fun observeForAccount(accountId: Long): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions")
    suspend fun all(): List<TransactionEntity>

    @Insert
    suspend fun insertAll(list: List<TransactionEntity>)

    @Query("SELECT COUNT(*) FROM transactions")
    fun observeCount(): Flow<Int>

    @Query("SELECT MAX(createdAt) FROM transactions WHERE source = 'SMS'")
    fun observeLastCreated(): Flow<Long?>

    @Query("DELETE FROM transactions WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("UPDATE transactions SET linkedId = NULL, linkType = NULL, isLinkedDuplicate = 0 WHERE linkedId = :id")
    suspend fun detachLinksTo(id: Long)

    @Query("DELETE FROM transactions WHERE isDemo = 1")
    suspend fun deleteDemo()

    @Query("DELETE FROM transactions")
    suspend fun deleteAll()
}

@Dao
interface AccountDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(a: AccountEntity): Long

    @Update
    suspend fun update(a: AccountEntity)

    @Query("SELECT * FROM accounts WHERE institution = :institution AND mask = :mask AND type = :type LIMIT 1")
    suspend fun find(institution: String, mask: String, type: String): AccountEntity?

    @Query("SELECT * FROM accounts WHERE institution = :institution AND mask = :mask")
    suspend fun findByMask(institution: String, mask: String): List<AccountEntity>

    @Query("SELECT * FROM accounts WHERE id = :id")
    suspend fun get(id: Long): AccountEntity?

    @Query("SELECT * FROM accounts ORDER BY lastSeen DESC")
    fun observeAll(): Flow<List<AccountEntity>>

    @Query("SELECT * FROM accounts")
    suspend fun all(): List<AccountEntity>

    @Insert
    suspend fun insertAll(list: List<AccountEntity>)

    @Query("DELETE FROM accounts WHERE isDemo = 1")
    suspend fun deleteDemo()

    @Query("DELETE FROM accounts")
    suspend fun deleteAll()
}

@Dao
interface KnowledgeDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertOverride(o: MerchantOverrideEntity)

    @Query("SELECT * FROM merchant_overrides")
    suspend fun overrides(): List<MerchantOverrideEntity>

    @Query("SELECT * FROM merchant_overrides ORDER BY createdAt DESC")
    fun observeOverrides(): Flow<List<MerchantOverrideEntity>>

    @Query("DELETE FROM merchant_overrides WHERE merchantKey = :key")
    suspend fun deleteOverride(key: String)

    @Insert
    suspend fun insertRule(r: RuleEntity): Long

    @Update
    suspend fun updateRule(r: RuleEntity)

    @Query("DELETE FROM rules WHERE id = :id")
    suspend fun deleteRule(id: Long)

    @Query("SELECT * FROM rules ORDER BY priority, id")
    suspend fun rules(): List<RuleEntity>

    @Query("SELECT * FROM rules ORDER BY priority, id")
    fun observeRules(): Flow<List<RuleEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCategory(c: CustomCategoryEntity)

    @Query("SELECT * FROM custom_categories ORDER BY name")
    fun observeCategories(): Flow<List<CustomCategoryEntity>>

    @Query("SELECT * FROM custom_categories")
    suspend fun categories(): List<CustomCategoryEntity>

    @Query("DELETE FROM merchant_overrides")
    suspend fun deleteAllOverrides()

    @Query("DELETE FROM rules")
    suspend fun deleteAllRules()

    @Query("DELETE FROM custom_categories")
    suspend fun deleteAllCategories()

    @Insert
    suspend fun insertOverrides(list: List<MerchantOverrideEntity>)

    @Insert
    suspend fun insertRules(list: List<RuleEntity>)

    @Insert
    suspend fun insertCategories(list: List<CustomCategoryEntity>)
}

@Dao
interface LogDao {
    @Insert
    suspend fun audit(a: AuditEntity)

    @Query("SELECT * FROM audit_log WHERE transactionId = :txnId ORDER BY at DESC")
    fun observeAudit(txnId: Long): Flow<List<AuditEntity>>

    @Insert
    suspend fun sync(s: SyncLogEntity)

    @Query("SELECT * FROM sync_log ORDER BY at DESC LIMIT 30")
    fun observeSync(): Flow<List<SyncLogEntity>>

    @Query("DELETE FROM sync_log WHERE at < :before")
    suspend fun pruneSync(before: Long)

    @Query("DELETE FROM audit_log")
    suspend fun deleteAllAudit()

    @Query("SELECT * FROM audit_log ORDER BY id")
    suspend fun allAudit(): List<AuditEntity>

    @Insert
    suspend fun insertAudit(list: List<AuditEntity>)

    @Query("DELETE FROM sync_log")
    suspend fun deleteAllSync()
}

@Dao
interface StatementDao {
    @Insert suspend fun insert(i: StatementImportEntity): Long
    @Update suspend fun update(i: StatementImportEntity)
    @Query("SELECT * FROM statement_imports ORDER BY importedAt DESC") fun observe(): kotlinx.coroutines.flow.Flow<List<StatementImportEntity>>
    @Query("SELECT * FROM statement_imports") suspend fun all(): List<StatementImportEntity>
    @Query("SELECT * FROM statement_imports WHERE id = :id") suspend fun get(id: Long): StatementImportEntity?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertAll(list: List<StatementImportEntity>)
    @Query("DELETE FROM statement_imports") suspend fun deleteAll()
    @Query("SELECT * FROM transactions WHERE (accountId = :accountId OR :accountId IS NULL) AND txnTime BETWEEN :from AND :to AND isDemo = 0")
    suspend fun txnsBetween(accountId: Long?, from: Long, to: Long): List<TransactionEntity>
    /** Keeps the first evidence: a transaction already verified by another statement keeps that statement as its provenance. */
    @Query("UPDATE transactions SET statementVerifiedAt = :at, statementImportId = :importId WHERE id IN (:ids) AND statementVerifiedAt IS NULL")
    suspend fun markVerified(ids: List<Long>, at: Long, importId: Long)
    @Insert suspend fun insertLinks(links: List<StatementLinkEntity>)
    @Query(AppDatabase.BACKFILL_LINKS_SQL) suspend fun backfillLinks()
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertAllLinks(links: List<StatementLinkEntity>)
    @Query("SELECT * FROM statement_links WHERE importId = :importId") suspend fun linksOf(importId: Long): List<StatementLinkEntity>
    @Query("SELECT * FROM statement_links WHERE transactionId = :txnId") suspend fun linksFor(txnId: Long): List<StatementLinkEntity>
    @Query("SELECT * FROM statement_links") suspend fun allLinks(): List<StatementLinkEntity>
    @Query("DELETE FROM statement_links WHERE importId = :importId") suspend fun deleteLinks(importId: Long)
    @Query("DELETE FROM statement_links") suspend fun deleteAllLinks()
    @Query("SELECT * FROM statement_imports WHERE fileHash = :hash AND undoneAt IS NULL LIMIT 1") suspend fun activeByHash(hash: String): StatementImportEntity?
    @Query("UPDATE transactions SET statementVerifiedAt = :at, statementImportId = :importId WHERE id = :txnId")
    suspend fun setEvidence(txnId: Long, at: Long?, importId: Long?)
    @Query("UPDATE transactions SET linkedId = NULL, linkType = NULL WHERE linkedId = :txnId")
    suspend fun unlinkFrom(txnId: Long)
    @Query("DELETE FROM transactions WHERE id = :txnId") suspend fun deleteTxn(txnId: Long)
    @Query("SELECT * FROM transactions WHERE id = :txnId") suspend fun txn(txnId: Long): TransactionEntity?
}

@Database(
    entities = [
        SourceMessageEntity::class, AccountEntity::class, TransactionEntity::class, MerchantOverrideEntity::class,
        RuleEntity::class, CustomCategoryEntity::class, AuditEntity::class, SyncLogEntity::class,
        StatementImportEntity::class, StatementLinkEntity::class,
    ],
    version = 3,
    exportSchema = true,
    // v1 → v2 only adds a table and two nullable columns, so Room generates the migration from the exported
    // schemas; it is verified by MigrationTest. Destructive fallback stays disabled.
    autoMigrations = [
        androidx.room.AutoMigration(from = 1, to = 2),
        // v2 → v3 adds statement_links and nullable columns; existing verification evidence is copied into links.
        androidx.room.AutoMigration(from = 2, to = 3, spec = AppDatabase.Migration2To3::class),
    ],
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun sources(): SourceDao
    abstract fun transactions(): TransactionDao
    abstract fun accounts(): AccountDao
    abstract fun knowledge(): KnowledgeDao
    abstract fun logs(): LogDao
    abstract fun statements(): StatementDao

    class Migration2To3 : androidx.room.migration.AutoMigrationSpec {
        override fun onPostMigrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
            db.execSQL(BACKFILL_LINKS_SQL)
        }
    }

    companion object {
        const val NAME = "moneylens.db"

        /** Schema-2 data kept one import id per transaction; turn it into link rows. Idempotent. */
        const val BACKFILL_LINKS_SQL = "INSERT INTO statement_links (importId, transactionId, kind, at) " +
            "SELECT statementImportId, id, CASE WHEN source = 'STATEMENT' THEN 'ADDED' ELSE 'VERIFIED' END, COALESCE(statementVerifiedAt, updatedAt) " +
            "FROM transactions WHERE statementImportId IS NOT NULL AND NOT EXISTS " +
            "(SELECT 1 FROM statement_links l WHERE l.importId = transactions.statementImportId AND l.transactionId = transactions.id)"

        /**
         * Opens the SQLCipher-encrypted database. Schema changes must ship explicit Migrations;
         * destructive fallback is never enabled, so an upgrade can never silently wipe data.
         */
        fun build(context: Context): AppDatabase {
            System.loadLibrary("sqlcipher")
            val passphrase = DatabaseKey.getOrCreate(context)
            return Room.databaseBuilder(context, AppDatabase::class.java, NAME)
                .openHelperFactory(SupportOpenHelperFactory(passphrase))
                .build()
        }
    }
}

/**
 * The database passphrase is 32 random bytes, stored only in wrapped (AES-GCM encrypted) form.
 * The wrapping key lives in the Android Keystore and cannot be exported from the phone.
 */
object DatabaseKey {
    private const val ALIAS = "moneylens_db_wrap_v1"
    private const val FILE = "db.key.enc"

    fun getOrCreate(context: Context): ByteArray {
        val file = File(context.noBackupFilesDir, FILE)
        val key = wrappingKey()
        return if (file.exists()) {
            val bytes = file.readBytes()
            val iv = bytes.copyOfRange(0, 12)
            val ct = bytes.copyOfRange(12, bytes.size)
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
            c.doFinal(ct)
        } else {
            val raw = ByteArray(32).also { SecureRandom().nextBytes(it) }
            val hex = raw.joinToString("") { "%02x".format(it) }.toByteArray()
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.ENCRYPT_MODE, key)
            val ct = c.doFinal(hex)
            val tmp = File(context.noBackupFilesDir, "$FILE.tmp")
            tmp.writeBytes(c.iv + ct)
            tmp.renameTo(file)
            hex
        }
    }

    private fun wrappingKey(): SecretKey =
        // Existing installs keep their original key; new installs request StrongBox when available.
        com.moneylens.app.security.Keys.getOrCreate(ALIAS, KeyProperties.KEY_ALGORITHM_AES) {
            it.setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256)
        }

    const val KEY_ALIAS = ALIAS
}
