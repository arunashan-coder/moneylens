# Parser holdout set (not used for tuning)

Fixtures: 36 (29 transactions, 7 non-transactions). Synthetic messages only.

| Metric | Result |
|---|---|
| Detection precision (recorded transactions that really are transactions) | 25 / 25 (100.0%) |
| Detection recall (transactions that were recorded) | 25 / 29 (86.2%) |
| False positives (non-transactions recorded) | 0 |
| Exact amount extraction | 25 / 25 (100.0%) |
| Direction (debit/credit) | 25 / 25 (100.0%) |
| Account / card digits | 21 / 21 (100.0%) |
| Payment method | 11 / 11 (100.0%) |
| Merchant / counterparty | 3 / 4 (75.0%) |
| Classification (event type) | 9 / 9 (100.0%) |
| Non-transaction type (OTP, promo, reminder…) | 6 / 7 (85.7%) |
| Fixtures fully passing | 30 / 36 (83.3%) |

Field accuracies are measured only on transactions that were detected and whose fixture labels that field.

## Institution compatibility matrix

Support is claimed only from fixture results. Being named in the registry is not support.

| Institution | Segment | In registry | Fixtures | Passing | Status |
|---|---|---|---|---|---|
| Amazon Pay | PAYMENT | yes | 1 | 0 | Failing |
| Axis Bank | BANK/CARD/NEG | yes | 5 | 4 | Partial |
| Bajaj Finserv | LENDER | yes | 1 | 1 | Passing (too few fixtures to claim support) |
| Bank of Baroda | BANK | yes | 1 | 1 | Passing (too few fixtures to claim support) |
| Canara Bank | BANK | yes | 1 | 1 | Passing (too few fixtures to claim support) |
| Google Pay | PAYMENT | yes | 1 | 1 | Passing (too few fixtures to claim support) |
| Groww | INVEST | yes | 1 | 0 | Failing |
| HDFC Bank | BANK/CARD/NEG | yes | 4 | 4 | Passing on synthetic fixtures |
| ICICI Bank | BANK/CARD/NEG | yes | 4 | 4 | Passing on synthetic fixtures |
| IDFC FIRST Bank | BANK | yes | 1 | 1 | Passing (too few fixtures to claim support) |
| IndusInd Bank | CARD | yes | 1 | 0 | Failing |
| Kotak Mahindra Bank | BANK/NEG | yes | 3 | 3 | Passing on synthetic fixtures |
| LIC | INSURE | yes | 1 | 1 | Passing (too few fixtures to claim support) |
| OneCard | CARD | yes | 1 | 1 | Passing (too few fixtures to claim support) |
| Paytm | PAYMENT/NEG | yes | 2 | 2 | Passing (too few fixtures to claim support) |
| Punjab National Bank | BANK | yes | 1 | 1 | Passing (too few fixtures to claim support) |
| SBI Card | CARD | yes | 1 | 1 | Passing (too few fixtures to claim support) |
| State Bank of India | BANK/NEG | yes | 3 | 2 | Partial |
| Union Bank of India | BANK | yes | 1 | 1 | Passing (too few fixtures to claim support) |
| Yes Bank | BANK | yes | 1 | 1 | Passing (too few fixtures to claim support) |
| Zerodha | INVEST | yes | 1 | 0 | Failing |

## Failed fixtures (6)

- `ho-indus-cc` (holdout.tsv): not detected as a transaction (pipeline said TRANSACTION: No parser could extract an amount and direction)
- `ho-axis-cc` (holdout.tsv): merchant 'null' lacks 'MYNTRA'
- `ho-amazonpay` (holdout.tsv): not detected as a transaction (pipeline said BALANCE)
- `ho-groww-sip` (holdout.tsv): not detected as a transaction (pipeline said NON_FINANCIAL)
- `ho-zerodha-fund` (holdout.tsv): not detected as a transaction (pipeline said NON_FINANCIAL)
- `ho-neg-balance` (holdout.tsv): kind NON_FINANCIAL expected BALANCE
