package com.moneylens.core.lab

import com.moneylens.core.DateParsing
import com.moneylens.core.RawSms
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.random.Random

/**
 * A deterministic, entirely invented six-month SMS history for one persona, with ground truth.
 * Every message is synthetic (made-up names, references and amounts) and modelled on common Indian
 * alert formats. It deliberately contains the situations that caused review overload and double counting:
 * fund-house, lender and insurer confirmations of bank debits; card bill payments reported by both sides;
 * own-account transfers; bank + payment-app reports of one UPI payment; re-delivered alerts; refunds;
 * genuinely identical purchases; unknown local merchants; OTPs and promotions.
 */
object SyntheticHistory {
    enum class Truth { SPEND, INCOME, INVEST, EMI, INSURANCE, OWN_TRANSFER, CARD_BILL, PEOPLE, REFUND }

    /** One real-world money movement. Several SMS may describe it; it must be counted once. */
    data class Event(val id: String, val truth: Truth, val amountMinor: Long, val at: LocalDateTime, val note: String)

    data class Message(val sms: RawSms, val eventId: String?, val role: String)

    data class History(val events: List<Event>, val messages: List<Message>) {
        fun truthTotal(t: Truth, from: LocalDate? = null, to: LocalDate? = null): Long = events.filter {
            it.truth == t && (from == null || !it.at.toLocalDate().isBefore(from)) && (to == null || it.at.toLocalDate().isBefore(to))
        }.sumOf { it.amountMinor }
        /** Spending as the app defines it: purchases minus refunds (insurance premiums are reported in spending too). */
        fun truthSpending(from: LocalDate? = null, to: LocalDate? = null) =
            truthTotal(Truth.SPEND, from, to) + truthTotal(Truth.INSURANCE, from, to) - truthTotal(Truth.REFUND, from, to)
    }

    private val knownMerchants = listOf("SWIGGY", "ZOMATO", "BIGBASKET", "UBER INDIA", "IRCTC", "NETFLIX COM", "AIRTEL PAYMENTS", "BPCL FUEL",
        "APOLLO PHARMACY", "DMART", "CROMA RETAIL", "BLINKIT", "MYNTRA DESIGNS", "BOOKMYSHOW")
    private val localMerchants = listOf("SHREE SAI ENTERPRISES", "GANESH TRADERS", "KRISHNA GENERAL STORES", "VARDHAMAN AGENCIES",
        "R K MOBILE CENTRE", "OM SAI KIRANA", "JAI AMBE HARDWARE", "NEW LAXMI DAIRY")
    private val people = listOf("RAMESH KUMAR", "SUNITA RAO", "ANIL MEHTA")

    fun generate(start: LocalDate = LocalDate.of(2026, 6, 1), months: Int = 6, seed: Int = 42): History {
        val rnd = Random(seed)
        val events = ArrayList<Event>(); val msgs = ArrayList<Message>()
        var refN = 631_000_000_000L
        fun ref() = (++refN).toString()
        fun ms(t: LocalDateTime) = t.atZone(DateParsing.IST).toInstant().toEpochMilli()
        fun f(p: String, t: LocalDateTime) = t.format(DateTimeFormatter.ofPattern(p, Locale.ENGLISH))
        fun rs(minor: Long): String { val r = minor / 100; val p = minor % 100; return if (p == 0L) "$r.00" else "$r.${p.toString().padStart(2, '0')}" }
        fun inr(minor: Long): String { // Indian grouping, e.g. 1,20,000.00
            val r = (minor / 100).toString(); val p = (minor % 100).toString().padStart(2, '0')
            val g = if (r.length <= 3) r else r.dropLast(3).reversed().chunked(2).joinToString(",").reversed() + "," + r.takeLast(3)
            return "$g.$p"
        }
        fun ev(id: String, t: Truth, a: Long, at: LocalDateTime, note: String) { events += Event(id, t, a, at, note) }
        fun m(sender: String, body: String, at: LocalDateTime, eventId: String?, role: String) { msgs += Message(RawSms(sender, body, ms(at)), eventId, role) }
        var n = 0
        fun nid(p: String) = "$p-${++n}"

        for (mi in 0 until months) {
            val mStart = start.plusMonths(mi.toLong())
            val days = mStart.lengthOfMonth()
            // Salary
            run {
                val at = mStart.atTime(9, 5); val id = nid("salary"); val a = 85_000_00L
                ev(id, Truth.INCOME, a, at, "Salary")
                m("VM-HDFCBK", "Update! INR ${inr(a)} deposited in HDFC Bank A/c XX4821 on ${f("dd-MMM-yy", at).uppercase()} for NEFT Cr-CITI0000002-NORTHWIND SYSTEMS PVT LTD-SALARY-CITIN26${ref().takeLast(8)}. Avl bal INR 1,02,345.50.", at, id, "primary")
            }
            // Rent to landlord (a person)
            run {
                val at = mStart.plusDays(2).atTime(10, 15); val id = nid("rent"); val a = 25_000_00L; val r = ref()
                ev(id, Truth.PEOPLE, a, at, "Rent to landlord")
                m("VM-HDFCBK", "Sent Rs.${rs(a)}\nFrom HDFC Bank A/C *4821\nTo RAMESH KUMAR\nOn ${f("dd/MM/yy", at)}\nRef $r\nNot You?\nCall 18002586161/SMS BLOCK UPI to 7308080808", at, id, "primary")
            }
            // EMI: bank ACH debit + lender acknowledgement
            run {
                val at = mStart.plusDays(4).atTime(6, 30); val id = nid("emi"); val a = 11_235_00L
                ev(id, Truth.EMI, a, at, "Loan EMI")
                m("VM-HDFCBK", "Rs ${rs(a)} debited from a/c **4821 on ${f("dd-MM-yy", at)} towards ACH DR BAJAJ FINANCE EMI. Not you? Call 18002586161", at, id, "primary")
                m("VM-BFLCMS", "Dear Customer, EMI of Rs ${inr(a).substringBefore('.')} for Loan A/c 4P1234567 has been successfully debited from your bank account on ${f("dd-MM-yyyy", at)}. Thank you - Bajaj Finance", at.plusHours(3), id, "confirmation")
            }
            // SIP: bank ACH + fund registrar confirmation the next day
            run {
                val at = mStart.plusDays(9).atTime(7, 0); val id = nid("sip"); val a = 5_000_00L
                ev(id, Truth.INVEST, a, at, "Mutual fund SIP")
                m("AX-ICICIB", "Your account XX312 has been debited with INR ${inr(a)} on ${f("dd-MMM-yy", at)} towards ACH-DR-BSE STAR MF SIP. Available Balance: INR 54,321.00. -ICICI Bank", at, id, "primary")
                m("VM-CAMSMF", "Dear Investor, your SIP purchase of Rs.${inr(a)} in Parag Parikh Flexi Cap Fund-Direct Growth Folio 12345678 for NAV date ${f("dd-MMM-yyyy", at)} has been processed. -CAMS", at.plusDays(1).withHour(18), id, "confirmation")
            }
            // Insurance premium in the first and fourth month: bank debit + insurer receipt
            if (mi % 3 == 0) {
                val at = mStart.plusDays(14).atTime(11, 0); val id = nid("lic"); val a = 24_528_00L
                ev(id, Truth.INSURANCE, a, at, "Life insurance premium")
                m("VM-HDFCBK", "Rs ${rs(a)} debited from a/c **4821 on ${f("dd-MM-yy", at)} towards LIC PREMIUM 912345678. Not you? Call 18002586161", at, id, "primary")
                m("VM-LICIND", "Received with thanks Rs.${rs(a)} towards premium for policy no 912345678 on ${f("dd/MM/yyyy", at)}. -LIC of India", at.plusHours(5), id, "confirmation")
            }
            // Own-account transfer HDFC -> ICICI with the same IMPS reference on both sides
            run {
                val at = mStart.plusDays(5).atTime(20, 10); val id = nid("own"); val a = 20_000_00L; val r = ref()
                ev(id, Truth.OWN_TRANSFER, a, at, "Own transfer HDFC to ICICI")
                m("VM-HDFCBK", "Rs ${rs(a)} debited from a/c **4821 on ${f("dd-MM-yy", at)} to a/c **0312 (IMPS Ref No. $r). Not you? Call 18002586161", at, id, "primary")
                m("VK-ICICIB-S", "Dear Customer, Acct XX312 is credited with Rs ${inr(a)} on ${f("dd-MMM-yy", at)} from TEST USER. IMPS Ref No: $r. -ICICI Bank", at.plusMinutes(1), id, "other-side")
            }
            // Card purchases, then the bill paid from the bank and confirmed by the card issuer
            var cardTotal = 0L
            repeat(18 + rnd.nextInt(8)) {
                val d = rnd.nextInt(days); val at = mStart.plusDays(d.toLong()).atTime(10 + rnd.nextInt(11), rnd.nextInt(60), rnd.nextInt(60))
                val local = rnd.nextInt(10) < 3
                val merch = if (local) localMerchants[rnd.nextInt(localMerchants.size)] else knownMerchants[rnd.nextInt(knownMerchants.size)]
                val a = (150 + rnd.nextInt(4500)) * 100L
                val id = nid("card")
                ev(id, Truth.SPEND, a, at, "Card purchase at $merch")
                cardTotal += a
                if (rnd.nextBoolean()) m("AD-HDFCBK-S", "Spent Rs.${rs(a)} On HDFC Bank Card 7712 At $merch On ${f("yyyy-MM-dd:HH:mm:ss", at)} Not You? To Block+Reissue Call 18002586161/SMS BLOCK CC 7712 to 7308080808", at, id, "primary")
                else m("VM-SBICRD", "Rs.${inr(a)} spent on your SBI Credit Card ending 8824 at $merch on ${f("dd/MM/yy", at)}. Trxn. not done by you? Report at https://sbicard.com/Dispute", at, id, "primary")
            }
            run {
                val at = mStart.plusDays(17).atTime(12, 0); val id = nid("cardbill"); val a = 30_000_00L + rnd.nextInt(20_000) * 100L; val r = ref()
                ev(id, Truth.CARD_BILL, a, at, "Credit card bill paid")
                m("VM-HDFCBK", "Rs.${inr(a)} debited from A/c XX4821 on ${f("dd-MM-yy", at)} towards HDFC Bank Credit Card ending 7712 payment. Ref $r", at, id, "primary")
                m("VM-HDFCBK", "Payment of Rs ${inr(a)} has been received on your HDFC Bank Credit Card ending 7712 on ${f("dd-MM-yy", at)}. Thank you", at.plusHours(2), id, "other-side")
            }
            // UPI payments from the bank account; some also reported by the payment app
            repeat(22 + rnd.nextInt(10)) {
                val d = rnd.nextInt(days); val at = mStart.plusDays(d.toLong()).atTime(8 + rnd.nextInt(13), rnd.nextInt(60))
                val local = rnd.nextInt(10) < 5
                val merch = if (local) localMerchants[rnd.nextInt(localMerchants.size)] else knownMerchants[rnd.nextInt(knownMerchants.size)]
                val a = (40 + rnd.nextInt(2500)) * 100L; val r = ref(); val id = nid("upi")
                ev(id, Truth.SPEND, a, at, "UPI to $merch")
                m("VM-HDFCBK", "Sent Rs.${rs(a)}\nFrom HDFC Bank A/C *4821\nTo $merch\nOn ${f("dd/MM/yy", at)}\nRef $r\nNot You?\nCall 18002586161/SMS BLOCK UPI to 7308080808", at, id, "primary")
                when (rnd.nextInt(10)) {
                    0, 1 -> m("VM-PHONPE", "Sent Rs.${rs(a)} to $merch using PhonePe UPI from HDFC Bank a/c XX4821. UPI Ref $r", at.plusMinutes(1), id, "app-report")
                    2 -> m("VM-PHONPE", "Paid Rs.${rs(a)} to $merch via PhonePe.", at.plusMinutes(1), id, "app-report-no-ref")
                    3 -> m("VM-HDFCBK", "Sent Rs.${rs(a)}\nFrom HDFC Bank A/C *4821\nTo $merch\nOn ${f("dd/MM/yy", at)}\nRef $r\nNot You?\nCall 18002586161/SMS BLOCK UPI to 7308080808", at.plusMinutes(4), id, "redelivered")
                    else -> Unit
                }
            }
            // Money to family members (people)
            run {
                val at = mStart.plusDays(12).atTime(19, 0); val who = people[rnd.nextInt(people.size)]
                val a = 3_000_00L + rnd.nextInt(7_000) * 100L; val id = nid("person")
                ev(id, Truth.PEOPLE, a, at, "To $who")
                m("VM-HDFCBK", "Sent Rs.${rs(a)}\nFrom HDFC Bank A/C *4821\nTo $who\nOn ${f("dd/MM/yy", at)}\nRef ${ref()}\nNot You?\nCall 18002586161/SMS BLOCK UPI to 7308080808", at, id, "primary")
            }
            // Two genuinely separate identical purchases at the same café, 42 minutes apart
            run {
                val at = mStart.plusDays(20).atTime(9, 10)
                for (k in 0..1) {
                    val t = at.plusMinutes(42L * k); val id = nid("coffee")
                    ev(id, Truth.SPEND, 120_00L, t, "Coffee (genuine repeat)")
                    m("AD-HDFCBK-S", "Spent Rs.120.00 On HDFC Bank Card 7712 At CHAAYOS On ${f("yyyy-MM-dd:HH:mm:ss", t)} Not You? To Block+Reissue Call 18002586161", t, id, "primary")
                }
            }
            // A refund in alternate months
            if (mi % 2 == 1) {
                val at = mStart.plusDays(22).atTime(16, 0); val a = 1_299_00L; val buy = nid("card"); val rid = nid("refund")
                ev(buy, Truth.SPEND, a, at.minusDays(6), "Purchase later refunded"); cardTotal += a
                m("AD-HDFCBK-S", "Spent Rs.${rs(a)} On HDFC Bank Card 7712 At MYNTRA DESIGNS On ${f("yyyy-MM-dd:HH:mm:ss", at.minusDays(6))} Not You? To Block+Reissue Call 18002586161", at.minusDays(6), buy, "primary")
                ev(rid, Truth.REFUND, a, at, "Refund from Myntra")
                m("VM-HDFCBK", "Dear Customer, Rs.${rs(a)} has been credited to your HDFC Bank Card ending 7712 on ${f("dd-MM-yy", at)} as refund from MYNTRA DESIGNS. Avl limit: Rs 1,12,000", at, rid, "primary")
            }
            // Non-transactions that must never count
            val d0 = mStart.plusDays(3).atTime(13, 0)
            m("VM-HDFCBK", "${100000 + rnd.nextInt(899999)} is your OTP for txn of Rs.2,000.00 at AMAZON on HDFC Bank card ending 7712. OTPs are SECRET. DO NOT share OTP with anyone", d0, null, "otp")
            m("VM-BAJFIN", "Congratulations! You are pre-approved for a Personal Loan up to Rs 5,00,000 credited instantly to your account. Apply now: bit.ly/xyz T&C", d0.plusDays(1), null, "promo")
            m("+919812345678", "Dear user Rs.1000000 credited to your account. To claim click http://bit.ly/claimnow and verify KYC", d0.plusDays(2), null, "scam")
        }
        msgs.sortBy { it.sms.receivedAt }
        return History(events, msgs)
    }
}
