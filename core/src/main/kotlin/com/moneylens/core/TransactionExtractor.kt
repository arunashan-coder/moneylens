package com.moneylens.core

/**
 * Pluggable SMS parser. Institution-specific parsers are tried first; the generic Indian
 * parser handles the long tail. Register new parsers in [ParserRegistry].
 */
interface SmsParser {
    val id: String
    val version: Int
    fun canHandle(sender: Institutions.SenderInfo, body: String): Boolean
    fun parse(sms: RawSms, sender: Institutions.SenderInfo): ParsedTransaction?
}

object ParserRegistry {
    private val parsers = mutableListOf<SmsParser>(GenericIndianParser)

    /** Institution-specific parsers registered here take priority over the generic one. */
    fun register(parser: SmsParser) { parsers.add(0, parser) }

    val currentVersion: Int get() = parsers.maxOf { it.version }

    sealed class Outcome {
        data class Transaction(val parsed: ParsedTransaction) : Outcome()
        data class Ignored(val kind: MessageKind) : Outcome()
        data class Unparsed(val kind: MessageKind, val reason: String, val institution: String?) : Outcome()
        data class Info(val kind: MessageKind, val institution: String?, val accountMask: String?, val balanceMinor: Long?) : Outcome()
    }

    /** Bank alerts are short. Anything far longer is not an alert, and is never fed to the regexes. */
    const val MAX_BODY_CHARS = 2_000

    fun process(sms: RawSms): Outcome {
        if (sms.body.length > MAX_BODY_CHARS || sms.body.isBlank()) return Outcome.Ignored(MessageKind.NON_FINANCIAL)
        val kind = MessageClassifier.classify(sms.body)
        val sender = Institutions.identify(sms.sender, sms.body)
        when (kind) {
            MessageKind.OTP, MessageKind.NON_FINANCIAL, MessageKind.PROMOTIONAL, MessageKind.REQUEST -> return Outcome.Ignored(kind)
            MessageKind.TRANSACTION -> Unit
            else -> {
                // Financial but not a movement: keep balance info where explicit.
                val bal = GenericIndianParser.findBalance(sms.body)
                val mask = GenericIndianParser.findAccountMask(sms.body)
                return Outcome.Info(kind, sender.institution?.name, mask, bal)
            }
        }
        for (p in parsers) {
            if (!p.canHandle(sender, sms.body)) continue
            val parsed = try { p.parse(sms, sender) } catch (e: Exception) { null }
            if (parsed != null) return Outcome.Transaction(parsed)
        }
        return Outcome.Unparsed(kind, "No parser could extract an amount and direction", sender.institution?.name)
    }
}

object GenericIndianParser : SmsParser {
    override val id = "generic-in"
    override val version = 2

    override fun canHandle(sender: Institutions.SenderInfo, body: String) = true

    private const val AMT = """([0-9][0-9,]*(?:\.[0-9]{1,2})?)"""
    private val currencyAmount = Regex("""(?i)(?<![a-z])(rs\.?|inr|₹|usd|eur|gbp|aed|sgd)\s*:?\s*$AMT""")
    private val bareAmount = Regex("""(?i)\b(?:debited|credited|withdrawn|deposited)\s+(?:by|for|with|of)\s+$AMT""")

    private val debitWords = Regex("""(?i)\b(debited|spent|sent|paid|withdrawn|charged|purchase|deducted|transferred to|trf to|txn of|used for|a debit (by|of)|payment of .{0,40} (made|done))\b|\bdr\.?\s+from\b""")
    private val creditWords = Regex("""(?i)\b(credited|received|deposited|refund(ed)?|reversed|reversal|cashback|disbursed)\b""")

    private val maskKeyword = Regex("""(?i)\b(a/c|acct|account|a/c no|ac|card|credit card|debit card)(?:\s*no\.?)?(?:\s*ending(?:\s*(?:with|in))?)?\s*[:\-]?\s*(?:xx+|x+|\*+|\.{2,})?\s*(\d{3,6})\b""")
    private val maskBare = Regex("""(?i)\b\d{0,4}(?:xx+|x{1,2}|\*{1,6}|nn+)(\d{3,6})\b""")
    private val maskEnding = Regex("""(?i)\bending\s*(?:with|in)?\s*[:\-]?\s*(\d{4})\b""")

    private val upi = Regex("""(?i)\b([a-z0-9][a-z0-9.\-_]{1,63}@[a-z]{2,20})\b""")
    private val refPatterns = listOf(
        Regex("""(?i)\b(?:upi\s*ref(?:\.|erence)?\s*(?:no\.?)?|ref(?:erence)?\.?\s*(?:no|num|number|id)?\.?|refno|utr(?:\s*no)?|rrn|txn\s*id|transaction\s*id|imps\s*ref)\s*[:#\-]?\s*\(?([0-9]{6,22})"""),
        Regex("""(?i)\(\s*upi\s*:?\s*([0-9]{8,22})\s*\)"""),
        Regex("""(?i)\bupi[:/\s]+(?:p2[ampm]/)?([0-9]{10,22})"""),
    )
    private val balancePattern = Regex("""(?i)(?:avl\.?\s*bal(?:ance)?|available\s+bal(?:ance)?|a/c\s+bal(?:ance)?|clear\s+bal(?:ance)?|\bbal(?:ance)?)\s*(?:is|:|-)?\s*(?:rs\.?|inr|₹)?\s*:?\s*$AMT""")
    private val creditLimitPattern = Regex("""(?i)(?:avl|available)\.?\s*(?:credit\s*)?(?:limit|lmt|cr\.?\s*lmt)\s*(?:is|:|-)?\s*(?:rs\.?|inr|₹)?\s*:?\s*$AMT""")

    // Counterparty patterns, tried in order. Group 1 is the counterparty text.
    private val debitCounterparty = listOf(
        Regex("""(?i)\bupi/p2[amp]/\d+/([^/\n]{2,40})"""),
        Regex("""(?i)\btrf\s+to\s+(.{2,50}?)\s+(?:ref|on\b|upi|\.|$)"""),
        Regex("""(?i);\s*([A-Za-z][A-Za-z .&'\-]{1,50}?)\s+credited"""),
        Regex("""(?i)\bat\s+([A-Za-z0-9][A-Za-z0-9 &'.\-*_/@]{1,50}?)\s*(?:\bon\b|\bvia\b|\busing\b|\bfor\b|\bfrom\b|\bref|\btxn|\bavl|\bbal|[.,;\n]|$)"""),
        Regex("""\b[Oo]n\s+([A-Z][A-Z0-9 &'\-*]{2,40}?)\.(?:\s|$)"""),
        Regex("""(?i)\bto\s+(?:vpa\s+|a/c\s+)?([A-Za-z0-9][A-Za-z0-9 &'.\-*_@]{1,50}?)\s*(?:\n|\bon\b|\bref|\bupi\b|\bvia\b|[.,;(]|$)"""),
        Regex("""(?i)\binfo\s*[:\-]\s*(.{2,60}?)\s*(?:\.\s|avl|bal|$)"""),
        Regex("""(?i)\btowards\s+(.{2,50}?)\s*(?:\bon\b|\bref|[.,;]|$)"""),
    )
    private val creditCounterparty = listOf(
        Regex("""(?i)\bupi/p2[amp]/\d+/([^/\n]{2,40})"""),
        Regex("""(?i)\b(?:by|via)\s+(?:neft|imps|rtgs|upi|ach|nach)[\s\-/:]+(.{2,60}?)\s*(?:\.\s|\bref|avl|bal|\bon\b|$)"""),
        Regex("""(?i)\bfrom\s+(?:vpa\s+)?([A-Za-z0-9][A-Za-z0-9 &'.\-*_@]{1,60}?)\s*(?:\(|\n|\bon\b|\bref|\bupi\b|[.,;]|$)"""),
        Regex("""(?i)\binfo\s*[:\-]\s*(.{2,60}?)\s*(?:\.\s|avl|bal|$)"""),
        Regex("""(?i)\b(?:by|towards)\s+(.{2,50}?)\s*(?:\bon\b|\bref|[.,;]|$)"""),
    )

    private val counterpartyStop = Regex("""(?i)^(your|you|the|a/c|ac|account|card|hdfc bank|icici bank|axis bank|sbi|kotak|bank|a|an|rs|inr)$""")

    fun findAccountMask(body: String): String? = findAccount(body).first

    /** Finds the masked account digits and infers the account type from the word that precedes them. */
    fun findAccount(body: String): Pair<String?, AccountType> {
        val lower = body.lowercase()
        val creditHints = Regex("""credit\s*card|avl\.?\s*(credit\s*)?(limit|lmt)|available\s+(credit\s+)?limit|\bcc\b""").containsMatchIn(lower)
        fun cardType(kw: String): AccountType = when {
            kw.contains("credit") -> AccountType.CREDIT_CARD
            kw.contains("debit") -> AccountType.DEBIT_CARD
            creditHints && !Regex("""debit\s*card""").containsMatchIn(lower) -> AccountType.CREDIT_CARD
            else -> AccountType.CARD_UNKNOWN
        }
        maskKeyword.find(body)?.let { m ->
            val kw = m.groupValues[1].lowercase()
            val context = lower.substring(maxOf(0, m.range.first - 12), m.range.first)
            val type = when {
                kw.contains("card") -> cardType(context + kw)
                context.contains("loan") -> AccountType.LOAN
                else -> AccountType.SAVINGS_OR_CURRENT
            }
            return m.groupValues[2] to type
        }
        maskBare.find(body)?.let { m ->
            val before = lower.substring(maxOf(0, m.range.first - 20), m.range.first)
            val type = if (before.contains("card")) cardType(before) else if (Regex("""loan""").containsMatchIn(before)) AccountType.LOAN else AccountType.SAVINGS_OR_CURRENT
            return m.groupValues[1] to type
        }
        maskEnding.find(body)?.let { m ->
            val type = if (lower.contains("card")) cardType(lower) else AccountType.SAVINGS_OR_CURRENT
            return m.groupValues[1] to type
        }
        val type = when {
            Regex("""\bwallet\b""").containsMatchIn(lower) -> AccountType.WALLET
            Regex("""\bcard\b""").containsMatchIn(lower) -> cardType(lower)
            else -> AccountType.UNKNOWN
        }
        return null to type
    }

    private val anyMask = Regex("""(?i)(?:\b(?:xx+|x)|\*+|ending\s*(?:with|in)?\s*|(?:card|a/c|acct|account|cc)\s*(?:no\.?)?\s*)(\d{4})\b""")

    /** All 4-digit masked numbers mentioned other than the transaction's own account. */
    fun mentioned(body: String, own: String?): List<String> =
        anyMask.findAll(body).map { it.groupValues[1] }.filter { it != own && (own == null || !own.endsWith(it)) }.distinct().toList()

    fun findBalance(body: String): Long? {
        val m = balancePattern.findAll(body).firstOrNull { !it.value.lowercase().contains("lim") } ?: return null
        return Money.parseMinor(m.groupValues[1])
    }

    private fun findAmount(body: String): Pair<Long, String>? {
        for (m in currencyAmount.findAll(body)) {
            val before = body.substring(maxOf(0, m.range.first - 28), m.range.first).lowercase()
            if (Regex("""(bal(ance)?|limit|lmt|due|outstanding)\s*(is|:|-|of)?\s*$""").containsMatchIn(before)) continue
            val minor = Money.parseMinor(m.groupValues[2]) ?: continue
            if (minor <= 0) continue
            val cur = when (m.groupValues[1].lowercase().trimEnd('.')) {
                "rs", "inr", "₹" -> "INR"
                else -> m.groupValues[1].uppercase()
            }
            return minor to cur
        }
        bareAmount.find(body)?.let { m -> Money.parseMinor(m.groupValues[1])?.let { return it to "INR" } }
        return null
    }

    private fun direction(body: String): Direction? {
        val lower = body.lowercase()
        if (Regex("""payment\s+(of\s+.{0,40}\s+)?(has been\s+)?received\s+(on|towards|for)\s+(your\s+)?.{0,30}credit\s*card""").containsMatchIn(lower)) return Direction.CREDIT
        // An insurer or lender confirming it received YOUR payment ("received with thanks … towards premium") is money out.
        if (Regex("""received with thanks|received\s+.{0,40}\btowards\s+(your\s+)?(premium|policy|loan|emi)""").containsMatchIn(lower)) return Direction.DEBIT
        if (Regex("""credited\s+to\s+(your\s+)?(a/c|acct|account|card|.{0,20}bank)""").containsMatchIn(lower) &&
            !Regex("""debited\s+(from|by|for|with)""").containsMatchIn(lower.substringBefore("credited"))) return Direction.CREDIT
        val d = debitWords.find(body)?.range?.first
        val c = creditWords.find(body)?.range?.first
        return when {
            d != null && c != null -> if (d < c) Direction.DEBIT else Direction.CREDIT
            d != null -> Direction.DEBIT
            c != null -> Direction.CREDIT
            else -> null
        }
    }

    private fun method(lower: String): PaymentMethod = when {
        Regex("""\b(atm|cash withdrawal|withdrawn at)\b""").containsMatchIn(lower) -> PaymentMethod.ATM
        Regex("""\b(upi|vpa)\b|@[a-z]{2,}""").containsMatchIn(lower) -> PaymentMethod.UPI
        Regex("""\bneft\b""").containsMatchIn(lower) -> PaymentMethod.NEFT
        Regex("""\bimps\b""").containsMatchIn(lower) -> PaymentMethod.IMPS
        Regex("""\brtgs\b""").containsMatchIn(lower) -> PaymentMethod.RTGS
        Regex("""\b(ach|nach|ecs|e-?mandate|autopay|auto[- ]?debit|si\b|standing instruction)""").containsMatchIn(lower) -> PaymentMethod.AUTO_DEBIT
        Regex("""\b(chq|cheque|clg)\b""").containsMatchIn(lower) -> PaymentMethod.CHEQUE
        Regex("""\bcard\b|\bpos\b|card\s+(ending|no\.?|xx)""").containsMatchIn(lower) -> PaymentMethod.CARD
        Regex("""\b(netbanking|net banking|ib\b|billdesk|bill desk)""").containsMatchIn(lower) -> PaymentMethod.NET_BANKING
        Regex("""\bcash deposit|deposited in cash|cash dep""").containsMatchIn(lower) -> PaymentMethod.CASH
        else -> PaymentMethod.OTHER
    }

    private fun hints(lower: String, direction: Direction): Set<Hint> {
        val h = mutableSetOf<Hint>()
        fun has(r: String) = Regex(r).containsMatchIn(lower)
        if (direction == Direction.CREDIT && has("""\b(salary|sal\b|sal[\s\-/]|payroll)""")) h += Hint.SALARY
        if (direction == Direction.CREDIT && has("""\b(int\.?\s*pd|interest (credited|paid)|int\s*cr|\bint\b.{0,10}credited|interest)""")) h += Hint.INTEREST
        if (direction == Direction.CREDIT && has("""\b(dividend|div\b|\bdiv[\s\-/])""")) h += Hint.DIVIDEND
        if (has("""\brefund""")) h += Hint.REFUND
        if (has("""\b(reversed|reversal|credited back)""")) h += Hint.REVERSAL
        if (has("""\bcashback\b""")) h += Hint.CASHBACK
        if (has("""\b(atm|cash withdrawal)\b""")) h += Hint.ATM
        if (has("""\bemi\b""")) h += Hint.EMI
        if (has("""\b(loan|housing finance|hdfc ltd|hdfc limited|lic hfl|bajaj finance|home fin)""")) h += Hint.LOAN
        if (has("""\b(sip\b|systematic investment)""")) h += Hint.SIP
        if (has("""\b(mutual fund|\bmf\b|bse ltd|bse limited|nse clearing|nsccl|iccl|indian clearing corp|bsestarmf|cams|kfin|zerodha|groww|upstox|angel one|icici sec|hdfc sec|kotak sec)""")) h += Hint.MUTUAL_FUND
        if (has("""\b(lic\b|lic of india|insurance|premium|policy no)""")) h += Hint.INSURANCE
        if (has("""payment\s+(of\s+.{0,40}\s+)?(has been\s+)?received\s+(on|towards|for)\s+(your\s+)?.{0,30}credit\s*card""") ||
            (direction == Direction.CREDIT && has("""credit\s*card""") && has("""\b(payment|thank you)"""))) h += Hint.CARD_PAYMENT_RECEIVED
        if (direction == Direction.DEBIT && has("""(credit\s*card|\bcc\b)\s*(bill|payment|pymt|dues|a/c|no)|(to|towards|for)\s+.{0,30}credit\s*card|credit\s*card\s*(ending|xx|no)|cred\.club|@cred|\bcred\b|dreamplug|cardpay|ccpay|cc\s*pay|ccbill|card\s*bill|hdfccc|hdfcbankcc|sbicard|sbi\s*card|axiscc|axis\s*bank\s*credit|icicicc|icici\s*bank\s*credit\s*card|amex|kotakcc|idfccc|onecard|bbps.{0,20}card|autopay.{0,20}card|billdesk\*?.{0,12}(card|cc)""")) h += Hint.CARD_BILL_PAYMENT
        if (has("""\b(fixed deposit|\bfd\b|term deposit|\btd\b\s*(a/c|no|opened|booked)|deposit (booked|opened))""")) h += Hint.FIXED_DEPOSIT
        if (has("""\b(gst|tds|income tax|oltas|tin-nsdl|cbdt|tax payment|advance tax|challan)\b""")) h += Hint.TAX
        if (has("""\b(charges|chrg|chgs|fee|amc|annual fee|penal|gst on|late payment)\b""") && direction == Direction.DEBIT) h += Hint.BANK_CHARGE
        if (has("""\brent\b""")) h += Hint.RENT
        if (has("""\b(usd|eur|gbp|aed|sgd)\b|international|intl|forex|cross border""")) h += Hint.INTERNATIONAL
        if (has("""\b(ach|nach|ecs|auto[- ]?debit|si\b|standing instruction|autopay|e-?mandate)""")) h += Hint.AUTO_DEBIT
        if (direction == Direction.CREDIT && has("""cash deposit|deposited in cash|cash dep|by cash""")) h += Hint.CASH_DEPOSIT
        if (direction == Direction.CREDIT && has("""\b(loan disbursed|disbursement|disbursal|loan amount credited|loan\b.{0,60}\bhas been disbursed)""")) h += Hint.LOAN_DISBURSAL
        if (has("""\b(self transfer|own account|to self|between your accounts|self\b)""")) h += Hint.SELF_TRANSFER_WORDING
        return h
    }

    private fun cleanCounterparty(raw: String?): String? {
        if (raw == null) return null
        var s = raw.trim().trim('.', ',', ';', ':', '-', '*', '/').trim()
        s = s.replace(Regex("""(?i)\s+(on|ref|upi|via|for|is|has been)$"""), "")
        s = s.replace(Regex("""\s{2,}"""), " ")
        if (s.length < 2) return null
        if (counterpartyStop.matches(s)) return null
        if (Regex("""^[\d\s,.:/-]+$""").matches(s)) return null
        if (Regex("""(?i)^(your |the )?(a/c|acct|account|card)\b""").containsMatchIn(s)) return null
        return s.take(60)
    }

    override fun parse(sms: RawSms, sender: Institutions.SenderInfo): ParsedTransaction? {
        val body = sms.body.replace('\r', ' ')
        val flat = body.replace('\n', ' ')
        val lower = flat.lowercase()
        val trace = mutableListOf<String>()
        val (amount, currency) = findAmount(flat) ?: return null
        trace += "Amount ${Money.format(amount, currency, true)} found in text"
        val dir = direction(flat) ?: return null
        trace += "Direction ${dir.name.lowercase()} from transaction wording"
        val (mask, accType) = findAccount(flat)
        if (mask != null) trace += "Account ending $mask (${accType.name.lowercase().replace('_', ' ')})"
        val upiId = upi.find(flat)?.groupValues?.get(1)?.lowercase()
            ?.takeUnless { it.endsWith("@gmail") || it.contains("www") }
        val ref = refPatterns.asSequence().mapNotNull { it.find(flat)?.groupValues?.get(1) }.firstOrNull()
        if (ref != null) trace += "Reference $ref"
        val patterns = if (dir == Direction.DEBIT) debitCounterparty else creditCounterparty
        var counterparty: String? = null
        for (p in patterns) {
            // Search the multi-line body first (HDFC "To X\nOn date"), then flattened.
            val m = p.find(body) ?: p.find(flat) ?: continue
            val c = cleanCounterparty(m.groupValues[1])
            if (c != null && !(sender.institution != null && c.equals(sender.institution.name, true))) { counterparty = c; break }
        }
        if (counterparty == null && upiId != null) counterparty = upiId
        if (counterparty != null) trace += "Counterparty text \"$counterparty\""
        val date = DateParsing.extract(flat, sms.receivedAt)
        trace += if (date.fromMessage) "Date taken from message" else "Date not in message; used SMS receipt time"
        var h = hints(lower, dir)
        // A debit made ON a card is a purchase, never a payment of that card's bill.
        if (dir == Direction.DEBIT && accType in setOf(AccountType.CREDIT_CARD, AccountType.CARD_UNKNOWN, AccountType.DEBIT_CARD)) {
            h = h - Hint.CARD_BILL_PAYMENT
        }
        val status = when {
            Regex("""\b(pending|on hold|blocked|authori[sz]ation hold)\b""").containsMatchIn(lower) -> TxnStatus.PENDING
            else -> TxnStatus.CONFIRMED
        }
        return ParsedTransaction(
            institution = sender.institution?.name,
            senderId = sender.header,
            senderTrusted = sender.trusted,
            accountMask = mask,
            accountType = accType,
            amountMinor = amount,
            currency = currency,
            direction = dir,
            method = method(lower),
            merchantRaw = counterparty,
            upiId = upiId,
            reference = ref,
            txnTime = date.epochMillis,
            txnDateFromMessage = date.fromMessage,
            receivedAt = sms.receivedAt,
            balanceMinor = findBalance(flat),
            availableCreditMinor = creditLimitPattern.find(flat)?.let { Money.parseMinor(it.groupValues[1]) },
            status = status,
            parserId = id,
            parserVersion = version,
            hints = h,
            trace = trace,
            mentionedMasks = mentioned(flat, mask),
        )
    }
}
