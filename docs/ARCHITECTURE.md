# Architecture

> **RupeeThread** is the product formerly called MoneyLens. Internal identifiers (package `com.moneylens.app`, database `moneylens.db`, Keystore aliases, `.mlbackup` files) keep their original names so existing installs upgrade in place. See docs/brand/BRANDING_CHANGE_REPORT.md.

## Components

```
                 ┌──────────────── Android app (app/) ─────────────────┐
 Incoming SMS ──▶│ SmsReceiver ─┐                                       │
 Boot/upgrade ──▶│ BootReceiver ├─▶ IngestionEngine ─▶ Room + SQLCipher │
 App open/2h  ──▶│ ReconcileWorker (inbox scan)          │              │
 Onboarding   ──▶│ ImportWorker (history, resumable)     ▼              │
                 │                         Flows ─▶ ViewModels ─▶ Compose UI
                 └───────────────────────────┬──────────────────────────┘
                                             │ uses
                 ┌──────────── core/ (pure Kotlin, no Android) ─────────┐
                 │ MessageClassifier → ParserRegistry/GenericIndianParser│
                 │ Institutions · Merchants · Categories · Classifier     │
                 │ Rules · Reconciler · Ledger · Periods · QueryParser    │
                 └───────────────────────────────────────────────────────┘
```

## Ingestion sequence (one message)

1. **Fingerprint** = SHA-256(sender header without operator prefix | normalised body | receipt second). Already known → skip (Level 1, idempotent).
2. **Classify the message kind.** OTP, promotional, collect request → store hash only. Mandate, reminder, balance, failed → stored as info, never a transaction.
3. **Extract** amount (minor units), currency, direction, masked account and type, counterparty, UPI ID, reference, date/time, balance, available credit, hints (salary, EMI, SIP, refund, card bill...). The extraction trace is kept for explanation.
4. **Near-identical re-delivery check:** same content hash within ±15 minutes → recorded as DUPLICATE source, linked to the original.
5. **Classify** (event type + category + merchant + confidence + reasons): built-in hints and merchant knowledge, then learned merchant corrections, then user rules.
6. **Reconcile** against same-amount transactions within ±3 days (and same-merchant debits within 60 days for refunds):
   - same reference → SAME_EVENT: message attached to the existing transaction, nothing new counted
   - opposite direction across two own accounts → TRANSFER_PAIR (auto when references match, otherwise suggested)
   - card "payment received" + bank debit → CARD_SETTLEMENT_PAIR, counted once
   - refund → linked to the purchase, reduces that category
   - same account/amount/merchant within 3 minutes, or large equal amounts on the same day with different descriptions → PROBABLE_DUPLICATE, flagged for review, still counted until you decide
7. **Store** transaction, source link, account update (balance only if newer), audit entry. All in one database transaction, serialised by a mutex so simultaneous messages cannot race.

## Accounting model

Each transaction has an `EventType` that decides how it is reported:

| Event | Counted as |
|---|---|
| EXPENSE, INSURANCE | Actual spending (net of refunds) |
| INCOME, PEOPLE_RECEIPT | Income / money from people |
| INTERNAL_TRANSFER | Own-account movement, not spending |
| CARD_SETTLEMENT | Liability settlement; card purchases were already counted |
| CASH_WITHDRAWAL | Transfer to cash wallet |
| INVESTMENT | Investment contribution |
| DEBT_REPAYMENT | Debt servicing (principal/interest split unknown until statements are imported) |
| PEOPLE_TRANSFER | Payments to people/family, shown separately |
| REFUND | Adjusts the original category |
| LOAN_DISBURSAL | Liability inflow |

`Ledger.postings` produces balanced double-entry postings (e.g. card purchase: Expense +X / Card liability −X; card bill: Card liability +X / Bank −X). Tests assert the trial balance is zero.

## Database (Room, SQLCipher, schema v1)

```mermaid
erDiagram
    accounts ||--o{ transactions : "accountId"
    transactions ||--o{ source_messages : "transactionId"
    transactions ||--o{ audit_log : "transactionId"
    transactions |o--o| transactions : "linkedId (duplicate / transfer / refund)"
    merchant_overrides }o--o{ transactions : "merchantKey"
    rules ||--o{ transactions : "applied at ingestion"
    custom_categories ||--o{ transactions : "categoryId"
```

| Table | Key constraints |
|---|---|
| source_messages | unique `fingerprint`; indexed `contentHash`, `transactionId`, `receivedAt`. Non-financial rows hold only the hash. |
| accounts | unique (`institution`, `mask`, `type`) |
| transactions | indexed `txnTime`, `accountId`, `merchantKey`, `reference`, `linkedId`, `categoryId`, `amountMinor` |
| merchant_overrides | PK `merchantKey` (learned "remember for future") |
| rules | conditions encoded with control-character separators |
| custom_categories | PK id, parent category |
| audit_log | every edit, merge, link and rule learned |
| sync_log | every import/reconciliation run with counts |

Migrations: `exportSchema = true` writes schemas to `app/schemas/`. Destructive migration is never enabled; every future schema change must ship a `Migration`.

## Background reliability

| Situation | Behaviour |
|---|---|
| Screen off, Doze, app closed | SMS_RECEIVED broadcast still delivered on stock Android; receiver ingests within `goAsync` window |
| Vivo kills background app | Missed alerts recovered by reconciliation on next open / periodic run |
| Reboot or app upgrade | BootReceiver schedules immediate reconciliation and periodic work |
| Force stop | Android blocks all delivery until the app is opened; reconciliation then catches up |
| Permission revoked | Diagnostics shows it; workers log the error; nothing silently fails |
| Multipart SMS | Parts from the same sender joined in the receiver; inbox stores them combined |
| Out-of-order alerts | Balance only updated if the alert is newer than the stored balance date |

## Adaptive UI

Compact width (folded): bottom navigation with five tabs. Medium/expanded width (unfolded): navigation rail, and Transactions becomes a list + detail split pane. ViewModels and saveable state survive fold/unfold.
