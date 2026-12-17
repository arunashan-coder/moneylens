# MoneyLens redesign: "Midnight Lens" design system and rationale

Date: 17 December 2026. Design source of truth: `ui/theme/Theme.kt`, `ui/theme/MLIcons.kt`, `ui/components/DesignSystem.kt`, `brand/`.

## 1. What was wrong with the old UI
| Area | Weakness | Fix |
|---|---|---|
| First impression | No brand, no launch moment; plain system font | Brand identity, splash, animated logo intro, Plus Jakarta Sans |
| Hierarchy | Every section looked the same; headers were small grey capitals | Bold section titles, a hero card, a bento grid, one accent colour |
| Home | Dense stack of equal tiles; the review item was easy to miss | Hero summary, quick actions, amber review banner, donut + health score, "Beyond spending" grid |
| Lists | Letter avatars, cramped meta line | Category icon avatars, type pills, date groups with day totals |
| Filters | Two rows of chips, always visible | Period pill + bottom sheet; filters and sort in one sheet |
| Ask | A text box and a list of chips | Hero, prompt field, suggestion cards, answer cards with breakdown bars and donut, recent questions |
| Motion | None | Press feedback + haptics, chart reveal, sliding nav pill, screen transitions, skeletons |
| Large screens | Stretched phone layout | Navigation rail, two-column Home and Insights, two-pane Transactions, two-column Accounts |

## 2. Brand identity
- **Mark, "Lens Spark":** an open lens ring (focus, clarity), three rising bars (insight), and a four-point spark (intelligence).
  - Chosen over two alternatives, "Rupee lens" (too literal; reads as a search icon) and "Aperture M" (weak money cue). See `brand/moneylens-identity.png`.
- **Wordmark:** "Money" in Cloud plus "Lens" in Mint, Plus Jakarta Sans ExtraBold.
- **Tagline:** "Your money, clearly".
- **Deliverables:**

| Deliverable | File |
|---|---|
| Logo concepts and logo system sheet | `brand/moneylens-identity.svg/png` |
| Full logo on dark | `logo-dark` |
| Full logo on light | `logo-light` |
| Icon-only mark | `mark` |
| Monochrome mark | `mark-mono` |
| Launcher icon | `launcher-icon` |
| Adaptive launcher layers | `ic_launcher_background`, `ic_launcher_foreground` |
| Android 13 themed icon | `ic_launcher_monochrome` |
| Splash icon | `ic_splash_mark` |

- Every asset is generated from one geometry source (`brand/generate_brand.py`). The in-app `BrandMark` composable uses the same coordinates, so the logo cannot drift between places.
- All assets are original. Trademark clearance of the *name* is still needed before public launch.

## 3. Colour
- **Dark (primary):**
  - Midnight `#0A1120` canvas, Surface `#131D30` cards, hairline Stroke `#243250`.
  - Mint `#4BE8BC` is the single brand accent. Lavender `#A99BFF` is reserved for the assistant/intelligence.
- **Semantic colours, identical everywhere** (pills, avatars, charts, arrows):

| Meaning | Colour |
|---|---|
| Income | green |
| Spending | coral |
| Transfers | blue |
| Investments | lavender |
| EMIs / debt | amber |
| Warning / review | gold |

- **Category colours** come from the category group, so "Transport" is the same orange in the donut, the bars and the avatar.
- **Light theme:** off-white canvas, white cards, the same semantics in darker tones.
- **Measured contrast (WCAG):**

| Pair | Ratio |
|---|---|
| Body text, dark theme | 16.8:1 |
| Muted text on dark card | 5.9:1 |
| Mint on dark card | 10.9:1 |
| Coral on dark card | 6.7:1 |
| Light-theme accents on white | ≥ 5.1:1 (darkened for this) |
| Button text on mint | 10.3:1 |

- **Colour is never the only signal:** amounts carry +/−, changes carry ▲/▼ and words, and pills carry text.

## 4. Typography
Plus Jakarta Sans (SIL OFL, bundled as five static weights). Display 32–44 ExtraBold with negative tracking for money. Headline 20–28 Bold. Title 14–18 SemiBold/Bold. Body 12–16 Medium. All amounts use tabular figures (`tnum`) so columns align. Sizes are in sp and follow the user's font scale.

## 5. Space, shape, elevation
- **Spacing:** 4-point scale. Screen margin 18dp.
- **Radii:**

| Element | Radius |
|---|---|
| Chips | full pill |
| Small tiles | 12dp |
| Quick actions | 18dp |
| Cards | 24dp |
| Hero | 30dp |

- **Elevation:** expressed with surface tone plus a 1dp hairline border rather than shadows, which stay crisp on OLED.
- **Gradients:** only the hero (mint to navy), the assistant answer (a lavender wash) and backgrounds (a soft canvas glow). No glassmorphism: it hurts legibility of numbers.

## 6. Components (all in `DesignSystem.kt` / `Components.kt`)
- **Buttons:** `PrimaryButton` (mint gradient pill), `SecondaryButton`, `CircleIconButton` (with status dot).
- **Chips and selectors:** `MLChip`, `SegmentedControl` (sliding highlight), `PeriodPill` (opens a grouped period sheet), `FlowChips`.
- **Inputs:** `MLSearchField` (search and the Ask prompt; accent border variant).
- **Cards:**
  - `MLCard` (base surface)
  - `HeroCard`
  - `MetricCell`
  - `QuickAction`
  - `AttentionBanner` (review, backup)
  - `StatTile`
  - `StatusPill`
  - `CategoryAvatar` (60+ category icons)
- **Charts:**
  - `Donut` (sweep reveal, tap to drill down)
  - `PairBars` (grow-in, dashed grid, sparse labels)
  - `HealthGauge`
  - `AnimatedBar`
- **States:** `EmptyState` (abstract lens motif), `SkeletonRows` with `shimmer`.
- **Brand:** `BrandMark`, `Wordmark`, `BrandLockup`.
- **Navigation:** `MLBottomBar` (sliding mint pill, filled icon when selected), `MLNavRail` (large screens).
- **Iconography:** Material Symbols Rounded (Apache 2.0), embedded as path data (`MLIcons`), avoiding the multi-megabyte extended icon library. 24dp, one rounded style; filled variants only for the selected tab.

## 7. Motion
| Interaction | Motion |
|---|---|
| Cold start | System splash (brand mark), then the intro: ring draws, bars rise, spark lands, wordmark fades up (about 1.2 s, once per process; the unlock prompt waits for it) |
| Gates | Onboarding, setup and app crossfade. **Locking is never animated**: financial UI leaves the screen at once |
| Navigation | Tab and screen fade + 1/28 slide; bottom-nav pill colour transitions |
| Press | Scale to 0.97 with spring + light haptic on cards, chips and buttons |
| Data | Donut sweeps in, bars grow, gauge fills, cards fade up on first show |
| Loading | Shimmer skeletons; pull-to-refresh on Home |
| Reduced motion | If Android animations are off, every animation is skipped |

## 8. Screens
- **Home:**
  - brand bar with security status
  - greeting
  - period pill
  - hero: actual spending, trend vs comparable period, income, net cash flow, savings rate
  - quick actions
  - review and backup banners
  - "Where your money went" donut
  - financial health gauge
  - "Beyond spending" grid
  - Worth a look
  - recent transactions
  - offline/sync footer
- **Transactions:**
  - header with live count and net
  - search
  - period pill and type chips
  - filter-and-sort sheet
  - sticky date headers with day in/out totals
  - skeleton and empty states
  - Add button
  - two-pane detail on large screens
- **Accounts:** grouped by type; institution badge; type pill; last reported balance with its date and "not verified" note; this month's in/out bars.
- **Insights:**
  - period pill
  - spending and income comparison cards
  - savings card
  - income-vs-spending chart (period-aware buckets)
  - What changed
  - category groups with share
  - top merchants
  - largest categories
  - cash-flow statement
- **Ask:** hero with drawn illustration; accent prompt with send; suggestion cards; more-questions chips; answer cards with headline total, "you spent the most on…", category bars and donut (from *all* matching rows), interpretation, expandable evidence; recent questions.
- **Lock:** brand mark, encrypted-data reassurance, Unlock (fingerprint), Use app PIN.
- **Onboarding (8 steps with progress):**
  1. welcome and value
  2. privacy
  3. SMS disclosure (Play-policy wording kept)
  4. notifications
  5. names
  6. history import
  7. Vivo battery
  8. all-set checklist

  Security setup then follows. After the first unlock, a one-time quick tour of the five tabs (replayable from Settings).
- **Settings → Appearance:** theme (Dark default / Light / Match phone), density (Comfortable / Compact), landing tab.

## 9. Financial health score (new)
Indicative 0–100 from four explained parts: savings rate (45), spending trend (20), EMI load (20) and data confidence (15). The rules are in `core/FinancialHealth.kt` and unit-tested. Tapping the card shows each part's points and reason. There is no score when there is no income in the period. It is not a credit score. The concept mockup showed an arbitrary "82"; the app only shows a number it can explain.

## 10. Honest differences from the concept mockups
| Mockup element | What the app does instead, and why |
|---|---|
| "AI FINANCE ASSISTANT" | "ON-DEVICE ASSISTANT": answers come from a deterministic query engine, not a language model |
| Notification bell | Security shield with status dot: there is no notification inbox to open |
| "Import statement", "Create rule" | "Import history", "Review items": statement import and a rules editor are not built yet (V11 phase 2) |
| Mockup figures (e.g. "52% of ₹1,83,116" for ₹2,32,538) | All figures are computed and internally consistent |
| Share button on answers | Omitted: the app keeps data on the device; sharing would be a deliberate future option |

## 11. Not yet done (backlog)
Swipe actions on rows, saved views, bulk actions, customisable/reorderable Home widgets, currency display style, success-check animation after backups, and an illustrated empty state set beyond the lens motif. Real-device check on the Fold5 (inner screen, hinge, predictive back, haptics strength) is still pending.
