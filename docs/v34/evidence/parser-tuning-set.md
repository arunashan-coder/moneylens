# Parser precision and recall

Fixtures: 75 (57 transactions, 18 non-transactions). Synthetic messages only.

| Metric | Result |
|---|---|
| Detection precision (recorded transactions that really are transactions) | 55 / 55 (100.0%) |
| Detection recall (transactions that were recorded) | 55 / 57 (96.5%) |
| False positives (non-transactions recorded) | 0 |
| Exact amount extraction | 55 / 55 (100.0%) |
| Direction (debit/credit) | 55 / 55 (100.0%) |
| Account / card digits | 47 / 47 (100.0%) |
| Payment method | 28 / 28 (100.0%) |
| Merchant / counterparty | 9 / 10 (90.0%) |
| Classification (event type) | 22 / 23 (95.7%) |
| Non-transaction type (OTP, promo, reminder…) | 16 / 18 (88.9%) |
| Fixtures fully passing | 69 / 75 (92.0%) |

Field accuracies are measured only on transactions that were detected and whose fixture labels that field.

## Institution compatibility matrix

Support is claimed only from fixture results. Being named in the registry is not support.

| Institution | Segment | In registry | Fixtures | Passing | Status |
|---|---|---|---|---|---|
| AU Small Finance Bank | BANK | yes | 1 | 1 | Passing (too few fixtures to claim support) |
| Amazon | NEG | no | 1 | 0 | Failing |
| Amazon Pay | WALLET | yes | 1 | 1 | Passing (too few fixtures to claim support) |
| American Express | CARD | yes | 1 | 1 | Passing (too few fixtures to claim support) |
| Axis Bank | BANK/CARD/NEG | yes | 5 | 4 | Partial |
| BOBCARD | CARD | yes | 1 | 1 | Passing (too few fixtures to claim support) |
| Bajaj Finserv | NBFC/NEG | yes | 2 | 2 | Passing (too few fixtures to claim support) |
| Bank of Baroda | BANK | yes | 2 | 2 | Passing (too few fixtures to claim support) |
| Bank of India (not in registry) | BANK | no | 1 | 1 | Passing (too few fixtures to claim support) |
| CAMS | INVEST | yes | 1 | 1 | Passing (too few fixtures to claim support) |
| Canara Bank | BANK | yes | 1 | 1 | Passing (too few fixtures to claim support) |
| Federal Bank | BANK/NEG | yes | 2 | 2 | Passing (too few fixtures to claim support) |
| Groww | INVEST | yes | 1 | 0 | Failing |
| HDFC Bank | BANK/CARD/NEG | yes | 15 | 14 | Partial |
| ICICI Bank | BANK/CARD/NEG | yes | 8 | 8 | Passing on synthetic fixtures |
| IDBI Bank (not in registry) | BANK | no | 1 | 1 | Passing (too few fixtures to claim support) |
| IDFC FIRST Bank | BANK | yes | 1 | 1 | Passing (too few fixtures to claim support) |
| Indian Bank (not in registry) | BANK | no | 1 | 1 | Passing (too few fixtures to claim support) |
| IndusInd Bank | BANK | yes | 1 | 1 | Passing (too few fixtures to claim support) |
| Jio (telecom) | NEG | no | 1 | 1 | Passing (too few fixtures to claim support) |
| KFintech | INVEST | yes | 1 | 1 | Passing (too few fixtures to claim support) |
| Kotak Mahindra Bank | BANK | yes | 2 | 2 | Passing (too few fixtures to claim support) |
| LIC | INSURANCE | yes | 1 | 1 | Passing (too few fixtures to claim support) |
| MobiKwik (not in registry) | WALLET | no | 1 | 1 | Passing (too few fixtures to claim support) |
| OneCard | CARD | yes | 1 | 1 | Passing (too few fixtures to claim support) |
| Paytm | NEG/WALLET | yes | 3 | 3 | Passing on synthetic fixtures |
| PhonePe | UPI | yes | 1 | 1 | Passing (too few fixtures to claim support) |
| Punjab National Bank | BANK | yes | 1 | 1 | Passing (too few fixtures to claim support) |
| RBL Bank (not in registry) | BANK | no | 1 | 1 | Passing (too few fixtures to claim support) |
| SBI Card | CARD/NEG | yes | 3 | 3 | Passing on synthetic fixtures |
| State Bank of India | BANK/NEG | yes | 6 | 6 | Passing on synthetic fixtures |
| Union Bank of India | BANK | yes | 1 | 1 | Passing (too few fixtures to claim support) |
| Yes Bank | BANK | yes | 1 | 1 | Passing (too few fixtures to claim support) |
| Zerodha | INVEST | yes | 1 | 0 | Failing |
| person | NEG | no | 1 | 1 | Passing (too few fixtures to claim support) |
| unknown | NEG | no | 2 | 1 | Partial |

## Failed fixtures (6)

- `hdfc-upi-debit-1` (banks.tsv): classified PEOPLE_TRANSFER expected EXPENSE
- `axis-cc-spend` (banks.tsv): merchant 'null' lacks 'BIGBASKET'
- `zerodha-funds-added` (investments.tsv): not detected as a transaction (pipeline said NON_FINANCIAL)
- `groww-sip` (investments.tsv): not detected as a transaction (pipeline said NON_FINANCIAL)
- `spam-fake-credit` (negatives.tsv): kind PROMOTIONAL expected NON_FINANCIAL
- `delivery` (negatives.tsv): kind PROMOTIONAL expected NON_FINANCIAL
