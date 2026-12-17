package com.moneylens.core.lab

import com.moneylens.core.DateParsing
import com.moneylens.core.RawSms
import com.moneylens.core.lab.SyntheticHistory.Event
import com.moneylens.core.lab.SyntheticHistory.History
import com.moneylens.core.lab.SyntheticHistory.Message
import com.moneylens.core.lab.SyntheticHistory.Truth
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Small invented histories for the cases where duplicate handling can go wrong in either direction:
 * genuine repeats that must both count, and one payment reported twice that must count once.
 */
object DuplicateScenarios {
    data class Scenario(val name: String, val expectation: String, val history: History)

    private class B {
        val events = ArrayList<Event>(); val msgs = ArrayList<Message>(); var n = 0
        fun ev(t: Truth, a: Long, at: LocalDateTime, note: String): String { val id = "e${++n}"; events += Event(id, t, a, at, note); return id }
        fun sms(sender: String, body: String, at: LocalDateTime, id: String?, role: String = "primary") {
            msgs += Message(RawSms(sender, body, at.atZone(DateParsing.IST).toInstant().toEpochMilli()), id, role)
        }
        fun build() = History(events, msgs.sortedBy { it.sms.receivedAt })
    }

    private val base = LocalDateTime.of(2026, 12, 14, 0, 0)
    private fun f(p: String, t: LocalDateTime) = t.format(DateTimeFormatter.ofPattern(p, Locale.ENGLISH))

    fun all(): List<Scenario> = listOf(
        Scenario("Repeated Google Play purchases", "3 separate ₹99 card payments within 3 minutes: all 3 count", B().apply {
            for (k in 0..2) { val t = base.withHour(21).plusSeconds(70L * k + 5); val id = ev(Truth.SPEND, 99_00, t, "Google Play #$k")
                sms("AD-HDFCBK-S", "Spent Rs.99.00 On HDFC Bank Card 7712 At GOOGLE PLAY On ${f("yyyy-MM-dd:HH:mm:ss", t)} Not You? To Block+Reissue Call 18002586161", t, id) }
        }.build()),
        Scenario("Same merchant, same day, two UPI payments", "Two ₹250 payments to the same merchant 2 minutes apart, different references: both count", B().apply {
            for (k in 0..1) { val t = base.withHour(13).plusMinutes(2L * k); val id = ev(Truth.SPEND, 250_00, t, "Swiggy #$k")
                sms("VM-HDFCBK", "Sent Rs.250.00\nFrom HDFC Bank A/C *4821\nTo SWIGGY\nOn ${f("dd/MM/yy", t)}\nRef 63500000${100 + k}\nNot You?\nCall 18002586161/SMS BLOCK UPI to 7308080808", t, id) }
        }.build()),
        Scenario("Same payment, two differently worded alerts", "One ₹1,500 debit alerted twice, balance unchanged: counts once", B().apply {
            val t = base.withHour(18); val id = ev(Truth.SPEND, 1_500_00, t, "Grocery")
            sms("AX-ICICIB", "Your account XX312 has been debited with INR 1,500.00 on ${f("dd-MMM-yy", t)} towards UPI-BIG BAZAAR. Available Balance: INR 20,000.00. -ICICI Bank", t, id)
            sms("AX-ICICIB", "Dear Customer, your account XX312 has been debited with INR 1,500.00 on ${f("dd-MMM-yy", t)} towards UPI-BIG BAZAAR. Available Balance: INR 20,000.00. -ICICI Bank", t.plusMinutes(1), id, "reworded")
        }.build()),
        Scenario("Two genuine payments, balance moved", "Two ₹1,500 debits a minute apart, balance fell twice: both count", B().apply {
            val t = base.withHour(18)
            for ((k, bal) in listOf("20,000.00", "18,500.00").withIndex()) { val id = ev(Truth.SPEND, 1_500_00, t.plusMinutes(k.toLong()), "Grocery #$k")
                sms("AX-ICICIB", "Your account XX312 has been debited with INR 1,500.00 on ${f("dd-MMM-yy", t)} towards UPI-BIG BAZAAR. Available Balance: INR $bal. -ICICI Bank", t.plusMinutes(k.toLong()), id) }
        }.build()),
        Scenario("Same amount from two bank accounts", "₹2,000 paid from HDFC and ₹2,000 from ICICI in the same minute: both count", B().apply {
            val t = base.withHour(10)
            val a = ev(Truth.SPEND, 2_000_00, t, "Electricity bill from HDFC")
            sms("VM-HDFCBK", "Rs 2000.00 debited from a/c **4821 on ${f("dd-MM-yy", t)} towards BILLPAY MSEDCL ELECTRICITY. Not you? Call 18002586161", t, a)
            val b = ev(Truth.SPEND, 2_000_00, t.plusSeconds(30), "Gas bill from ICICI")
            sms("AX-ICICIB", "Your account XX312 has been debited with INR 2,000.00 on ${f("dd-MMM-yy", t)} towards UPI-MAHANAGAR GAS. Available Balance: INR 9,000.00. -ICICI Bank", t.plusSeconds(30), b)
        }.build()),
        Scenario("Delayed payment-app report", "Bank alert, then the payment app's report 40 minutes later: counts once", B().apply {
            val t = base.withHour(11); val id = ev(Truth.SPEND, 640_00, t, "Kirana")
            sms("VM-HDFCBK", "Sent Rs.640.00\nFrom HDFC Bank A/C *4821\nTo SHREE SAI ENTERPRISES\nOn ${f("dd/MM/yy", t)}\nRef 635000000201\nNot You?\nCall 18002586161/SMS BLOCK UPI to 7308080808", t, id)
            sms("VM-PHONPE", "Paid Rs.640.00 to SHREE SAI ENTERPRISES via PhonePe.", t.plusMinutes(40), id, "app-report-no-ref")
        }.build()),
        Scenario("Two real payments, each also reported by the app", "Two ₹300 payments 5 minutes apart, each with a bank alert and an app report: counts twice", B().apply {
            for (k in 0..1) { val t = base.withHour(16).plusMinutes(5L * k); val id = ev(Truth.SPEND, 300_00, t, "Dairy #$k")
                sms("VM-HDFCBK", "Sent Rs.300.00\nFrom HDFC Bank A/C *4821\nTo NEW LAXMI DAIRY\nOn ${f("dd/MM/yy", t)}\nRef 63500000030$k\nNot You?\nCall 18002586161/SMS BLOCK UPI to 7308080808", t, id)
                sms("VM-PHONPE", "Paid Rs.300.00 to NEW LAXMI DAIRY via PhonePe.", t.plusMinutes(1), id, "app-report-no-ref") }
        }.build()),
        Scenario("Delayed fund-house confirmation", "SIP debit, registrar confirmation two days later: counts once, as an investment", B().apply {
            val t = base.withHour(7); val id = ev(Truth.INVEST, 2_500_00, t, "SIP")
            sms("AX-ICICIB", "Your account XX312 has been debited with INR 2,500.00 on ${f("dd-MMM-yy", t)} towards ACH-DR-BSE STAR MF SIP. Available Balance: INR 7,500.00. -ICICI Bank", t, id)
            sms("VM-CAMSMF", "Dear Investor, your SIP purchase of Rs.2,500.00 in Example Flexi Cap Fund-Direct Growth Folio 12345678 for NAV date ${f("dd-MMM-yyyy", t)} has been processed. -CAMS", t.plusDays(2).withHour(18), id, "confirmation")
        }.build()),
    )
}
