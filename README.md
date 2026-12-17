# RupeeThread

> **RupeeThread** is the product formerly called MoneyLens. Internal identifiers (package `com.moneylens.app`, database `moneylens.db`, Keystore aliases, `.mlbackup` files) keep their original names so existing installs upgrade in place. See docs/brand/BRANDING_CHANGE_REPORT.md.

A private, on-device Android app that reads Indian bank and payment SMS alerts and turns them into an accurate personal financial ledger: real spending kept separate from transfers, card bill payments, EMIs, investments and money sent to family.

- **No internet permission.** The app cannot send data anywhere.
- **Encrypted database** (SQLCipher, key held in Android Keystore).
- **Never stores OTPs or personal messages.** Only a content-free hash is kept so they are skipped on re-scan.
- **Explainable.** Every transaction shows why it was classified the way it was, the source SMS, and a full edit history.
- **No ads, no lending offers, no analytics SDKs.**

## Status

Phase 1 (functional MVP) is implemented. See `docs/PROJECT_STATE.md` for what is done, what is tested, and what is next, and `docs/BACKLOG.md` for the full feature list with status.

## Repository layout

| Path | What it is |
|---|---|
| `core/` | Pure Kotlin financial engine: SMS filter, parser registry, merchant normalisation, classifier, reconciliation, double-entry ledger, natural-language query parser. No Android dependency, fully unit-tested. |
| `core/src/test/` | Synthetic SMS corpus and tests (no real personal data). |
| `app/` | Android app: Jetpack Compose UI, Room + SQLCipher, WorkManager, SMS receiver, Hilt. |
| `.github/workflows/android.yml` | Builds and tests on GitHub's servers and produces the installable APK. |
| `docs/` | Architecture, security model, Vivo install guide, maintenance guide, backlog, release notes. |

## Building

You do not need Android Studio. Every push to `main` builds the APK on GitHub Actions:

1. Open the repository on GitHub → **Actions** → latest **Build RupeeThread APK** run.
2. Download the `RupeeThread-apk-N` artifact (a zip containing the APK).
3. Follow `docs/INSTALL_VIVO.md`.

A signed release build (which can be upgraded in place without losing data) requires two repository secrets: `MONEYLENS_KEYSTORE_BASE64` and `MONEYLENS_KEYSTORE_PASSWORD`. Without them the workflow builds a debug test APK.

Local build (developers): JDK 17 and Android SDK 35, then `./gradlew :core:test :app:assembleDebug`.

## Documents

- `docs/PROJECT_STATE.md`: persistent project log for resuming work across sessions
- `docs/PRODUCT.md`: product requirements and UI/UX specification (summary)
- `docs/ARCHITECTURE.md`: components, data flow, database schema
- `docs/SECURITY.md`: privacy model, threat model, limitations
- `docs/INSTALL_VIVO.md`: installation, permissions, acceptance tests, troubleshooting
- `docs/MAINTENANCE.md`: adding banks and SMS formats
- `docs/BACKUP.md`: export and data portability
- `docs/BACKLOG.md`: MoSCoW backlog with status
- `docs/RELEASE_NOTES.md`
