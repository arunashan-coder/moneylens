# MoneyLens v8 Test Execution Report

All results below come from GitHub Actions runs on 16 December 2026, using synthetic or anonymised fixtures only. No real SMS history is in the repository.

## Summary

| Suite | Where executed | Run | Result |
|---|---|---|---|
| Core engine (JVM) | GitHub Actions, Ubuntu, JDK 17 | 10 (commit c66af21) | **49 / 49 passed** |
| App unit tests (JVM) | GitHub Actions | 10 | **7 / 7 passed** (per-test lines logged) |
| Device tests (instrumented) | Android 14 emulator (x86_64, Google APIs) | 10 | **9 / 9 passed** (also passed in runs 8 and 9) |
| Release evidence | GitHub Actions | 10 | Signature MATCH, INTERNET absent, 16 KB aligned, SBOM 144 components, OSV 0 findings |

Release candidate: **MoneyLens 0.8.10 (versionCode 10)**, APK SHA-256 `e5ed096028d1309089214b6f981f9ba81946e3b18a2dc9aff4ba3b4d2f061206`, signed with certificate `ff33b436…7620cd2c`. Total unit tests: 56 passed, 0 failed.

## Core engine tests (49)

| Class | Tests | Covers |
|---|---|---|
| LockPolicyTest | 6 | Every non-success outcome stays locked; no-method routes to setup; enrolment change excludes biometrics; relock rules incl. clock anomaly; PIN lockout escalation; weak PIN rejection |
| BackupCryptoTest | 7 | Round trip; unique salt/nonce; wrong passphrase; tamper in body, metadata and tag; truncation; weakened iteration header; non-backup file; passphrase rules |
| ExportSafetyTest | 1 | `=`, `+`, `-`, `@`, tab, CR, leading space and full-width variants neutralised; CSV quoting |
| SmsHardeningTest | 2 | 200k-character message rejected in under 0.5 s; pathological and malformed-Unicode inputs under 1 s |
| SecurityTest | 3 | Spoofed phone-number sender held back; prompt-injection text is only data; fingerprint stability |
| SpamAndOwnershipTest | 4 | Fake "credited" alerts rejected; payments to own card/account; card receipt relabels bank debit |
| ReconcilerTest | 7 | Same reference links; identical amounts with different references stay distinct; HDFC Ltd vs HDFC Bank flagged not merged; transfer pairing; card settlement; refunds |
| LedgerTest | 3 | Card purchase + settlement counted once; transfers/investments/debt are not spending; postings always balance |
| CorpusTest | 4 | Message kinds, extraction accuracy, classification, non-transactions never become transactions (26 synthetic messages) |
| ClassifierTest, CardPurchaseIsNotBillPaymentTest, MoneyTest, QueryAndPeriodTest | 12 | Classification rules, minor-unit arithmetic, Indian FY periods, query parsing |

## App unit tests (7)
Notifications generic by default; widget hides amounts by default; backup codec round-trips every transaction field (including nulls); Excel cells neutralise formula injection and are never written as formulas; redactor; demo data; XLSX well-formedness.

## Device tests on emulator (9)
| Test | Proves |
|---|---|
| releaseHasNoInternetPermission | Installed app requests no network access |
| smsReceiverOnlyAcceptsSystemSmsBroadcasts | Receiver protected by `BROADCAST_SMS` |
| noUnprotectedExportedComponentsExceptLauncher | Only the launcher activity is reachable by other apps |
| databaseIsEncryptedOnDisk | Header not SQLite, SQLCipher active, no plaintext in DB, WAL or journal |
| ingestionWorksWhileAppIsLocked_andOtpNeverStored | Alerts recorded while locked; OTP text never stored |
| lockFailsClosed | Failed / cancelled / locked-out / unavailable / invalidated / error never unlock; later failure relocks; timeout relocks |
| pinVaultVerifiesAndRejects | Keystore-bound PIN verifier |
| backupRestoreRoundTripPreservesTotals_andDetectsTampering | Wrong passphrase and tampering rejected; restore reproduces every transaction field and identical ledger totals; re-import after restore creates no duplicates |
| csvExportNeutralisesFormulaInjection | End-to-end CSV export of a malicious merchant name |

## Not executed (requires your phone or manual steps)
Real fingerprint/face prompts, biometric enrolment change, lockout, screen-off relock, process death while backgrounded, fold/unfold, Vivo background restrictions, real bank SMS, widget and notification appearance, v7-to-v8 upgrade on device, backup restore on a second physical phone. These are in the acceptance checklist (`docs/INSTALL_VIVO.md`, section 8).
