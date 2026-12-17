package com.moneylens.core

/**
 * Turns hundreds of individual review items into a short list of decisions.
 * Items are grouped by what would make one answer correct for all of them (same merchant, same
 * payee/UPI ID, same sender and type), and each group gets a suggested answer with a confidence
 * and the reasons behind it. Uncertainty about WHAT KIND of movement it is (spending vs a payment
 * to a person vs a transfer) is kept apart from uncertainty about WHICH CATEGORY of spending.
 * Duplicates and suggested transfers are never grouped into one action: each needs its own decision.
 */
object BulkReview {
    enum class Kind(val label: String) {
        CATEGORY("Category unsure"),
        TYPE("Person or business?"),
        DUPLICATE("Possible duplicate"),
        TRANSFER("Own-account transfer?"),
        HELD("Held: not counted"),
    }

    data class Item(
        val id: Long,
        val displayName: String,
        val merchantKey: String?,
        val upiId: String?,
        val senderId: String?,
        val eventType: EventType,
        val categoryId: String,
        val direction: Direction,
        val amountMinor: Long,
        val reviewReason: String,
        val counterpartyIndividual: Boolean,
    )

    /** What the user has already decided: merchant overrides and hand-edited transactions. */
    data class Knowledge(
        val overrides: Map<String, Pair<String?, EventType?>> = emptyMap(),
        /** merchantKey → categories of transactions the user edited or confirmed. */
        val confirmed: Map<String, List<String>> = emptyMap(),
    )

    data class Suggestion(val categoryId: String?, val eventType: EventType?, val confidence: Int, val reasons: List<String>)

    data class Group(
        val key: String,
        val title: String,
        val kind: Kind,
        val items: List<Item>,
        val suggestion: Suggestion?,
    ) {
        val count get() = items.size
        /** Money whose meaning changes once this group is resolved. */
        val impactMinor get() = items.sumOf { it.amountMinor }
    }

    private fun kindOf(i: Item): Kind = when (i.reviewReason) {
        ReconcileEffects.Review.PROBABLE_DUPLICATE -> Kind.DUPLICATE
        ReconcileEffects.Review.TRANSFER_SUGGESTED -> Kind.TRANSFER
        ReconcileEffects.Review.SUSPECTED_SPAM, ReconcileEffects.Review.UNTRUSTED_SENDER -> Kind.HELD
        else -> if (i.counterpartyIndividual || i.eventType == EventType.PEOPLE_TRANSFER) Kind.TYPE else Kind.CATEGORY
    }

    private fun groupKey(i: Item): String =
        i.merchantKey?.takeIf { it.isNotBlank() } ?: i.upiId?.lowercase() ?: Merchants.key(i.displayName).ifBlank { "sender:${i.senderId}:${i.eventType}" }

    fun group(items: List<Item>, knowledge: Knowledge = Knowledge()): List<Group> {
        val out = ArrayList<Group>()
        for ((kind, xs) in items.groupBy { kindOf(it) }) {
            if (kind == Kind.DUPLICATE || kind == Kind.TRANSFER) {
                // Never resolve these in bulk: one group per item, decided individually.
                xs.forEach { out += Group("${kind.name}:${it.id}", it.displayName, kind, listOf(it), null) }
                continue
            }
            xs.groupBy { "${kind.name}:${it.direction}:${groupKey(it)}" }.forEach { (k, g) ->
                val title = g.groupingBy { it.displayName }.eachCount().maxByOrNull { it.value }?.key ?: g.first().displayName
                out += Group(k, title, kind, g.sortedByDescending { it.amountMinor }, if (kind == Kind.HELD) null else suggest(g, kind, knowledge))
            }
        }
        // Biggest effect first: groups that fix the most money and items.
        return out.sortedWith(compareByDescending<Group> { it.kind == Kind.CATEGORY || it.kind == Kind.TYPE }.thenByDescending { it.impactMinor })
    }

    private val nameHints = listOf(
        Regex("(?i)kirana|general stores?|supermarket|provision|dairy|grocer") to "household.groceries",
        Regex("(?i)medical|pharma|chemist|clinic|hospital|diagnostic") to "other.healthcare",
        Regex("(?i)hardware|electricals|plumb|paint") to "household.maintenance",
        Regex("(?i)mobile|telecom|recharge") to "household.mobile",
        Regex("(?i)petrol|fuel|filling station|service station") to "transport.fuel",
        Regex("(?i)restaurant|hotel|dhaba|cafe|bakery|sweets") to "food.restaurants",
        Regex("(?i)tailor|garments|fashion|textile|cloth") to "other.clothing",
        Regex("(?i)salon|parlour|spa") to "other.personal_care",
        Regex("(?i)school|academy|tuition|classes") to "family.tuition",
    )

    fun suggest(g: List<Item>, kind: Kind, k: Knowledge): Suggestion? {
        val key = g.firstNotNullOfOrNull { it.merchantKey }
        if (key != null) k.overrides[key]?.let { (cat, ev) ->
            return Suggestion(cat, ev, 95, listOf("You told RupeeThread to treat \"${g.first().displayName}\" as ${Categories.name(cat ?: g.first().categoryId)}"))
        }
        if (key != null) k.confirmed[key]?.takeIf { it.isNotEmpty() }?.let { cats ->
            val (top, n) = cats.groupingBy { it }.eachCount().maxByOrNull { it.value }!!
            val share = n * 100 / cats.size
            if (share >= 60) return Suggestion(top, null, (60 + share * 35 / 100).coerceAtMost(95),
                listOf("$n of ${cats.size} payments to \"${g.first().displayName}\" that you checked were ${Categories.name(top)}"))
        }
        if (kind == Kind.TYPE) {
            // Person vs business: names that look like businesses suggest spending.
            val business = g.first().displayName.contains(Regex("(?i)enterprise|traders?|stores?|agenc|centre|center|mart|pvt|ltd|llp|services|kirana|medical|hardware|dairy"))
            return if (business) Suggestion(null, EventType.EXPENSE, 70, listOf("\"${g.first().displayName}\" looks like a business name, so this is probably spending"))
            else Suggestion(null, EventType.PEOPLE_TRANSFER, 55, listOf("Looks like a person's name; payments to people are kept out of spending"))
        }
        val current = g.map { it.categoryId }.filter { it != Categories.UNCATEGORISED }
        if (current.isNotEmpty()) {
            val (top, n) = current.groupingBy { it }.eachCount().maxByOrNull { it.value }!!
            val share = n * 100 / g.size
            if (share >= 50) return Suggestion(top, null, (45 + share * 40 / 100).coerceAtMost(85),
                listOf("RupeeThread already put $n of these ${g.size} in ${Categories.name(top)}; it was not fully sure"))
        }
        nameHints.firstOrNull { (re, _) -> re.containsMatchIn(g.first().displayName) }?.let { (re, cat) ->
            val word = re.find(g.first().displayName)?.value ?: ""
            return Suggestion(cat, null, 60, listOf("The name contains \"$word\", which usually means ${Categories.name(cat)}"))
        }
        return null
    }

    /** How much of the review load the top [n] groups clear. */
    fun coverage(groups: List<Group>, n: Int): Pair<Int, Int> {
        val total = groups.sumOf { it.count }
        val top = groups.take(n).sumOf { it.count }
        return top to total
    }
}
