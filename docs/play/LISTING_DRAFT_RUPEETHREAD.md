# Google Play listing draft: RupeeThread (commercial edition, not yet submitted)

Status: **draft**. Not submitted and not approved. The private edition (com.moneylens.app) is not distributed through Play.
Before submission, the commercial edition needs its own applicationId decision, Play Billing (not implemented) and an approved SMS permissions declaration (docs/play/SMS_PERMISSION_PACK.md).

## Title (30 characters max)
- Preferred: **RupeeThread: Money Manager** (26)
- Alternative: RupeeThread: Expense Tracker (28)

## Short description (80 max)
Track expenses, understand your money and manage finances privately. (68)

## Full description (4,000 max)
Every rupee has a story. RupeeThread turns the transaction alerts your bank already sends into a clear, private record of your money: what you spent, what you earned, and what simply moved between your own accounts.

**Your personal financial story, automatically organised**
• Reads bank, card and payment-app transaction alerts on your phone and records them as transactions.
• Separates real spending from own-account transfers, credit card bill payments, investments, insurance and loan EMIs, so the same money isn't counted twice.
• Links confirmations from fund houses, insurers and lenders to the bank debit they confirm.
• Flags possible duplicates instead of guessing, and shows how much any undecided item affects your totals.

**Connect the Threads**
Group related transactions and settle them in a few decisions: one choice for a merchant, with suggestions that explain their reasoning. Every bulk change can be undone.

**Ask RupeeThread**
"How much did I spend on fuel this year?" Ask set kinds of question in plain English. Answers are calculated on your phone from your own records.

**Check against your bank statement**
Import a CSV or Excel statement to confirm transactions, find ones without an SMS, and see whether the statement adds up. The file is read on your phone and isn't uploaded.

**Your finances stay yours**
• Processed and stored on your device in an encrypted database, behind an app lock (fingerprint, face or PIN).
• Encrypted backups that only your passphrase can open.
• No advertising. No loan offers. No selling of data.
• OTPs and personal messages are skipped and never stored.

RupeeThread is not a bank and does not move money. It does not provide financial, tax or investment advice.

## Feature highlights (for graphics)
1. Every rupee has a story: automatic from your bank alerts.
2. Not all money moved is money spent.
3. Connect the Threads: fewer decisions, every change reversible.
4. Ask RupeeThread: your money has answers.
5. Check against your statement.
6. Private by design: on your phone, behind your lock.

## Screenshot plan (6–8, synthetic data only)
| # | Screen | Caption |
|---|---|---|
| 1 | Home dashboard (dark) | Every rupee has a story |
| 2 | Transactions with type pills | Spending, transfers and EMIs, kept apart |
| 3 | Connect the Threads | Review related transactions in a few taps |
| 4 | Ask RupeeThread answer | Your money has answers |
| 5 | Insights, monthly chapter | See what changed this month |
| 6 | Statement check result | Check it against your bank statement |
| 7 | Data Health | Know how complete your records are |
| 8 | Security Centre (light) | Encrypted, locked, on your phone |

Source: CI preview tour (`UiPreviewTour`, demo data from `DemoData.kt`, all invented). Rule: no real names, account numbers, amounts or family details in any marketing asset.

## Search keyword strategy
Primary: expense tracker, money manager, SMS expense tracker, budget tracker India.
Secondary: bank SMS tracker, UPI expense tracker, credit card bill tracker, spending tracker, personal finance India.
Brand: RupeeThread, Rupee Thread.
Use these naturally in the description; Play ignores the keyword-stuffing and penalises it.

## Privacy positioning (must stay true)
"Processed and stored on your device." This is accurate for the offline edition. The commercial edition's Data Safety form must reflect exactly what it sends: subscription verification through Play only, no financial data.

## Subscription description drafts (Pro, not implemented)
- RupeeThread Pro, yearly: advanced insights, statement reconciliation history and premium exports. Security, your existing records and basic encrypted backup are always free.
- Pricing under consideration (from the commercial brief, not final): founding members ₹399 for the first year; Pro introductory ₹599/year; monthly ₹79; standard ₹799–999/year.
Do not publish prices or features in the listing until they are implemented and tested.

## Release notes (first commercial release, draft)
Welcome to RupeeThread. Automatic transaction capture from bank alerts, real spending separated from transfers and bills, grouped review, Ask RupeeThread, statement checks and encrypted backups, all on your phone.

## Assets
- App icon 512 × 512: brand/rupeethread/png/play-store-icon-512.png (full-bleed; Play applies the mask)
- Feature graphic 1024 × 500: brand/rupeethread/png/play-feature-graphic-1024x500.png
- Screenshots: to be captured from the commercial build with demo data (see the plan above)
- Demonstration video: not produced yet
