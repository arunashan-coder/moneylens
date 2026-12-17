# Product requirements and UI specification (summary)

> **RupeeThread** is the product formerly called MoneyLens. Internal identifiers (package `com.moneylens.app`, database `moneylens.db`, Keystore aliases, `.mlbackup` files) keep their original names so existing installs upgrade in place. See docs/brand/BRANDING_CHANGE_REPORT.md.

## Goal
Replace Axio with an app that captures every bank alert reliably, never double-counts, and explains its reasoning, while keeping all data on the phone.

## Problems addressed (from Axio usage)
| Axio problem | RupeeThread response |
|---|---|
| Missed / delayed transactions | Real-time receiver plus inbox reconciliation with visible sync health |
| Wrong categories, unknown merchants | Merchant knowledge base, learned corrections, rules, review queue |
| Transfers counted as spend | Separate event types; own-name and family detection; transfer pairing |
| Duplicate alerts | Fingerprints, reference matching, flagged probable duplicates |
| No explanation | Per-transaction "why", source SMS, history |
| Example: two ₹2,26,726 HDFC entries | Flagged for review with hypotheses, never auto-merged without a matching reference |
| Example: "Google Play" | Shown as Digital services; no invented subscription name |

## Navigation
Five primary tabs: Home, Transactions, Accounts, Insights, Ask. Secondary (from Home header and Settings): Sync health, Review centre, Import, Settings. Folded: bottom bar. Unfolded: navigation rail and list/detail split pane.

## Design system
- Dark-first, high-contrast, premium minimal; light theme follows the system.
- Colour semantics: green income, coral spending, amber warnings, blue transfers, violet investments, orange debt.
- Tabular figures for amounts; Indian digit grouping (₹2,26,726).
- Every chart segment and tile drills down to the underlying transactions.
- Privacy mode replaces all amounts with ₹ ••••.

## Home dashboard
Actual spending (net of refunds) with comparison to the same elapsed days last month; income, net cash flow, savings rate; review banner (duplicates, uncategorised, foreign currency); tiles for investments, loans & EMIs, insurance, payments to people, own transfers, card bills, cash, refunds; category donut; "worth a look" unusual items; recent transactions; last sync line.
