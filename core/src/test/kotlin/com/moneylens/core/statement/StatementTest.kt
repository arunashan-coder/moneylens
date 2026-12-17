package com.moneylens.core.statement

import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** All statement content below is invented. */
class StatementTest {
    private val hdfcStyle = """
        HDFC BANK Ltd.,,,,,,
        Statement of account,,,,,,
        Date,Narration,Chq./Ref.No.,Value Dt,Withdrawal Amt.,Deposit Amt.,Closing Balance
        01/06/26,SALARY JUN ACME LTD,000000412345,01/06/26,,"85,000.00","1,35,000.00"
        02/06/26,UPI-RAMESH KUMAR-ramesh@okhdfc-412233445566,412233445566,02/06/26,"25,000.00",,"1,10,000.00"
        05/06/26,ACH D- BAJAJ FINANCE-EMI,000000998877,05/06/26,"11,235.00",,"98,765.00"
        07/06/26,UPI-NEW LAXMI DAIRY-laxmi@ybl-500011112222,500011112222,07/06/26,450.00,,"98,315.00"
    """.trimIndent()

    @Test fun csvHeaderIsFoundBelowBankPreamble() {
        val rows = StatementReader.read(hdfcStyle.toByteArray(), "stmt.csv")
        val m = assertNotNull(StatementParser.detect(rows))
        assertEquals(2, m.headerRow)
        val p = StatementParser.parse(rows, m)
        assertEquals(4, p.lines.size)
        assertEquals(8_500_000L, p.lines[0].amountMinor); assertEquals(false, p.lines[0].debit)
        assertEquals(2_500_000L, p.lines[1].amountMinor); assertEquals(true, p.lines[1].debit)
        assertEquals(LocalDate.of(2026, 6, 5), p.lines[2].date)
        assertEquals("412233445566", p.lines[1].reference)
    }

    @Test fun runningBalanceValidatesAndDetectsAGap() {
        val rows = StatementReader.readCsv(hdfcStyle)
        val p = StatementParser.parse(rows, StatementParser.detect(rows)!!)
        val ok = StatementParser.checkBalances(p)
        assertTrue(ok.ok, "breaks: ${ok.breaks}")
        assertEquals(5_000_000L, ok.opening)
        val gap = p.copy(lines = p.lines.filterIndexed { i, _ -> i != 2 })
        assertEquals(1, StatementParser.checkBalances(gap).breaks.size)
    }

    @Test fun singleAmountColumnWithDrCrAndReversedOrder() {
        val csv = """
            Transaction Date;Description;Amount;Dr/Cr;Balance
            03-Jun-2026;CARD PURCHASE SWIGGY;512.00;DR;9,488.00
            01-Jun-2026;OPENING CREDIT;10,000.00;CR;10,000.00
        """.trimIndent()
        val rows = StatementReader.readCsv(csv)
        val p = StatementParser.parse(rows, StatementParser.detect(rows)!!)
        assertEquals(listOf(true, false), p.lines.map { it.debit })
        assertTrue(StatementParser.checkBalances(p).ok)
    }

    @Test fun amountsInIndianAndAccountingFormats() {
        assertEquals(12_345_678L to null, StatementParser.parseAmount("1,23,456.78"))
        assertEquals(123_400L to true, StatementParser.parseAmount("(1,234.00)"))
        assertEquals(50_000L to true, StatementParser.parseAmount("₹ 500.00 Dr"))
        assertEquals(null, StatementParser.parseAmount("--"))
        assertEquals(LocalDate.of(2026, 6, 1), StatementParser.parseDate("46174"))
        assertEquals(LocalDate.of(2026, 6, 1), StatementParser.parseDate("01 Jun 2026"))
    }

    @Test fun xlsxFirstSheetIsRead() {
        val shared = """<sst><si><t>Date</t></si><si><t>Narration</t></si><si><t>Debit</t></si><si><t>Credit</t></si><si><t>UPI-SHOP &amp; CO</t></si></sst>"""
        val sheet = """<worksheet><sheetData>
            <row r="1"><c r="A1" t="s"><v>0</v></c><c r="B1" t="s"><v>1</v></c><c r="C1" t="s"><v>2</v></c><c r="D1" t="s"><v>3</v></c></row>
            <row r="2"><c r="A2"><v>46174</v></c><c r="B2" t="s"><v>4</v></c><c r="C2"><v>250.5</v></c></row>
            </sheetData></worksheet>"""
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { z ->
            z.putNextEntry(ZipEntry("xl/sharedStrings.xml")); z.write(shared.toByteArray()); z.closeEntry()
            z.putNextEntry(ZipEntry("xl/worksheets/sheet1.xml")); z.write(sheet.toByteArray()); z.closeEntry()
        }
        val rows = StatementReader.read(bos.toByteArray(), "s.xlsx")
        val p = StatementParser.parse(rows, StatementParser.detect(rows)!!)
        assertEquals(1, p.lines.size)
        assertEquals("UPI-SHOP & CO", p.lines[0].description)
        assertEquals(25_050L, p.lines[0].amountMinor)
    }

    @Test fun pdfAndOldExcelAreRejectedWithGuidance() {
        assertFailsWith<StatementReader.Unsupported> { StatementReader.read("%PDF-1.7".toByteArray(), "a.pdf") }
        assertFailsWith<StatementReader.Unsupported> { StatementReader.read(byteArrayOf(1, 2, 3), "a.xls") }
    }

    private fun line(i: Int, d: Int, amt: Long, debit: Boolean, desc: String, ref: String? = null) =
        StatementLine(i, LocalDate.of(2026, 6, d), desc, amt, debit, null, ref)
    private fun txn(id: String, d: Int, amt: Long, debit: Boolean, name: String, ref: String? = null) =
        StatementMatcher.Txn(id, LocalDate.of(2026, 6, d), amt, debit, ref, name, true)

    @Test fun matcherIsOneToOneAndFindsMissingAndExtra() {
        val lines = listOf(
            line(1, 2, 2_500_000, true, "UPI-RAMESH KUMAR", "412233445566"),
            line(2, 10, 12_000, true, "UPI-CHAAYOS"), line(3, 10, 12_000, true, "UPI-CHAAYOS"),
            line(4, 12, 99_900, true, "POS NETFLIX"),
        )
        val txns = listOf(
            txn("a", 2, 2_500_000, true, "Ramesh Kumar", "412233445566"),
            txn("b", 10, 12_000, true, "Chaayos"),
            txn("c", 11, 77_700, true, "Somewhere"),
        )
        val r = StatementMatcher.match(lines, txns)
        assertEquals(2, r.matched.size)                     // two identical coffees in the statement, only one SMS → one match
        assertEquals(listOf(3, 4), r.missingFromSms.map { it.index })
        assertEquals(listOf("c"), r.notInStatement.map { it.id })
        assertTrue(r.confident.any { it.txn.id == "a" && "same reference" in it.reasons })
    }

    @Test fun differentAmountOrDirectionNeverMatches() {
        val r = StatementMatcher.match(listOf(line(1, 5, 1000, true, "X")), listOf(txn("a", 5, 1000, false, "X"), txn("b", 5, 1001, true, "X")))
        assertTrue(r.matched.isEmpty())
    }
}
