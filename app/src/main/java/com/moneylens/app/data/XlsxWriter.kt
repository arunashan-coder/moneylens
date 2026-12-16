package com.moneylens.app.data

import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Minimal streaming .xlsx writer (Office Open XML) with no external library. Rows are written as
 * they are produced, so very large sheets do not need to sit in memory. Opens in Excel, Google
 * Sheets and LibreOffice. Header row is bold and frozen; columns have filters.
 */
class XlsxWriter(out: OutputStream) : AutoCloseable {
    private val zip = ZipOutputStream(out)
    private val sheets = mutableListOf<String>()
    private var w: java.io.Writer? = null
    private var rowNum = 0
    private var cols = 0

    sealed class Cell {
        data class Text(val v: String?) : Cell()
        data class Num(val v: String) : Cell()     // already formatted decimal, e.g. "1234.50"
    }

    fun startSheet(name: String, headers: List<String>, widths: List<Int> = emptyList()) {
        endSheet()
        val safe = name.replace(Regex("""[\\/?*\[\]:]"""), " ").take(31)
        sheets += safe
        zip.putNextEntry(ZipEntry("xl/worksheets/sheet${sheets.size}.xml"))
        val wr = zip.bufferedWriter(Charsets.UTF_8)
        w = wr
        rowNum = 0
        cols = headers.size
        wr.write("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        wr.write("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")
        wr.write("""<sheetViews><sheetView workbookViewId="0"><pane ySplit="1" topLeftCell="A2" activePane="bottomLeft" state="frozen"/></sheetView></sheetViews>""")
        if (widths.isNotEmpty()) {
            wr.write("<cols>")
            widths.forEachIndexed { i, wd -> wr.write("""<col min="${i + 1}" max="${i + 1}" width="$wd" customWidth="1"/>""") }
            wr.write("</cols>")
        }
        wr.write("<sheetData>")
        row(headers.map { Cell.Text(it) }, style = 1)
    }

    fun row(cells: List<Cell>, style: Int = 0) {
        val wr = w ?: return
        rowNum++
        wr.write("""<row r="$rowNum">""")
        cells.forEachIndexed { i, c ->
            val ref = colName(i) + rowNum
            val s = if (style != 0) """ s="$style"""" else ""
            when (c) {
                is Cell.Text -> if (!c.v.isNullOrEmpty()) wr.write("""<c r="$ref" t="inlineStr"$s><is><t xml:space="preserve">${esc(c.v)}</t></is></c>""")
                is Cell.Num -> wr.write("""<c r="$ref"$s><v>${c.v}</v></c>""")
            }
        }
        wr.write("</row>")
    }

    fun text(vararg v: Any?): List<Cell> = v.map { x ->
        when (x) {
            is Cell -> x
            null -> Cell.Text(null)
            // Untrusted text (merchant names, SMS) is neutralised against formula injection.
            else -> Cell.Text(com.moneylens.core.security.ExportSafety.cell(x.toString()))
        }
    }

    private fun endSheet() {
        val wr = w ?: return
        wr.write("</sheetData>")
        if (rowNum > 0 && cols > 0) wr.write("""<autoFilter ref="A1:${colName(cols - 1)}$rowNum"/>""")
        wr.write("</worksheet>")
        wr.flush()
        zip.closeEntry()
        w = null
    }

    override fun close() {
        endSheet()
        put("[Content_Types].xml", buildString {
            append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""")
            append("""<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/>""")
            append("""<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>""")
            append("""<Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>""")
            sheets.indices.forEach { append("""<Override PartName="/xl/worksheets/sheet${it + 1}.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>""") }
            append("</Types>")
        })
        put("_rels/.rels", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/></Relationships>""")
        put("xl/workbook.xml", buildString {
            append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?><workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets>""")
            sheets.forEachIndexed { i, n -> append("""<sheet name="${esc(n)}" sheetId="${i + 1}" r:id="rId${i + 1}"/>""") }
            append("</sheets></workbook>")
        })
        put("xl/_rels/workbook.xml.rels", buildString {
            append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""")
            sheets.indices.forEach { append("""<Relationship Id="rId${it + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet${it + 1}.xml"/>""") }
            append("""<Relationship Id="rId${sheets.size + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>""")
            append("</Relationships>")
        })
        put("xl/styles.xml", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><fonts count="2"><font><sz val="11"/><name val="Calibri"/></font><font><b/><sz val="11"/><name val="Calibri"/></font></fonts><fills count="2"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill></fills><borders count="1"><border><left/><right/><top/><bottom/><diagonal/></border></borders><cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs><cellXfs count="2"><xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/><xf numFmtId="0" fontId="1" fillId="0" borderId="0" xfId="0" applyFont="1"/></cellXfs></styleSheet>""")
        zip.finish()
        zip.flush()
    }

    private fun put(name: String, content: String) {
        zip.putNextEntry(ZipEntry(name))
        zip.write(content.toByteArray(Charsets.UTF_8))
        zip.closeEntry()
    }

    companion object {
        fun colName(i: Int): String {
            var n = i + 1
            val sb = StringBuilder()
            while (n > 0) { val r = (n - 1) % 26; sb.insert(0, ('A' + r)); n = (n - 1) / 26 }
            return sb.toString()
        }

        /** XML-escape and drop characters XML 1.0 does not allow (some SMS contain control characters). */
        fun esc(s: String): String {
            val sb = StringBuilder(s.length + 16)
            for (ch in s) {
                when {
                    ch == '&' -> sb.append("&amp;")
                    ch == '<' -> sb.append("&lt;")
                    ch == '>' -> sb.append("&gt;")
                    ch == '"' -> sb.append("&quot;")
                    ch == '\t' || ch == '\n' || ch == '\r' -> sb.append(ch)
                    ch < ' ' || ch == '￾' || ch == '￿' -> Unit
                    else -> sb.append(ch)
                }
            }
            return sb.toString()
        }

        fun amount(minor: Long): Cell = Cell.Num((if (minor < 0) "-" else "") + (kotlin.math.abs(minor) / 100).toString() + "." + (kotlin.math.abs(minor) % 100).toString().padStart(2, '0'))
    }
}
