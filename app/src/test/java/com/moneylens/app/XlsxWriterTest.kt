package com.moneylens.app

import com.moneylens.app.data.XlsxWriter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory

class XlsxWriterTest {
    @Test fun producesValidWorkbook() {
        val bytes = ByteArrayOutputStream()
        XlsxWriter(bytes).use { x ->
            x.startSheet("Transactions", listOf("Date", "Amount", "Text"))
            x.row(x.text("2026-12-15", XlsxWriter.amount(22672600), "HDFC <LTD> & \"co\"\u0001"))
            x.startSheet("Bank SMS", listOf("A"))
            x.row(x.text("multi\nline"))
        }
        val entries = HashMap<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(bytes.toByteArray())).use { z ->
            var e = z.nextEntry
            while (e != null) { entries[e.name] = z.readBytes(); e = z.nextEntry }
        }
        for (name in listOf("[Content_Types].xml", "_rels/.rels", "xl/workbook.xml", "xl/_rels/workbook.xml.rels", "xl/styles.xml",
            "xl/worksheets/sheet1.xml", "xl/worksheets/sheet2.xml")) {
            assertTrue("missing $name", entries.containsKey(name))
            DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(ByteArrayInputStream(entries[name]!!)) // must be well-formed XML
        }
        val sheet1 = String(entries["xl/worksheets/sheet1.xml"]!!)
        assertTrue(sheet1.contains("<v>226726.00</v>"))
        assertTrue(sheet1.contains("HDFC &lt;LTD&gt; &amp; &quot;co&quot;"))
        assertEquals("AB", XlsxWriter.colName(27))
        assertEquals("-3.79", (XlsxWriter.amount(-379) as XlsxWriter.Cell.Num).v)
    }
}
