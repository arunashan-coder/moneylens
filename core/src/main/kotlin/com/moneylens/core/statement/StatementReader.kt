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

    fun read(bytes: ByteArray, fileName: String): List<List<String>> {
        if (bytes.size > MAX_BYTES) throw Unsupported("The file is larger than 20 MB.")
        val lower = fileName.lowercase()
        return when {
            bytes.size >= 4 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte() -> readXlsx(bytes)
            lower.endsWith(".xls") -> throw Unsupported("Old Excel (.xls) files can't be read. Open it in Excel or Google Sheets and save as .xlsx or .csv.")
            lower.endsWith(".pdf") || (bytes.size > 4 && String(bytes, 0, 4, Charsets.ISO_8859_1) == "%PDF") ->
                throw Unsupported("PDF statements aren't supported yet. Download the statement as CSV or Excel from your bank.")
            else -> readCsv(String(bytes, Charsets.UTF_8).removePrefix("\uFEFF"))
        }
    }

    // ------------------------------------------------------------------ CSV
    fun readCsv(text: String): List<List<String>> {
        val lines = text.lineSequence().take(50).toList()
        val delim = listOf(',', ';', '\t', '|').maxByOrNull { d -> lines.sumOf { l -> l.count { it == d } } } ?: ','
        val rows = ArrayList<List<String>>()
        val cell = StringBuilder(); var row = ArrayList<String>(); var quoted = false; var i = 0
        while (i < text.length) {
            val ch = text[i]
            if (quoted) {
                if (ch == '"') { if (i + 1 < text.length && text[i + 1] == '"') { cell.append('"'); i++ } else quoted = false } else cell.append(ch)
            } else when (ch) {
                '"' -> quoted = true
                delim -> { row += cell.toString().trim(); cell.setLength(0) }
                '\n', '\r' -> {
                    if (ch == '\r' && i + 1 < text.length && text[i + 1] == '\n') i++
                    row += cell.toString().trim(); cell.setLength(0)
                    if (row.any { it.isNotEmpty() }) rows += row
                    row = ArrayList()
                    if (rows.size > MAX_ROWS) throw Unsupported("More than $MAX_ROWS rows.")
                }
                else -> cell.append(ch)
            }
            i++
        }
        row += cell.toString().trim(); if (row.any { it.isNotEmpty() }) rows += row
        return rows
    }

    // ------------------------------------------------------------------ XLSX (first worksheet)
    fun readXlsx(bytes: ByteArray): List<List<String>> {
        val files = HashMap<String, String>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { z ->
            var total = 0L
            while (true) {
                val e = z.nextEntry ?: break
                if (e.name == "xl/sharedStrings.xml" || e.name == "xl/workbook.xml" || e.name.startsWith("xl/worksheets/sheet") || e.name == "xl/_rels/workbook.xml.rels") {
                    val data = z.readBytes(); total += data.size
                    if (total > 200L * 1024 * 1024) throw Unsupported("The spreadsheet expands to more than 200 MB.")
                    files[e.name] = String(data, Charsets.UTF_8)
                }
            }
        }
        val shared = files["xl/sharedStrings.xml"]?.let { xml ->
            Regex("""<si>(.*?)</si>""", RegexOption.DOT_MATCHES_ALL).findAll(xml).map { si ->
                Regex("""<t[^>]*>(.*?)</t>""", RegexOption.DOT_MATCHES_ALL).findAll(si.groupValues[1]).joinToString("") { unescape(it.groupValues[1]) }
            }.toList()
        } ?: emptyList()
        val sheetName = files.keys.filter { it.startsWith("xl/worksheets/sheet") }.minByOrNull { it.filter(Char::isDigit).toIntOrNull() ?: 99 }
            ?: throw Unsupported("No worksheet found in the file.")
        val sheet = files[sheetName]!!
        val rows = ArrayList<List<String>>()
        for (r in Regex("""<row[^>]*>(.*?)</row>""", RegexOption.DOT_MATCHES_ALL).findAll(sheet)) {
            val cells = sortedMapOf<Int, String>()
            for (c in Regex("""<c\s([^>]*?)(?:/>|>(.*?)</c>)""", RegexOption.DOT_MATCHES_ALL).findAll(r.groupValues[1])) {
                val attrs = c.groupValues[1]; val inner = c.groupValues[2]
                val ref = Regex("""r="([A-Z]+)\d+"""").find(attrs)?.groupValues?.get(1) ?: continue
                val type = Regex("""t="(\w+)"""").find(attrs)?.groupValues?.get(1)
                val v = Regex("""<v>(.*?)</v>""", RegexOption.DOT_MATCHES_ALL).find(inner)?.groupValues?.get(1)
                val text = when (type) {
                    "s" -> v?.toIntOrNull()?.let { shared.getOrNull(it) } ?: ""
                    "inlineStr" -> Regex("""<t[^>]*>(.*?)</t>""", RegexOption.DOT_MATCHES_ALL).findAll(inner).joinToString("") { unescape(it.groupValues[1]) }
                    "str" -> unescape(v ?: "")
                    else -> v ?: ""
                }
                cells[colIndex(ref)] = text.trim()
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
    private fun unescape(s: String) = s.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&")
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

    /** Rows that appear twice in the same statement (same date, amount, direction, description and reference). */
    fun repeatedRows(p: ParsedStatement): List<StatementLine> =
        p.lines.groupBy { listOf(it.date, it.amountMinor, it.debit, it.description, it.reference) }.values.filter { it.size > 1 }.flatMap { it.drop(1) }
}
