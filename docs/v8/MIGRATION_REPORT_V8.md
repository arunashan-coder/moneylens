# Database and settings migration report (v7 to v8)

| Item | Result |
|---|---|
| Room schema | Version 1 in both v7 and v8. No entity changes in v8, so the schema identity hash is unchanged (6942137b1702ad95db84a0209ad4d51c, exported to `app/schemas/com.moneylens.app.data.AppDatabase/1.json`). No Room migration is required. |
| Destructive migration | Never enabled (`fallbackToDestructiveMigration` absent). A future schema change without a Migration fails safely instead of wiping data. |
| Database file and key | Opened with the same wrapped key and Keystore alias (`moneylens_db_wrap_v1`); the key is not regenerated. |
| Preferences | v8 only adds keys (security setup, timeout, PIN record, notification/widget privacy, backup dates). Existing values are kept. Your name and family names are re-saved encrypted on first launch. |
| User data | Transactions, corrections, merchant rules, overrides, categories, reconciliation links and audit history are untouched by the upgrade. |
| One-time re-check | `RECHECK_VERSION` unchanged (2): no re-processing of transactions is triggered by v8. |
| Behaviour change on first launch | Mandatory security setup appears before any data is shown. |
| Tested | Backup/restore and re-import idempotence on an emulator (passed). **Not yet executed:** installing v8 over a v7 install with real data. Covered by acceptance test 13. |
| Recommendation before upgrading | v7 has no encrypted backup, so export JSON once (Settings → Export) before installing v8. After upgrading, create an encrypted backup straight away. |
