# Private and commercial editions: architecture (design, not yet built)

Status: design decision record, 16 December 2026. Nothing in this document is implemented yet, except that the private edition already exists. The commercial edition is planned for a later V11 phase.

## 1. Two editions from one codebase

| | Private edition (exists) | Commercial edition (planned) |
|---|---|---|
| Gradle flavour | `privateEd` | `play` |
| Application ID | `com.moneylens.app` (unchanged) | New ID under the final brand, e.g. `in.<brand>.money`, chosen after trademark clearance |
| Signing | Your existing release key (custody: `docs/KEY_CUSTODY.md`) | Play App Signing with a separate upload key |
| INTERNET permission | **Removed** (manifest `tools:node="remove"`; CI fails if present) | Present, used only by Google Play Billing |
| Billing library | Not on the classpath | Google Play Billing (current major version) |
| Features | All, no paywall | Free + Pro tiers through the entitlement framework |
| Distribution | ADB / private | Google Play |

## 2. Why separate application IDs are necessary
1. **Signing.** Android only accepts an update signed by the same key. The private build is signed by your key. A Play build uses Play App Signing. A Play update therefore cannot install over the private app, and a private APK must never be able to replace the Play app.
2. **Permissions.** Giving the private package the INTERNET permission in some builds would end the "this app ID never has network access" guarantee you rely on.
3. **Policy.** The Play SMS declaration, Data safety form and financial-features declaration describe one package. Keeping the private package off Play avoids mixing the two.

**Migration (private → commercial or back):** through the portable encrypted backup (`.mlbackup`). The backup format is edition-independent. Both editions read and write it, and both keep database schema compatibility. The two apps can be installed side by side during migration. Changing the existing ID `com.moneylens.app` is **not** planned, because it would orphan your installed data.

## 3. Separating network access from financial data
Android grants INTERNET to a whole app, not to one component. So in the commercial edition "billing can't touch financial data" has to be enforced by structure and checks, not by a permission:

| Layer | Control |
|---|---|
| Modules | New `:billing` Gradle module containing the Play Billing client and the entitlement cache. It must not depend on `:app` data classes; `:app` data and ingestion modules must not depend on `:billing` network classes. Enforced by a Gradle dependency check in CI |
| Process | Billing runs in a separate Android process (`android:process=":billing"`, bound service). `AppDatabase` refuses to open in any process other than the main one (runtime check, tested) |
| Interface | The only thing that crosses from billing to the app is an entitlement value: tier, expiry, verification status. No transaction, SMS or account data is ever passed to the billing process |
| Code scan | CI scans the main-process dex for network APIs (`java.net`, `okhttp3`, `HttpURLConnection`, `Socket`) and fails on anything outside the billing module allow-list |
| Evidence | Release evidence records these checks, and the permission list, for each build |

Honest limit: once an app holds INTERNET, the OS will not stop a future code change from sending data. The guarantee rests on the checks above running on every build.

## 4. Entitlements and feature management
- `Tier`: FREE, PRO, (later) FAMILY, PROFESSIONAL.
- `Feature` enum with a single policy table `Feature → minimum tier`, stored in code (no remote config, no network).
- **Never paywalled (enforced by a unit test over the policy table):** app lock and all security features, encryption, SMS capture and parsing, viewing and correcting transactions, deleting data, exporting your own data, basic encrypted backup and restore, the Security Centre.
- Pro candidates: budgets, subscriptions/recurring detection, statement reconciliation, multi-profile/professional expense profiles, advanced insights, scheduled automatic backups.
- The private edition hard-wires `Tier.PRO` and does not include `:billing`.

## 5. Subscription verification
| Option | Pros | Cons | Recommendation |
|---|---|---|---|
| A. On-device: verify the purchase signature with the app's Play licence public key; cache the entitlement sealed with a Keystore key; offline grace of 14 days after last successful check | No server and no customer account; fits the offline-first promise | Weaker against tampering on rooted phones. Google recommends server-side verification | **Start here** (₹999/year; low fraud incentive) |
| B. Minimal stateless verifier (one serverless function calling the Play Developer API with the purchase token only) | Matches Google's guidance; handles refunds and revocations | A small cloud component, and the token leaves the device (no financial data) | Add when revenue justifies it |
| C. Full account system | | Contradicts "no compulsory cloud account" | Not planned |

Rules: acknowledge purchases within 3 days (otherwise Google refunds them automatically); handle pending purchases, grace period, account hold and restore purchases; no entitlement check on the app-lock path (security never waits on billing).

## 6. Pricing configuration (proposed, not validated)
| Product ID | Price | Notes |
|---|---|---|
| `pro_monthly` | ₹129 | Base plan |
| `pro_annual` | ₹999 | Base plan |
| `pro_annual` offer `founding` | ₹599 first year | Play introductory offer, limited eligibility |
| `family_annual` | ₹1,799 | Later. Needs multi-profile data model first |
| `professional_annual` | ₹2,499 | Later. Needs expense profiles and reimbursements first |

Google Play's service fee applies to these prices. Check the fee that applies to subscriptions at the time of launch, and India's GST treatment, before fixing the prices.

## 7. Build steps (next phase)
1. Introduce flavours, keeping `privateEd` byte-identical in permissions to today's build (CI comparison).
2. Add the `:billing` module, separate process and dependency checks.
3. Add the entitlement policy table and the never-paywalled test.
4. Play internal testing track with test licences.
