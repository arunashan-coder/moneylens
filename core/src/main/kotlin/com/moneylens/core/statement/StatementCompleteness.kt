package com.moneylens.core.statement

import java.time.LocalDate

/**
 * Separate checks of a statement's completeness. Internally consistent running balances alone do NOT establish
 * that no rows are missing (a whole run of rows can be absent at the start or end, or the file can be a partial
 * export), so "verified complete" requires the statement's own stated figures to agree with the imported rows.
 */
object StatementCompleteness {
    enum class Status { PASS, FAIL, NOT_AVAILABLE }
    enum class Verdict { VERIFIED_COMPLETE, CONSISTENT_UNVERIFIED, INCONSISTENT, NO_BALANCE }

    data class Check(val name: String, val status: Status, val detail: String)
    data class Report(val verdict: Verdict, val checks: List<Check>, val message: String)

    data class Facts(
        val opening: Long? = null, val closing: Long? = null,
        val totalDebits: Long? = null, val totalCredits: Long? = null,
        val debitCount: Int? = null, val creditCount: Int? = null,
        val periodFrom: LocalDate? = null, val periodTo: LocalDate? = null,
        val accountNumbers: List<String> = emptyList(),
    )

    const val CONSISTENT_MESSAGE = "Running balances are internally consistent across the imported rows. Statement completeness has not been independently verified."

    private fun norm(s: String) = s.lowercase().replace(Regex("""[\s._:]+"""), " ").trim()
    private val labels = mapOf(
        "opening" to listOf("opening balance", "opening bal", "balance b/f", "balance brought forward", "brought forward", "previous balance"),
        "closing" to listOf("closing balance", "closing bal", "balance c/f", "balance carried forward", "carried forward"),
        "debits" to listOf("total debits", "total debit", "total withdrawals", "total withdrawal", "debits", "withdrawals", "total dr"),
        "credits" to listOf("total credits", "total credit", "total deposits", "total deposit", "credits", "deposits", "total cr"),
        "drcount" to listOf("dr count", "debit count", "no of debits", "number of debits", "debit txns"),
        "crcount" to listOf("cr count", "credit count", "no of credits", "number of credits", "credit txns"),
    )

    /** Reads stated figures from the rows that are not transactions (title block, summary box, footer). */
    fun facts(rows: List<List<String>>, p: ParsedStatement): Facts {
        val txnRows = p.lines.map { it.index }.toSet() + p.mapping.headerRow
        val found = HashMap<String, String>()
        val accounts = ArrayList<String>()
        var from: LocalDate? = null; var to: LocalDate? = null
        for ((ri, row) in rows.withIndex()) {
            if (ri in txnRows) continue
            val text = row.joinToString(" ")
            Regex("""(?i)(?:a/?c|account)(?:\s*(?:no|number|num))?\.?\s*[:\-]?\s*([0-9Xx*]{4,20})""").findAll(text).forEach { accounts += it.groupValues[1] }
            Regex("""(?i)(?:from|period)\D{0,25}?(\d{1,2}[-/ ][A-Za-z0-9]{2,9}[-/ ]\d{2,4})\s*(?:to|-|till)\W{0,5}(\d{1,2}[-/ ][A-Za-z0-9]{2,9}[-/ ]\d{2,4})""").find(text)?.let { m ->
                from = from ?: StatementParser.parseDate(m.groupValues[1]); to = to ?: StatementParser.parseDate(m.groupValues[2])
            }
            for ((ci, cell) in row.withIndex()) {
                val c = norm(cell)
                if (c.isEmpty() || c.length > 40) continue
                val key = labels.entries.firstOrNull { (_, syn) -> syn.any { c == it || c.startsWith("$it ") } }?.key ?: continue
                if (key in found) continue
                // Value: the next cell on the same row, else the cell below (summary tables put labels above values).
                val right = row.drop(ci + 1).firstOrNull { it.isNotBlank() }
                val below = rows.getOrNull(ri + 1)?.getOrNull(ci)?.takeIf { ri + 1 !in txnRows }
                val inline = Regex("""\(?-?\d[\d,]*(?:\.\d{1,2})?\)?(?:\s*(?:cr|dr)\b)?""", RegexOption.IGNORE_CASE).find(cell)?.value
                val v = listOfNotNull(right, below, inline).firstOrNull { StatementParser.parseAmount(it) != null } ?: continue
                found[key] = v
            }
        }
        fun amt(k: String) = found[k]?.let { StatementParser.parseAmount(it) }?.let { (a, neg) -> if (neg == true) -a else a }
        fun cnt(k: String) = found[k]?.replace(",", "")?.trim()?.toIntOrNull()
        return Facts(amt("opening"), amt("closing"), amt("debits")?.let { kotlin.math.abs(it) }, amt("credits")?.let { kotlin.math.abs(it) },
            cnt("drcount"), cnt("crcount"), from, to, accounts.distinct())
    }

    fun evaluate(p: ParsedStatement, balance: StatementParser.BalanceCheck, f: Facts, accountMask: String?, creditCard: Boolean): Report {
        val checks = ArrayList<Check>()
        val debits = p.debitsMinor; val credits = p.creditsMinor
        fun money(v: Long) = com.moneylens.core.Money.format(v)
        checks += when {
            balance.checked == 0 -> Check("Running balance", Status.NOT_AVAILABLE, "No running balance column")
            balance.ok -> Check("Running balance", Status.PASS, "Each row's balance follows from the previous row (${balance.checked} steps)")
            else -> Check("Running balance", Status.FAIL, "Breaks in ${balance.breaks.size} place(s)")
        }
        checks += when {
            accountMask == null -> Check("Account identity", Status.NOT_AVAILABLE, "No account selected")
            f.accountNumbers.isEmpty() -> Check("Account identity", Status.NOT_AVAILABLE, "No account number found in the file")
            f.accountNumbers.any { it.filter(Char::isDigit).endsWith(accountMask.filter(Char::isDigit)) } -> Check("Account identity", Status.PASS, "Account ending $accountMask appears in the statement")
            else -> Check("Account identity", Status.FAIL, "The statement shows a different account number")
        }
        val sign = if (creditCard) -1 else 1 // card statements show the amount owed: purchases raise it
        if (f.opening != null && f.closing != null) {
            val expected = f.opening + sign * (credits - debits)
            checks += if (expected == f.closing) Check("Opening + movements = closing", Status.PASS, "${money(f.opening)} → ${money(f.closing)}")
            else Check("Opening + movements = closing", Status.FAIL, "Stated closing ${money(f.closing)}, imported rows give ${money(expected)}")
        } else checks += Check("Opening + movements = closing", Status.NOT_AVAILABLE, "Opening or closing balance not stated in the file")
        if (f.opening != null && balance.opening != null) checks += Check("Stated opening balance", if (f.opening == balance.opening) Status.PASS else Status.FAIL,
            "Stated ${money(f.opening)}, first row implies ${money(balance.opening)}")
        if (f.closing != null && balance.closing != null) checks += Check("Stated closing balance", if (f.closing == balance.closing) Status.PASS else Status.FAIL,
            "Stated ${money(f.closing)}, last row shows ${money(balance.closing)}")
        checks += if (f.totalDebits != null || f.totalCredits != null) {
            val ok = (f.totalDebits == null || f.totalDebits == debits) && (f.totalCredits == null || f.totalCredits == credits)
            Check("Stated totals", if (ok) Status.PASS else Status.FAIL, "Imported: out ${money(debits)}, in ${money(credits)}" +
                (f.totalDebits?.let { "; stated out ${money(it)}" } ?: "") + (f.totalCredits?.let { "; stated in ${money(it)}" } ?: ""))
        } else Check("Stated totals", Status.NOT_AVAILABLE, "Totals not stated in the file")
        if (f.debitCount != null || f.creditCount != null) {
            val dc = p.lines.count { it.debit }; val cc = p.lines.count { !it.debit }
            val ok = (f.debitCount == null || f.debitCount == dc) && (f.creditCount == null || f.creditCount == cc)
            checks += Check("Transaction count", if (ok) Status.PASS else Status.FAIL, "Imported $dc debits / $cc credits" +
                (f.debitCount?.let { "; stated $it debits" } ?: "") + (f.creditCount?.let { "; stated $it credits" } ?: ""))
        } else checks += Check("Transaction count", Status.NOT_AVAILABLE, "Counts not stated in the file")
        checks += if (f.periodFrom != null && f.periodTo != null) {
            val inside = p.lines.all { !it.date.isBefore(f.periodFrom) && !it.date.isAfter(f.periodTo) }
            Check("Statement period", if (inside) Status.PASS else Status.FAIL, "Stated ${f.periodFrom} to ${f.periodTo}; rows ${p.from} to ${p.to}")
        } else Check("Statement period", Status.NOT_AVAILABLE, "Period not stated in the file")

        val failed = checks.filter { it.status == Status.FAIL }
        val pass = { n: String -> checks.any { it.name == n && it.status == Status.PASS } }
        val verdict = when {
            failed.isNotEmpty() -> Verdict.INCONSISTENT
            balance.checked == 0 -> Verdict.NO_BALANCE
            pass("Running balance") && pass("Account identity") && pass("Opening + movements = closing") -> Verdict.VERIFIED_COMPLETE
            else -> Verdict.CONSISTENT_UNVERIFIED
        }
        val message = when (verdict) {
            Verdict.VERIFIED_COMPLETE -> "Running balances are consistent, and the statement's own account number, opening and closing balances" +
                (if (pass("Stated totals")) ", totals" else "") + (if (pass("Transaction count")) ", transaction counts" else "") + " agree with the imported rows."
            Verdict.CONSISTENT_UNVERIFIED -> CONSISTENT_MESSAGE
            Verdict.INCONSISTENT -> "The statement does not add up: " + failed.joinToString("; ") { "${it.name.lowercase()}: ${it.detail}" } + ". The file may be partial, missing rows, or edited."
            Verdict.NO_BALANCE -> "The statement has no running balance column, so missing rows cannot be detected from the file. Statement completeness has not been independently verified."
        }
        return Report(verdict, checks, message)
    }
}
