package com.moneylens.core.security

/**
 * Spreadsheet formula-injection protection (CWE-1236). Text that begins with a formula trigger is
 * prefixed with an apostrophe so Excel, Sheets and LibreOffice treat it as text. Merchant names and
 * SMS text come from untrusted senders, so every exported text cell passes through here.
 */
object ExportSafety {
    private val triggers = setOf('=', '+', '-', '@', '\t', '\r', '＝', '＋', '－', '＠')

    fun cell(value: String?): String? {
        if (value == null) return null
        val v = value.trimStart(' ')
        return if (v.isNotEmpty() && v[0] in triggers) "'$value" else value
    }

    /** CSV field: formula-neutralised, then quoted when needed. */
    fun csvField(value: String?): String {
        val v = cell(value) ?: ""
        return if (v.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"" + v.replace("\"", "\"\"") + "\"" else v
    }
}
