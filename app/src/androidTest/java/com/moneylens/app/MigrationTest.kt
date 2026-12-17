package com.moneylens.app

import android.database.sqlite.SQLiteDatabase
import androidx.room.migration.Migration
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.moneylens.app.data.AppDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Upgrade paths to the current schema (3). Builds V7–V25 (0.7.x–0.11.25) shipped schema 1; 0.11.26–0.11.33 shipped
 * schema 2. A database of each schema, seeded with every kind of record, stands for those builds. Synthetic values only.
 * Security settings (PIN, lock policy, keys) are not stored in this database, so a schema migration cannot touch them;
 * they are covered by AuthRegressionDeviceTest and SecurityDeviceTest.
 */
@RunWith(AndroidJUnit4::class)
class MigrationTest {
    private val name = "migration-test.db"

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(), AppDatabase::class.java, listOf(AppDatabase.Migration2To3()), FrameworkSQLiteOpenHelperFactory(),
    )

    private fun SupportSQLiteDatabase.count(table: String) = query("SELECT COUNT(*) FROM $table").use { it.moveToFirst(); it.getInt(0) }

    private fun seedSchema1(db: SupportSQLiteDatabase) = db.apply {
        execSQL("INSERT INTO accounts (id, institution, mask, type, displayName, firstSeen, lastSeen, userConfirmedType, isDemo) VALUES (1, 'HDFC Bank', '1234', 'SAVINGS_OR_CURRENT', 'Salary account', 1, 2, 1, 0)")
        execSQL("""INSERT INTO transactions (id, accountId, accountType, amountMinor, currency, direction, method, eventType, categoryId,
            counterpartyType, reference, txnTime, receivedAt, status, confidence, explanation, isLinkedDuplicate, excluded, tags, userEdited,
            source, isDemo, parserVersion, createdAt, updatedAt, merchantName, linkedId, linkType)
            VALUES (10, 1, 'SAVINGS_OR_CURRENT', 123456, 'INR', 'DEBIT', 'UPI', 'EXPENSE', 'food.groceries', 'BUSINESS', '412233445566',
            1780000000000, 1780000000000, 'CONFIRMED', 90, 'synthetic', 0, 0, 'weekly', 1, 'SMS', 0, 11, 1, 2, 'Sample Store', NULL, NULL),
            (11, 1, 'SAVINGS_OR_CURRENT', 123456, 'INR', 'DEBIT', 'UPI', 'EXPENSE', 'food.groceries', 'BUSINESS', NULL,
            1780000060000, 1780000060000, 'CONFIRMED', 60, 'synthetic', 1, 0, '', 0, 'SMS', 0, 11, 1, 2, 'Sample Store', 10, 'SAME_EVENT')""")
        execSQL("INSERT INTO source_messages (id, fingerprint, sender, receivedAt, kind, body, status, parserVersion, transactionId, origin, createdAt) VALUES (100, 'fp1', 'VM-HDFCBK', 1780000000000, 'TRANSACTION', 'synthetic body', 'PARSED', 11, 10, 'SMS', 1)")
        execSQL("INSERT INTO merchant_overrides (merchantKey, displayName, categoryId, eventType, createdAt) VALUES ('sample store', 'Sample Store', 'food.groceries', 'EXPENSE', 1)")
        execSQL("INSERT INTO rules (id, name, priority, conditions, categoryId, tags, flagForReview, enabled, createdAt) VALUES (1, 'Dairy', 100, 'MERCHANT|CONTAINS|DAIRY', 'food.groceries', '', 0, 1, 1)")
        execSQL("INSERT INTO custom_categories (id, name, parentId) VALUES ('food.custom_tiffin', 'Tiffin', 'food')")
        execSQL("INSERT INTO audit_log (id, transactionId, action, detail, at) VALUES (1, 10, 'CATEGORISED', 'x', 1)")
        execSQL("INSERT INTO sync_log (id, at, kind, scanned, created, linked, duplicates, ignored, failed) VALUES (1, 1, 'IMPORT', 5, 2, 1, 1, 1, 0)")
    }

    private fun assertEverythingKept(db: SupportSQLiteDatabase) {
        db.query("SELECT amountMinor, categoryId, userEdited, tags, statementVerifiedAt FROM transactions WHERE id = 10").use { c ->
            assertTrue(c.moveToFirst()); assertEquals(123456L, c.getLong(0)); assertEquals("food.groceries", c.getString(1))
            assertEquals(1, c.getInt(2)); assertEquals("weekly", c.getString(3))
        }
        db.query("SELECT isLinkedDuplicate, linkedId, linkType FROM transactions WHERE id = 11").use { c ->
            assertTrue(c.moveToFirst()); assertEquals(1, c.getInt(0)); assertEquals(10L, c.getLong(1)); assertEquals("SAME_EVENT", c.getString(2))
        }
        db.query("SELECT displayName, userConfirmedType FROM accounts WHERE id = 1").use { c -> assertTrue(c.moveToFirst()); assertEquals("Salary account", c.getString(0)); assertEquals(1, c.getInt(1)) }
        db.query("SELECT transactionId FROM source_messages WHERE id = 100").use { c -> assertTrue(c.moveToFirst()); assertEquals(10L, c.getLong(0)) }
        mapOf("merchant_overrides" to 1, "rules" to 1, "custom_categories" to 1, "audit_log" to 1, "sync_log" to 1, "accounts" to 1, "transactions" to 2)
            .forEach { (t, n) -> assertEquals(t, n, db.count(t)) }
    }

    @Test fun schema1To3KeepsEveryRecord() {
        seedSchema1(helper.createDatabase(name, 1)).close()
        val db = helper.runMigrationsAndValidate(name, 3, true)
        assertEverythingKept(db)
        assertEquals(0, db.count("statement_imports")); assertEquals(0, db.count("statement_links"))
        db.close()
    }

    @Test fun schema2To3CopiesStatementEvidenceIntoLinks() {
        helper.createDatabase(name, 2).apply {
            seedSchema1(this)
            execSQL("INSERT INTO statement_imports (id, accountId, label, importedAt, fromDay, toDay, lines, matched, added, debitsMinor, creditsMinor, balanceOk) VALUES (5, 1, 's.csv', 9, 20000, 20030, 2, 1, 1, 1000, 0, 1)")
            execSQL("UPDATE transactions SET statementVerifiedAt = 9, statementImportId = 5 WHERE id = 10")
            execSQL("""INSERT INTO transactions (id, accountId, accountType, amountMinor, currency, direction, method, eventType, categoryId,
                counterpartyType, txnTime, receivedAt, status, confidence, explanation, isLinkedDuplicate, excluded, tags, userEdited,
                source, isDemo, parserVersion, createdAt, updatedAt, statementVerifiedAt, statementImportId)
                VALUES (12, 1, 'SAVINGS_OR_CURRENT', 50000, 'INR', 'DEBIT', 'STATEMENT', 'CASH_WITHDRAWAL', 'other.uncategorised', 'UNKNOWN',
                1780000000000, 9, 'CONFIRMED', 70, 'synthetic', 0, 0, '', 0, 'STATEMENT', 0, 0, 9, 9, 9, 5)""")
            close()
        }
        val db = helper.runMigrationsAndValidate(name, 3, true)
        db.query("SELECT transactionId, kind FROM statement_links WHERE importId = 5 ORDER BY transactionId").use { c ->
            assertTrue(c.moveToNext()); assertEquals(10L, c.getLong(0)); assertEquals("VERIFIED", c.getString(1))
            assertTrue(c.moveToNext()); assertEquals(12L, c.getLong(0)); assertEquals("ADDED", c.getString(1))
            assertFalse(c.moveToNext())
        }
        assertEquals(1, db.count("statement_imports"))
        db.close()
    }

    @Test fun aFailedUpgradeLeavesTheOldDatabaseIntact() {
        helper.createDatabase(name, 2).apply { seedSchema1(this); close() }
        val failing = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE statement_links (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, importId INTEGER NOT NULL, transactionId INTEGER NOT NULL, kind TEXT NOT NULL, at INTEGER NOT NULL)")
                db.execSQL("DELETE FROM transactions")
                throw IllegalStateException("simulated interruption")
            }
        }
        assertTrue(runCatching { helper.runMigrationsAndValidate(name, 3, true, failing) }.isFailure)
        val path = InstrumentationRegistry.getInstrumentation().targetContext.getDatabasePath(name).path
        SQLiteDatabase.openDatabase(path, null, SQLiteDatabase.OPEN_READONLY).use { raw ->
            assertEquals(2, raw.version)
            raw.rawQuery("SELECT COUNT(*) FROM transactions", null).use { it.moveToFirst(); assertEquals(2, it.getInt(0)) }
            raw.rawQuery("SELECT COUNT(*) FROM sqlite_master WHERE name = 'statement_links'", null).use { it.moveToFirst(); assertEquals(0, it.getInt(0)) }
        }
    }
}
