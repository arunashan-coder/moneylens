# Release notes

## 0.1 (Phase 1 MVP), December 2026
First functional build: SMS import and real-time capture, encrypted local ledger, reconciliation and duplicate handling, explainable classification, dashboard, transactions, review centre, accounts, insights, on-device Ask, sync health, CSV/JSON export, app lock and privacy controls, home-screen widget. Not yet device-verified.

## 0.1.7, 16 December 2026 (first on-device feedback)
- Delete any transaction (Detail → Delete). Deleted alerts are not re-added by later inbox scans; the deletion is logged.
- Fake "credited" alerts (lottery, wallet bonus, loan "credited", links/claim wording with no account number or reference) are no longer recorded. Alerts from phone numbers, or credits with no identifiable bank/account/reference, are kept for review but not counted until you confirm.
- Payments to your own credit cards and bank accounts (detected from your alerts) are recognised as card bill payments or own transfers, even when the wording is vague. A card issuer's "payment received" now relabels the matching bank debit within 2 days as a card bill payment.
- Card purchases are never treated as card bill payments.
- Screens re-read data after every sync, edit and app resume; pull down on Home to sync.
- One-time automatic re-check of existing transactions after updating (also available in Sync health).
- Excel export (.xlsx): Transactions, Bank SMS (with MoneyLens's verdict), Accounts, and optional Inbox audit of every bank/business SMS.
