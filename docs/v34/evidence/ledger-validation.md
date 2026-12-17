# Ledger validation report

Synthetic six-month history (`SyntheticHistory.generate()`, seed 42): 451 SMS describing 349 real money movements, all invented.
Every column runs the same messages through the same parser and classifier; only the reconciliation rules differ.
"0.11.25" and "0.11.33" reproduce those builds' rules through `Reconciler.Policy`; other changes between builds (for example the classifier refresh fix) are not reproduced, so those columns isolate reconciliation.

## Totals against ground truth

| Figure | Definition | Truth | 0.11.25 rules | Error | 0.11.33 rules | Error | This build | Error |
|---|---|---|---|---|---|---|---|---|
| Spending | EXPENSE debits + INSURANCE − REFUND (Ledger.Summary.netExpenseMinor) | ₹5,45,400 | ₹6,21,858 | +₹76,458 | ₹5,45,400 | 0 | ₹5,45,400 | 0 |
| Income | INCOME + income-category credits | ₹5,10,000 | ₹5,10,000 | 0 | ₹5,10,000 | 0 | ₹5,10,000 | 0 |
| Investments | INVESTMENT debits − redemptions | ₹30,000 | ₹60,000 | +₹30,000 | ₹30,000 | 0 | ₹30,000 | 0 |
| Loans & EMIs | DEBT_REPAYMENT | ₹67,410 | ₹1,34,820 | +₹67,410 | ₹67,410 | 0 | ₹67,410 | 0 |
| Insurance | INSURANCE (also inside Spending) | ₹49,056 | ₹98,112 | +₹49,056 | ₹49,056 | 0 | ₹49,056 | 0 |
| Own-account transfers | INTERNAL_TRANSFER debit side | ₹1,20,000 | ₹1,20,000 | 0 | ₹1,20,000 | 0 | ₹1,20,000 | 0 |
| Card bills paid | CARD_SETTLEMENT debit side | ₹2,78,776 | ₹2,78,776 | 0 | ₹2,78,776 | 0 | ₹2,78,776 | 0 |
| To people | PEOPLE_TRANSFER | ₹1,91,725 | ₹1,91,725 | 0 | ₹1,91,725 | 0 | ₹1,91,725 | 0 |
| Refunds | REFUND | ₹3,897 | ₹3,897 | 0 | ₹3,897 | 0 | ₹3,897 | 0 |

## Detection, extraction and counting

| Measure | 0.11.25 rules | 0.11.33 rules | This build |
|---|---|---|---|
| True financial movements | 349 | 349 | 349 |
| Financial messages | 433 | 433 | 433 |
| Financial messages recognised | 433 / 433 (100.0%) | 433 / 433 (100.0%) | 433 / 433 (100.0%) |
| Non-financial messages (OTP, promotion, scam) | 18 | 18 | 18 |
| Non-financial messages counted as money | 0 | 0 | 0 |
| Transactions extracted (records) | 393 | 393 | 393 |
| Exact amount extraction | 393 / 393 (100.0%) | 393 / 393 (100.0%) | 393 / 393 (100.0%) |
| Incorrectly extracted amounts | 0 | 0 | 0 |
| Movements counted exactly once | 317 / 349 | 349 / 349 | 349 / 349 |
| Missed (never recognised) | 0 | 0 | 0 |
| Double counted | 32 | 0 | 0 |
| Incorrectly suppressed (recorded, then excluded) | 0 | 0 | 0 |
| Counted with the wrong type | 0 | 0 | 0 |
| Duplicate detection precision | 46 / 46 (100.0%) | 78 / 78 (100.0%) | 78 / 78 (100.0%) |
| Duplicate detection recall | 46 / 78 (59.0%) | 78 / 78 (100.0%) | 78 / 78 (100.0%) |
| Provisionally excluded probable duplicates | 0 (₹0) | 18 (₹27,402) | 18 (₹27,402) |
| Possible-duplicate flags | 32 (₹1,73,868) | 18 (₹27,402) | 18 (₹27,402) |
| Uncategorised spending items | 147 | 140 | 140 |
| Individual review decisions | 184 | 170 | 170 |
| Grouped review decisions | 44 | 30 | 30 |
| Review workload reduction from grouping | 76.1% | 82.4% | 82.4% |
| Share of items cleared by the 10 largest groups | 70% | 76% | 76% |

Definitions: a financial message is *recognised* if it became a transaction, was linked to one by reference, or was caught as a re-delivered copy. Duplicate precision/recall count, per movement, the records beyond the first (n − 1, per direction for own-account transfers) as true duplicates; messages merged before becoming records count as correct detections.

Review items by reason (This build): UNCATEGORISED 140, PROBABLE_DUPLICATE 18, LOW_CONFIDENCE 12

Message outcomes (This build): CREATED 393, LINKED 30, IGNORED 18, DUPLICATE_MESSAGE 10

## Duplicate scenarios

Each scenario is a small invented history with known truth. ✔ = every movement counted exactly once and all totals exact.

| Scenario | Expected | 0.11.25 rules | 0.11.33 rules | This build |
|---|---|---|---|---|
| Repeated Google Play purchases | 3 separate ₹99 card payments within 3 minutes: all 3 count | ✔ | ✘ 2 suppressed, Spending −₹198 | ✔ |
| Same merchant, same day, two UPI payments | Two ₹250 payments to the same merchant 2 minutes apart, different references: both count | ✔ | ✔ | ✔ |
| Same payment, two differently worded alerts | One ₹1,500 debit alerted twice, balance unchanged: counts once | ✘ 1 double, Spending +₹1,500 | ✔ | ✔ |
| Two genuine payments, balance moved | Two ₹1,500 debits a minute apart, balance fell twice: both count | ✔ | ✘ 1 suppressed, Spending −₹1,500 | ✔ |
| Same amount from two bank accounts | ₹2,000 paid from HDFC and ₹2,000 from ICICI in the same minute: both count | ✔ | ✔ | ✔ |
| Delayed payment-app report | Bank alert, then the payment app's report 40 minutes later: counts once | ✘ 1 double, Spending +₹640 | ✘ 1 double, Spending +₹640 | ✔ |
| Two real payments, each also reported by the app | Two ₹300 payments 5 minutes apart, each with a bank alert and an app report: counts twice | ✘ 1 double, Spending +₹300 | ✔ | ✔ |
| Delayed fund-house confirmation | SIP debit, registrar confirmation two days later: counts once, as an investment | ✘ 1 double, Investments +₹2,500 | ✔ | ✔ |

### This build: double counted (0)

None.

### This build: missed (0)

None.

### This build: incorrectly suppressed (0)

None.

### This build: wrong type (0)

None.

### This build: incorrectly extracted (0)

None.
