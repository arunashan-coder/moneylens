package com.moneylens.core

import java.time.LocalDate
import java.time.Month

/**
 * Turns a plain-English question into a structured, deterministic query. The app executes the
 * query against the local database and computes all totals itself; no AI arithmetic is involved.
 */
object QueryParser {

    data class Query(
        val text: String = "",
        val categoryPrefixes: Set<String> = emptySet(),
        val eventTypes: Set<EventType> = emptySet(),
        val merchantContains: String? = null,
        val minMinor: Long? = null,
        val maxMinor: Long? = null,
        val range: DateRange? = null,
        val compareRange: DateRange? = null,
        val weekendOnly: Boolean = false,
        val direction: Direction? = null,
        val wantsTotal: Boolean = false,
        val topMerchants: Boolean = false,
        val interpretation: List<String> = emptyList(),
    )

    private val categoryWords: List<Pair<Regex, Set<String>>> = listOf(
        Regex("""\b(petrol|fuel|diesel|cng)\b""") to setOf("transport.fuel"),
        Regex("""\b(car|automobile|vehicle)\b""") to setOf("transport", "commitments.car_loan"),
        Regex("""\b(restaurant|restaurants|dining|eating out)\b""") to setOf("food.restaurants", "food.cafes"),
        Regex("""\b(food delivery|swiggy|zomato)\b""") to setOf("food.delivery"),
        Regex("""\b(grocer(y|ies))\b""") to setOf("household.groceries"),
        Regex("""\b(subscriptions?|streaming)\b""") to setOf("food.streaming", "other.tech_subs", "other.digital", "family.edu_subscriptions"),
        Regex("""\b(technology|tech) subscriptions?\b""") to setOf("other.tech_subs", "other.digital"),
        Regex("""\b(electricity|power bill)\b""") to setOf("household.electricity"),
        Regex("""\b(household)\b""") to setOf("household"),
        Regex("""\b(health|medical|medicine|hospital|doctor)\b""") to setOf("other.healthcare"),
        Regex("""\b(travel|holiday|flight|trip)\b""") to setOf("other.travel"),
        Regex("""\b(shopping)\b""") to setOf("other.shopping", "other.clothing"),
        Regex("""\b(insurance|premium)\b""") to setOf("commitments.insurance", "transport.insurance"),
        Regex("""\b(charity|donation|donations)\b""") to setOf("other.charity"),
        Regex("""\b(education|school|college|tuition)\b""") to setOf("family.school_fees", "family.college_fees", "family.tuition"),
        Regex("""\b(entertainment|movies?)\b""") to setOf("food"),
    )

    private val months = Month.values().associateBy { it.name.lowercase() } +
        Month.values().associateBy { it.name.lowercase().take(3) }

    fun parse(input: String, today: LocalDate = LocalDate.now(DateParsing.IST)): Query {
        val text = input.lowercase().replace("₹", " rs ").replace(Regex("""\s+"""), " ").trim()
        val notes = mutableListOf<String>()
        var q = Query(text = input)

        val cats = categoryWords.filter { it.first.containsMatchIn(text) }.flatMap { it.second }.toSet()
        if (cats.isNotEmpty()) { q = q.copy(categoryPrefixes = cats); notes += "Categories: " + cats.joinToString { Categories.name(it) } }

        when {
            Regex("""\b(invest|investment|investments|sip|sips|mutual fund)""").containsMatchIn(text) -> { q = q.copy(eventTypes = setOf(EventType.INVESTMENT)); notes += "Investment contributions" }
            Regex("""\b(emi|emis|loan|loans|debt)\b""").containsMatchIn(text) -> { q = q.copy(eventTypes = setOf(EventType.DEBT_REPAYMENT)); notes += "Loan and EMI repayments" }
            Regex("""\b(family|wife|husband|son|daughter|mother|father|parents)\b""").containsMatchIn(text) -> {
                q = q.copy(eventTypes = setOf(EventType.PEOPLE_TRANSFER), categoryPrefixes = q.categoryPrefixes + "family"); notes += "Transfers to family / people"
            }
            Regex("""\b(income|earned|salary|received)\b""").containsMatchIn(text) -> { q = q.copy(direction = Direction.CREDIT); notes += "Money received" }
            Regex("""\b(spent|spend|spending|expense|expenses|expenditure|paid|payments?)\b""").containsMatchIn(text) && q.eventTypes.isEmpty() -> {
                q = q.copy(direction = Direction.DEBIT); notes += "Money spent"
            }
        }

        Regex("""\b(?:to|towards|at|from)\s+([a-z][a-z0-9 .&]{1,30}?)(?:\s+(?:this|last|in|during|since|above|over|below|under|for)\b|$|\?)""").find(text)?.let { m ->
            val name = m.groupValues[1].trim()
            if (name !in setOf("my", "my family", "family", "me", "date", "the") && !name.startsWith("my ")) {
                q = q.copy(merchantContains = name); notes += "Merchant or person contains \"$name\""
            }
        }
        Regex("""\b(?:payments?|transactions?) (?:made )?to ([a-z][a-z0-9 .&]{1,30})""").find(text)?.let { m ->
            q = q.copy(merchantContains = m.groupValues[1].trim().removeSuffix("?")); notes += "Merchant contains \"${q.merchantContains}\""
        }

        fun amt(s: String): Long? {
            val t = s.replace(",", "").trim()
            val lakh = Regex("""^([\d.]+)\s*(lakh|lac|l)$""").find(t)
            if (lakh != null) return lakh.groupValues[1].toBigDecimal().multiply(10_000_000.toBigDecimal()).toLong()
            val k = Regex("""^([\d.]+)\s*k$""").find(t)
            if (k != null) return k.groupValues[1].toBigDecimal().multiply(100_000.toBigDecimal()).toLong()
            return Money.parseMinor(t)
        }
        val num = """(?:rs\.?\s*|inr\s*)?([\d,]+(?:\.\d+)?\s*(?:lakh|lac|k)?)"""
        Regex("""\b(?:above|over|more than|greater than|exceeding|>)\s*$num""").find(text)?.let { m ->
            amt(m.groupValues[1])?.let { q = q.copy(minMinor = it); notes += "Amount above ${Money.format(it)}" }
        }
        Regex("""\b(?:below|under|less than|<)\s*$num""").find(text)?.let { m ->
            amt(m.groupValues[1])?.let { q = q.copy(maxMinor = it); notes += "Amount below ${Money.format(it)}" }
        }

        if (Regex("""\bweekends?\b""").containsMatchIn(text)) { q = q.copy(weekendOnly = true); notes += "Weekends only" }

        // Comparisons: "compare november and december"
        val monthNames = Regex("""\b(january|february|march|april|may|june|july|august|september|october|november|december|jan|feb|mar|apr|jun|jul|aug|sep|sept|oct|nov|dec)\b""")
            .findAll(text).map { it.value }.toList()
        fun monthRange(name: String): DateRange {
            val m = months[name.take(3)] ?: months[name]!!
            var y = today.year
            if (m.value > today.monthValue) y -= 1
            val s = LocalDate.of(y, m, 1)
            return DateRange(s, s.plusMonths(1), "${m.name.lowercase().replaceFirstChar { it.uppercase() }} $y")
        }
        val range: DateRange? = when {
            Regex("""\bcompare\b""").containsMatchIn(text) && monthNames.size >= 2 -> {
                val a = monthRange(monthNames[0]); val b = monthRange(monthNames[1])
                q = q.copy(compareRange = b); notes += "Comparing ${a.label} with ${b.label}"; a
            }
            Regex("""\b(last|past) (six|6) months\b""").containsMatchIn(text) -> Period.LAST_6_MONTHS.range(today)
            Regex("""\b(last|past) (three|3) months\b""").containsMatchIn(text) -> Period.LAST_3_MONTHS.range(today)
            Regex("""\b(last|past) (twelve|12) months|last one year|past year|last year\b""").containsMatchIn(text) &&
                !Regex("""\blast calendar year\b""").containsMatchIn(text) ->
                DateRange(today.withDayOfMonth(1).minusMonths(11), today.withDayOfMonth(1).plusMonths(1), "Last 12 months")
            Regex("""\bthis (financial|fiscal) year|\bthis fy\b""").containsMatchIn(text) -> Period.FINANCIAL_YEAR.range(today)
            Regex("""\b(last|previous) (financial|fiscal) year|\blast fy\b""").containsMatchIn(text) -> Period.PREVIOUS_FINANCIAL_YEAR.range(today)
            Regex("""\bthis year\b""").containsMatchIn(text) -> Period.CALENDAR_YEAR.range(today)
            Regex("""\bthis month\b""").containsMatchIn(text) -> Period.THIS_MONTH.range(today)
            Regex("""\b(last|previous) month\b""").containsMatchIn(text) -> Period.LAST_MONTH.range(today)
            Regex("""\bthis week\b""").containsMatchIn(text) -> Period.THIS_WEEK.range(today)
            Regex("""\blast week\b""").containsMatchIn(text) -> Period.LAST_WEEK.range(today)
            Regex("""\btoday\b""").containsMatchIn(text) -> Period.TODAY.range(today)
            Regex("""\byesterday\b""").containsMatchIn(text) -> Period.YESTERDAY.range(today)
            monthNames.isNotEmpty() -> monthRange(monthNames[0])
            else -> null
        }
        if (range != null) { q = q.copy(range = range); if (q.compareRange == null) notes += "Period: ${range.label}" }
        else { notes += "Period: all time" }

        if (Regex("""\b(how much|total|sum)\b""").containsMatchIn(text)) q = q.copy(wantsTotal = true)
        if (Regex("""\b(which merchants|top merchants|most money|biggest merchants|received the most)\b""").containsMatchIn(text)) {
            q = q.copy(topMerchants = true, direction = Direction.DEBIT); notes += "Ranking merchants by amount"
        }
        return q.copy(interpretation = notes)
    }
}
