package com.moneylens.core

import java.time.LocalDateTime

/**
 * Synthetic, anonymised SMS fixtures. Account digits, names, references and amounts are invented.
 * Formats imitate publicly seen Indian bank alert styles; they are not copies of any real user's messages.
 */
object Corpus {
    fun t(y: Int, mo: Int, d: Int, h: Int = 10, mi: Int = 0): Long =
        LocalDateTime.of(y, mo, d, h, mi).atZone(DateParsing.IST).toInstant().toEpochMilli()

    data class Case(
        val name: String,
        val sms: RawSms,
        val kind: MessageKind,
        val amountMinor: Long? = null,
        val direction: Direction? = null,
        val mask: String? = null,
        val merchantContains: String? = null,
        val reference: String? = null,
        val currency: String = "INR",
        val event: EventType? = null,
        val category: String? = null,
    )

    val received = t(2026, 12, 15, 10, 30)

    val cases = listOf(
        Case("HDFC UPI debit (multi-line)",
            RawSms("VM-HDFCBK-S", "Sent Rs.950.00\nFrom HDFC Bank A/C *1234\nTo GOOGLE PLAY\nOn 15/12/26\nRef 434512345678\nNot You?\nCall 18002586161/SMS BLOCK UPI to 7308080808", received),
            MessageKind.TRANSACTION, 95000, Direction.DEBIT, "1234", "GOOGLE PLAY", "434512345678", event = EventType.EXPENSE, category = "other.digital"),
        Case("HDFC card spend",
            RawSms("AD-HDFCBK", "Spent Rs.379 On HDFC Bank Card 5678 At BLINKIT On 2026-12-15:10:22:11 Not You? To Block+Reissue Call 18002586161/SMS BLOCK CC 5678 to 7308080808", received),
            MessageKind.TRANSACTION, 37900, Direction.DEBIT, "5678", "BLINKIT", event = EventType.EXPENSE, category = "household.groceries"),
        Case("HDFC UPI credit",
            RawSms("JD-HDFCBK", "Credit Alert!\nRs.5000.00 credited to HDFC Bank A/c XX1234 on 15-12-26 from VPA testpayer@okicici (UPI 434512345679)", received),
            MessageKind.TRANSACTION, 500000, Direction.CREDIT, "1234", "testpayer@okicici", "434512345679"),
        Case("HDFC ACH home loan EMI",
            RawSms("VM-HDFCBK", "UPDATE: INR 2,26,726.00 debited from HDFC Bank XX1234 on 15-DEC-26. Info: ACH D- HDFC LTD-1234567. Avl bal:INR 1,23,456.00", received),
            MessageKind.TRANSACTION, 22672600, Direction.DEBIT, "1234", "HDFC LTD", event = EventType.DEBT_REPAYMENT),
        Case("ICICI UPI debit to a person",
            RawSms("AX-ICICIT", "ICICI Bank Acct XX123 debited for Rs 3,000.00 on 15-Dec-26; SANTOSH KUMARAN credited. UPI:434512345680. Call 18002662 for dispute. SMS BLOCK 123 to 9215676766.", received),
            MessageKind.TRANSACTION, 300000, Direction.DEBIT, "123", "SANTOSH KUMARAN", "434512345680", event = EventType.PEOPLE_TRANSFER),
        Case("ICICI credit card at fuel merchant",
            RawSms("VK-ICICIB", "INR 1,078.00 spent using ICICI Bank Card XX9876 on 15-Dec-26 on ROYAL AUTO. Avl Limit: INR 1,23,456.00. If not you, call 1800 2662/SMS BLOCK 9876 to 9215676766", received),
            MessageKind.TRANSACTION, 107800, Direction.DEBIT, "9876", "ROYAL AUTO"),
        Case("SBI UPI to LIC (no currency symbol)",
            RawSms("JM-SBIUPI", "Dear UPI user A/C X4321 debited by 2528.0 on date 15Dec26 trf to LIC OF INDIA Refno 434512345681. If not u? call 1800111109. -SBI", received),
            MessageKind.TRANSACTION, 252800, Direction.DEBIT, "4321", "LIC OF INDIA", "434512345681", event = EventType.INSURANCE),
        Case("SBI credit from person",
            RawSms("BZ-SBIINB", "Dear SBI User, your A/c X4321-credited by Rs.5000 on 15Dec26 transfer from RAMESH KUMAR Ref No 434512345682 -SBI", received),
            MessageKind.TRANSACTION, 500000, Direction.CREDIT, "4321", "RAMESH KUMAR", "434512345682"),
        Case("Axis UPI P2M",
            RawSms("AD-AXISBK", "INR 500.00 debited\nA/c no. XX7890\n15-12-26, 10:11:12\nUPI/P2M/434512345683/ZOMATO LTD\nNot you? SMS BLOCKUPI Cust ID to 919951860002\nAxis Bank", received),
            MessageKind.TRANSACTION, 50000, Direction.DEBIT, "7890", "ZOMATO", "434512345683", event = EventType.EXPENSE, category = "food.delivery"),
        Case("Kotak UPI to handle",
            RawSms("VM-KOTAKB", "Sent Rs.250.00 from Kotak Bank AC X5555 to swiggy@icici on 15-12-26.UPI Ref 434512345684. Not you, https://kotak.com/KBANKT/Fraud", received),
            MessageKind.TRANSACTION, 25000, Direction.DEBIT, "5555", "swiggy", "434512345684", category = "food.delivery"),
        Case("Salary NEFT",
            RawSms("VM-HDFCBK", "Rs.4,50,000.00 credited to HDFC Bank A/c XX1234 on 01-12-26 by NEFT-SALARY ACME TECH PVT LTD. Avl bal Rs 5,12,000.00", received),
            MessageKind.TRANSACTION, 45000000, Direction.CREDIT, "1234", "ACME", event = EventType.INCOME, category = "income.salary"),
        Case("Credit card payment received",
            RawSms("VM-HDFCBK", "Payment of Rs 25,000.00 has been received on your HDFC Bank Credit Card ending 5678 on 10-12-26. Thank you", received),
            MessageKind.TRANSACTION, 2500000, Direction.CREDIT, "5678", event = EventType.CARD_SETTLEMENT),
        Case("Bank debit for card bill",
            RawSms("VM-HDFCBK", "Rs.25,000.00 debited from A/c XX1234 on 10-12-26 towards HDFC Bank Credit Card bill payment. Ref 555512345690", received),
            MessageKind.TRANSACTION, 2500000, Direction.DEBIT, "1234", reference = "555512345690", event = EventType.CARD_SETTLEMENT),
        Case("ATM withdrawal",
            RawSms("VM-SBIINB", "Rs.10000 withdrawn at ATM S1ANMU12 from A/c XX4321 on 15-12-26. Avl bal Rs 50,000.00 -SBI", received),
            MessageKind.TRANSACTION, 1000000, Direction.DEBIT, "4321", event = EventType.CASH_WITHDRAWAL),
        Case("Foreign currency card spend",
            RawSms("VM-HDFCBK", "USD 20.00 spent on HDFC Bank Credit Card XX5678 at OPENAI *CHATGPT SUBSCR on 2026-12-14. Avl Lmt INR 1,00,000", received),
            MessageKind.TRANSACTION, 2000, Direction.DEBIT, "5678", "OPENAI", currency = "USD", category = "other.tech_subs"),
        Case("Refund to card",
            RawSms("VM-HDFCBK", "Rs.379.00 refund credited to your HDFC Bank Card x5678 from BLINKIT on 15-12-26", received),
            MessageKind.TRANSACTION, 37900, Direction.CREDIT, "5678", "BLINKIT", event = EventType.REFUND),
        Case("Bajaj Finserv EMI",
            RawSms("VM-BAJAJF", "Your EMI of Rs 5,812.00 for Loan A/c XXXX9988 has been debited on 05-12-26. Bajaj Finance Ltd", received),
            MessageKind.TRANSACTION, 581200, Direction.DEBIT, event = EventType.DEBT_REPAYMENT),
        Case("SIP via NSE clearing",
            RawSms("VM-HDFCBK", "Rs.5,000.00 debited from HDFC Bank A/c XX1234 on 05-12-26. Info: ACH D- NSE CLEARING LTD-SIP. Avl bal Rs 1,00,000", received),
            MessageKind.TRANSACTION, 500000, Direction.DEBIT, "1234", event = EventType.INVESTMENT),

        // Not transactions
        Case("OTP with amount", RawSms("AD-HDFCBK", "123456 is your OTP for txn of Rs.2,000.00 at AMAZON on HDFC Bank card ending 5678. Valid for 10 mins. Do not share", received), MessageKind.OTP),
        Case("Loan promo", RawSms("VM-HDFCBK", "Get a pre-approved personal loan of Rs.5,00,000 at attractive rates. Apply now: hdfc.bank/xyz T&C apply", received), MessageKind.PROMOTIONAL),
        Case("Mandate registration", RawSms("VM-HDFCBK", "Your e-mandate for Rs 1,499 towards NETFLIX has been successfully registered on HDFC Bank Card XX5678.", received), MessageKind.MANDATE),
        Case("Upcoming debit reminder", RawSms("VM-ICICIB", "Rs 649 will be debited from your ICICI Bank Card XX9876 on 20-Dec-26 towards SPOTIFY as per your standing instruction.", received), MessageKind.REMINDER),
        Case("Card statement due", RawSms("VM-HDFCBK", "HDFC Bank Credit Card XX5678 statement generated. Total Amt Due Rs 12,345.00, Min Amt Due Rs 617.00, due by 05-01-27.", received), MessageKind.REMINDER),
        Case("UPI collect request", RawSms("VM-PHONPE", "RAJ has requested money from you. On approving the request, INR 500 will be debited from your account.", received), MessageKind.REQUEST),
        Case("Failed UPI", RawSms("VM-HDFCBK", "Your UPI transaction of Rs.500.00 to SHOP@ybl has failed. Amount if debited will be refunded within 48 hours.", received), MessageKind.FAILED),
        Case("Balance only", RawSms("VM-SBIINB", "Available balance in A/c XX4321 is Rs 50,000.00 as on 15-12-26.", received), MessageKind.BALANCE),
        Case("Personal chat", RawSms("+919876543210", "Reached home, will call you in 10 minutes", received), MessageKind.NON_FINANCIAL),
    )
}
