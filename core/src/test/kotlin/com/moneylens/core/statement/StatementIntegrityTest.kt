package com.moneylens.core.statement

import com.moneylens.core.statement.StatementCompleteness.Verdict
import com.moneylens.core.statement.StatementMatcher.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** All statement content is invented. */
class StatementIntegrityTest {
    private fun line(i: Int, d: Int, amt: Long, debit: Boolean, desc: String, ref: String? = null) =
        StatementLine(i, LocalDate.of(2026, 12, d), desc, amt, debit, null, ref)
    private fun txn(id: String, d: Int, amt: Long, debit: Boolean, name: String, ref: String? = null, cur: String = "INR") =
        StatementMatcher.Txn(id, LocalDate.of(2026, 12, d), amt, debit, ref, name, true, cur)

    // ---------------------------------------------------------------- matching
    @Test fun withoutAnAccountNothingIsConfirmed() {
        val r = StatementMatcher.match(listOf(line(1, 5, 2_000_00, true, "UPI-MSEDCL-635000000001", "635000000001")),
            listOf(txn("a", 5, 2_000_00, true, "MSEDCL", "635000000001")), accountSpecific = false)
        assertEquals(1, r.matched.size); assertTrue(r.confident.isEmpty()); assertEquals(Kind.SUGGESTED, r.uncertain.single().kind)
    }

    @Test fun identicalAmountsInTwoAccountsAreAmbiguousNotConfirmed() {
        // Statement for one account, but the pool (all accounts) has the same amount on the same day under different payees.
        val r = StatementMatcher.match(listOf(line(1, 5, 2_000_00, true, "BILLPAY")), listOf(txn("hdfc", 5, 2_000_00, true, "MSEDCL"), txn("icici", 5, 2_000_00, true, "MAHANAGAR GAS")))
        assertTrue(r.confident.isEmpty())
    }

    @Test fun sameDayRepeatedPurchasesBothConfirmed() {
        val r = StatementMatcher.match(listOf(line(1, 9, 120_00, true, "POS CHAAYOS"), line(2, 9, 120_00, true, "POS CHAAYOS")),
            listOf(txn("a", 9, 120_00, true, "CHAAYOS"), txn("b", 9, 120_00, true, "CHAAYOS")))
        assertEquals(2, r.confident.size); assertTrue(r.missingFromSms.isEmpty())
    }

    @Test fun delayedSettlementIsSuggestedNotConfirmed() {
        val r = StatementMatcher.match(listOf(line(1, 12, 1_850_00, true, "DECATHLON SPORTS")), listOf(txn("a", 9, 1_850_00, true, "DECATHLON")))
        assertEquals(1, r.matched.size); assertEquals(Kind.SUGGESTED, r.matched.single().kind)
        assertTrue(r.matched.single().reasons.any { "delayed" in it })
    }

    @Test fun cardRefundMatchesOnlyACredit() {
        val r = StatementMatcher.match(listOf(line(1, 10, 799_00, false, "REFUND FLIPKART")),
            listOf(txn("buy", 10, 799_00, true, "FLIPKART"), txn("refund", 10, 799_00, false, "FLIPKART")))
        assertEquals("refund", r.confident.single().txn.id)
    }

    @Test fun foreignCurrencyIsOnlyEverASuggestion() {
        val r = StatementMatcher.match(listOf(line(1, 3, 1_012_40, true, "NETFLIX.COM USD 12.00")), listOf(txn("a", 3, 12_00, true, "NETFLIX", cur = "USD")))
        assertEquals(Kind.SUGGESTED, r.matched.single().kind)
    }

    @Test fun missingReferenceStillMatchesOnDateAndPayee() {
        val r = StatementMatcher.match(listOf(line(1, 4, 456_00, true, "ZOMATO LTD")), listOf(txn("a", 4, 456_00, true, "ZOMATO")))
        assertEquals(Kind.CONFIRMED, r.matched.single().kind)
    }

    // ---------------------------------------------------------------- dates and layouts
    @Test fun dateFormats() {
        val d = LocalDate.of(2026, 12, 14)
        listOf("14/12/2026", "14-12-2026", "14.12.2026", "14/12/26", "14-Dec-2026", "14 Dec 2026", "14-DEC-26", "2026-12-14", "2026/12/14", "14 December 2026", "46370")
            .forEach { assertEquals(it, d, StatementParser.parseDate(it)) }
    }

    private val partialCsv = """
        Account Number : XXXXXXXX4821
        Statement From : 01/12/2026 To : 10/12/2026
        Opening Balance,"10,000.00"
        Date,Narration,Withdrawal Amt.,Deposit Amt.,Closing Balance
        01/12/2026,UPI-ZOMATO LTD,456.00,,"9,544.00"
        03/12/2026,NEFT SALARY,,"5,000.00","14,544.00"
        Closing Balance,"14,000.00"
    """.trimIndent()

    private fun evaluate(csv: String, mask: String?): StatementCompleteness.Report {
        val rows = StatementReader.readCsv(csv)
        val p = StatementParser.parse(rows, StatementParser.detect(rows)!!)
        return StatementCompleteness.evaluate(p, StatementParser.checkBalances(p), StatementCompleteness.facts(rows, p), mask, false)
    }

    @Test fun partialStatementIsNotVerified() {
        // Rows are internally consistent, but the stated closing balance shows rows are missing after 03/12.
        val r = evaluate(partialCsv, "4821")
        assertEquals(Verdict.INCONSISTENT, r.verdict)
        assertTrue(r.checks.any { it.name == "Opening + movements = closing" && it.status == StatementCompleteness.Status.FAIL })
    }

    @Test fun completeStatementIsVerifiedOnlyWithStatedFigures() {
        val full = partialCsv.replace("Closing Balance,\"14,000.00\"", "Closing Balance,\"14,544.00\"")
        assertEquals(Verdict.VERIFIED_COMPLETE, evaluate(full, "4821").verdict)
        assertEquals(Verdict.CONSISTENT_UNVERIFIED, evaluate(full, null).verdict)          // no account chosen
        assertEquals(Verdict.INCONSISTENT, evaluate(full, "9999").verdict)                // different account
        val bare = full.lines().filter { !it.startsWith("Opening") && !it.startsWith("Closing") }.joinToString("\n")
        val r = evaluate(bare, "4821")
        assertEquals(Verdict.CONSISTENT_UNVERIFIED, r.verdict)
        assertEquals(StatementCompleteness.CONSISTENT_MESSAGE, r.message)
    }

    private fun xlsx(vararg sheets: Pair<String, String>, extra: Map<String, ByteArray> = emptyMap()): ByteArray {
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { z ->
            val wb = sheets.mapIndexed { i, (n, _) -> """<sheet name="$n" sheetId="${i + 1}" r:id="rId${i + 1}"/>""" }.joinToString("")
            z.putNextEntry(ZipEntry("xl/workbook.xml")); z.write("""<workbook xmlns:r="r"><sheets>$wb</sheets></workbook>""".toByteArray()); z.closeEntry()
            val rels = sheets.indices.joinToString("") { """<Relationship Id="rId${it + 1}" Target="worksheets/sheet${it + 1}.xml"/>""" }
            z.putNextEntry(ZipEntry("xl/_rels/workbook.xml.rels")); z.write("<Relationships>$rels</Relationships>".toByteArray()); z.closeEntry()
            sheets.forEachIndexed { i, (_, xml) -> z.putNextEntry(ZipEntry("xl/worksheets/sheet${i + 1}.xml")); z.write(xml.toByteArray()); z.closeEntry() }
            extra.forEach { (n, b) -> z.putNextEntry(ZipEntry(n)); z.write(b); z.closeEntry() }
        }
        return bos.toByteArray()
    }
    private fun row(r: Int, vararg cells: String) = "<row r=\"$r\">" + cells.mapIndexed { i, c ->
        "<c r=\"${'A' + i}$r\" t=\"inlineStr\"><is><t>$c</t></is></c>" }.joinToString("") + "</row>"

    @Test fun transactionsSheetIsChosenAmongSeveral() {
        val summary = "<worksheet><sheetData>${row(1, "Customer", "Sample")}${row(2, "Branch", "Thane")}</sheetData></worksheet>"
        val txns = "<worksheet><sheetData>${row(1, "Date", "Narration", "Debit", "Credit")}${row(2, "01/12/2026", "UPI-ZOMATO", "456.00", "")}</sheetData></worksheet>"
        val c = StatementParser.choose(StatementReader.readSheets(xlsx("Summary" to summary, "Transactions" to txns), "s.xlsx"))!!
        assertEquals("Transactions", c.sheet); assertEquals(listOf("Summary"), c.otherSheets); assertEquals(1, c.parsed.lines.size)
    }

    // ---------------------------------------------------------------- malicious and malformed files
    @Test fun zipBombIsStoppedWhileExpanding() {
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { z ->
            z.putNextEntry(ZipEntry("xl/worksheets/sheet1.xml"))
            val zeros = ByteArray(1 shl 20); repeat(70) { z.write(zeros) }; z.closeEntry()
        }
        assertTrue(bos.size() < StatementReader.MAX_BYTES)
        val e = assertThrows(StatementReader.Unsupported::class.java) { StatementReader.readSheets(bos.toByteArray(), "s.xlsx") }
        assertTrue(e.message!!.contains("64 MB"))
    }

    @Test fun xmlEntityDeclarationsAreRefused() {
        val evil = """<?xml version="1.0"?><!DOCTYPE x [<!ENTITY e SYSTEM "file:///etc/passwd">]><worksheet><sheetData>${row(1, "&e;")}</sheetData></worksheet>"""
        assertThrows(StatementReader.Unsupported::class.java) { StatementReader.readSheets(xlsx("S" to evil), "s.xlsx") }
    }

    @Test fun unsafeZipPathsAreRefused() {
        val ok = "<worksheet><sheetData>${row(1, "Date")}</sheetData></worksheet>"
        assertThrows(StatementReader.Unsupported::class.java) { StatementReader.readSheets(xlsx("S" to ok, extra = mapOf("../../evil.sh" to "x".toByteArray())), "s.xlsx") }
    }

    @Test fun formulasAreNeverEvaluated() {
        val sheet = """<worksheet><sheetData>${row(1, "Date", "Narration", "Debit")}<row r="2"><c r="A2" t="inlineStr"><is><t>01/12/2026</t></is></c><c r="B2" t="inlineStr"><is><t>=HYPERLINK("http://x","click")</t></is></c><c r="C2"><f>SUM(Z1:Z9)</f><v>456</v></c></row></sheetData></worksheet>"""
        val c = StatementParser.choose(StatementReader.readSheets(xlsx("S" to sheet), "s.xlsx"))!!
        assertEquals(45_600L, c.parsed.lines.single().amountMinor)                  // the stored value, not a recalculation
        assertEquals("=HYPERLINK(\"http://x\",\"click\")", c.parsed.lines.single().description) // kept as inert text
        val csv = StatementReader.readCsv("Date,Narration,Debit\n01/12/2026,=1+1,10.00\n")
        assertEquals("=1+1", csv[1][1])
    }

    @Test fun malformedUnicodeAndHugeCellsAreContained() {
        val bad = "Date,Narration,Debit\n01/12/2026,CAF".toByteArray() + byteArrayOf(0xC3.toByte(), 0x28) + ",10.00\n".toByteArray()
        val rows = StatementReader.readSheets(bad, "a.csv").first().rows
        assertTrue(rows[1][1].contains('\uFFFD'))
        val huge = "Date,Narration,Debit\n01/12/2026,\"" + "A".repeat(1_000_000) + "\",10.00\n"
        val r2 = StatementReader.readCsv(huge)
        assertEquals(StatementReader.MAX_CELL, r2[1][1].length)
        assertEquals("10.00", r2[1][2])
    }

    @Test fun contentDecidesTheFormatNotTheName() {
        assertThrows(StatementReader.Unsupported::class.java) { StatementReader.readSheets("%PDF-1.7 ...".toByteArray(), "statement.csv") }
        assertThrows(StatementReader.Unsupported::class.java) { StatementReader.readSheets(ByteArray(4096) { 0 }, "statement.csv") }
        assertThrows(StatementReader.Unsupported::class.java) { StatementReader.readSheets("Date,Amount\n".toByteArray(), "statement.xlsx") }
        val sheet = "<worksheet><sheetData>${row(1, "Date", "Narration", "Debit")}${row(2, "01/12/2026", "X", "1.00")}</sheetData></worksheet>"
        assertFalse(StatementReader.readSheets(xlsx("S" to sheet), "renamed.csv").first().rows.isEmpty()) // real xlsx named .csv
    }

    @Test fun damagedZipIsRefusedCleanly() {
        val z = xlsx("S" to "<worksheet/>").copyOf(200)
        assertThrows(StatementReader.Unsupported::class.java) { StatementReader.readSheets(z, "s.xlsx") }
    }
}
