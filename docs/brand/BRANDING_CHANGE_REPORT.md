# MoneyLens → RupeeThread: branding change, upgrade compatibility and exception report

Branch `rebrand/rupeethread`. Checkpoint before the rebrand: commit `f2cad50` on `main` (0.11.39).
A tag `checkpoint-pre-rupeethread` exists locally; pushing it was refused by the environment's git proxy (HTTP 403), so the commit hash is the reference.

## What changed (user-facing)
- Launcher label, widget name and widget title: **RupeeThread**.
- Launcher icon (adaptive, round, themed monochrome), splash icon and notification icon: generated from the founder-supplied thread logo.
- Launch sequence: threads grow and meet, then the wordmark and "Every rupee has a story." appear (cold start only, about 1.1 s, tap to skip, reduced-motion aware, never over financial content).
- Every user-visible "MoneyLens" in Kotlin string literals (46 occurrences in 14 files) replaced, reviewed line by line: lock screen, security setup and prompts, onboarding, SMS disclosure and privacy summary, Security Centre, Data Health, statements, settings, notifications, export sheet headers, error messages.
- File names: exports `RupeeThread-<date>.<ext>`; backups `RupeeThread_Backup_<date>.mlbackup`; safety copies `RupeeThread_SafetyCopy_<date>.mlbackup`.
- New backups write `"app": "RupeeThread"` in their readable header. Restoring a MoneyLens backup shows: "This backup was made by MoneyLens, this app's earlier name…".
- Onboarding: five story screens (Every rupee has a story / Let your transactions tell the story / Not all money moved is money spent / Your finances stay yours / Begin your story), then the unchanged SMS disclosure, permissions, names, history import and battery steps. "Skip the story" goes straight to the disclosure.
- Ask: "Ask RupeeThread · Your money has answers." The copy states that it answers set kinds of question and is not a general-purpose AI. No external AI connectivity was added.
- Review: "Connect the Threads", subtitle "Review and organise related transactions."
- Insights subtitle: "The chapters of your money story…".
- Palette tokens updated to the brand palette (dark theme). Light theme keeps its AA-tested tones.
- Living documentation renamed, with a legacy note. Dated reports (v8, v11, v26, v34) are left as historical records.

## Retained legacy identifiers (deliberate exceptions)
| Identifier | Value | Why it is kept |
|---|---|---|
| applicationId | `com.moneylens.app` | Changing it creates a different app: no in-place upgrade, data left behind. Release evidence now fails the build if it changes. |
| Kotlin packages | `com.moneylens.*` | Internal only; renaming offers no user benefit and risks reflection, Hilt and Room breakage. |
| Classes and themes | `MoneyLensApp`, `MoneyLensTheme`, `Theme.MoneyLens*` | Internal names, never shown. |
| Database file | `moneylens.db` | The existing encrypted database must be found after upgrade. |
| Keystore aliases | `moneylens_db_wrap_v1`, `moneylens_prefs_v1`, `moneylens_pin_hmac_v1`, `moneylens_auth_v1` | Renaming would orphan the keys: database unreadable, PIN and biometric reset. |
| DataStore file | `moneylens_prefs` | Holds onboarding, security and preference state. |
| Backup payload marker | `moneylens-backup` (inside encryption) | Checked when opening a backup; old backups must stay valid. |
| Backup file extension | `.mlbackup` | Existing backups and file associations keep working; the name is now RupeeThread_Backup_…. A new extension was not introduced, because no benefit outweighs the compatibility cost. |
| Analysis export format tag | `moneylens-export-v1` | Machine-readable format identifier for existing exports. |
| WorkManager names, notification channel id | `reconcile`, `reconcile-periodic`, `history-import`, `recheck`, `transactions` | Unchanged so scheduled work and notification settings carry over. |
| Signing key and certificate | SHA-256 `ff33b436…cd2c` | Required for upgrade. Unchanged. |
| GitHub repository | `arunashan-coder/moneylens` | Private; renaming is optional and outside the app. |
| In-app legacy mentions | "MoneyLens" in the backup-restore note and the "Not a RupeeThread backup (or a backup from MoneyLens…)" error | Needed to explain legacy backups, as the brief allows. |

## Data preservation
No database schema change, no migration, no data rewrite. Onboarding and security-setup flags live in the unchanged DataStore, so existing users go straight to their lock screen. No new history import runs: the re-check version stays at 4.
Evidence: BrandContinuityDeviceTest (identities, label, legacy backup restore, new-backup header) plus the existing MigrationTest, StatementDeviceTest, Auth and Security device tests. Results are in the release evidence for this build.

## Not executed
- Installing this APK over an installed MoneyLens APK **on a physical phone** has not been done. Identity continuity is enforced by tests and by the release evidence check, which is the mechanism that decides upgrade success.
- Biometric prompts cannot be exercised on CI emulators. PIN, lockout and lock-policy tests are automated.
- Visual checks on a real Fold5 (outer and inner displays) have not been done. Emulator previews cover compact and large widths.

## Future commercial package (not implemented; needs approval)
A public Play edition could use a new applicationId such as `in.rupeethread.app`. That is a separate app: no data carries over from the private edition except by encrypted backup and restore, which works across packages because the backup format is package-independent. It needs a new upload key under Play App Signing, confirmed domain ownership (for the reverse-domain id), and a check that the id is unused on Play. Recommendation: keep `com.moneylens.app` for the private edition, and decide the commercial id when the Play account is set up.
