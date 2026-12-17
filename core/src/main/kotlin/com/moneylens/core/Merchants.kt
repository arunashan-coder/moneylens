package com.moneylens.core

/**
 * Merchant normalisation: turns raw SMS counterparty text into a stable merchant key and a
 * display name, and recognises well-known Indian merchants. It never invents a more specific
 * identity than the text supports (e.g. "Google Play" stays Google Play, not a named subscription).
 */
object Merchants {

    data class Known(
        val display: String,
        val patterns: List<Regex>,
        val categoryId: String,
        val type: CounterpartyType = CounterpartyType.BUSINESS,
        val event: EventType? = null,
        val confidence: Int = 85,
    )

    private fun r(vararg p: String) = p.map { Regex(it, RegexOption.IGNORE_CASE) }

    val known: List<Known> = listOf(
        // Financial institutions (order matters: more specific first)
        Known("HDFC Ltd (home loan)", r("""\bhdfc\s*(ltd|limited)\b(?!.*bank)""", """hdfc\s*home\s*loan"""), "commitments.home_loan", CounterpartyType.FINANCIAL_INSTITUTION, EventType.DEBT_REPAYMENT, 70),
        Known("LIC of India", r("""\blic\b""", """life insurance corp"""), "commitments.insurance", CounterpartyType.FINANCIAL_INSTITUTION, EventType.INSURANCE, 90),
        Known("Bajaj Finserv", r("""bajaj\s*(fin|finserv|finance|housing)""", """\bbfl\b"""), "commitments.other_loan", CounterpartyType.FINANCIAL_INSTITUTION, EventType.DEBT_REPAYMENT, 65),
        Known("Mutual fund (BSE StAR MF)", r("""bse\s*(ltd|limited|star)""", """bsestarmf"""), "investments.mutual_funds", CounterpartyType.FINANCIAL_INSTITUTION, EventType.INVESTMENT, 85),
        Known("Mutual fund (NSE clearing)", r("""nse\s*clearing""", """nsccl""", """indian clearing""", """\biccl\b"""), "investments.mutual_funds", CounterpartyType.FINANCIAL_INSTITUTION, EventType.INVESTMENT, 85),
        Known("Zerodha", r("""zerodha"""), "investments.equity", CounterpartyType.FINANCIAL_INSTITUTION, EventType.INVESTMENT, 85),
        Known("Groww", r("""groww""", """nextbillion"""), "investments.mutual_funds", CounterpartyType.FINANCIAL_INSTITUTION, EventType.INVESTMENT, 85),
        Known("CRED (card bill)", r("""\bcred\b""", """cred\.club""", """dreamplug"""), "transfers.card_settlement", CounterpartyType.PAYMENT_PROCESSOR, EventType.CARD_SETTLEMENT, 75),
        // Digital
        Known("Google Play", r("""google\s*play""", """googleplay""", """play\s*store"""), "other.digital", confidence = 80),
        Known("Google (other)", r("""\bgoogle\b(?!\s*play)""", """google\s*one""", """youtube"""), "other.digital", confidence = 60),
        Known("Apple", r("""apple\s*(services|\.com|media)""", """itunes"""), "other.digital", confidence = 75),
        Known("Netflix", r("""netflix"""), "food.streaming", confidence = 90),
        Known("Amazon Prime", r("""prime\s*video""", """amazon\s*prime"""), "food.streaming", confidence = 85),
        Known("Spotify", r("""spotify"""), "food.music", confidence = 90),
        Known("JioHotstar", r("""hotstar""", """jiocinema""", """novi digital"""), "food.streaming", confidence = 85),
        Known("OpenAI", r("""openai""", """chatgpt"""), "other.tech_subs", confidence = 85),
        Known("Anthropic", r("""anthropic""", """claude\.ai"""), "other.tech_subs", confidence = 85),
        Known("Microsoft", r("""microsoft""", """msft"""), "other.tech_subs", confidence = 75),
        // Food
        Known("Swiggy", r("""swiggy""", """bundl\s*tech"""), "food.delivery", confidence = 85),
        Known("Zomato", r("""zomato""", """zomato\s*ltd"""), "food.delivery", confidence = 85),
        Known("Blinkit", r("""blinkit""", """grofers""", """blink\s*commerce"""), "household.groceries", confidence = 85),
        Known("Zepto", r("""zepto""", """kiranakart"""), "household.groceries", confidence = 85),
        Known("BigBasket", r("""bigbasket""", """supermarket grocery supplies""", """innovative retail"""), "household.groceries", confidence = 85),
        Known("DMart", r("""dmart""", """avenue\s*e-?commerce""", """avenue supermarts"""), "household.groceries", confidence = 85),
        Known("Starbucks", r("""starbucks""", """tata\s*starbucks"""), "food.cafes", confidence = 85),
        // Shopping
        Known("Amazon", r("""amazon(?!\s*(pay|prime))""", """amzn"""), "other.shopping", confidence = 65),
        Known("Flipkart", r("""flipkart"""), "other.shopping", confidence = 75),
        Known("Myntra", r("""myntra"""), "other.clothing", confidence = 80),
        // Transport
        Known("Uber", r("""\buber\b"""), "transport.taxi", confidence = 85),
        Known("Ola", r("""\bola\s*(cabs|money)?\b""", """ani\s*technologies"""), "transport.taxi", confidence = 75),
        Known("Rapido", r("""rapido""", """roppen"""), "transport.taxi", confidence = 85),
        Known("FASTag", r("""fastag""", """netc""", """toll"""), "transport.fastag", confidence = 85),
        Known("Fuel station", r("""\b(iocl|indian oil|hpcl|hindustan petroleum|bpcl|bharat petroleum|shell|nayara|petrol|fuel|filling station|service station)\b"""), "transport.fuel", confidence = 80),
        Known("IRCTC", r("""irctc"""), "other.travel", confidence = 85),
        Known("MakeMyTrip", r("""makemytrip""", """\bmmt\b"""), "other.travel", confidence = 85),
        Known("IndiGo", r("""indigo""", """interglobe"""), "other.travel", confidence = 85),
        // Utilities
        Known("Electricity", r("""electricity""", """msedcl""", """mahadiscom""", """adani\s*electric""", """tata\s*power""", """bses""", """torrent\s*power""", """best\s*undertaking"""), "household.electricity", confidence = 85),
        Known("Mahanagar Gas", r("""mahanagar\s*gas""", """\bmgl\b""", """indraprastha\s*gas""", """\bigl\b"""), "household.gas", confidence = 85),
        Known("Jio", r("""\bjio\b""", """reliance\s*jio"""), "household.mobile", confidence = 80),
        Known("Airtel", r("""airtel""", """bharti"""), "household.mobile", confidence = 80),
        Known("Vi", r("""vodafone""", """\bvi\s*(postpaid|prepaid)"""), "household.mobile", confidence = 80),
        // Health
        Known("Pharmacy", r("""apollo\s*pharm""", """pharmeasy""", """\b1mg\b""", """netmeds""", """medplus""", """chemist""", """pharmacy"""), "other.healthcare", confidence = 80),
        Known("Hospital", r("""hospital""", """clinic""", """diagnostic""", """pathology""", """\blabs?\b"""), "other.healthcare", confidence = 70),
        // Entertainment
        Known("BookMyShow", r("""bookmyshow""", """bigtree"""), "food.movies", confidence = 85),
        Known("PVR INOX", r("""\bpvr\b""", """inox"""), "food.movies", confidence = 85),
    )

    private val stripPrefixes = Regex("""(?i)^(ach\s*d-?|ach\s*dr|nach\s*dr?|ecs|imps|neft|rtgs|upi|pos|vpa|ipay|bil/|bil\b|mmt/|inf/|vin/|vps/|p2a|p2m|tpt|to|by)[\s\-/:*]+""")
    private val stripSuffixes = Regex("""(?i)[\s\-/]+(pvt\.?\s*ltd\.?|private limited|ltd\.?|limited|india|llp|inc\.?|\d{4,}|[a-z]{4}0[a-z0-9]{6})$""")

    /** Stable key used to group the same merchant across messages. */
    fun key(raw: String): String {
        var s = raw.lowercase().trim()
        s = s.substringBefore("@").takeIf { raw.contains("@") && it.isNotBlank() }?.let { handleToName(it, raw) } ?: s
        repeat(3) { s = stripPrefixes.replace(s, "").trim() }
        repeat(3) { s = stripSuffixes.replace(s, "").trim() }
        s = s.replace(Regex("""[^a-z0-9 ]"""), " ").replace(Regex("""\s+"""), " ").trim()
        return s.ifBlank { raw.lowercase().trim() }
    }

    private fun handleToName(local: String, raw: String): String {
        // For UPI handles like "swiggy@icici" the local part is the merchant; phone-number handles stay as-is.
        return if (Regex("""^\d{10}$""").matches(local)) raw.lowercase() else local.replace(Regex("""[._\-]+"""), " ")
    }

    fun displayName(raw: String): String {
        known.firstOrNull { k -> k.patterns.any { it.containsMatchIn(raw) } }?.let { return it.display }
        val k = key(raw)
        if (raw.contains("@") && Regex("""^\d{10}@""").containsMatchIn(raw)) return raw.lowercase()
        return k.split(' ').filter { it.isNotBlank() }.joinToString(" ") { w ->
            if (w.length <= 3 && w.all { it.isLetter() } && w !in setOf("the", "and", "of")) w.uppercase()
            else w.replaceFirstChar { it.uppercase() }
        }.ifBlank { raw.trim() }
    }

    fun recognise(raw: String?): Known? =
        raw?.let { text -> known.firstOrNull { k -> k.patterns.any { it.containsMatchIn(text) } } }

    private val businessWords = Regex("""(?i)\b(pvt|ltd|limited|llp|store|stores|mart|enterprises|traders|services|solutions|technologies|tech|foods|restaurant|hotel|cafe|medical|pharma|hospital|motors|auto|automobiles|petroleum|fuels|station|agency|agencies|industries|bank|finance|insurance|retail|kirana|general|bazaar|bazar|super|centre|center|clinic|labs|school|academy|college|society|trust|foundation|corporation|corp|co\b|company|dairy|hardware|electricals?|electronics|mobiles?|provisions?|bakery|bakers|sweets|garments|textiles?|jewell?ers|opticals?|chemists?|pharmacy|kitchen|caterers|tailors?|saloon|salon|parlou?r|laundry|dry ?clean\w*|motors?|tyres?|traders?|emporium|depot|wholesale|distributors?|suppliers?|works)\b""")
    private val processorWords = Regex("""(?i)\b(razorpay|payu|billdesk|cashfree|ccavenue|paytm payments|phonepe|bharatpe|pinelabs|pine labs|instamojo|juspay|easebuzz)\b""")

    /** Whether the counterparty looks like a person, a business, a payment processor or a lender. */
    fun counterpartyType(raw: String?, upiId: String?): CounterpartyType {
        if (raw == null && upiId == null) return CounterpartyType.UNKNOWN
        val text = listOfNotNull(raw, upiId).joinToString(" ")
        recognise(text)?.let { return it.type }
        if (processorWords.containsMatchIn(text)) return CounterpartyType.PAYMENT_PROCESSOR
        if (businessWords.containsMatchIn(text)) return CounterpartyType.BUSINESS
        val name = raw?.trim().orEmpty()
        // Two or three alphabetic words with no business words looks like a person's name.
        val words = name.split(Regex("""\s+""")).filter { it.isNotBlank() }
        if (words.size in 2..4 && words.all { w -> w.all { it.isLetter() || it == '.' } }) return CounterpartyType.INDIVIDUAL
        if (upiId != null && Regex("""^\d{10}@""").containsMatchIn(upiId)) return CounterpartyType.INDIVIDUAL
        if (upiId != null && Regex("""@(ok(axis|hdfcbank|icici|sbi)|ybl|ibl|axl|paytm|apl|upi)$""").containsMatchIn(upiId) && words.size <= 1) return CounterpartyType.UNKNOWN
        return CounterpartyType.UNKNOWN
    }
}
