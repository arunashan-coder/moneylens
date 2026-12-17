# V26 — Phase 1 report: financial integrity, bulk review, statement reconciliation

Status as of build run on commit 143cb9a (GitHub Actions). Every figure below comes from an executed test or report;
nothing here was verified on the owner's physical phone.

## 1. Financial integrity (synthetic six-month history, seed 42, 451 SMS, 349 real movements)

| Figure | Truth | 0.11.25 rules | V26 rules |
|---|---|---|---|
| Spending | ₹5,45,400 | ₹6,21,858 (+₹76,458) | ₹5,45,400 (exact) |
| Investments | ₹30,000 | ₹60,000 (double) | exact |
| Loans & EMIs | ₹67,410 | ₹1,34,820 (double) | exact |
| Insurance | ₹49,056 | ₹98,112 (double) | exact |
| Income, own transfers, card bills, to people, refunds | — | exact | exact |
| Movements counted exactly once | 349 | 317 | 349 |
| Possible-duplicate flags | — | 32 (₹1,73,868) | 18 (₹27,402) |

Root causes fixed: fund-house / lender / insurer confirmations were counted alongside the bank debit; probable
duplicates were counted until the user decided; app classifier was built once per batch, so cards and own accounts
first seen in that batch were misread; Ask used a different spending definition from Home. Existing data is repaired
on upgrade by the one-time re-check (RECHECK_VERSION 3). A device test runs the real ingestion engine and the
simulator over the same history and requires identical totals; another requires Home and Ask to agree.

Limits: synthetic data reflects the formats in the parser fixtures. Whether the earlier on-phone counts
(978 review items, 558 uncategorised, 35 possible duplicates) fall by the same proportion has not been measured on the phone.

## 2. Bulk review
170 review items in the synthetic history become 30 decisions; the 10 largest groups settle 76% of items.
Groups by merchant/payee, suggests with a confidence and stated reasons, applies once or remembers, and every bulk
action can be undone. Duplicates and transfers are never resolved in bulk. Category and type uncertainty are separate group kinds.

## 3. Statement reconciliation (CSV / XLSX, on the phone)
Header detection below bank preambles; debit/credit or single-amount columns; Indian and accounting number formats;
Excel date serials; running-balance validation (either sort order; card statements handled); repeated-row warning;
one-to-one matching with confidence and reasons; never matches different amounts or directions; missing-from-SMS
lines added only when ticked, flagged STATEMENT_ADDED, credits not assumed to be income; whole import reversible.
Statement rows are not stored, only import totals. PDF and .xls are refused with guidance.

## 4. Schema and backups
Database schema 2 (statement_imports table; statementVerifiedAt, statementImportId columns) via Room AutoMigration.
MigrationTest seeds a schema-1 database (the schema of every release V7–V25) and validates the upgrade with data intact:
passed on API 29, 34, 36. Backups now carry dbVersion 2; schema-1 backups still restore.

## Not done yet (next phases)
Confidence funnel and gating of the financial-health score; Parser Lab holdout set; entitlements; commercial flavour
and Play Billing; AAB and Play documents; support diagnostics; benchmark; design validation recordings; manual column
mapping when auto-detection fails.
