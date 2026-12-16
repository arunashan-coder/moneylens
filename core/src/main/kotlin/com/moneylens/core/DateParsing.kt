package com.moneylens.core

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/** Extracts the transaction date (and time when present) from Indian SMS wording. */
object DateParsing {
    val IST: ZoneId = ZoneId.of("Asia/Kolkata")

    private val months = mapOf(
        "jan" to 1, "feb" to 2, "mar" to 3, "apr" to 4, "may" to 5, "jun" to 6,
        "jul" to 7, "aug" to 8, "sep" to 9, "sept" to 9, "oct" to 10, "nov" to 11, "dec" to 12,
    )

    private val isoDate = Regex("""\b(20\d{2})-(\d{1,2})-(\d{1,2})""")
    private val numDate = Regex("""\b(\d{1,2})[-/.](\d{1,2})[-/.](\d{2}|\d{4})\b""")
    private val monDate = Regex("""(?i)\b(\d{1,2})[-\s/]?(jan|feb|mar|apr|may|jun|jul|aug|sept?|oct|nov|dec)[a-z]*[-\s/,]?\s?(\d{2}|\d{4})\b""")
    data class Result(val epochMillis: Long, val fromMessage: Boolean)

    /**
     * Returns the message date if found and plausible (not more than 2 days after receipt and
     * not more than 400 days before), otherwise the receipt time.
     */
    fun extract(body: String, receivedAt: Long): Result {
        val received = ZonedDateTime.ofInstant(java.time.Instant.ofEpochMilli(receivedAt), IST)
        val date: LocalDate? = findDate(body)
        if (date == null) return Result(receivedAt, false)
        val t = findTime(body, date)
        val ldt = if (t != null) LocalDateTime.of(date, t)
        else if (date == received.toLocalDate()) received.toLocalDateTime()
        else LocalDateTime.of(date, LocalTime.NOON)
        val millis = ldt.atZone(IST).toInstant().toEpochMilli()
        val maxFuture = receivedAt + 2L * 86_400_000
        val maxPast = receivedAt - 400L * 86_400_000
        return if (millis in maxPast..maxFuture) Result(millis, true) else Result(receivedAt, false)
    }

    fun findDate(body: String): LocalDate? {
        isoDate.find(body)?.let { m ->
            return safeDate(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt())
        }
        monDate.find(body)?.let { m ->
            val mon = months[m.groupValues[2].lowercase().take(4).let { if (it == "sept") it else it.take(3) }] ?: return@let
            return safeDate(year(m.groupValues[3]), mon, m.groupValues[1].toInt())
        }
        numDate.find(body)?.let { m ->
            // Indian convention: day first
            return safeDate(year(m.groupValues[3]), m.groupValues[2].toInt(), m.groupValues[1].toInt())
        }
        return null
    }

    private fun findTime(body: String, date: LocalDate): LocalTime? {
        // Avoid reading parts of dates/amounts as times: require a colon-separated pair.
        val m = Regex("""(?<![\d\-/])\b([01]?\d|2[0-3]):([0-5]\d)(?::([0-5]\d))?\s*(am|pm|AM|PM)?""").find(body) ?: return null
        var h = m.groupValues[1].toInt()
        val min = m.groupValues[2].toInt()
        val sec = m.groupValues[3].toIntOrNull() ?: 0
        val ampm = m.groupValues[4].lowercase()
        if (ampm == "pm" && h < 12) h += 12
        if (ampm == "am" && h == 12) h = 0
        return LocalTime.of(h, min, sec)
    }

    private fun year(y: String): Int = if (y.length == 2) 2000 + y.toInt() else y.toInt()

    private fun safeDate(y: Int, m: Int, d: Int): LocalDate? =
        try { LocalDate.of(y, m, d) } catch (e: Exception) { null }

    fun toLocalDate(epochMillis: Long): LocalDate =
        java.time.Instant.ofEpochMilli(epochMillis).atZone(IST).toLocalDate()
}
