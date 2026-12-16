package com.moneylens.core

import java.time.Instant
import java.time.LocalDate
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * Chooses the time buckets for a trend chart from the selected period:
 * a day → hours, a week → weekdays, a month → dates, a quarter → weeks, up to two years → months,
 * longer → years. "Lifetime" starts at the first transaction rather than the year 2000.
 */
object Trend {
    enum class Granularity(val caption: String) { HOUR("by hour"), DAY("by day"), WEEK("by week"), MONTH("by month"), YEAR("by year") }

    data class Bucket(val label: String, val startMillis: Long, val endMillis: Long)

    data class Axis(val granularity: Granularity, val buckets: List<Bucket>, val labelEvery: Int) {
        /** Index of the bucket holding [millis], or -1. Buckets are contiguous and sorted. */
        fun indexOf(millis: Long): Int {
            var lo = 0; var hi = buckets.size - 1
            while (lo <= hi) {
                val mid = (lo + hi) ushr 1
                val b = buckets[mid]
                when {
                    millis < b.startMillis -> hi = mid - 1
                    millis >= b.endMillis -> lo = mid + 1
                    else -> return mid
                }
            }
            return -1
        }
    }

    /** A range longer than ten years is treated as "lifetime" and trimmed to the data. */
    private const val LIFETIME_DAYS = 3660L

    fun axis(range: DateRange, earliestDataMillis: Long? = null): Axis {
        val end = range.endExclusive
        var start = range.start
        if (range.days > LIFETIME_DAYS) {
            start = earliestDataMillis?.let { Instant.ofEpochMilli(it).atZone(DateParsing.IST).toLocalDate().withDayOfMonth(1) }
                ?: end.minusMonths(12).withDayOfMonth(1)
            if (!start.isBefore(end)) start = end.minusDays(1)
        }
        val days = ChronoUnit.DAYS.between(start, end)
        return when {
            days <= 2 -> hours(start, end)
            days <= 7 -> daily(start, end, weekdays = true)
            days <= 31 -> daily(start, end, weekdays = false)
            days <= 120 -> weekly(start, end)
            days <= 760 -> monthly(start, end)
            else -> yearly(start, end)
        }
    }

    private fun ms(d: LocalDate) = d.atStartOfDay(DateParsing.IST).toInstant().toEpochMilli()

    private fun hours(start: LocalDate, end: LocalDate): Axis {
        val out = ArrayList<Bucket>()
        var t = start.atStartOfDay(DateParsing.IST)
        val stop = end.atStartOfDay(DateParsing.IST)
        while (t.isBefore(stop)) {
            val n = t.plusHours(1)
            val h = t.hour
            val label = when { h == 0 -> "12a"; h < 12 -> "${h}a"; h == 12 -> "12p"; else -> "${h - 12}p" }
            out += Bucket(label, t.toInstant().toEpochMilli(), n.toInstant().toEpochMilli())
            t = n
        }
        return Axis(Granularity.HOUR, out, labelEvery = if (out.size > 24) 6 else 3)
    }

    private fun daily(start: LocalDate, end: LocalDate, weekdays: Boolean): Axis {
        val out = ArrayList<Bucket>()
        var d = start
        while (d.isBefore(end)) {
            val label = if (weekdays) d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.ENGLISH) else d.dayOfMonth.toString()
            out += Bucket(label, ms(d), ms(d.plusDays(1)))
            d = d.plusDays(1)
        }
        return Axis(Granularity.DAY, out, labelEvery = if (weekdays) 1 else 7)
    }

    private fun weekly(start: LocalDate, end: LocalDate): Axis {
        val out = ArrayList<Bucket>()
        var d = start
        while (d.isBefore(end)) {
            val n = minOf(d.plusDays(7), end)
            out += Bucket("${d.dayOfMonth} ${d.month.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)}", ms(d), ms(n))
            d = n
        }
        return Axis(Granularity.WEEK, out, labelEvery = ((out.size + 4) / 5).coerceAtLeast(1))
    }

    private fun monthly(start: LocalDate, end: LocalDate): Axis {
        val out = ArrayList<Bucket>()
        var m = start.withDayOfMonth(1)
        val spansYears = start.year != end.minusDays(1).year
        while (m.isBefore(end)) {
            val n = m.plusMonths(1)
            val name = m.month.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)
            val label = if (spansYears && out.size > 0 && m.monthValue == 1 || spansYears && out.isEmpty()) "$name ${m.year % 100}" else name
            out += Bucket(label, ms(maxOf(m, start)), ms(minOf(n, end)))
            m = n
        }
        return Axis(Granularity.MONTH, out, labelEvery = ((out.size + 11) / 12).coerceAtLeast(1))
    }

    private fun yearly(start: LocalDate, end: LocalDate): Axis {
        val out = ArrayList<Bucket>()
        var y = start.withDayOfYear(1)
        while (y.isBefore(end)) {
            val n = y.plusYears(1)
            out += Bucket(y.year.toString(), ms(maxOf(y, start)), ms(minOf(n, end)))
            y = n
        }
        return Axis(Granularity.YEAR, out, labelEvery = ((out.size + 9) / 10).coerceAtLeast(1))
    }
}
