# Feature backlog (MoSCoW)

> **RupeeThread** is the product formerly called MoneyLens. Internal identifiers (package `com.moneylens.app`, database `moneylens.db`, Keystore aliases, `.mlbackup` files) keep their original names so existing installs upgrade in place. See docs/brand/BRANDING_CHANGE_REPORT.md.

Status key: **Implemented** (code written, not yet compiled/tested), **Tested** (automated tests passing in CI), **Partial**, **Planned**, **Blocked**. Statuses move to Tested only after a green CI run, and to Device-verified only after the acceptance checklist.

## Must (Phase 1)
| Feature | Status |
|---|---|
| Android project, CI build, installable APK | Tested (compiles in CI) |
| Permission onboarding incl. Android 15 restricted settings guidance | Implemented |
| Historical SMS import (30d to all), progress, cancel, resume, summary | Implemented |
| Real-time SMS receiver, multipart join | Implemented |
| Inbox reconciliation (open, boot, upgrade, 2-hourly, Sync now) | Implemented |
| Financial message filter (OTP, promo, request, mandate, reminder, balance, failed) | Implemented |
| Generic Indian parser + institution registry (28) | Implemented |
| Encrypted local database, idempotent ingestion | Implemented |
| Reconciliation levels 1-4 (duplicate, same event, probable, transfer/card/refund) | Implemented |
| Merchant normalisation and category classification with explanations | Implemented |
| Transaction editing with scope (this / past / future), audit history | Implemented |
| Home dashboard, transactions, detail, review centre, accounts, insights | Implemented |
| Sync diagnostics screen | Implemented |
| CSV and JSON export | Implemented |
| App lock, screenshot block, privacy mode, no internet permission | Implemented |
| Synthetic SMS test corpus and core tests | Tested (28/28 passing, CI run #1) |

## Should (Phase 2)
| Feature | Status |
|---|---|
| Visual rules editor (conditions, priorities, preview count, history) | Partial: rule engine and simple merchant rules done; editor UI planned |
| Budgets with alerts at 50/75/90/100% | Planned |
| Subscription and recurring payment detection, price-change alerts | Planned |
| Bills calendar, credit card statement tracking (due dates, min due) | Planned: reminders already captured as info messages |
| Bank/credit card statement import (CSV/Excel/PDF) with column mapping | Planned |
| Encrypted backup and restore with user passphrase | Tested (v8, emulator) |
| Anomaly alerts (configurable) | Partial: "Worth a look" on home |
| Excel (.xlsx) and PDF reports | Planned (CSV opens in Excel today) |
| Merchant screen: aliases, merge/split | Planned |
| Persisted ledger postings | Planned |
| Financial contexts reports, reimbursement tracker | Partial: context tagging done |

## Could (Phase 3)
| Feature | Status |
|---|---|
| Loans: amortisation, prepayment simulation | Planned |
| Investments, net worth with provenance per valuation | Planned |
| Cash-flow forecast and scenarios | Planned |
| On-device language model for free-form questions | Planned (deterministic query parser in place) |
| Optional external AI (separate build flavour, consent, minimal data) | Planned |
| Financial goals | Planned |

## Won't (for now) / Phase 4 evaluation
| Feature | Status |
|---|---|
| Cloud sync, family sharing, desktop dashboard | Planned for evaluation |
| Account Aggregator / bank APIs | Blocked: requires regulated entity status or a licensed FIU partner and commercial agreements |
| Email ingestion | Planned for evaluation |
| Default SMS app role, accessibility or notification-listener tricks | Won't: unnecessary and against Android policy intent |

## Version 8 additions and next steps
| Feature | Status |
|---|---|
| Fail-closed authentication, mandatory setup, app PIN, fresh-auth gates | Tested (unit + emulator); device acceptance pending |
| Security Centre, Data Health Centre | Implemented |
| Release evidence, SBOM, OSV scan, emulator tests in CI | Tested |
| Authentication-bound database key with encrypted ingestion queue | Planned (evaluate; see audit L-1) |
| Database-key recovery screen | Planned (audit L-3) |
| R8 shrinking with keep rules and device test pass | Planned |
| Dependency refresh (SQLCipher, Biometric, Room) with migration tests | Planned |
| Detailed sync metrics (processing delay, queue, next window) | Partial (existing Sync health); planned |
| Merchant screen, bulk categorisation, rules editor UI | Planned (P2) |
| Subscriptions, budgets, statement import and reconciliation, loans, net worth, forecasting | Planned (P1 to P3, in that order) |
