package com.moneylens.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/** Inclusive start date, exclusive end date (both IST calendar dates). */
data class DateRange(val start: LocalDate, val endExclusive: LocalDate, val label: String) {
    fun startMillis(): Long = start.atStartOfDay(DateParsing.IST).toInstant().toEpochMilli()
    fun endMillis(): Long = endExclusive.atStartOfDay(DateParsing.IST).toInstant().toEpochMilli()
    fun contains(epochMillis: Long) = epochMillis >= startMillis() && epochMillis < endMillis()
    val days: Long get() = java.time.temporal.ChronoUnit.DAYS.between(start, endExclusive)
}

enum class Period(val label: String) {
    TODAY("Today"), YESTERDAY("Yesterday"), THIS_WEEK("This week"), LAST_WEEK("Last week"),
    THIS_MONTH("This month"), LAST_MONTH("Previous month"), LAST_3_MONTHS("Last 3 months"),
    LAST_6_MONTHS("Last 6 months"), CALENDAR_YEAR("Calendar year"), FINANCIAL_YEAR("Financial year"),
    PREVIOUS_FINANCIAL_YEAR("Previous financial year"), LIFETIME("Lifetime");

    fun range(today: LocalDate = LocalDate.now(DateParsing.IST)): DateRange = when (this) {
        TODAY -> DateRange(today, today.plusDays(1), label)
        YESTERDAY -> DateRange(today.minusDays(1), today, label)
        THIS_WEEK -> today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).let { DateRange(it, it.plusDays(7), label) }
        LAST_WEEK -> today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).minusDays(7).let { DateRange(it, it.plusDays(7), label) }
        THIS_MONTH -> today.withDayOfMonth(1).let { DateRange(it, it.plusMonths(1), label) }
        LAST_MONTH -> today.withDayOfMonth(1).minusMonths(1).let { DateRange(it, it.plusMonths(1), label) }
        LAST_3_MONTHS -> DateRange(today.withDayOfMonth(1).minusMonths(2), today.withDayOfMonth(1).plusMonths(1), label)
        LAST_6_MONTHS -> DateRange(today.withDayOfMonth(1).minusMonths(5), today.withDayOfMonth(1).plusMonths(1), label)
        CALENDAR_YEAR -> DateRange(today.withDayOfYear(1), today.withDayOfYear(1).plusYears(1), label)
        FINANCIAL_YEAR -> fyStart(today).let { DateRange(it, it.plusYears(1), "FY ${it.year}-${(it.year + 1) % 100}") }
        PREVIOUS_FINANCIAL_YEAR -> fyStart(today).minusYears(1).let { DateRange(it, it.plusYears(1), "FY ${it.year}-${(it.year + 1) % 100}") }
        LIFETIME -> DateRange(LocalDate.of(2000, 1, 1), today.plusDays(1), label)
    }

    companion object {
        /** Indian financial year starts 1 April. */
        fun fyStart(d: LocalDate): LocalDate = if (d.monthValue >= 4) LocalDate.of(d.year, 4, 1) else LocalDate.of(d.year - 1, 4, 1)

        /**
         * For an incomplete current period, the comparable slice of the previous period
         * (e.g. 1-16 Nov when today is 16 Dec), so month-to-date comparisons are fair.
         */
        fun comparablePrevious(current: DateRange, today: LocalDate = LocalDate.now(DateParsing.IST)): DateRange {
            val prevStart = current.start.minusMonths(1)
            val elapsed = java.time.temporal.ChronoUnit.DAYS.between(current.start, minOf(today.plusDays(1), current.endExclusive))
            val prevEnd = minOf(prevStart.plusDays(elapsed), current.start)
            return DateRange(prevStart, prevEnd, "Same days last month")
        }
    }
}
