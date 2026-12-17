# Encrypted backup and restore guide

> **RupeeThread** is the product formerly called MoneyLens. Internal identifiers (package `com.moneylens.app`, database `moneylens.db`, Keystore aliases, `.mlbackup` files) keep their original names so existing installs upgrade in place. See docs/brand/BRANDING_CHANGE_REPORT.md.

## What a backup contains
One `.mlbackup` file with everything:
- transactions (including your corrections, notes, tags, contexts, merges and links)
- accounts
- stored bank SMS records (text only if "Keep SMS text" is on)
- learned merchants, rules, custom categories
- the full history log
- settings

Not included: your app PIN and lock method (set these up again on a new phone) and sync bookkeeping.

## How it is protected
- Your passphrase is stretched with PBKDF2-HMAC-SHA256 (600,000 rounds, random 16-byte salt).
- The contents are encrypted with AES-256-GCM (random 12-byte nonce).
- The file header is authenticated too, so changing a single byte anywhere is detected.
- The file does not depend on this phone's hardware key, so it restores on any Android phone running RupeeThread.
- The readable header holds only: app name, format version, database version and the date. No counts, names or amounts.

**If you forget the passphrase, nobody can open the backup, including you.** Use a sentence you will remember, at least 10 characters.

## Create a backup
1. Home → lock icon (Security Centre) → **Create encrypted backup**.
2. Confirm it's you.
3. Enter the passphrase twice.
4. Choose where to save. Google Drive through the file picker works, and the file stays encrypted there.

RupeeThread then re-reads the saved file and decrypts it to prove the backup is complete before it reports success.

## Verify a backup
Security Centre → **Verify a backup file** → passphrase → pick the file. This checks the file is authentic and complete without changing anything.

## Restore (same or new phone)
1. Install RupeeThread (same signing key), complete setup.
2. Security Centre → **Restore from a backup…** → confirm it's you → passphrase → pick the file.
3. A preview shows when the backup was made, the app version, transaction count and date range, and what else it contains.
4. Tap **Restore** and confirm it's you again.

The restore replaces all RupeeThread data in one database transaction. If anything fails (wrong file, crash, battery dies), nothing changes. Re-reading the SMS inbox afterwards creates no duplicates.

## Reminders
Home shows a reminder when there is no backup, or the last one is over 30 days old. Security Centre shows the last backup and verification dates.

## Exports are not backups
CSV, JSON and Excel exports are readable files for analysis. They are not encrypted and cannot be restored. Use them only when you need the data in another tool.
