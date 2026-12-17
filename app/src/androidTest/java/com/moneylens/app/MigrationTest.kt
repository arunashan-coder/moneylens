package com.moneylens.app

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.moneylens.app.data.AppDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Upgrade path from every released build to this one. Builds V7 through V25 (0.7.x–0.11.25) all shipped
 * database schema 1, so a schema-1 database seeded with records of every kind stands for all of them.
 * All values are synthetic.
 */
@RunWith(AndroidJUnit4::class)
class MigrationTest {
    private val name = "migration-test.db"

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(), AppDatabase::class.java, emptyList(), FrameworkSQLiteOpenHelperFactory(),
    )

    @Test fun schema1To2KeepsEveryRecordAndValidates() {
        helper.createDatabase(name, 1).apply {
            execSQL("INSERT INTO accounts (id, institution, mask, type, firstSeen, lastSeen, userConfirmedType, isDemo) VALUES (1, 'HDFC Bank', '1234', 'SAVINGS_OR_CURRENT', 1, 2, 1, 0)")
            execSQL("""INSERT INTO transactions (id, accountId, accountType, amountMinor, currency, direction, method, eventType, categoryId,
                counterpartyType, reference, txnTime, receivedAt, status, confidence, explanation, isLinkedDuplicate, excluded, tags, userEdited,
                source, isDemo, parserVersion, createdAt, updatedAt, merchantName)
                VALUES (10, 1, 'SAVINGS_OR_CURRENT', 123456, 'INR', 'DEBIT', 'UPI', 'EXPENSE', 'food.groceries', 'BUSINESS', '412233445566',
                1780000000000, 1780000000000, 'SUCCESS', 90, 'synthetic', 0, 0, '', 1, 'SMS', 0, 11, 1, 2, 'Sample Store')""")
            execSQL("INSERT INTO merchant_overrides (merchantKey, categoryId, createdAt) VALUES ('sample store', 'food.groceries', 1)")
            execSQL("INSERT INTO audit_log (id, transactionId, action, detail, at) VALUES (1, 10, 'CATEGORISED', 'x', 1)")
            close()
        }
        val db = helper.runMigrationsAndValidate(name, 2, true)
        db.query("SELECT amountMinor, categoryId, userEdited, statementVerifiedAt, statementImportId FROM transactions WHERE id = 10").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(123456L, c.getLong(0)); assertEquals("food.groceries", c.getString(1)); assertEquals(1, c.getInt(2))
            assertTrue(c.isNull(3)); assertTrue(c.isNull(4))
        }
        db.query("SELECT COUNT(*) FROM merchant_overrides").use { c -> c.moveToFirst(); assertEquals(1, c.getInt(0)) }
        db.query("SELECT COUNT(*) FROM audit_log").use { c -> c.moveToFirst(); assertEquals(1, c.getInt(0)) }
        db.query("SELECT COUNT(*) FROM statement_imports").use { c -> c.moveToFirst(); assertEquals(0, c.getInt(0)) }
        db.close()
    }
}
