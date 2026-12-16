# MoneyLens V11 phase 1: test and readiness report

Date: 16 December 2026. Scope: brief sections 1–4 and preparation for section 2 (API 36, authentication regression, backup hardening, parser validation, Play permission pack). The other sections are scheduled (section 9 of this report).

Version 10 is the build you installed: 0.8.10, versionCode 10. Release candidate for phase 1: **MoneyLens 0.11.15 (versionCode 15)**, commit b882bda, APK SHA-256 `ad8463d8609e0afd43e00a7bcbeb0e8c4901d5be9303fcab03489e6fce490e9f`. Same signing certificate (MATCH), INTERNET absent, 16 KB aligned, SBOM 144 components, OSV 0 findings.

## 1. API 36 (Android 16) compatibility

| Item | Before | After | Evidence |
|---|---|---|---|
| compileSdk / targetSdk | 35 / 35 | **36 / 36** | `app/build.gradle.kts` |
| minSdk | 26 | 26 (unchanged) | |
| Android Gradle Plugin | 8.7.3 | 8.13.2 (supports API 36.1; Gradle 8.14.3 unchanged) | CI build green |
| Play requirement | | New apps and updates must target API 36 since 31 Aug 2026 | Play Console help, target API level |
| Edge-to-edge (opt-out removed at API 36) | App already called `enableEdgeToEdge()` with no opt-out | No change needed | Code review |
| Predictive back (on by default at API 36) | Compose Navigation back handling | No custom back interception to migrate | Code review; device check pending on Fold5 |
| Large screens: orientation/resizability locks ignored at API 36 (sw ≥ 600dp, e.g. Fold5 inner screen) | Manifest has no orientation lock; `resizeableActivity=true`; adaptive navigation rail at wider widths | No change needed | Code review |
| Native libraries | 16 KB aligned | Still checked by release evidence on every build | CI |

**Executed:** full build, 64 unit tests, and the 23 device tests on emulators for **API 29 (Android 10), API 34 (Android 14) and API 36 (Android 16)**. All passed, none skipped (final: CI run 15).
**Not executed:** the physical vivo X Fold5 (inner/outer screen switch, predictive back gesture, real SMS from banks, Funtouch OS background limits). Real historical SMS import needs real messages, so it can only be checked on your phone.

## 2. Authentication regression tests (executed)
On API 29, 34 and 36 emulators. These have no screen lock and no biometrics enrolled, which is the configuration that failed open in version 7.

| Scenario from the brief | Test | Result |
|---|---|---|
| Authentication cancellation and failure | `everyFailureOutcome_keepsLockScreen`: Failed, Cancelled, LockedOut, Unavailable, KeyInvalidated, Error all leave the real lock screen showing, with no financial UI composed | Pass ×3 |
| Unavailable biometrics / device credential removed | `nothingAvailable_appStaysLocked`: the real `AuthController` reports Unavailable; app stays locked and explains how to set a screen lock | Pass ×3 |
| Incorrect app PIN, rate limiting | `wrongPins_rateLimited_andCorrectPinRefusedDuringLockout`: 4 wrong PINs fail, the 5th triggers lockout, **the correct PIN is refused during the lockout** | Pass ×3 |
| Changing the system time during a PIN lockout | `changingSystemTime_doesNotShortenPinLockout`: clock moved forward 2 h through the shell; lockout still enforced | Pass ×3 (the clock really moved; test not skipped) |
| Process death | `restoredActivityState_neverUnlocks`: unlock, close the in-memory lock as a new process would, then restore the Activity from its saved state. It stays locked. This is the regression test for the version 7 bypass | Pass ×3 |
| Activity recreation / fold changes | `unlockedApp_survivesFoldStyleRecreation_lockedAppStaysLocked`: configuration-change recreation keeps an unlocked app open and a locked app locked | Pass ×3 |
| Unauthorised navigation | `launchIntentsCannotSkipTheLock`: launch intents with route extras, a fake "unlocked" flag, a deep-link URI and task flags all land on the lock screen | Pass ×3 |
| Timeout and screen-off relock | `backgroundTimeoutAndScreenOffRelock`: a real screen-off key event locks the app | Pass ×3 |
| Authentication during backup and export | `missingAuthGate_deniesSensitiveActions`: a screen composed without the real controller cannot run export/backup/delete actions. Every export, backup, restore and delete button calls the gate (code review) | Pass ×3 |
| Background SMS processing while locked | `ingestionWorksWhileAppIsLocked_andOtpNeverStored` | Pass ×3 |
| Biometric enrolment change | Unit-tested policy (`enrolmentChangeExcludesBiometrics`) and Keystore invalidation code. **Not executed on hardware**: emulators cannot enrol a new fingerprint from a test | Pending (Fold5 acceptance test 21) |

**Fixes made in this phase**
- **PIN lockout used the wall clock (audit L-4).** Moving the phone's date forward would shorten the wait. The lockout now runs on the monotonic clock plus the boot count. A reboot restarts the full lockout. Lockouts written by v8–v10 are converted conservatively. Unit-tested, and device-tested with a real clock change.
- **Removing the app PIN when it is the only unlock method** (no phone screen lock) would have left no way in. The button is now disabled in that case, with an explanation.

**Review: can a newly configured PIN or recovery method open a protected database?** No path was found:
- Creating, changing or removing the PIN in the Security Centre needs fresh authentication first.
- The first-run setup screen (where a PIN can be created without authenticating) appears only before setup is complete. Nothing on the phone can reset that flag except clearing the app's data, and clearing app data deletes the database itself, so there is nothing left to open.
- A restored backup carries no lock settings.
- Residual risk: someone who knows your phone's screen-lock PIN can unlock MoneyLens. That is by design, the same as banking apps that accept device credentials.

## 3. Backup and restore (executed)
| Requirement | Implementation | Test | Result |
|---|---|---|---|
| Consistent snapshot | All tables read inside one database transaction; incoming SMS wait | Code review (concurrency not directly testable) | Implemented |
| No partial restore (database + settings) | Sealed marker file → single DB transaction recording a restore id → settings applied → marker removed. At start-up an interrupted restore is completed (if the DB step committed) or discarded | `interruptedRestore_afterDatabaseCommit_isCompletedOnNextStart`, `interruptedRestore_beforeDatabaseCommit_isDiscarded` | Pass ×3 |
| Automatic safety copy before restore; rotation | Encrypted with the passphrase just entered; newest 3 kept in app storage; "Save latest safety copy…" exports one | `restoreKeepsAnEncryptedSafetyCopy_rotated` | Pass ×3 |
| File size limit | 64 MB, enforced while reading the file | `oversizedFileIsRefusedBeforeDecryption` (unit) | Pass |
| Decompression limit | 256 MB, enforced while inflating | `decompressionBombIsRefused` (unit) | Pass |
| Corrupt backup handling | Truncated, tiny and non-backup files rejected with clear messages; data untouched | `corruptAndOversizedFilesAreRejectedCleanly` | Pass ×3 |
| Header exposes no financial data | Header limited to app, format version, DB version and date; enforced | `readableHeaderHoldsNoFinancialData` | Pass ×3 |
| Strong passphrase guidance | Live Weak/Fair/Strong guide; 10-character minimum kept | `passphraseStrengthGuide` (unit) | Pass |
| Verification, preview | Already in v10; preview text now states that a safety copy is kept | Existing round-trip test | Pass ×3 |
| Recovery on a different device | Format is device-independent (passphrase-only key) | Round trip on emulators. **Not executed** phone-to-phone | Pending |
| Conflict-aware merge | Not built. Restore still replaces data | | Backlog |

## 4. Parser validation
Full report: `docs/v11/PARSER_REPORT.md`, generated by CI from 75 synthetic fixtures. After the parser fixes made in this phase:
- precision 100% (0 false positives);
- recall 96.5% (up from 87.7%);
- exact amounts 100%;
- direction, account digits and method 100%;
- classification 95.7% (up from 85.7%).

A regression baseline of 69 fixtures now fails the build if any of them stops passing.
**Parser Lab (engine):** `ParserEvaluation` plus the `./gradlew :core:parserLab` command give batch testing, failed-message analysis, a before/after comparison against the baseline, regression detection and the compatibility matrix. Fixture files are plain tab-separated text, one per segment. The editor UI is phase 2.

## 5. Database migration
- Room schema unchanged (version 1). No migration was needed and none is destructive.
- Preferences added: monotonic PIN-lock keys. The old wall-clock key is read once for conversion.
- Upgrading from v10 is covered by the unchanged schema identity hash and additive preference keys. **Upgrade on the physical phone: not yet executed** (acceptance test 13).

## 6. Google Play preparation
- `docs/play/SMS_PERMISSION_PACK.md`: the SMS-based money management exception; core-function text; why there is no alternative; disclosure; Data safety and financial-features drafts; video script; reviewer instructions; OTP-exclusion evidence; 10 open approval dependencies.
- The in-app prominent disclosure screen with explicit "Agree and allow" / "Don't allow" and a privacy-policy summary is now implemented in onboarding.
- **No Google approval exists.** The private APK is not intended for Play: it has no billing, and Play requires the commercial edition described in `docs/v11/EDITIONS_ARCHITECTURE.md`.

## 7. Release evidence
Recorded per build by CI:
- signature match against certificate `ff33b436…7620cd2c`;
- INTERNET absent;
- 16 KB alignment;
- SBOM and OSV scan.
See the build log of the final run.

## 8. Known limitations and unresolved defects (phase 1)
| ID | Item | Severity |
|---|---|---|
| L-7 | No test on the physical Fold5 yet (API 36 behaviour, real SMS, Funtouch background limits, biometric enrolment change) | Release gate |
| L-1 | Database key not authentication-bound (unchanged trade-off) | Medium (accepted) |
| L-3 | No in-app recovery screen if the Keystore key is lost; restore from backup instead | Medium |
| P-1 | Broker/AMC confirmations (CAMS, KFintech) are recorded as transactions, and the matching bank debit/credit is too, so the same money movement can be counted twice. Zerodha and Groww confirmations are ignored. Needs a reconciliation rule (phase 2, brief section 6) | High (financial integrity) |
| P-2 | UPI payments to two-word merchant names (e.g. "CHAI POINT") are classed as payments to a person, at 55% confidence with "please confirm" | Medium |
| P-3 | Multi-line Axis card alerts: merchant on its own line not extracted | Low |
| B-1 | Backup is built in memory; very large histories (hundreds of thousands of transactions) may need streaming | Low |
| B-2 | Restore replaces; no merge | Low (backlog) |

## 9. What remains in V11 (scheduled, not started)
| Phase | Brief sections | Content |
|---|---|---|
| 2 | 5, 6, 7 | Parser Lab UI (format/rule editors on top of the engine built here), reconciliation corpus (EMI, family transfers, investments, duplicates), broker-confirmation double-count fix, CSV/Excel statement import with column mapping, matching and undo |
| 3 | 8, 11, 12 | Self-service troubleshooting centre, privacy-safe diagnostic export with redaction preview, help centre/knowledge base, usability pass on the Fold5, budgets/recurring/subscriptions behind tested data models |
| 4 | 9, 10, 13, 14 | Commercial flavour with `:billing` process separation and entitlements, Play internal-test AAB, founder operations console and SOPs, rebrand-safe naming, licence inventory |
