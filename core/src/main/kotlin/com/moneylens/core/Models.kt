package com.moneylens.core

/** A message as read from the phone. [providerId] is the SMS content-provider _id when known. */
data class RawSms(
    val sender: String,
    val body: String,
    val receivedAt: Long,
    val providerId: Long? = null,
)

enum class MessageKind {
    TRANSACTION,      // a completed money movement
    OTP,              // never stored
    PROMOTIONAL,      // offers, loan ads
    REQUEST,          // UPI collect request, not executed
    MANDATE,          // e-mandate / autopay registration
    REMINDER,         // bill due / upcoming debit
    BALANCE,          // balance information only
    FAILED,           // failed / declined transaction
    NON_FINANCIAL,    // personal or unrelated; never stored
}

enum class Direction { DEBIT, CREDIT }

enum class AccountType { SAVINGS_OR_CURRENT, CREDIT_CARD, DEBIT_CARD, CARD_UNKNOWN, LOAN, WALLET, CASH, INVESTMENT, UNKNOWN }

enum class PaymentMethod { UPI, CARD, NEFT, IMPS, RTGS, ATM, AUTO_DEBIT, CHEQUE, CASH, NET_BANKING, OTHER }

enum class CounterpartyType { BUSINESS, INDIVIDUAL, FINANCIAL_INSTITUTION, PAYMENT_PROCESSOR, SELF, UNKNOWN }

/** Accounting nature of a transaction. Drives what is counted as genuine expenditure. */
enum class EventType(val label: String) {
    EXPENSE("Expense"),
    INCOME("Income"),
    INTERNAL_TRANSFER("Own-account transfer"),
    CARD_SETTLEMENT("Credit card bill payment"),
    INVESTMENT("Investment"),
    DEBT_REPAYMENT("Loan / EMI repayment"),
    INSURANCE("Insurance premium"),
    REFUND("Refund / reversal"),
    CASH_WITHDRAWAL("Cash withdrawal"),
    PEOPLE_TRANSFER("Payment to a person"),
    PEOPLE_RECEIPT("Money from a person"),
    LOAN_DISBURSAL("Loan disbursal"),
}

enum class TxnStatus { CONFIRMED, PENDING, FAILED, REVERSED }

/** Output of SMS extraction, before classification and reconciliation. */
data class ParsedTransaction(
    val institution: String?,
    val senderId: String,
    val senderTrusted: Boolean,
    val accountMask: String?,
    val accountType: AccountType,
    val amountMinor: Long,
    val currency: String,
    val direction: Direction,
    val method: PaymentMethod,
    val merchantRaw: String?,
    val upiId: String?,
    val reference: String?,
    val txnTime: Long,
    val txnDateFromMessage: Boolean,
    val receivedAt: Long,
    val balanceMinor: Long?,
    val availableCreditMinor: Long?,
    val status: TxnStatus,
    val parserId: String,
    val parserVersion: Int,
    val hints: Set<Hint>,
    val trace: List<String>,
    /** Other masked account/card numbers mentioned in the text (e.g. the card being paid). */
    val mentionedMasks: List<String> = emptyList(),
)

/** Semantic hints spotted by the extractor and used by the classifier. */
enum class Hint {
    SALARY, INTEREST, DIVIDEND, REFUND, REVERSAL, CASHBACK, ATM, EMI, LOAN, SIP, MUTUAL_FUND,
    INSURANCE, CARD_PAYMENT_RECEIVED, CARD_BILL_PAYMENT, FIXED_DEPOSIT, TAX, BANK_CHARGE, RENT,
    INTERNATIONAL, AUTO_DEBIT, CASH_DEPOSIT, LOAN_DISBURSAL, SELF_TRANSFER_WORDING,
}

/** Result of classifying a parsed transaction. */
data class Classification(
    val eventType: EventType,
    val categoryId: String,
    val merchantName: String?,
    val counterpartyType: CounterpartyType,
    val confidence: Int,
    val reasons: List<String>,
    val needsReview: Boolean,
    val context: String? = null,
    val tags: Set<String> = emptySet(),
)
