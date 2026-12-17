# Release notes

## RupeeThread 0.11.x (first RupeeThread build): the rename

MoneyLens is now **RupeeThread**. Every rupee has a story.
- New name, logo, app icon (including themed and round icons), notification icon and launch animation.
- New five-screen introduction for first-time users. Existing users go straight to their lock screen as before.
- Ask is now **Ask RupeeThread**, and the grouped review is **Connect the Threads**.
- Backups are now named RupeeThread_Backup_<date>.mlbackup. Backups made by MoneyLens restore normally and are labelled as such.
- Nothing about your data changes: same records, accounts, rules, corrections, statements, lock settings and backups. The app updates in place.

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

## 0.8.x (version 8), 16 December 2026: security and integrity upgrade
- **Fixed (critical):** the app unlocked itself when biometrics were unavailable; and after Android killed the app in the background it could reopen unlocked. The lock now fails closed in every case and never survives a new process.
- Mandatory security setup; fingerprint/face (strong) or screen lock, crypto-bound on Android 11+, re-confirmation after a fingerprint/face change; optional app PIN with rate limiting; auto-lock choice; locks when the screen turns off.
- Fresh authentication before exports, restore, deletions, security changes and viewing raw bank SMS.
- Encrypted backup and restore (.mlbackup), with verify, preview, atomic restore and tamper detection; backup reminders.
- Exports: explicit "not encrypted" consent, minimal by default (no SMS text, references or account digits), date range, formula-injection protection.
- Notifications and widget private by default; screenshots, Recents thumbnail and overlays blocked; names stored encrypted.
- New Security Centre (evidence-based) and Data Health screen.
- Build pipeline: signature continuity check, no-INTERNET check, 16 KB alignment check, SBOM and vulnerability scan; on-device emulator tests.
- Same package name and signing key: installs over 0.1.7 with data kept.

## 0.11.15 (V11 phase 1), 16 December 2026
- Targets Android 16 (API 36), the level Google Play requires; still runs from Android 8.
- **Fixed:** changing the phone's date or time could shorten an app-PIN lockout. Lockouts now use a clock that can't be changed.
- The app PIN can't be removed when it is the only way to unlock the app.
- Backups: one consistent snapshot; size and "zip bomb" limits; a restore can no longer be left half-done; an encrypted safety copy of your current data is kept automatically before every restore (newest 3); passphrase strength guide.
- Clearer SMS disclosure before the permission prompt, with an in-app privacy policy summary.
- Parser fixes found by the new test set:
  - Union Bank `Rs:` amounts, Bank of Baroda `Dr./Cr.` alerts and SBI "has a debit" alerts are now read.
  - Reversal credits and loan disbursals are now recorded.
  - LIC/insurer receipts are now recorded as payments, not income.
  - More account-number formats are recognised.
  - Card purchases are never classed as payments to a person.
  - BOBCARD and SBI Card are identified correctly.
- New authentication, backup and parser regression tests run on Android 10, 14 and 16 emulators in every build.

## 0.11.x Insights chart follows the selected period
- Income vs spending now changes with the filter: Today/Yesterday by hour, a week by weekday, a month by date, last 3 months by week, 6 months/year/financial year by month, and Lifetime from your first transaction (by month, or by year for long histories). Previously it always showed the last 6 months.

## 0.11.x Redesign ("Midnight Lens"), 17 December 2026
- New identity: the Lens Spark logo, launcher and themed icons, splash screen and a short animated logo intro.
- New design system: midnight-navy dark theme (default) and an accessible light theme, Plus Jakarta Sans, one mint accent, consistent money colours, rounded cards, motion and haptics, skeleton loading and friendly empty states.
- Home: hero summary, quick actions, review banner, "Where your money went", a transparent financial health score (tap to see how it's worked out), "Beyond spending".
- Transactions: search, period pill, filter-and-sort sheet, sticky date headers with day totals.
- Accounts: grouped premium cards with last-reported balances and in/out bars.
- Insights: comparison cards, period-aware chart, "What changed", category groups, top merchants, cash-flow statement.
- Ask: new hero, prompt, suggestion cards, answer cards with category breakdown, recent questions.
- Onboarding rebuilt with progress; one-time quick tour; Settings → Appearance (theme, density, landing tab).
- Unfolded Fold5: navigation rail, two-column Home and Insights, two-pane Transactions, two-column Accounts.
