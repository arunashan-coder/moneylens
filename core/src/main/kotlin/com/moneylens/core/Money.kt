package com.moneylens.core

/**
 * All money in MoneyLens is held as Long minor units (paise for INR).
 * Floating point is never used for ledger arithmetic.
 */
object Money {

    /** Parses "2,26,726.00", "2528.0", "1,078" into minor units. Returns null when not a valid amount. */
    fun parseMinor(text: String): Long? {
        val cleaned = text.trim().replace(",", "").replace(" ", "")
        if (cleaned.isEmpty()) return null
        if (!Regex("""^\d+(\.\d{1,2})?$""").matches(cleaned)) return null
        val parts = cleaned.split(".")
        val whole = parts[0].toLongOrNull() ?: return null
        val frac = if (parts.size > 1) parts[1].padEnd(2, '0').take(2).toLong() else 0L
        if (whole > 9_999_999_999L) return null // > ₹999 crore: treat as parse error, not a transaction
        return whole * 100 + frac
    }

    /** Formats minor units in Indian digit grouping: 22672600 -> "₹2,26,726". Paise shown only when non-zero. */
    fun format(minor: Long, currency: String = "INR", showPaise: Boolean = false): String {
        val negative = minor < 0
        val abs = kotlin.math.abs(minor)
        val whole = abs / 100
        val paise = abs % 100
        val grouped = groupIndian(whole)
        val symbol = when (currency) {
            "INR" -> "₹"
            "USD" -> "$"
            "EUR" -> "€"
            "GBP" -> "£"
            else -> "$currency "
        }
        val p = if (showPaise || paise != 0L) "." + paise.toString().padStart(2, '0') else ""
        return (if (negative) "-" else "") + symbol + grouped + p
    }

    fun groupIndian(n: Long): String {
        val s = n.toString()
        if (s.length <= 3) return s
        val last3 = s.takeLast(3)
        var rest = s.dropLast(3)
        val groups = ArrayList<String>()
        while (rest.length > 2) {
            groups.add(0, rest.takeLast(2))
            rest = rest.dropLast(2)
        }
        if (rest.isNotEmpty()) groups.add(0, rest)
        return groups.joinToString(",") + "," + last3
    }
}
