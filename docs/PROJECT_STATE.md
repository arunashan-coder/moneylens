# RupeeThread project state

> **RupeeThread** is the product formerly called MoneyLens. Internal identifiers (package `com.moneylens.app`, database `moneylens.db`, Keystore aliases, `.mlbackup` files) keep their original names so existing installs upgrade in place. See docs/brand/BRANDING_CHANGE_REPORT.md.

Persistent log so development can resume in any later session. Update this file at the end of every session.

## Snapshot (16 Dec 2026, session 1)

**Phase:** 1 (functional MVP), compiled, core-tested and release-signed in CI; awaiting on-device acceptance.

**Verification status (CI run #1, 16 Dec 2026)**
- App compiled successfully on GitHub Actions on the first run.
- 28/28 core engine tests passed (corpus kinds, extraction, classification, reconciliation incl. HDFC same-amount case, ledger, security, query/periods). App unit tests (redactor, demo data) passed.
- Run #1 had no signing secrets, so it produced a debug test APK only. Run #5 is the first signed release build (RupeeThread-apk-5); the workflow tolerates and strips extra text pasted around the keystore secret and verifies the key with keytool.
- Not yet tested on the physical Vivo Fold5. Use the acceptance checklist in `INSTALL_VIVO.md`.

## Architecture decisions (ADR log)

1. **Native Kotlin + Compose**, not cross-platform: SMS broadcast receivers and content-provider access are first-class only in native Android.
2. **Pure-Kotlin `core` module** holds all financial logic so it is testable without a phone and reusable by a future desktop dashboard.
3. **Deterministic first.** Parsing, arithmetic, reconciliation and ledger maths are rule-based. The "Ask" tab is an on-device query parser that produces a structured query; all totals are computed by app code. No LLM is needed for core function.
4. **Money as Long minor units (paise).** No floating point anywhere in ledger arithmetic.
5. **Idempotent ingestion.** Every SMS gets a SHA-256 fingerprint with a unique index; a second content hash catches the same alert delivered twice (receiver + inbox scan) within 15 minutes.
6. **Never delete on suspicion.** Same-amount matches without matching reference numbers are flagged for review, not merged. Merges hide a record from totals but keep it and are reversible.
7. **Real-time + reconciliation.** `SmsReceiver` handles live arrivals; `ReconcileWorker` re-reads the inbox on app open, after boot/upgrade, every 2 hours, and on "Sync now". This recovers alerts missed due to Doze or Vivo background limits.
8. **No INTERNET permission** in this build (explicitly removed in the manifest). Optional external AI would be a separate build flavour (Phase 3).
9. **SQLCipher** for the database; 32-byte random passphrase wrapped by an AES-GCM Keystore key; Android backup disabled.
10. **Service-locator `AppGraph`** shared by Hilt (UI) and receivers/workers, avoiding HiltWorker configuration pitfalls.
11. **Accounts keyed by (institution, masked digits, type)** so identical last-4 digits at different banks never merge.
12. **Family transfers** are a separate event type ("payment to a person"), shown separately from spending by default; a setting counts them as household spending.
13. **Ledger postings are derived, not stored** in Phase 1 (`Ledger.postings`, trial balance must be zero in tests). Persisted postings move to Phase 2 with statement reconciliation.

## Completed in session 1
- Core engine: institution registry (28 institutions incl. HDFC, ICICI, SBI, Axis, Kotak, IDFC FIRST, Yes, BoB, PNB, Federal, IndusInd, Bajaj Finserv, LIC, GPay, PhonePe, Paytm, BHIM, Amazon Pay, card issuers, brokers, RTAs), message-kind filter (OTP, promo, request, mandate, reminder, balance, failed), generic Indian parser, merchant normaliser and knowledge base (~45 merchants), explainable classifier with learned merchant overrides and user rules, multi-level reconciler, double-entry ledger and summaries, period maths (Indian FY, comparable elapsed period), natural-language query parser.
- Android app: onboarding (incl. Android 15 restricted-settings guidance), historical import with progress/cancel/resume, real-time SMS receiver, boot/upgrade receiver, periodic reconciliation, encrypted DB, home dashboard, transactions (search, filters, split pane when unfolded), transaction detail (recategorise with scope, nature, rename, context, notes/tags, exclude, merge/unmerge, explanation, source SMS, history), review centre, accounts, insights, Ask tab, sync health, settings (privacy mode, app lock, screenshot block, SMS-text retention), CSV/JSON export, demo data (isolated, removable), manual entry, home-screen widget.
- CI workflow that runs tests and builds signed/debug APKs.

## Session 1, on-device feedback round 1 (16 Dec 2026)
Arun installed via ADB (Play Protect's India enhanced fraud protection blocks file-manager installs of SMS apps; ADB is not an internet-sideloading source). Feedback fixed: no delete option; a fake "₹10,00,000 credited" SMS counted as income; Home not refreshing; own cards/accounts not used to detect transfers and card settlements; wanted Excel export of messages. See RELEASE_NOTES. Core tests now 33/33. Re-check version 2 runs automatically after update.

## Session 1, version 8 security upgrade (16 Dec 2026)
External audit of 0.1.7 validated: fail-open lock confirmed, plus a second critical bypass (unlocked state restored after process death). Both fixed. Added mandatory setup, strong biometric crypto binding, app PIN, fresh-auth gates, encrypted backup/restore, export consent and minimisation, privacy defaults, Security Centre, Data Health, CI release evidence and emulator tests. Build 9: signature MATCH, no INTERNET, 49 core + 7 app unit + 9 device tests passed. See docs/v8/. Release gate: on-device acceptance (INSTALL_VIVO section 8).

## V11 phase 1 (16 Dec 2026)
API 36 target (AGP 8.13.2); monotonic PIN lockout; last-unlock-method guard; crash-safe restore with safety copies and size limits; prominent SMS disclosure; Parser Lab engine with 75 fixtures and a 69-fixture regression baseline (recall 96.5%, precision 100%); 23 device tests on API 29/34/36. Release candidate 0.11.15. Reports in docs/v11/, Play pack in docs/play/. Next: phase 2 (Parser Lab UI, reconciliation corpus and broker double-count fix, statement import).

## Next steps (in order)
1. Done: private repo arunashan-coder/moneylens, CI green. Signing secrets added; release builds signed from run #5.
2. Install on the Fold5, run acceptance checklist, collect any unrecognised real SMS formats (anonymise before sharing).
3. Tune parsers against real formats; add bank-specific parsers where the generic one struggles.
4. Phase 2 items from `BACKLOG.md` (rules editor UI, budgets, subscriptions, statement import, encrypted backup and restore).

## Known limitations
- Same-amount items on the same day with different descriptions (e.g. "HDFC Ltd" and "HDFC Bank Ltd") are flagged, not resolved; you decide.
- Foreign-currency transactions are recorded but excluded from rupee totals until conversion support lands.
- Balances shown are "last reported in an SMS", never live.
- Encrypted backup/restore is not yet implemented; CSV/JSON export is available. Uninstalling the app deletes its data.
- Force-stopped apps receive no broadcasts until reopened (Android rule). Reconciliation catches up on next open.

## 31 December 2026 · Android design review branch

Home now prioritises spending and recent transactions. The Transactions tab keeps its original name and gets extra width on the phone. No changes to calculation, privacy settings, app ID or storage. Verify the Android build and preview checks in the pull request before merging.
