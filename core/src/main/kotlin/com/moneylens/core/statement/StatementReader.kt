package com.moneylens.core.statement

import java.io.ByteArrayInputStream
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.util.Locale
import java.util.zip.ZipInputStream

/**
 * Reads bank and credit-card statements exported as CSV or Excel (.xlsx) into rows of text cells,
 * entirely on the device. Old binary .xls and PDF are not supported (the user is told to export CSV/XLSX).
 */
object StatementReader {
    class Unsupported(msg: String) : Exception(msg)

    const val MAX_BYTES = 20 * 1024 * 1024
    const val MAX_ROWS = 50_000
    const val MAX_EXPANDED = 200L * 1024 * 1024
    const val MAX_ENTRY = 64L * 1024 * 1024
    const val MAX_ZIP_ENTRIES = 2_000
    const val MAX_CELL = 2_000
    const val MAX_COLUMNS = 200
    const val MAX_SHEETS = 50

    data class Sheet(val name: String, val rows: List<List<String>>)

    /** First (or only) sheet. */
    fun read(bytes: ByteArray, fileName: String): List<List<String>> = readSheets(bytes, fileName).first().rows

    /**
     * Reads every worksheet (CSV = one sheet). The format is decided by the file's content, not its name:
     * a renamed file is read as what it really is, and binary or PDF content is refused.
     * Formulas, macros, external links and embedded objects are never evaluated or opened: only stored cell
     * values are read, as plain text.
     */
    fun readSheets(bytes: ByteArray, fileName: String): List<Sheet> {
        if (bytes.size > MAX_BYTES) throw Unsupported("The file is larger than 20 MB.")
        if (bytes.isEmpty()) throw Unsupported("The file is empty.")
        val lower = fileName.lowercase()
        val head = String(bytes, 0, minOf(8, bytes.size), Charsets.ISO_8859_1)
        return when {
            head.startsWith("PK\u0003\u0004") -> readXlsxSheets(bytes)
            head.startsWith("%PDF") -> throw Unsupported("This is a PDF. Use the PDF option, or download the statement as CSV or Excel from your bank.")
            head.startsWith("\u00D0\u00CF\u0011\u00E0") -> throw Unsupported("Old Excel (.xls) files can't be read. Open it in Excel or Google Sheets and save as .xlsx or .csv.")
            lower.endsWith(".xls") || lower.endsWith(".xlsx") -> throw Unsupported("This file is named as Excel but isn't a valid Excel workbook.")
            looksBinary(bytes) -> throw Unsupported("This doesn't look like a text (CSV) statement.")
            else -> listOf(Sheet("CSV", readCsv(decode(bytes))))
        }
    }

    private fun looksBinary(b: ByteArray): Boolean {
        val n = minOf(b.size, 8192)
        var ctrl = 0
        for (i in 0 until n) { val c = b[i].toInt() and 0xFF; if (c == 0) return true; if (c < 9 || (c in 14..31)) ctrl++ }
        return ctrl > n / 20
    }

    /** UTF-8 (with or without BOM; malformed sequences become U+FFFD), or UTF-16 with BOM. */
    fun decode(bytes: ByteArray): String = when {
        bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte() -> String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
        bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte() -> String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        else -> String(bytes, Charsets.UTF_8).removePrefix("\uFEFF")
    }

    private fun clean(cell: String): String {
        val t = cell.trim().filter { it == '\t' || it >= ' ' } // drop control characters
        return if (t.length > MAX_CELL) t.take(MAX_CELL) else t
    }

    // ------------------------------------------------------------------ CSV
    fun readCsv(text: String): List<List<String>> {
        val lines = text.lineSequence().take(50).toList()
        val delim = listOf(',', ';', '\t', '|').maxByOrNull { d -> lines.sumOf { l -> l.count { it == d } } } ?: ','
        val rows = ArrayList<List<String>>()
        val cell = StringBuilder(); var row = ArrayList<String>(); var quoted = false; var i = 0
        fun endCell() {
            if (row.size >= MAX_COLUMNS) throw Unsupported("A row has more than $MAX_COLUMNS columns.")
            row += clean(cell.toString()); cell.setLength(0)
        }
        while (i < text.length) {
            val ch = text[i]
            if (quoted) {
                if (ch == '"') { if (i + 1 < text.length && text[i + 1] == '"') { cell.append('"'); i++ } else quoted = false }
                else if (cell.length <= MAX_CELL * 4) cell.append(ch) // a runaway quoted cell cannot exhaust memory
            } else when (ch) {
                '"' -> quoted = true
                delim -> endCell()
                '\n', '\r' -> {
                    if (ch == '\r' && i + 1 < text.length && text[i + 1] == '\n') i++
                    endCell()
                    if (row.any { it.isNotEmpty() }) rows += row
                    row = ArrayList()
                    if (rows.size > MAX_ROWS) throw Unsupported("More than $MAX_ROWS rows.")
                }
                else -> if (cell.length <= MAX_CELL * 4) cell.append(ch)
            }
            i++
        }
        endCell(); if (row.any { it.isNotEmpty() }) rows += row
        return rows
    }

    // ------------------------------------------------------------------ XLSX
    /** Reads one entry with hard limits, so a compressed "bomb" is stopped while it expands, not after. */
    private fun ZipInputStream.readLimited(budget: LongArray): ByteArray {
        val out = java.io.ByteArrayOutputStream(); val buf = ByteArray(64 * 1024); var n: Int; var size = 0L
        while (read(buf).also { n = it } > 0) {
            size += n; budget[0] += n
            if (size > MAX_ENTRY) throw Unsupported("A part of the spreadsheet is larger than 64 MB when expanded.")
            if (budget[0] > MAX_EXPANDED) throw Unsupported("The spreadsheet expands to more than 200 MB.")
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    fun readXlsx(bytes: ByteArray): List<List<String>> = readXlsxSheets(bytes).first().rows

    fun readXlsxSheets(bytes: ByteArray): List<Sheet> {
        val files = HashMap<String, String>()
        val budget = LongArray(1)
        try {
            ZipInputStream(ByteArrayInputStream(bytes)).use { z ->
                var count = 0
                while (true) {
                    val e = z.nextEntry ?: break
                    if (++count > MAX_ZIP_ENTRIES) throw Unsupported("The spreadsheet has too many parts.")
                    val name = e.name
                    if (name.contains("..") || name.startsWith("/")) throw Unsupported("The spreadsheet contains an unsafe file path.")
                    val wanted = name == "xl/sharedStrings.xml" || name == "xl/workbook.xml" || name == "xl/_rels/workbook.xml.rels" ||
                        (name.startsWith("xl/worksheets/sheet") && name.endsWith(".xml"))
                    if (wanted) files[name] = String(z.readLimited(budget), Charsets.UTF_8)
                    // Everything else (macros, external links, embedded objects, images) is skipped unread.
                }
            }
        } catch (e: Unsupported) { throw e } catch (e: Exception) { throw Unsupported("The spreadsheet is damaged or not a valid .xlsx file.") }
        // XML is read by pattern matching, never by an XML parser, so entities and external references cannot be resolved;
        // a document that declares them is refused outright.
        if (files.values.any { it.contains("<!DOCTYPE", ignoreCase = true) || it.contains("<!ENTITY", ignoreCase = true) })
            throw Unsupported("The spreadsheet contains XML declarations that aren't allowed.")
        val shared = files["xl/sharedStrings.xml"]?.let { xml ->
            Regex("""<si>(.*?)</si>""", RegexOption.DOT_MATCHES_ALL).findAll(xml).map { si ->
                clean(Regex("""<t[^>]*>(.*?)</t>""", RegexOption.DOT_MATCHES_ALL).findAll(si.groupValues[1]).joinToString("") { unescape(it.groupValues[1]) })
            }.toList()
        } ?: emptyList()
        // Sheet names and order from the workbook, if present.
        val rels = files["xl/_rels/workbook.xml.rels"]?.let { x ->
            Regex("""<Relationship[^>]*Id="([^"]+)"[^>]*Target="([^"]+)"""").findAll(x).associate { it.groupValues[1] to it.groupValues[2] } +
            Regex("""<Relationship[^>]*Target="([^"]+)"[^>]*Id="([^"]+)"""").findAll(x).associate { it.groupValues[2] to it.groupValues[1] }
        } ?: emptyMap()
        val ordered = files["xl/workbook.xml"]?.let { wb ->
            Regex("""<sheet\s[^>]*?name="([^"]*)"[^>]*?r:id="([^"]+)"""").findAll(wb).mapNotNull { m ->
                rels[m.groupValues[2]]?.let { t -> unescape(m.groupValues[1]) to ("xl/" + t.removePrefix("/xl/").removePrefix("xl/")) }
            }.filter { it.second in files }.toList()
        }.orEmpty().ifEmpty {
            files.keys.filter { it.startsWith("xl/worksheets/sheet") }.sortedBy { it.filter(Char::isDigit).toIntOrNull() ?: 99 }.map { it.substringAfterLast('/').removeSuffix(".xml") to it }
        }
        if (ordered.isEmpty()) throw Unsupported("No worksheet found in the file.")
        return ordered.take(MAX_SHEETS).map { (name, path) -> Sheet(name, sheetRows(files[path]!!, shared)) }
    }

    private fun sheetRows(sheet: String, shared: List<String>): List<List<String>> {
        val rows = ArrayList<List<String>>()
        for (r in Regex("""<row[^>]*>(.*?)</row>""", RegexOption.DOT_MATCHES_ALL).findAll(sheet)) {
            val cells = sortedMapOf<Int, String>()
            for (c in Regex("""<c\s([^>]*?)(?:/>|>(.*?)</c>)""", RegexOption.DOT_MATCHES_ALL).findAll(r.groupValues[1])) {
                val attrs = c.groupValues[1]; val inner = c.groupValues[2]
                val ref = Regex("""r="([A-Z]+)\d+"""").find(attrs)?.groupValues?.get(1) ?: continue
                if (ref.length > 3) continue
                val col = colIndex(ref); if (col >= MAX_COLUMNS) continue
                val type = Regex("""t="(\w+)"""").find(attrs)?.groupValues?.get(1)
                // Only the stored value <v> is used. A formula <f> is never evaluated; its cached result, if any, is plain text.
                val v = Regex("""<v>(.*?)</v>""", RegexOption.DOT_MATCHES_ALL).find(inner)?.groupValues?.get(1)
                val text = when (type) {
                    "s" -> v?.toIntOrNull()?.let { shared.getOrNull(it) } ?: ""
                    "inlineStr" -> Regex("""<t[^>]*>(.*?)</t>""", RegexOption.DOT_MATCHES_ALL).findAll(inner).joinToString("") { unescape(it.groupValues[1]) }
                    "str" -> unescape(v ?: "")
                    "e" -> ""
                    else -> v ?: ""
                }
                cells[col] = clean(text)
            }
            if (cells.isEmpty()) continue
            val width = cells.lastKey() + 1
            val row = (0 until width).map { cells[it] ?: "" }
            if (row.any { it.isNotEmpty() }) rows += row
            if (rows.size > MAX_ROWS) throw Unsupported("More than $MAX_ROWS rows.")
        }
        return rows
    }

    private fun colIndex(letters: String): Int = letters.fold(0) { acc, ch -> acc * 26 + (ch - 'A' + 1) } - 1
    private fun unescape(s: String) = s.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'")
        .replace(Regex("""&#(x?)([0-9A-Fa-f]{1,6});""")) { m -> runCatching { String(Character.toChars(m.groupValues[2].toInt(if (m.groupValues[1].isEmpty()) 10 else 16))) }.getOrDefault("\uFFFD") }
        .replace("&amp;", "&")
}

/** Columns that matter in a statement. */
enum class Role(val label: String) {
    DATE("Date"), VALUE_DATE("Value date"), DESCRIPTION("Description"), DEBIT("Debit / withdrawal"), CREDIT("Credit / deposit"),
    AMOUNT("Amount (single column)"), DRCR("Dr/Cr indicator"), BALANCE("Balance"), REFERENCE("Reference / cheque no."),
}

data class Mapping(val headerRow: Int, val columns: Map<Role, Int>) {
    val valid get() = Role.DATE in columns && (Role.AMOUNT in columns || Role.DEBIT in columns || Role.CREDIT in columns)
}

data class StatementLine(
    val index: Int,
    val date: LocalDate,
    val description: String,
    val amountMinor: Long,
    /** DEBIT = money out of the account (or a card purchase), CREDIT = money in (or a card payment/refund). */
    val debit: Boolean,
    val balanceMinor: Long?,
    val reference: String?,
)

data class ParsedStatement(
    val lines: List<StatementLine>,
    val skipped: List<Pair<Int, String>>,
    val mapping: Mapping,
) {
    val from get() = lines.minOfOrNull { it.date }
    val to get() = lines.maxOfOrNull { it.date }
    val debitsMinor get() = lines.filter { it.debit }.sumOf { it.amountMinor }
    val creditsMinor get() = lines.filter { !it.debit }.sumOf { it.amountMinor }
}

object StatementParser {
    private val synonyms: Map<Role, List<String>> = mapOf(
        Role.DATE to listOf("txn date", "transaction date", "tran date", "date", "posting date", "trans date"),
        Role.VALUE_DATE to listOf("value date", "value dt"),
        Role.DESCRIPTION to listOf("narration", "description", "particulars", "transaction details", "details", "remarks", "transaction remarks"),
        Role.DEBIT to listOf("withdrawal amt", "withdrawal amount", "withdrawal", "withdrawals", "debit amount", "debit", "dr amount", "dr"),
        Role.CREDIT to listOf("deposit amt", "deposit amount", "deposit", "deposits", "credit amount", "credit", "cr amount", "cr"),
        Role.AMOUNT to listOf("transaction amount", "amount (inr)", "amount(inr)", "amount", "amt"),
        Role.DRCR to listOf("dr/cr", "cr/dr", "debit/credit", "type", "txn type"),
        Role.BALANCE to listOf("closing balance", "available balance", "balance (inr)", "balance"),
        Role.REFERENCE to listOf("chq/ref no", "chq./ref.no.", "ref no", "reference no", "reference", "cheque no", "chq no", "utr", "ref no./cheque no."),
    )

    private fun norm(s: String) = s.lowercase().replace(Regex("""[\s._]+"""), " ").trim()

    /** Finds the header row (within the first 40 rows) and assigns columns to roles. */
    fun detect(rows: List<List<String>>): Mapping? {
        var best: Mapping? = null; var bestScore = 0
        for ((ri, row) in rows.take(40).withIndex()) {
            val cols = HashMap<Role, Int>()
            for ((ci, cell) in row.withIndex()) {
                val c = norm(cell)
                if (c.isEmpty() || c.length > 40) continue
                val role = synonyms.entries.firstOrNull { (r, syns) -> r !in cols && syns.any { s -> c == s || c.startsWith("$s ") || c.endsWith(" $s") || c.replace(" ", "") == s.replace(" ", "") } }?.key
                if (role != null) cols[role] = ci
            }
            // "dr"/"cr" headers alone are ambiguous: only accept when both exist.
            val m = Mapping(ri, cols)
            val score = cols.size + (if (m.valid) 3 else 0)
            if (score > bestScore && m.valid) { best = m; bestScore = score }
        }
        return best
    }

    private val dateFormats: List<DateTimeFormatter> = listOf(
        "dd/MM/yyyy", "dd-MM-yyyy", "dd.MM.yyyy", "dd/MM/yy", "dd-MM-yy", "d/M/yyyy", "d/M/yy", "d-M-yyyy",
        "dd-MMM-yyyy", "dd MMM yyyy", "dd-MMM-yy", "dd MMM yy", "d MMM yyyy", "yyyy-MM-dd", "yyyy/MM/dd", "dd MMMM yyyy",
    ).map { DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern(it).toFormatter(Locale.ENGLISH) }

    fun parseDate(raw: String): LocalDate? {
        val s = raw.trim().substringBefore(' ').let { if (Regex("""^\d{1,2}[ -][A-Za-z]{3}""").containsMatchIn(raw.trim())) raw.trim().take(11) else it }
        s.toDoubleOrNull()?.let { serial -> if (serial in 20000.0..80000.0) return LocalDate.of(1899, 12, 30).plusDays(serial.toLong()) }
        for (f in dateFormats) runCatching { return LocalDate.parse(s, f) }
        for (f in dateFormats) runCatching { return LocalDate.parse(raw.trim(), f) }
        return null
    }

    /** "1,23,456.78", "₹ 1,234", "(1,234.00)", "-500", "1,234.00 Dr" → minor units and an optional sign hint. */
    fun parseAmount(raw: String): Pair<Long, Boolean?>? {
        var s = raw.trim()
        if (s.isEmpty() || s == "-" || s == "--") return null
        var neg: Boolean? = null
        val upper = s.uppercase()
        if (upper.endsWith("DR")) { neg = true; s = s.dropLast(2) } else if (upper.endsWith("CR")) { neg = false; s = s.dropLast(2) }
        if (s.trim().startsWith("(") && s.trim().endsWith(")")) { neg = true; s = s.trim().removeSurrounding("(", ")") }
        s = s.replace(Regex("""[₹,\s]|INR|Rs\.?""", RegexOption.IGNORE_CASE), "")
        if (s.startsWith("-")) { neg = true; s = s.drop(1) } else if (s.startsWith("+")) { neg = false; s = s.drop(1) }
        val v = s.toBigDecimalOrNull() ?: return null
        val minor = v.movePointRight(2).setScale(0, java.math.RoundingMode.HALF_UP).toLong()
        return minor to neg
    }

    fun parse(rows: List<List<String>>, mapping: Mapping): ParsedStatement {
        val lines = ArrayList<StatementLine>(); val skipped = ArrayList<Pair<Int, String>>()
        fun cell(r: List<String>, role: Role) = mapping.columns[role]?.let { r.getOrNull(it) }?.trim().orEmpty()
        for (ri in (mapping.headerRow + 1) until rows.size) {
            val r = rows[ri]
            val dateRaw = cell(r, Role.DATE)
            val date = parseDate(dateRaw)
            if (date == null) {
                if (r.any { it.isNotBlank() } && dateRaw.isNotBlank()) skipped += ri to "Not a transaction row (\"${dateRaw.take(30)}\")"
                continue
            }
            var amount: Long? = null; var debit: Boolean? = null
            val d = parseAmount(cell(r, Role.DEBIT))?.first?.takeIf { it != 0L }
            val c = parseAmount(cell(r, Role.CREDIT))?.first?.takeIf { it != 0L }
            when {
                d != null && c == null -> { amount = d; debit = true }
                c != null && d == null -> { amount = c; debit = false }
                d != null && c != null -> { skipped += ri to "Both debit and credit filled"; continue }
                else -> parseAmount(cell(r, Role.AMOUNT))?.let { (a, neg) ->
                    amount = a
                    val ind = cell(r, Role.DRCR).uppercase()
                    debit = when { ind.startsWith("D") -> true; ind.startsWith("C") -> false; neg != null -> neg; else -> null }
                }
            }
            val a = amount
            val dir = debit
            if (a == null || a == 0L) { skipped += ri to "No amount"; continue }
            if (dir == null) { skipped += ri to "Can't tell debit from credit (map a Dr/Cr column)"; continue }
            lines += StatementLine(ri, date, cell(r, Role.DESCRIPTION).ifEmpty { "(no description)" }, kotlin.math.abs(a), dir,
                parseAmount(cell(r, Role.BALANCE))?.let { (b, neg) -> if (neg == true) -b else b }, cell(r, Role.REFERENCE).ifEmpty { null })
        }
        return ParsedStatement(lines, skipped, mapping)
    }

    data class BalanceCheck(val checked: Int, val breaks: List<Int>, val opening: Long?, val closing: Long?) {
        val ok get() = checked > 0 && breaks.isEmpty()
    }

    /**
     * Running-balance validation: each row's balance must equal the previous balance ± its amount.
     * Works for statements sorted either way. Breaks point at missing or mis-read rows.
     */
    fun checkBalances(p: ParsedStatement, creditCard: Boolean = false): BalanceCheck {
        val withBal = p.lines.filter { it.balanceMinor != null }
        if (withBal.size < 2) return BalanceCheck(0, emptyList(), null, null)
        fun step(prev: Long, l: StatementLine): Long {
            // Bank: debit lowers the balance. Card statements show amount owed: a purchase raises it.
            val sign = if (creditCard) (if (l.debit) 1 else -1) else (if (l.debit) -1 else 1)
            return prev + sign * l.amountMinor
        }
        fun count(seq: List<StatementLine>): List<Int> = seq.zipWithNext().filter { (a, b) -> step(a.balanceMinor!!, b) != b.balanceMinor }.map { it.second.index }
        val forward = count(withBal)
        val backward = count(withBal.reversed())
        val breaks = if (backward.size < forward.size) backward else forward
        val ordered = if (backward.size < forward.size) withBal.reversed() else withBal
        val first = ordered.first()
        val opening = first.balanceMinor!! - (if (creditCard) (if (first.debit) 1 else -1) else (if (first.debit) -1 else 1)) * first.amountMinor
        return BalanceCheck(withBal.size - 1, breaks, opening, ordered.last().balanceMinor)
    }

    data class Chosen(val sheet: String, val rows: List<List<String>>, val parsed: ParsedStatement, val otherSheets: List<String>)

    /** Picks the worksheet holding the transactions: the one with recognisable columns and the most transaction rows. */
    fun choose(sheets: List<StatementReader.Sheet>): Chosen? {
        val cands = sheets.mapNotNull { sh -> detect(sh.rows)?.let { m -> Triple(sh, m, parse(sh.rows, m)) } }.filter { it.third.lines.isNotEmpty() }
        val best = cands.maxByOrNull { it.third.lines.size } ?: return null
        return Chosen(best.first.name, best.first.rows, best.third, sheets.map { it.name }.filter { it != best.first.name })
    }

    /** Rows that appear twice in the same statement (same date, amount, direction, description and reference). */
    fun repeatedRows(p: ParsedStatement): List<StatementLine> =
        p.lines.groupBy { listOf(it.date, it.amountMinor, it.debit, it.description, it.reference) }.values.filter { it.size > 1 }.flatMap { it.drop(1) }
}
