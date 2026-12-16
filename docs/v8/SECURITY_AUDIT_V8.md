# MoneyLens Version 8 Security Audit and Upgrade Report

Date: 16 December 2026. Scope: source repository `arunashan-coder/moneylens`, audited build 0.1.7 (versionCode 7), release candidate 0.8.10 (versionCode 10, APK SHA-256 e5ed0960…f061206).

## 1. Baseline verification

| Item | Finding |
|---|---|
| Audited build revision | `c2bd699802b3902b3437441fa3c3a5388c084ee5` = CI run 7, the source of APK 0.1.7. Confirmed in GitHub Actions history. |
| Changes between c2bd699 and the v8 starting point (`fd74d66`) | Documentation only: `docs/INSTALL_VIVO.md` (+2), `docs/PROJECT_STATE.md` (+3), `docs/RELEASE_NOTES.md` (+9). No code changes. |
| Release certificate | `CN=MoneyLens, O=Private, C=IN`, SHA-256 `ff33b436b58ffc2cbe4b1938233878d5de1332b8f9ec4ee74bab7fbb7620cd2c`. Matches the audit. Same key signs v8 (verified by apksigner in CI run 9). |
| Package name | `com.moneylens.app` unchanged. |
| Signature scheme | APK Signature Scheme v2 (v1 not needed: minSdk 26). |

## 2. Vulnerability register (before and after)

Severity: Critical / High / Medium / Low. "Tested" means an automated test exercising the fix was executed and passed in CI.

| ID | Finding (v7) | Sev. | Validated? | v8 status |
|---|---|---|---|---|
| V-01 | `authenticate()` unlocked when `canAuthenticate()` was not SUCCESS (fail-open) | Critical | Confirmed in source, `MainActivity.kt` line 135 | **Fixed and tested.** Single decision point `LockPolicy.unlocks()`: only a verified success unlocks. JVM test covers every non-success outcome; device test drives `AppLock` with every outcome. |
| V-02 | Unlocked state saved to the instance-state Bundle, so after process death Android restored the app already unlocked | Critical | Confirmed (not in the external audit) | **Fixed and tested.** Lock state lives only in process memory (`AppLock`); nothing is persisted. New process always starts locked. |
| V-03 | App lock optional and off by default | High | Confirmed | **Fixed.** Mandatory security setup before any data screen; lock cannot be turned off. |
| V-04 | No relock on screen off; fixed 60 s timeout | Medium | Confirmed | **Fixed and tested.** Screen-off receiver locks immediately; timeout choices 0 s / 30 s / 1 min / 5 min; relock logic unit-tested. |
| V-05 | Biometric enrolment change not detected; BIOMETRIC_WEAK accepted | High | Confirmed | **Fixed (logic tested; hardware path pending on device).** Android 11+: BIOMETRIC_STRONG or device credential, bound to a Keystore key with `setInvalidatedByBiometricEnrollment(true)`; invalidation forces screen-lock or PIN confirmation. |
| V-06 | No alternative when the phone has no screen lock (fell through to V-01) | High | Confirmed | **Fixed and tested.** App PIN: PBKDF2-HMAC-SHA256 (120k) then HMAC with a non-exportable Keystore key; 5 free attempts, then 30 s doubling to 1 h. |
| V-07 | Exports (CSV, JSON, Excel incl. SMS and inbox audit) unencrypted, no re-authentication, everything included by default | High | Confirmed | **Fixed.** Fresh authentication; explicit "not encrypted" acknowledgement; SMS text, references/UPI IDs/account digits and inbox audit excluded by default; date range choice; SAF only. |
| V-08 | No portable encrypted backup; data loss on phone loss/reset | High | Confirmed | **Fixed and tested.** `.mlbackup`: PBKDF2-HMAC-SHA256 600k + AES-256-GCM, header authenticated, verify, preview, atomic restore. |
| V-09 | Spreadsheet formula injection via merchant names/SMS (CWE-1236) | Medium | Confirmed | **Fixed and tested** (CSV and Excel). |
| V-10 | Notifications showed amount and merchant by default | Medium | Confirmed | **Fixed and tested.** Generic "New transaction recorded" by default; lock-screen public version always generic. |
| V-11 | Home-screen widget showed amounts by default | Medium | Confirmed | **Fixed and tested.** Hidden by default; showing requires authentication. |
| V-12 | Raw bank SMS viewable without re-authentication | Medium | Confirmed | **Fixed.** Hidden until fresh authentication (transaction detail and Review centre). |
| V-13 | Destructive actions (delete, delete all, erase SMS text, restore) without re-authentication | Medium | Confirmed | **Fixed.** Fresh authentication required. |
| V-14 | Screenshot protection could be off while locked; no overlay / tapjacking defence | Medium | Confirmed | **Fixed.** FLAG_SECURE from first frame and always while locked; Recents screenshot disabled (Android 13+); `filterTouchesWhenObscured`; `setHideOverlayWindows` (Android 12+). |
| V-15 | Your name and family names stored in plaintext preferences | Low | Confirmed | **Fixed.** Encrypted with a Keystore AES-GCM key; old values migrated on first launch. |
| V-16 | Very long SMS bodies fed to regular expressions (ReDoS/DoS surface) | Low | Confirmed (no exploit found) | **Fixed and tested.** Bodies over 2,000 characters are rejected before parsing; pathological inputs complete in well under a second. |
| V-17 | Absolute reliability wording ("nothing is lost") | Low | Confirmed | **Fixed.** Replaced with accurate wording. |
| V-18 | No runtime integrity indicators | Low | n/a | **Added (defence in depth).** Signature check against the release certificate, debuggable flag, debugger, common root indicators; warnings only. |
| V-19 | No release evidence (signature check, permission check, SBOM, vulnerability scan) | Medium | Confirmed | **Fixed.** CI blocks a release if the certificate changes or INTERNET appears; produces SBOM and OSV scan on every build. |
| V-20 | Room schema not committed | Low | Confirmed | **Fixed.** `app/schemas/.../1.json` committed (identity hash 6942137b…). |

Open items are listed in section 9.

## 3. Lock architecture and the ingestion trade-off

| Privilege | Who has it | Mechanism |
|---|---|---|
| Background ingestion | `SmsReceiver`, workers | Opens the database with the wrapped key; works while the app is locked (device test `ingestionWorksWhileAppIsLocked`). |
| Database key access | Any MoneyLens process component | Keystore AES key **without** user-authentication binding. |
| Interactive access | UI only after `AppLock` success | Process-memory lock state; no data screen is composed while locked. |
| Export, restore, delete, security changes, raw SMS | UI after a fresh prompt | `AuthGate.require()` prompts every time. |

**Evaluated and rejected for v8:** binding the database key to user authentication, with a separate encrypted queue for SMS that arrive while locked. It would protect the data against an attacker who can run code as the MoneyLens app on an unlocked phone. But it would also stop reconciliation, the widget and re-checks from running in the background, and the queue would hold the same SMS content with a weaker key. On a non-rooted phone the app sandbox already keeps other apps out. So in v8 the lock controls access through the app, not cryptographic access to the data. Documented as limitation L-1.

## 4. Encryption validation

| Check | Result |
|---|---|
| Database encryption at rest | SQLCipher 4.6.1 (AES-256). Device test reads the file header (not "SQLite format 3"), queries `PRAGMA cipher_version`, and scans the main, WAL and journal files for test merchant names: none found. **Executed on emulator, passed.** |
| Key generation | 32 bytes from `SecureRandom`, hex-encoded passphrase. No hard-coded keys (repository searched). |
| Key wrapping | AES-256-GCM with an Android Keystore key; IV generated by Keystore per encryption (96-bit, never reused); GCM tag verified on read. |
| Hardware backing | Not assumed. Security Centre reads `KeyInfo.securityLevel` (Android 12+) and reports StrongBox / TEE / software for that phone. New keys request StrongBox when the phone advertises it, falling back to the TEE. The existing database key is kept unchanged so upgrades cannot lock you out. |
| Journals / temp files | WAL and rollback journal are page-encrypted by SQLCipher (verified by the plaintext scan). Exports go straight to the user-chosen file through SAF; no cache copies. |
| Key-access error | No automatic reset anywhere; an unreadable key leaves data intact (see L-3). |
| Backups | Independent of the device key: passphrase-derived (PBKDF2-HMAC-SHA256, 600,000 iterations, 16-byte random salt, 12-byte random nonce, AES-256-GCM, header as AAD). Tests: round trip, wrong passphrase, single-bit tamper in body/metadata/tag, truncation, weakened iteration count, non-backup file. |

## 5. OWASP MASVS v2 mapping

| Control group | Status in v8 | Evidence |
|---|---|---|
| MASVS-STORAGE-1 (sensitive data stored securely) | Met | SQLCipher DB; encrypted names; device test `databaseIsEncryptedOnDisk` |
| MASVS-STORAGE-2 (no leakage) | Largely met | No logging; Android backup disabled; FLAG_SECURE; private notifications and widget; exports opt-in. Gap: exported files are plaintext by user choice |
| MASVS-CRYPTO-1 (strong, current crypto) | Met | AES-256-GCM, PBKDF2-HMAC-SHA256 600k, SecureRandom; no custom crypto |
| MASVS-CRYPTO-2 (key management) | Met with limitation | Keystore, non-exportable, StrongBox where available; L-1 |
| MASVS-AUTH-1/2 (local authentication) | Met | Fail-closed, crypto-bound strong biometrics, enrolment invalidation, PIN rate limit; Android 11+ only for the crypto binding |
| MASVS-AUTH-3 (sensitive operations re-authenticated) | Met | `AuthGate` on export, restore, delete, security changes, raw SMS |
| MASVS-NETWORK-1/2 | Not applicable / met | No INTERNET permission; CI blocks it |
| MASVS-PLATFORM-1 (IPC) | Met and tested | Only `MainActivity` exported without permission; `SmsReceiver` requires `BROADCAST_SMS` (device tests) |
| MASVS-PLATFORM-2 (WebViews) | Not applicable | None |
| MASVS-PLATFORM-3 (UI leakage, tapjacking) | Met | FLAG_SECURE, Recents protection, overlay hiding, touch filtering |
| MASVS-CODE-1/2 (platform/dependencies current) | Met | targetSdk 35; OSV scan 0 findings over 144 components; 16 KB page alignment verified |
| MASVS-CODE-3 (no vulnerable dependencies) | Met at build 9 | OSV scan on every build |
| MASVS-CODE-4 (input validation) | Met | SMS treated as data; length cap; spoofed senders held back; formula neutralisation |
| MASVS-RESILIENCE-1..4 | Partial, by design | Signature, debug and root indicators as warnings only; no obfuscation (section 7) |
| MASVS-PRIVACY-1..4 | Met | Local-only; minimal exports; deletion; retention control for SMS text |

## 6. Threat model update

Additions to `docs/SECURITY.md`: process-death restore bypass (V-02, fixed); biometric enrolment change (V-05, mitigated); shoulder-surfing via widget/notifications (V-10/V-11, fixed); malicious spreadsheet content (V-09, fixed); stolen export files (V-07, mitigated by defaults and consent; residual); lost phone without backup (V-08, fixed); tampered or repackaged APK (V-18/V-19, detected; not prevented on a rooted phone); overlay/tapjacking (V-14, fixed).

## 7. Dependency audit, SBOM and R8

- SBOM: CycloneDX 1.5, `sbom.cdx.json` in the CI artifact `MoneyLens-apk-9` (144 components). Key versions: Kotlin 2.1.0, AGP 8.7.3, Compose BOM 2024.12.01 (UI 1.7.6, Material3 1.3.1), Room 2.6.1, SQLCipher 4.6.1, Biometric 1.1.0, WorkManager 2.10.0, Hilt 2.52, DataStore 1.1.1.
- OSV (osv.dev) scan of all 144 resolved release components: **0 known vulnerabilities** at build time. Only package names and versions were sent, from the CI server, never from the phone.
- Android platform requirements: targetSdk 35; all native libraries (SQLCipher, DataStore, graphics) have 16 KB-aligned LOAD segments and pass `zipalign -P 16`.
- Not upgraded in v8 (deliberately, no known vulnerability, avoids untested changes): SQLCipher 4.6.1, Biometric 1.1.0, Room 2.6.1. Recommended for a later maintenance release with migration tests.
- R8: evaluated, **not enabled in v8**. SQLCipher (JNI), Room and Hilt need keep rules; enabling shrinking without a device test pass risks a crash on start-up. Obfuscation would not add confidentiality (the data is protected by encryption, not by code secrecy). Planned with a full device test cycle.

## 8. Tamper and device integrity

Implemented as warnings in the Security Centre, never as a block (false positives must not lock you out of your own data): signing certificate compared with the release certificate; release build marked debuggable; debugger attached; common root indicators (su binaries, Magisk paths, test-keys). No network integrity service is used (offline build).

## 9. Known limitations and open items

| ID | Item | Severity | Plan |
|---|---|---|---|
| L-1 | Database key is not authentication-bound (section 3) | Medium (residual) | Revisit with an encrypted ingestion queue if the threat model requires it |
| L-2 | Crypto-bound biometrics need Android 11+; Android 8–10 use the platform prompt without the crypto binding | Low | Device runs Android 15 |
| L-3 | If Android Keystore loses the database key (factory reset, rare OS faults) the database cannot be opened; there is no in-app recovery screen yet | Medium | Restore from the encrypted backup; add a recovery screen |
| L-4 | PIN lockout uses the wall clock; changing the phone date can shorten waits | Low | Key-backed counter later; HMAC binding already blocks offline guessing |
| L-5 | Plaintext exports are possible by explicit choice | Low | Password-protected Excel is not supported offline; use the encrypted backup for safekeeping |
| L-6 | Root/tamper detection is heuristic | Info | By design |
| L-7 | Not yet verified on the vivo X Fold5 | **Release gate** | Acceptance checklist in `INSTALL_VIVO.md` |
| L-8 | Upgrade from v7 to v8 not executed on a device (schema unchanged, identity hash identical; preference keys additive) | Medium | Covered by the acceptance checklist; export JSON before upgrading |
| L-9 | Reproducible builds not attempted (timestamps and toolchain caching) | Low | Build provenance recorded instead (commit, hashes, toolchain) |

## 10. Release-readiness decision

**Decision: approved for your own installation (personal release), subject to the on-device acceptance checklist. Not production-ready for public distribution.**

Evidence for: both critical authentication defects fixed and covered by executed tests; the signing identity is unchanged and verified; encrypted backup and restore round-trip is verified on an emulator, including tamper detection and identical totals before and after; no INTERNET permission (enforced by CI); no known vulnerable dependencies; database encryption verified on disk.

Blocking for public release: L-7 (no real-device verification yet), L-8 (upgrade not exercised on the device), Play Store requirements (see the earlier publication plan), and a decision on L-1.

No critical or high-severity issue identified in this audit remains open in the code.
