# Security and privacy model

> **RupeeThread** is the product formerly called MoneyLens. Internal identifiers (package `com.moneylens.app`, database `moneylens.db`, Keystore aliases, `.mlbackup` files) keep their original names so existing installs upgrade in place. See docs/brand/BRANDING_CHANGE_REPORT.md.

Version 8 details, register of fixes, MASVS mapping and limitations: `docs/v8/SECURITY_AUDIT_V8.md`.

## What is stored
| Data | Stored? | Where |
|---|---|---|
| Financial transaction alerts | Yes, redacted (phone numbers and OTP-like codes masked); can be switched off | Encrypted database |
| Extracted transactions, accounts (masked digits only), rules, audit history | Yes | Encrypted database |
| OTPs, personal messages, promotions | No. Only a SHA-256 hash so they are skipped next time | Encrypted database |
| Settings and sync timestamps | Yes (no financial data) | DataStore |
| Banking passwords, PINs, full card/account numbers | Never | |

## Protections
- **No network access:** `INTERNET` permission is removed in the manifest; libraries cannot add it back.
- **Encryption at rest:** SQLCipher database. The 32-byte random passphrase is stored only in AES-256-GCM wrapped form; the wrapping key is generated inside Android Keystore and cannot be exported.
- **Backups disabled:** `allowBackup=false` and data-extraction rules exclude all domains, so data never goes to Google Drive or device-transfer.
- **App lock (v8):** mandatory; fails closed; strong biometric or screen lock (crypto-bound on Android 11+) or app PIN; relocks on screen-off, after the chosen timeout, and in every new process.
- **Screenshot blocking:** on by default (`FLAG_SECURE`), also hides content in Recents.
- **Privacy mode:** hides amounts in the app, notifications and widget.
- **Notifications:** marked private; lock screen shows "New transaction recorded" only.
- **Exports:** explicit user action to a location the user chooses; the app warns that exports are not encrypted.

## Threat model
| Threat | Mitigation | Residual risk |
|---|---|---|
| Lost or stolen phone | Phone lock + optional app lock + encrypted DB | If the phone is unlocked and the app is open, data is visible |
| Malicious or spoofed SMS (e.g. fake "debited" from a mobile number) | Alerts from phone numbers are marked untrusted, confidence capped at 30%, flagged for review | A spoofed alphanumeric header cannot be detected by any app |
| Prompt injection inside SMS text | SMS text is only ever parsed as data; no AI model or command execution consumes it | None in this build |
| Database file extraction (rooted phone/backup) | SQLCipher encryption, Keystore-wrapped key, backups disabled | Root access on an unlocked phone can defeat app-level protection |
| Insecure backups | No cloud backup; exports are explicit | Exported CSV/JSON files are plain text |
| Sensitive logs | The app writes no transaction content to Logcat; errors store only exception class names | |
| Compromised dependencies | Pinned versions, AndroidX/Google/JetBrains/Zetetic only, no analytics/ads SDKs, no network permission | Supply-chain risk cannot be zero |
| Unauthorised network transmission | Impossible without INTERNET permission | |
| Duplicate or manipulated records | Fingerprint uniqueness, reference matching, review queue, audit log, reversible merges | |

## Limitations
- If the Keystore key is lost (factory reset, some OS updates on rare devices), the database cannot be decrypted. Export regularly until encrypted backup/restore ships (Phase 2).
- Uninstalling the app deletes its data. Updates signed with the same key keep data.
- Android 15 "restricted settings" must be allowed once for SMS access when installed outside the Play Store. This is a deliberate Android safeguard and the app does not bypass it.
