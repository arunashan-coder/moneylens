package com.moneylens.core

data class Category(val id: String, val name: String, val parentId: String?, val groupKind: GroupKind) {
    enum class GroupKind { SPENDING, COMMITMENT, INVESTMENT, INCOME, TRANSFER, OTHER }
}

/** Built-in hierarchical categories. Users may add unlimited custom categories in the app database. */
object Categories {
    const val UNCATEGORISED = "other.uncategorised"

    private val tree: List<Triple<String, String, List<Pair<String, String>>>> = listOf(
        Triple("household", "Household", listOf(
            "groceries" to "Groceries", "electricity" to "Electricity", "gas" to "Gas", "water" to "Water",
            "internet" to "Internet", "mobile" to "Mobile bills", "maintenance" to "Maintenance",
            "domestic_help" to "Domestic help", "repairs" to "Home repairs", "furniture" to "Furniture and appliances",
            "rent" to "Rent",
        )),
        Triple("transport", "Transportation and automobile", listOf(
            "fuel" to "Fuel", "servicing" to "Car servicing", "spares" to "Spare parts", "tyres" to "Tyres",
            "insurance" to "Vehicle insurance", "parking" to "Parking", "tolls" to "Tolls", "fastag" to "FASTag",
            "taxi" to "Taxi", "public" to "Public transportation",
        )),
        Triple("food", "Food and entertainment", listOf(
            "restaurants" to "Restaurants", "cafes" to "Cafés", "delivery" to "Food delivery", "movies" to "Movies",
            "events" to "Events", "streaming" to "Streaming subscriptions", "books" to "Books", "music" to "Music",
            "recreation" to "Recreational activities",
        )),
        Triple("family", "Family and education", listOf(
            "school_fees" to "School fees", "college_fees" to "College fees", "tuition" to "Tuition",
            "allowance" to "Family allowances", "gifts" to "Gifts", "support" to "Family support",
            "edu_subscriptions" to "Educational subscriptions",
        )),
        Triple("commitments", "Financial commitments", listOf(
            "home_loan" to "Home loan", "car_loan" to "Car loan", "commercial_loan" to "Commercial property loan",
            "personal_loan" to "Personal loan", "other_loan" to "Other loan / EMI", "card_repayment" to "Credit card repayments",
            "insurance" to "Insurance premiums", "bank_charges" to "Bank charges", "taxes" to "Taxes",
        )),
        Triple("investments", "Investments", listOf(
            "mutual_funds" to "Mutual funds", "sip" to "SIPs", "equity" to "Equity", "bonds" to "Bonds",
            "fd" to "Fixed deposits", "ppf" to "PPF", "nps" to "NPS", "retirement" to "Retirement investments",
        )),
        Triple("income", "Income", listOf(
            "salary" to "Salary", "rent" to "Rental income", "interest" to "Interest", "dividend" to "Dividends",
            "refund" to "Refunds", "cashback" to "Cashback", "reimbursement" to "Reimbursements", "other" to "Other income",
            "from_people" to "Money from people",
        )),
        Triple("transfers", "Transfers", listOf(
            "own" to "Own-account transfer", "cash" to "Cash withdrawal", "people" to "Payments to people",
            "card_settlement" to "Credit card settlement",
        )),
        Triple("other", "Other", listOf(
            "healthcare" to "Healthcare", "travel" to "Travel and holidays", "shopping" to "Shopping",
            "clothing" to "Clothing", "professional" to "Professional expenses", "business" to "Business expenses",
            "charity" to "Charity and donations", "digital" to "Digital services", "tech_subs" to "Technology subscriptions",
            "personal_care" to "Personal care", "uncategorised" to "Uncategorised",
        )),
    )

    val all: List<Category> = tree.flatMap { (pid, pname, kids) ->
        val kind = when (pid) {
            "commitments" -> Category.GroupKind.COMMITMENT
            "investments" -> Category.GroupKind.INVESTMENT
            "income" -> Category.GroupKind.INCOME
            "transfers" -> Category.GroupKind.TRANSFER
            "other" -> Category.GroupKind.OTHER
            else -> Category.GroupKind.SPENDING
        }
        listOf(Category(pid, pname, null, kind)) + kids.map { (cid, cname) -> Category("$pid.$cid", cname, pid, kind) }
    }

    private val byId = all.associateBy { it.id }

    fun get(id: String?): Category? = id?.let { byId[it] }
    fun name(id: String?): String = get(id)?.name ?: id?.substringAfterLast('.')?.replace('_', ' ')?.replaceFirstChar { it.uppercase() } ?: "Uncategorised"
    fun parentOf(id: String): String = id.substringBefore('.')
    fun leaves(): List<Category> = all.filter { it.parentId != null }
    fun parents(): List<Category> = all.filter { it.parentId == null }

    /** Sensible default category for an event type when no merchant knowledge applies. */
    fun defaultFor(event: EventType, direction: Direction): String = when (event) {
        EventType.INCOME -> "income.other"
        EventType.INTERNAL_TRANSFER -> "transfers.own"
        EventType.CARD_SETTLEMENT -> "transfers.card_settlement"
        EventType.INVESTMENT -> "investments.mutual_funds"
        EventType.DEBT_REPAYMENT -> "commitments.other_loan"
        EventType.INSURANCE -> "commitments.insurance"
        EventType.REFUND -> "income.refund"
        EventType.CASH_WITHDRAWAL -> "transfers.cash"
        EventType.PEOPLE_TRANSFER -> "transfers.people"
        EventType.PEOPLE_RECEIPT -> "income.from_people"
        EventType.LOAN_DISBURSAL -> "income.other"
        EventType.EXPENSE -> if (direction == Direction.DEBIT) UNCATEGORISED else "income.other"
    }
}
