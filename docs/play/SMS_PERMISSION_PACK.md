# Google Play SMS permission declaration pack (draft)

> **RupeeThread** is the product formerly called MoneyLens. Internal identifiers (package `com.moneylens.app`, database `moneylens.db`, Keystore aliases, `.mlbackup` files) keep their original names so existing installs upgrade in place. See docs/brand/BRANDING_CHANGE_REPORT.md.

Status: **draft for the commercial edition. Not submitted. No Google approval has been requested or received.**
Prepared 16 December 2026 against the SMS and Call Log Permissions policy and the Play Console Permissions Declaration Form as published at that date. Re-check both before submitting, because the policy changes several times a year.

## 1. Which exception applies

Google Play only lets an app request SMS permissions if it is the default SMS handler, or if it qualifies for a listed exception. RupeeThread is not an SMS app, so it relies on the exception called **"SMS-based money management"**. Google describes this exception as covering apps that track and manage budgets. The permissions it can cover are READ_SMS, RECEIVE_MMS, RECEIVE_SMS and RECEIVE_WAP_PUSH, and every use is subject to Google Play review and approval. Exceptions are also granted only when there is no other way to deliver the app's core function.

| Permission | Requested | Why |
|---|---|---|
| READ_SMS | Yes | One-time import of existing bank alerts to build history; catch-up after the phone was off |
| RECEIVE_SMS | Yes | Record new transaction alerts as they arrive |
| RECEIVE_MMS, RECEIVE_WAP_PUSH, SEND_SMS, WRITE_SMS | **No** | Not needed. Never add them |

## 2. Core functionality statement (for the declaration form)

> RupeeThread is a personal money-management app. Its core function is to build and maintain the user's record of spending, income, transfers, investments and loan payments automatically from the transaction alerts that Indian banks, card issuers, UPI apps and investment services send by SMS. Without SMS access the app cannot record transactions, which is the main purpose of the app. Users can still add entries by hand, but SMS reading is what the app exists to do.
>
> READ_SMS is used once when the user first allows it, to import existing financial alerts, and afterwards only to catch up on alerts received while the app was not running. RECEIVE_SMS is used to record new financial alerts as they arrive.
>
> All processing happens on the device. The app decides on the device whether a message is a financial alert. OTPs, personal messages, promotions and all other non-financial messages are discarded without being stored. From each financial alert the app keeps only the transaction fields (amount, date, last digits of the account, merchant and reference). The alert text is kept only if the user enables it. No SMS content or derived data leaves the device, is sold or is shared. [Edition-specific: the private edition has no internet permission. In the commercial edition, network access is used only by Google Play Billing for subscription status. The SMS-reading and database components have no network access.]

## 3. Why there is no alternative
- The **SMS Retriever / User Consent APIs** only deliver one message the app is expecting (OTP verification). They cannot read bank alerts that arrive unprompted.
- **Notification listener access** would give the app the content of every notification on the phone, which is more data and more invasive. Using it to obtain SMS data is prohibited ("You may not use alternative methods … to derive data attributed to … SMS").
- **Account Aggregator (RBI AA framework)** needs a licensed FIU relationship, a network connection and user consent per bank. It is a possible future companion feature, but it cannot replace on-device SMS reading in an offline app, and many banks and cards (credit cards, wallets) are not covered.
- **Statement import (CSV/Excel)** is being added. It works only after the fact and needs the user to download statements by hand, so it cannot replace automatic capture.

## 4. Prominent disclosure and consent (implemented in the app)
Shown in onboarding **before** Android's permission prompt, on its own screen, in normal app flow. It is also not only in the privacy policy. The exact text is `SMS_DISCLOSURE` in `SettingsImportOnboarding.kt`. It covers:
- what is accessed: SMS messages, both existing and new, including while the app is closed;
- what is kept: transaction fields, and the alert text only if the user opts in;
- what is discarded: OTPs, personal, promotional and non-financial messages;
- sharing: none, and nothing leaves the phone.

The affirmative action is **"Agree and allow SMS access"**, which opens the system prompt. The refusal path is **"Don't allow (manual entry only)"**. A privacy-policy link is on the same screen.

Video evidence of this screen is required (section 7).

## 5. Data safety form (draft answers)
| Question | Draft answer | Note |
|---|---|---|
| Does the app collect or share any required user data types? | **Collected: No** under Google's definition. "Collected" means transmitted off the device. Data processed only on the device is not "collected". | Must stay true in the commercial edition. Billing data is handled by Google Play, not by the app. Re-check if any diagnostics upload is ever added |
| Shared with third parties | No | |
| Data encrypted in transit | Not applicable (nothing transmitted) | |
| Users can request data deletion | Yes: in-app "Delete all data"; uninstall removes everything | |
| Messages → SMS or MMS | Processed on device only, not collected | Declare in the Permissions Declaration Form, not as collection |
| Financial info → purchase history | Processed on device only | |
| Independent security review (MASA) | Optional. Consider an ADA MASA Level 1/2 assessment before launch to earn the "Independent security review" badge | Cost item |

## 6. Financial features declaration (draft)
In Play Console → App content → Financial features, select only **"Budgeting / personal finance management"**. Do **not** select lending, loans, payments, banking, crypto or insurance features: RupeeThread does not lend, broker, move money or offer credit. The app contains no loan advertising, and this is a deliberate product rule that also helps keep the app clear of personal-loan policy requirements.

## 7. Demonstration video script (≤ 2 minutes, screen recording on a test phone)
1. 0:00 Fresh install from the internal testing track. Show the app icon and launch.
2. 0:10 Welcome screen. Read out "Everything stays on this phone".
3. 0:20 Disclosure screen. Scroll the full text slowly. Tap "Read the privacy policy", show it and close it.
4. 0:45 Tap "Agree and allow SMS access". Show the Android permission prompt and tap Allow.
5. 0:55 Show the first import progress and the resulting transaction list.
6. 1:10 Send a test bank alert to the phone from a second device, using a sample message. Show it appear in RupeeThread and the notification "New transaction recorded".
7. 1:25 Send a test OTP SMS. Show that nothing new appears in RupeeThread.
8. 1:35 Open the transaction and show the parsed fields. Show "Keep SMS text" in Settings and the "Erase stored SMS text" option.
9. 1:50 Show Settings → Delete all data, cancelled at the confirmation step.

Use synthetic messages only. Never record real bank alerts.

## 8. Reviewer testing instructions (paste into the form / App access)
> No account or login is needed. On first launch, complete the two onboarding screens, allow SMS and set the app lock (screen lock, or an app PIN if the test device has none). To see sample data instantly, use Settings → "Add demo data" (clearly labelled "Demo Bank" transactions, removable with "Remove demo data"). To see SMS capture, send these sample messages to the device from another phone:
> "Spent Rs.379 On HDFC Bank Card 5678 At BLINKIT On 2026-12-15:10:22:11"
> "Sent Rs.950.00 From HDFC Bank A/C *1234 To GOOGLE PLAY On 15/12/26 Ref 434512345678"
> An OTP such as "123456 is your OTP for txn of Rs.2,000.00. Do not share" is discarded and never shown.

Note: SMS from ordinary phone numbers are treated as untrusted (possible spoofing) and held for review rather than recorded, so a reviewer sending an alert from a personal phone will find it in the Review centre, not the transaction list.

## 9. Evidence that OTPs and unrelated messages are excluded
- Code: `MessageClassifier` classifies every message; only financial outcomes become records. The text of OTP, personal and promotional messages is never written to the database (at most a one-way fingerprint is kept so the same message is not processed twice).
- Tests that run on every build:
  - `ParserMetricsTest.noFalsePositives`: 18 negative fixtures (OTPs, promotions, spoofed credits, phishing, reminders, failed payments, personal) must never be recorded.
  - `SecurityDeviceTest.ingestionWorksWhileAppIsLocked_andOtpNeverStored` (device): the OTP text does not appear anywhere in the database.
  - `SecurityTest.spoofedSenderIsFlagged`.
- The precision/recall report is generated by every CI build (`core/build/reports/parser/parser-metrics.md`).

## 10. Remaining approval dependencies (all open)
| # | Dependency | Owner |
|---|---|---|
| 1 | Google Play developer account in the publishing entity's name (organisation account recommended for a finance app; D-U-N-S number needed) | Founder |
| 2 | Commercial build variant with its own application ID, Play Billing and a published privacy policy URL (the private edition has no internet and is not for Play) | Engineering, see the architecture document |
| 3 | Public privacy-policy web page (the in-app summary is not enough) and a support e-mail | Founder |
| 4 | Final app name after trademark clearance ("RupeeThread" is a working name) | Founder + IP counsel |
| 5 | Confirm the demo-data path and the Review-centre behaviour for phone-number senders are clear to reviewers | Engineering |
| 6 | Demonstration video recorded on the release candidate | Founder |
| 7 | Closed-testing requirement for new personal developer accounts (12 testers for 14 continuous days when last checked; confirm in Play Console) | Founder |
| 8 | Content rating questionnaire, target audience (18+), ads declaration ("No ads") | Founder |
| 9 | Permissions Declaration Form submission and Google's decision. **Approval is not guaranteed;** rejection usually comes with a reason and can be appealed or resubmitted | Google |
| 10 | Optional: MASA security assessment | Third-party lab |
