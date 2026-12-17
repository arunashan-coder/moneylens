# RupeeThread™ brand book

Version 1.0 · December 2026 · Applies to the Android app, website, store listing and all collateral.
RupeeThread™ is an unregistered trade mark in use. Do not use ® until registration is granted.

Editable sources: `brand/generate_brand.py` (every asset is generated from it), `brand/rupeethread/svg/*.svg`,
`brand/rupeethread/android/*.xml` (VectorDrawables), and the master logo exactly as supplied: `brand/rupeethread/source/rupeethread-logo-supplied.svg`.

---

## 1. Origins
RupeeThread began in 2026 as MoneyLens, a private Android app that turns the bank alerts already on a phone into a reliable personal ledger. The new name describes what the product actually does: it follows each rupee through its thread of events (debit, confirmation, refund, transfer, statement line) and ties them into one record.

## 2. Philosophy
Every financial transaction is a thread in a person's financial life: a salary credit, a grocery purchase, a fuel payment, an EMI, an insurance premium, an investment, a family transfer. RupeeThread connects these fragmented events into one meaningful, understandable story, and is honest about the threads it has not yet connected.

## 3. Mission and vision
- **Mission:** financial clarity through intelligent automation, accurate reconciliation and complete ownership of personal financial information.
- **Vision:** an intelligent personal financial ledger that can grow into a personal financial ERP.
- **Taglines:** primary "Every rupee has a story." · secondary "Your money. Your story. Your control."
- **Descriptor:** Your Personal Financial Intelligence App.
- **Pillars:** Automatic · Intelligent · Private · Accountable · Trustworthy.

## 4. Customer positioning
For Indian salaried professionals and families with several bank accounts and cards, who want to know where money really went, without uploading their finances to anyone. RupeeThread is **not** positioned as "just an expense tracker". Its differentiator is accountable numbers: transfers, card bills, investments and EMIs are separated from spending, duplicates are reconciled visibly, and statements can be checked against SMS. Claims must stay within what is tested (docs/v34/STATUS.md).

## 5. Logo construction
The mark was supplied by the founder. Two threads start at separate transaction points, cross once, and meet at a shared node: separate transactions joined into one story.
- Grid 120 × 120. Threads: `M27 83 C18 33 98 42 88 21` and `M29 97 C97 90 25 21 88 21`, stroke 8, round caps.
- Nodes: (27,83) r5, (29,97) r5, (88,21) r6, colour #5CF3CC.
- Thread gradient #7FFFE2 → #0D9488 (top-left to bottom-right).
- Tile: rounded square 112 × 112 at (4,4), radius 30, fill #122B38, 1 px edge #26515B.
- The mark is never redrawn by hand. Change `generate_brand.py`, then regenerate.

## 6. Logo variations
| Asset | File |
|---|---|
| Master tile (as supplied) | svg/master-logo-tile.svg |
| Icon-only mark, dark / light backgrounds | svg/mark-on-dark.svg, svg/mark-on-light.svg |
| Monochrome white / black | svg/mark-mono-white.svg, svg/mark-mono-black.svg |
| Wordmark, dark / light | svg/wordmark-on-dark.svg, svg/wordmark-on-light.svg |
| Horizontal lockup (transparent, dark/light/mono) | svg/logo-horizontal-*.svg |
| Horizontal lockup on a background | svg/logo-horizontal-dark-background.svg, …-light-background.svg |
| Stacked lockup | svg/logo-stacked-on-dark.svg, …-on-light.svg |
| App icon 512, Play icon 512 | svg/app-icon-512.svg, svg/play-store-icon-512.svg |
| Favicon (SVG + 16/32/48/192 PNG) | svg/favicon.svg, png/favicon-*.png |
| Social profile, social cover | svg/social-profile-400.svg, svg/social-cover-1500x500.svg |
| Play feature graphic | svg/play-feature-graphic-1024x500.svg |
| Presentation title slide | svg/presentation-title-1920x1080.svg |
| Android adaptive, monochrome (themed), round, splash, notification | android/ic_launcher_*.xml, ic_splash_mark.xml, ic_stat_rupeethread.xml |

PNG renders of every SVG are in `brand/rupeethread/png/` (transparent where the SVG is).

**Clear space:** keep space equal to the diameter of the large node (12 units at 120 grid; about 10 % of the mark's height) on every side.
**Minimum sizes:** mark 16 px (digital) / 6 mm (print); horizontal lockup 120 px wide / 30 mm. Below 24 px, use the mark without the tile.
**Wordmark pattern:** "Rupee" in the primary text colour, "Thread" in mint (#4CE5BA) on dark or deep green (#0A7D60 text, #0D9488 graphics) on light. One word, capital R and T, no space. The e–T pair is tightened by 0.045 em.

**Incorrect use:** do not recolour the threads outside the palette; do not separate the nodes from the threads; do not rotate, skew, outline or add shadows; do not place the dark-variant mark on light backgrounds (use mark-on-light); do not write "Rupee Thread", "Rupeethread" or "RUPEE THREAD"; do not combine with the old MoneyLens mark; do not use ®.

## 7. Colour palette
| Token | Hex | Use | Contrast on Midnight / Card |
|---|---|---|---|
| Midnight background | #0B1525 | App and brand background | — |
| Secondary background | #101C2E | Top of canvas, sections | — |
| Elevated card | #162235 | Cards | — |
| Raised card (derived) | #1C2B42 | Pressed and raised states | — |
| Logo tile | #122B38 / edge #26515B | App icon tile only | — |
| Primary mint | #4CE5BA | "Thread", primary actions | 11.5 / 10.1 |
| Deep emerald | #0D9488 | Gradient end, light-theme graphics | 4.9 / 4.3 (graphics and large text only) |
| Bright accent | #7FFFE2 | Logo gradient start, sparing highlights | — |
| Node | #5CF3CC | Logo nodes | — |
| Primary text | #F8FAFC | Text | 17.5 / 15.3 |
| Secondary text | #9EB8C9 | Supporting text | 8.8 / 7.7 |
| Lavender | #A89CFF | Investments, secondary accent | 7.7 / 6.7 |
| Expense | #FB7185 | Money out | 6.8 / 5.9 |
| Income | #34D399 | Money in | 9.5 / 8.3 |
| Warning | #FBBF24 | Needs attention | 11.0 / 9.6 |
| Transfer | #60A5FA | Own-account transfers | 7.2 / 6.3 |
| Border | #294052 | Decorative dividers only (never the only cue) | 1.7 / 1.5 |

Light theme keeps the darker, AA-tested tones in `Theme.kt` (for example brand text #0A7D60 = 5.1:1 on white), because emerald #0D9488 on white is 3.7:1.
**Permitted pairs:** mint/white text on Midnight, Card or tile; Midnight/ink text on white; emerald only for graphics or text ≥ 18 pt on white. Colour is never the only carrier of meaning: amounts carry a sign, and statuses carry words.

## 8. Typography
Plus Jakarta Sans (SIL Open Font License, `brand/PlusJakartaSans-OFL.txt`), bundled in the app.
| Role | Weight / size (sp) |
|---|---|
| Wordmark | ExtraBold 800, tracking −0.02 em |
| Financial amounts | Bold, tabular numerals (`tnum`), via NumberStyle |
| Page titles | ExtraBold, headlineLarge |
| Section headings | Bold, titleMedium |
| Transaction descriptions | Medium, bodyLarge |
| Supporting information | Regular, bodySmall, secondary text colour |
| Chart labels | Medium, labelSmall, tabular numerals |
| Buttons | Bold, labelLarge |
| Notifications | System font (Android renders notifications) |

The rupee sign (₹, U+20B9) is present in Plus Jakarta Sans. Amounts use Indian digit grouping (1,23,456).

## 9. Iconography
Material Symbols Rounded (Apache 2.0, `brand/MaterialSymbols-LICENSE.txt`), embedded as vectors in `MLIcons.kt`: filled for the selected navigation item, outlined otherwise. No other icon sets.

## 10. Illustrations
Drawn in code from the thread motif: a single faint curve with transaction points. No stock illustrations, no people, no coins or wallets.

## 11. Photography
Avoid photography in the product. In marketing, use real devices showing **synthetic** data only. Never show personal names, account numbers or real amounts.

## 12. Data visualisation
Charts start at zero, label units (₹, %), use the semantic colours above, and never rely on colour alone. "Provisional", "not verified" and "excluded until you decide" states are labelled in words. A chart must not imply completeness the data doesn't have.

## 13. Motion
Motion is purposeful and short.
- Launch (cold start only): system splash with the mark, then threads grow from their points and meet (≈620 ms), the wordmark and tagline fade in, and the screen fades out. About 1.1 s in total, skippable with a tap. Warm starts skip it.
- No animation reveals financial data before authentication; locking is never animated.
- Reduced-motion settings get static frames.

## 14. Voice and tone
Calm, precise, plain English. Say what the app knows and what it doesn't ("counted until you decide", "completeness not verified"). Never claim certainty, approval or accuracy that hasn't been measured. No hype, no fear, no jargon without a plain explanation.
Feature names: **Ask RupeeThread** (subtitle: "Your money has answers."), **Connect the Threads** (subtitle: "Review and organise related transactions."). A descriptive subtitle always accompanies a branded name.

## 15. Application UI components
Use only the shared design system (`Theme.kt`, `DesignSystem.kt`, `Components.kt`): MLCard, PrimaryButton, SecondaryButton, MLChip, StatusPill, AttentionBanner, BrandMark, Wordmark, BrandLockup. No screen-level colours or fonts.

## 16. Website
Same tokens, typography and logo as the app (draft in `website/`). Dark Midnight hero, one thread motif, and screenshots with synthetic data.

## 17. Social media
Profile image: social-profile-400. Cover: social-cover-1500x500. Posts use Midnight backgrounds, one message per image, and the tagline as a sign-off.

## 18. Marketing collateral
Title slides use presentation-title-1920x1080. Pitch narrative line: "Every rupee has a story. RupeeThread connects the dots." Pricing and capability statements must match the current commercial documents and test evidence.

## 19. Accessibility
WCAG 2.2 AA for text (≥ 4.5:1; ≥ 3:1 for large text and graphics). Touch targets ≥ 48 dp. Content descriptions on the mark ("RupeeThread") and all icon buttons. Supports font scaling and reduced motion.

## 20. Usage restrictions
Use ™ until registration; never ®. Do not alter the mark, combine it with third-party logos, or use it to imply bank, government, RBI, NPCI or Google endorsement. Do not say "approved on Google Play" until it is. Do not use the brand on content that shows real customers' financial data.

## Product naming architecture (proposed, not all built)
RupeeThread (core app) · RupeeThread Pro (premium subscription) · RupeeThread Ask (assistant) · RupeeThread Insights (analytics) · RupeeThread Vault (encrypted records and backups) · RupeeThread Family · RupeeThread Professional · RupeeThread Wellness (future) · RupeeThread Parser Lab and RupeeThread Operations (internal). Only names of shipped, tested features appear to customers.
