package com.moneylens.app

import com.moneylens.app.data.Codec
import com.moneylens.app.data.TransactionEntity
import com.moneylens.app.data.XlsxWriter
import com.moneylens.app.ingest.Notifier
import com.moneylens.app.widget.SummaryWidgetUpdater
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

class SecurityAppTests {
    private fun txn(merchant: String = "Blinkit") = TransactionEntity(
        id = 42, accountId = 1, institution = "HDFC Bank", accountMask = "1234", accountType = "SAVINGS_OR_CURRENT",
        amountMinor = 22672600, currency = "INR", direction = "DEBIT", method = "UPI", eventType = "EXPENSE", categoryId = "household.groceries",
        merchantRaw = merchant, merchantKey = "k", merchantName = merchant, counterpartyType = "BUSINESS", upiId = "x@ybl", reference = "434512345678",
        txnTime = 1_765_000_000_000, receivedAt = 1_765_000_000_000, balanceMinor = null, status = "CONFIRMED", confidence = 80,
        explanation = "a\nb", reviewReason = null, linkedId = 7, linkType = "REFUND_OF", isLinkedDuplicate = false, excluded = false,
        notes = "note", tags = "t1,t2", context = "Personal", userEdited = true, source = "SMS", isDemo = false, senderId = "HDFCBK",
        parserVersion = 2, createdAt = 1, updatedAt = 2,
    )

    @Test fun notificationsAreGenericByDefault() {
        val t = txn()
        val private = Notifier.contentText(t, privacy = true)
        assertEquals("New transaction recorded", private)
        assertFalse(private.contains("2,26,726") || private.contains("Blinkit") || private.contains("Debit"))
        assertTrue(Notifier.contentText(t, privacy = false).contains("₹2,26,726"))
    }

    @Test fun widgetHidesAmountsByDefault() {
        val (a, b) = SummaryWidgetUpdater.widgetLines(false, 123400, 5678900)
        assertFalse(a.contains("1,234") || b.contains("56,789"))
        assertTrue(SummaryWidgetUpdater.widgetLines(true, 123400, 5678900).second.contains("₹56,789"))
    }

    @Test fun backupCodecRoundTripsEveryField() {
        val t = txn()
        assertEquals(t, Codec.txn(Codec.txn(t)))
        val nulls = t.copy(accountId = null, institution = null, accountMask = null, upiId = null, reference = null, linkedId = null,
            linkType = null, notes = null, context = null, senderId = null, merchantRaw = null, merchantName = null, merchantKey = null)
        assertEquals(nulls, Codec.txn(Codec.txn(nulls)))
    }

    @Test fun excelCellsNeutraliseFormulaInjection() {
        val bytes = ByteArrayOutputStream()
        XlsxWriter(bytes).use { x ->
            x.startSheet("T", listOf("Merchant"))
            x.row(x.text("=HYPERLINK(\"http://evil\",\"Click\")"))
            x.row(x.text("+cmd|' /C calc'!A0"))
            x.row(x.text("@SUM(1+1)"))
        }
        var sheet = ""
        ZipInputStream(ByteArrayInputStream(bytes.toByteArray())).use { z ->
            var e = z.nextEntry
            while (e != null) { if (e.name == "xl/worksheets/sheet1.xml") sheet = String(z.readBytes()); e = z.nextEntry }
        }
        assertTrue(sheet.contains("'=HYPERLINK"))
        assertTrue(sheet.contains("'+cmd"))
        assertTrue(sheet.contains("'@SUM"))
        assertFalse(sheet.contains("<f>")) // never written as formulas
    }
}
