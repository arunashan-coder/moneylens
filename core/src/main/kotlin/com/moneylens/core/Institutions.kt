package com.moneylens.core

data class Institution(
    val name: String,
    val headers: List<String>,        // DLT header codes, e.g. HDFCBK
    val bodyNames: List<String>,      // names that appear in message text
    val kind: Kind,
) {
    enum class Kind { BANK, CARD_ISSUER, UPI_APP, NBFC, INSURER, AMC, BROKER, WALLET }
}

/**
 * Extensible registry of Indian financial institutions. Add a new institution here
 * (header codes + names) and the generic parser will recognise it. See docs/MAINTENANCE.md.
 */
object Institutions {
    val all: List<Institution> = listOf(
        Institution("HDFC Bank", listOf("HDFCBK", "HDFCBN", "HDFCCC"), listOf("hdfc bank"), Institution.Kind.BANK),
        Institution("ICICI Bank", listOf("ICICIB", "ICICIT", "ICICIO"), listOf("icici bank", "icici"), Institution.Kind.BANK),
        Institution("State Bank of India", listOf("SBIINB", "SBIUPI", "SBIPSG", "SBMSMS", "ATMSBI", "CBSSBI", "SBYONO"), listOf("sbi", "state bank"), Institution.Kind.BANK),
        Institution("Axis Bank", listOf("AXISBK", "AXISCR", "AXISMR"), listOf("axis bank"), Institution.Kind.BANK),
        Institution("Kotak Mahindra Bank", listOf("KOTAKB", "KOTKBK", "KMBANK"), listOf("kotak"), Institution.Kind.BANK),
        Institution("IDFC FIRST Bank", listOf("IDFCFB", "IDFCBK"), listOf("idfc first", "idfc"), Institution.Kind.BANK),
        Institution("Yes Bank", listOf("YESBNK", "YESBK"), listOf("yes bank"), Institution.Kind.BANK),
        Institution("Bank of Baroda", listOf("BOBTXN", "BOBSMS", "BARODA"), listOf("bank of baroda", "bob"), Institution.Kind.BANK),
        Institution("Punjab National Bank", listOf("PNBSMS", "PNBBNK"), listOf("punjab national", "pnb"), Institution.Kind.BANK),
        Institution("Federal Bank", listOf("FEDBNK", "FEDFIB"), listOf("federal bank"), Institution.Kind.BANK),
        Institution("IndusInd Bank", listOf("INDUSB", "INDUSL"), listOf("indusind"), Institution.Kind.BANK),
        Institution("Canara Bank", listOf("CANBNK"), listOf("canara bank"), Institution.Kind.BANK),
        Institution("Union Bank of India", listOf("UNIONB"), listOf("union bank"), Institution.Kind.BANK),
        Institution("AU Small Finance Bank", listOf("AUBANK"), listOf("au bank", "au small finance"), Institution.Kind.BANK),
        Institution("Bajaj Finserv", listOf("BAJAJF", "BAJFIN", "BFLCMS"), listOf("bajaj finance", "bajaj finserv"), Institution.Kind.NBFC),
        Institution("LIC", listOf("LICIND", "LICHFL"), listOf("lic of india", "life insurance corporation"), Institution.Kind.INSURER),
        Institution("Google Pay", listOf("GPAY", "GOOGLE"), listOf("google pay"), Institution.Kind.UPI_APP),
        Institution("PhonePe", listOf("PHONPE", "PHNPE"), listOf("phonepe"), Institution.Kind.UPI_APP),
        Institution("Paytm", listOf("PAYTM", "PYTMBK", "iPaytm"), listOf("paytm"), Institution.Kind.WALLET),
        Institution("BHIM", listOf("BHIMUP"), listOf("bhim"), Institution.Kind.UPI_APP),
        Institution("Amazon Pay", listOf("AMAZON", "AMZPAY"), listOf("amazon pay"), Institution.Kind.WALLET),
        Institution("American Express", listOf("AMEXIN"), listOf("american express", "amex"), Institution.Kind.CARD_ISSUER),
        Institution("SBI Card", listOf("SBICRD", "SBICARD"), listOf("sbi card"), Institution.Kind.CARD_ISSUER),
        Institution("BOBCARD", listOf("BOBCRD", "BOBCARD"), listOf("bobcard"), Institution.Kind.CARD_ISSUER),
        Institution("OneCard", listOf("ONECRD"), listOf("onecard"), Institution.Kind.CARD_ISSUER),
        Institution("Zerodha", listOf("ZERODH"), listOf("zerodha"), Institution.Kind.BROKER),
        Institution("Groww", listOf("GROWWI"), listOf("groww"), Institution.Kind.BROKER),
        Institution("CAMS", listOf("CAMSPA", "CAMSMF"), listOf("cams"), Institution.Kind.AMC),
        Institution("Demo Bank (sample data)", listOf("DEMOBK"), listOf("demo bank"), Institution.Kind.BANK),
        Institution("KFintech", listOf("KFINTK", "KARVYM"), listOf("kfintech", "kfin"), Institution.Kind.AMC),
    )

    private val phoneLike = Regex("""^\+?\d{8,14}$""")
    private val dltHeader = Regex("""^[A-Z]{2}-([A-Za-z0-9]{3,9})(?:-[A-Z])?$""")

    data class SenderInfo(val header: String, val trusted: Boolean, val institution: Institution?)

    /**
     * Interprets a sender address. Phone numbers are untrusted: bank alerts arrive from
     * alphanumeric DLT headers, so a "bank" message from a mobile number may be spoofed.
     */
    /** Kind of a known institution by its display name (null if unknown). */
    fun kindOf(name: String?): Institution.Kind? = if (name == null) null else all.firstOrNull { it.name.equals(name, ignoreCase = true) }?.kind

    /**
     * Institutions whose alerts usually CONFIRM a payment that your bank or card also reports
     * (fund houses and registrars, brokers, insurers, lenders acknowledging an EMI).
     */
    fun isConfirmationSource(name: String?): Boolean = kindOf(name) in setOf(Institution.Kind.AMC, Institution.Kind.BROKER, Institution.Kind.INSURER, Institution.Kind.NBFC)

    fun identify(sender: String, body: String): SenderInfo {
        val s = sender.trim()
        if (phoneLike.matches(s.replace(" ", ""))) {
            return SenderInfo(s, trusted = false, institution = fromBody(body))
        }
        val header = dltHeader.find(s.uppercase())?.groupValues?.get(1) ?: s.uppercase().replace(Regex("[^A-Z0-9]"), "")
        val byHeader = all.firstOrNull { inst -> inst.headers.any { header.contains(it.uppercase()) } }
        return SenderInfo(header, trusted = true, institution = byHeader ?: fromBody(body))
    }

    fun fromBody(body: String): Institution? {
        val lower = body.lowercase()
        // Longest names first so "sbi card" wins over "sbi".
        return all.flatMap { inst -> inst.bodyNames.map { it to inst } }
            .sortedByDescending { it.first.length }
            .firstOrNull { (name, _) -> Regex("""\b${Regex.escape(name)}\b""").containsMatchIn(lower) }
            ?.second
    }
}
