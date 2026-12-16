package com.moneylens.core

/**
 * Decides what kind of message an SMS is. The rule of thumb: a monetary amount on its own
 * never makes a transaction; there must be completed-transaction wording.
 */
object MessageClassifier {

    private val otp = Regex("""(?i)\b(otp|one[\s-]?time[\s-]?password|verification code|auth(?:entication)? code|secure code|cvv)\b|\bis your .{0,25}code\b""")
    private val amountPresent = Regex("""(?i)(rs\.?|inr|₹|usd|eur|gbp|aed)\s*:?\s*\d|\b(debited|credited) by\s*\d""")
    private val completedVerb = Regex(
        """(?i)\b(debited|credited|spent|sent|paid|withdrawn|deposited|transferred|charged|refunded|reversed|received|purchase|txn|transaction of|disbursed|has a debit|has a credit)\b|\b(dr|cr)\.\s+(from|to)\b"""
    )
    private val futureDebit = Regex("""(?i)\b(will be|shall be|to be|would be|is scheduled to be|scheduled for)\s+(debited|charged|deducted|auto[- ]?debited|processed)\b""")
    private val pastConfirm = Regex("""(?i)\b(has been|have been|is|was|were)\s+(debited|credited|charged|deducted|reversed|refunded)\b""")
    private val failed = Regex("""(?i)\b(failed|declined|unsuccessful|could not be (processed|completed)|was not successful|rejected|insufficient (funds|balance))\b""")
    private val request = Regex("""(?i)\b(has requested|requested money|collect request|payment request|on approving|approve the request|requesting (rs|inr|₹))""")
    private val mandate = Regex("""(?i)\b(e-?mandate|mandate|autopay|standing instruction|si\b|nach registration)\b.*\b(registered|created|set up|setup|activated|successful|approved|revoked|cancelled|modified)\b""")
    private val reminder = Regex("""(?i)\b(due (on|by|date)|is due|payment due|total (amt|amount) due|min(imum)?\.? (amt|amount) due|statement (is )?generated|bill (is )?generated|reminder|upcoming|ensure (sufficient|adequate) balance|keep sufficient)""")
    private val promo = Regex(
        """(?i)\b(pre-?approved|offer|apply now|click here|limited period|eligible for|upgrade|t&c|tnc|win|congratulations|exclusive|avail|instant loan|loan of up to|get up to|enjoy|discount|use code|shop now|book now|limit (enhancement|increase)|interest rate of|emi starting|lowest emi)\b"""
    )
    private val balanceOnly = Regex("""(?i)\b(available balance|avl\.? bal|available bal|a/c bal|balance (is|in)|bal(ance)? as on|closing balance)\b""")

    fun classify(body: String): MessageKind {
        val text = body.replace('\n', ' ')
        if (otp.containsMatchIn(text)) return MessageKind.OTP
        if (!amountPresent.containsMatchIn(text)) return MessageKind.NON_FINANCIAL
        if (request.containsMatchIn(text)) return MessageKind.REQUEST
        val hasFuture = futureDebit.containsMatchIn(text)
        val hasPastConfirm = pastConfirm.containsMatchIn(text)
        if (failed.containsMatchIn(text) && !Regex("""(?i)\b(has been|have been|is|was|were)\s+(reversed|refunded|credited back)\b|\brefund (of .{0,30})?(has been )?credited\b|\bcredited back\b|\bcredited\b.{0,80}\b(reversal|refund)\b""").containsMatchIn(text)) {
            return MessageKind.FAILED
        }
        if (mandate.containsMatchIn(text) && !hasPastConfirm) return MessageKind.MANDATE
        if (hasFuture && !hasPastConfirm) return MessageKind.REMINDER
        val verb = completedVerb.containsMatchIn(text)
        if (reminder.containsMatchIn(text) && !Regex("""(?i)\b(payment (of .{0,30})?(has been )?received|thank you for (your )?payment|paid towards)\b""").containsMatchIn(text)) {
            // statement / due-date messages mention amounts but record no movement
            if (!Regex("""(?i)\b(debited|spent|withdrawn|credited to)\b""").containsMatchIn(text)) return MessageKind.REMINDER
        }
        if (promo.containsMatchIn(text) && !Regex("""(?i)\b(debited|credited|spent|withdrawn|a/c|acct|card (x|ending|no)|ref(\s*no)?)\b""").containsMatchIn(text)) {
            return MessageKind.PROMOTIONAL
        }
        if (looksLikeScamOrPromo(text)) return MessageKind.PROMOTIONAL
        if (!verb) {
            return if (balanceOnly.containsMatchIn(text)) MessageKind.BALANCE else MessageKind.NON_FINANCIAL
        }
        // "received" alone with a promo flavour (e.g. "you have received a voucher") is not a money movement
        if (Regex("""(?i)\b(voucher|reward points|coupon|scratch card)\b""").containsMatchIn(text) &&
            !Regex("""(?i)\b(debited|credited|spent)\b""").containsMatchIn(text)) return MessageKind.PROMOTIONAL
        return MessageKind.TRANSACTION
    }

    private val link = Regex("""(?i)(https?://|www\.|bit\.ly|tinyurl|\.ly/|\.me/|wa\.me|t\.me/|\b[a-z0-9-]+\.(com|in|xyz|top|club|link|online|site|info)/\S*)""")
    private val lure = Regex("""(?i)\b(claim|withdraw|redeem|activate|unlock|verify|kyc|lottery|jackpot|lucky|winner|won|prize|congrat\w*|reward|bonus|gift|free|kbc|approved|sanctioned|eligible|pre-?approved|instant|limited time|expires?|hurry|apply|click|tap|download|install|call now|whatsapp)\b""")
    private val maskedAccount = Regex("""(?i)(a/c|acct|account|card|\bac\b)[^\n]{0,15}?(x+|\*+)\s*\d{3,6}|\b(xx+|\*{2,})\d{3,6}\b|\b(card|a/c|acct|account)\s*(no\.?)?\s*\d{4}\b|ending\s*(with|in)?\s*\d{4}""")
    private val reference = Regex("""(?i)\b(ref|utr|rrn|upi|imps|neft)\b[^\n]{0,12}\d{6,}""")

    /**
     * Fake "credited" alerts (lottery, wallet bonus, loan "credited", KYC bait) share a shape:
     * a lure word or a link, and no masked account number or transaction reference. Genuine bank
     * alerts almost always carry a masked account/card and often a reference.
     */
    fun looksLikeScamOrPromo(text: String): Boolean {
        val hasMask = maskedAccount.containsMatchIn(text)
        val hasRef = reference.containsMatchIn(text)
        val hasLink = link.containsMatchIn(text)
        val hasLure = lure.containsMatchIn(text)
        if (!hasMask && !hasRef && (hasLink || hasLure)) return true
        // Even with a mask, lottery/claim language plus a link is never a bank alert.
        if (hasLink && Regex("""(?i)\b(claim|withdraw|redeem|lottery|jackpot|winner|won|prize|kbc|bonus)\b""").containsMatchIn(text)) return true
        return false
    }
}
