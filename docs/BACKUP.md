# Backup and data portability

## Today (Phase 1)
- **Export:** Settings → Your data → Export CSV (opens in Excel) or Export JSON (complete, machine-readable, includes accounts, links, explanations). You choose where to save. Exports are not encrypted.
- **Updates keep data** when the new APK is signed with the same release key.
- **Android cloud backup is deliberately disabled**, so a new phone starts empty. Re-import SMS history on the new phone to rebuild; your learned merchant rules will need re-teaching until encrypted backup ships.

## Planned (Phase 2): encrypted backup and restore
A single `.mlbackup` file encrypted with a passphrase you choose (Argon2/PBKDF2 key derivation, AES-256-GCM), restorable on any device. It will not depend on the phone-bound Keystore key, so it survives a lost or reset phone.
