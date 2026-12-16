package com.moneylens.app.data

import com.moneylens.core.RawSms
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * Synthetic demo alerts, generated relative to today. Every resulting row is flagged isDemo and
 * shown with a DEMO badge; Settings > Remove demo data deletes all of it. No real figures are used.
 */
object DemoData {
    fun messages(today: LocalDate = LocalDate.now(com.moneylens.core.DateParsing.IST)): List<RawSms> {
        val f = DateTimeFormatter.ofPattern("dd-MM-yy")
        val out = mutableListOf<RawSms>()
        fun at(daysAgo: Long, hour: Int = 11) = today.minusDays(daysAgo).atTime(hour, 5).atZone(com.moneylens.core.DateParsing.IST).toInstant().toEpochMilli()
        fun d(daysAgo: Long) = today.minusDays(daysAgo).format(f)
        var ref = 900000000100L
        fun r() = (ref++).toString()
        out += RawSms("VM-DEMOBK", "[DEMO] Rs.1,20,000.00 credited to Demo Bank A/c XX0001 on ${d(14)} by NEFT-SALARY DEMO EMPLOYER PVT LTD. Avl bal Rs 2,10,000.00", at(14, 9))
        out += RawSms("VM-DEMOBK", "[DEMO] Sent Rs.640.00\nFrom Demo Bank A/C *0001\nTo SWIGGY\nOn ${d(12)}\nRef ${r()}", at(12, 20))
        out += RawSms("VM-DEMOBK", "[DEMO] Spent Rs.2,150 On Demo Bank Credit Card 0009 At DEMO FUEL STATION On ${d(10)}", at(10, 8))
        out += RawSms("VM-DEMOBK", "[DEMO] Rs.18,500.00 debited from Demo Bank XX0001 on ${d(8)}. Info: ACH D- DEMO HOME LOAN EMI. Avl bal Rs 1,80,000", at(8, 7))
        out += RawSms("VM-DEMOBK", "[DEMO] Rs.5,000.00 debited from Demo Bank A/c XX0001 on ${d(6)}. Info: ACH D- NSE CLEARING LTD-SIP", at(6, 10))
        out += RawSms("VM-DEMOBK", "[DEMO] Sent Rs.1,499.00\nFrom Demo Bank A/C *0001\nTo DEMO ELECTRICITY BOARD\nOn ${d(5)}\nRef ${r()}", at(5, 18))
        out += RawSms("VM-DEMOBK", "[DEMO] Sent Rs.10,000.00\nFrom Demo Bank A/C *0001\nTo DEMO FAMILY MEMBER\nOn ${d(4)}\nRef ${r()}", at(4, 12))
        out += RawSms("VM-DEMOBK", "[DEMO] Spent Rs.899 On Demo Bank Credit Card 0009 At GOOGLE PLAY On ${d(3)}", at(3, 22))
        out += RawSms("VM-DEMOBK", "[DEMO] Rs.12,000.00 debited from A/c XX0001 on ${d(2)} towards Demo Bank Credit Card bill payment. Ref ${r()}", at(2, 9))
        out += RawSms("VM-DEMOBK", "[DEMO] Payment of Rs 12,000.00 has been received on your Demo Bank Credit Card ending 0009 on ${d(2)}. Thank you", at(2, 9))
        out += RawSms("VM-DEMOBK", "[DEMO] Spent Rs.379 On Demo Bank Credit Card 0009 At BLINKIT On ${d(1)}", at(1, 19))
        out += RawSms("VM-DEMOBK", "[DEMO] Rs.379.00 refund credited to your Demo Bank Credit Card x0009 from BLINKIT on ${d(0)}", at(0, 10))
        return out
    }
}
