# Signing-key custody

> **RupeeThread** is the product formerly called MoneyLens. Internal identifiers (package `com.moneylens.app`, database `moneylens.db`, Keystore aliases, `.mlbackup` files) keep their original names so existing installs upgrade in place. See docs/brand/BRANDING_CHANGE_REPORT.md.

The release key proves that each RupeeThread update comes from you. Android only installs an update over the existing app, keeping your data, if it is signed with the same key.

| Question | Answer |
|---|---|
| What is it? | A private RSA-4096 release key, alias `moneylens`, in a PKCS12 keystore. Certificate `CN=RupeeThread, O=Private, C=IN`, SHA-256 `ff33b436b58ffc2cbe4b1938233878d5de1332b8f9ec4ee74bab7fbb7620cd2c`, valid until 2054. |
| Where is it stored? | (1) Your copy: `moneylens-release.keystore` and `RupeeThread signing secrets.txt`, delivered to you in this chat on 16 Dec 2026. (2) GitHub: encrypted repository secrets `MONEYLENS_KEYSTORE_BASE64` and `MONEYLENS_KEYSTORE_PASSWORD` in your private repository. (3) A working copy in the temporary build workspace used in this chat. It is outside the Git repository and is discarded with that workspace. |
| Who controls it? | You. GitHub secrets can only be changed by repository admins (you). The CI job decodes the key into a temporary folder, verifies it, signs and deletes it. The password is never printed. |
| Is it in Git? | No. `*.keystore`, `*.jks` and `keystore.properties` are git-ignored; secret scanning of the repository found no key material. |
| Is it backed up? | Only if you have saved the two delivered files somewhere safe. **Do this now**: store both in your password manager or an encrypted drive, plus one offline copy. |
| How are future versions signed? | Every push to `main` builds on GitHub Actions, signs with the secret key, and **fails the release if the certificate fingerprint is anything other than the value above**. |
| If you lose the key | Existing installs cannot be updated; you would export or back up your data, uninstall, and install a build with a new key. |
| If the key leaks | Someone could build an "update" that Android accepts. Rotate: create a new key, use APK Signature Scheme v3 key rotation (or reinstall), and replace the GitHub secrets. |
| Google Play later | Use Play App Signing with this key as the upload key, or let Google hold an app-signing key: decide before the first upload. |
