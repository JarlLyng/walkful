# Changelog

All notable changes to Walkful are documented here. Format based on
[Keep a Changelog](https://keepachangelog.com/); this project uses semantic-ish versioning.

## [Unreleased]

### Changed
- **The privacy line in Settings says nothing identifies you,** rather than that the reports carry no ID. Sentry gives each launch random IDs that point to no phone and no person, so "no ID" said more than the app does. The site, the store text and `docs/SENTRY.md` say the same (#231).

## [1.1.5] — unreleased — anonymous crash reports, and purchases that finish

### Added
- **Anonymous crash reports, with Sentry.** When the app crashes or hangs, a report goes to Sentry so the bug can be found and fixed, along with Apple's daily performance diagnostics and two counts: which main screen was opened, and that move reminders were turned on. Every install reports as the same anonymous user, with no installation ID, device ID or IP address, and nothing from Apple Health goes into any of it. Screenshots, session replay and automatic breadcrumbs are off. What is sent and how it was checked is in `docs/SENTRY.md` (#222).
- **A privacy manifest** (`PrivacyInfo.xcprivacy`) declaring exactly that: crash data, performance data, other diagnostic data and product interaction, none linked to you, none used for tracking.

### Fixed
- **Purchases that arrive later are now finished.** An Ask to Buy a parent approves, a purchase or restore on another device in the family, and a refund all reach the app after the fact. Pro already unlocked for them, but the app never told the App Store it was done, so the same transaction came back at every launch. It is now finished as soon as Pro reflects it.

### Changed
- **The privacy wording everywhere now says what is true:** your health data never leaves your device, and the app sends anonymous crash reports and two usage counts. That covers Settings, onboarding, the paywall, the Health permission text, the privacy policy, the site and the store copy. The App Store privacy label moves from Data Not Collected to Data Not Linked to You with the release.

## [1.1.4] — 2026-10-12 — the week shows up, and a way to write

### Fixed
- **This week, the week average and the streak now load when you open the app.** After the app had been closed, Today could show your day correctly but "No steps yet this week", a week average of 0 and no streak card, and the "This week" widget emptied too, until you switched tabs. The app now loads them as soon as it has Health access, and again whenever you come back to it, so a new day or week isn't shown with yesterday's numbers (#194).
- **Decimals follow your language.** Distance and walking speed read 5,8 in Danish instead of 5.8 (#195).

### Added
- **Send feedback, in Settings.** It opens an email to support@iamjarl.com with the app and iOS version filled in, so there is a private way to say what's wrong next to the review link. Nothing is sent until you send it (#182).
- **The app version at the bottom of Settings**, where the support page has always said it is.

## [1.1.3] — 2026-09-26 — the coach reaches your pocket

### Fixed
- **The interval coach now guides you with your phone locked in a pocket.** It kept the right time, but it only buzzed while the screen was on, so with the phone in a pocket, which is how most people walk, it never told you when to switch between easy and brisk. Every change of pace is now a notification that vibrates and sounds with the phone locked. Pausing, resuming or ending the walk keeps them in step, and nothing fires after you end it. With the app open on screen, the phone taps you exactly as before (#174).
- **Your first interval walk asks for notification permission** if you never turned on gentle reminders, since that is when a cue is wanted. If notifications are off, the coach says so rather than staying quiet.

## [1.1.2] — 2026-09-18 — wording

### Changed
- **Small wording changes throughout the app.** Twenty-one lines read a little more plainly: the Today meaning line, the interval coach, the paywall, onboarding, Settings and the sedentary nudge. Nothing behaves differently, and the Danish text is unchanged (#159).

## [1.1.1] — 2026-08-29 — the buy button answers

### Fixed
- **The Pro button could do nothing at all.** If the App Store product failed to load, and being offline at launch was enough, the paywall still showed a normal buy button. Tapping it did nothing: no error, no retry, no explanation. Reconnecting did not help either, because the product was only ever fetched once per launch. The paywall now fetches it again when you open it, a tap that cannot start a purchase says why, and the screen offers a retry (#134).

### Changed
- **Design tokens updated** from iamjarl-design 1.1.0 to 1.6.0. Additive, so nothing in the app changes visually (#131).

## [1.1.0] — 2026-08-07 — the app speaks Danish

### Added
- **The app speaks Danish.** The whole interface is translated, not just the App Store listing: Today, Insights, the interval coach, Settings, onboarding, notifications and the widgets. Numbers, dates and weekday names follow your language too, so a Danish phone reads 8.682 and "onsdag" (#40).

## [1.0.5] — 2026-07-28 — share your progress

### Added
- **Share your progress as an image.** The streak card on Today has a share button that renders a picture of your day — steps, this week, your streak — on your device and hands it to the share sheet. Pro cards also include the year grid. Free for everyone, never offered unprompted (#117).
- **Widgets are findable now.** Settings has a short "Add a widget" note explaining where to find them on the Home Screen. They shipped in 1.0 but the app never mentioned them (#116).

### Changed
- **The Pro screen now shows Insights instead of describing it.** Tapping Insights without Pro used to give you a short text card. It now renders the real year trend and consistency heatmap from example data behind a light blur, so you can see what you'd be unlocking, with a note that the history comes from Apple Health and fills in from day one (#119).

## [1.0.4] — 2026-07-19 — honest reminders

### Fixed
- **No more clock-based "Time to move" reminders.** Three fixed-time daily reminders (11/15/19) fired blindly regardless of activity — you could get "Time to move" after a 13,000-step day. They're removed; every nudge now comes from the sedentary monitor, which only fires when you've genuinely been still. Updating also clears the old scheduled reminders (#113).
- **Year chart no longer skips empty months.** A month with no step data used to vanish from the Insights year trend, shifting the remaining bars out of alignment; it now shows as 0 in its right place (#89).
- **Settings can no longer be duplicated** by a rare race on first launch (#89).

## [1.0.3] — 2026-07-13 — robustness pass & Danish App Store listing

### Added
- **Danish App Store listing** — localized name ("Walkful: Skridttæller"), subtitle, keywords, description and release notes on the Danish storefront. The app UI itself is still English (#40 tracks in-app localization).

### Fixed
- **Widget no longer shows yesterday's step count as "today".** If the app hadn't run since midnight, the Home/Lock Screen widget kept displaying the previous day's total. The widget now treats a snapshot from an earlier day as "no data yet" (shows 0) and resets at midnight on its own (#85).
- **No false "time to move" nudge when Health access is unavailable.** A failed step read was being treated as a genuine zero-step window, which could fire a sedentary reminder even when Walkful simply couldn't read your activity. A read error now skips the nudge; a real quiet hour still triggers it (#86).
- **Clear feedback when a purchase can't complete.** Failed, unverified, or pending (Ask to Buy) purchases now show a short explanation on the paywall instead of silently doing nothing. Cancelling stays silent (#87).
- **Gentle hint when no steps show up.** If Walkful sees no activity at all — usually because Health read access was declined during onboarding (iOS hides read denials, so the app can't detect it directly) — Today now shows a calm card explaining how to enable it in Settings (#88).

## [1.0.2] — 2026-07-10 — refinements, fixes & open source

### Fixed
- **Interval coach keeps correct time with the phone locked.** The countdown is now anchored to the wall clock instead of per-tick counting, so a session in your pocket stays honest — elapsed phases are caught up the moment the screen comes back, without a burst of stale haptics (build 10, #83).
- **Insights no longer sticks on the loading skeleton after unlocking Pro on that tab** (build 10, #84).
- **Adaptive goal no longer overrides your manual goal.** With Adaptive goal on, opening Today re-ran the adjustment on every visit, so a goal you'd just set (e.g. 7,500) jumped up (to 8,000) and could keep climbing. It now adjusts at most once per day and never overrides a goal you changed yourself the same day (build 10).

### Added
- **App Store review prompt** — a single, well-timed request shown at a genuine high point (you just hit your goal *and* you're on a 3+ day streak), asked at most once ever and throttled by the system. No nagging, in keeping with the calm ethos.
- **Rate & Share in Settings** — a "Rate Walkful" link (opens the App Store review sheet) and a "Share Walkful" share button, for the people who want to spread the word.
- **Insights loading skeleton** — a calm placeholder while your insights load, instead of an empty flash. Loads fast: the screen appears as soon as your history is ready, and the heavier metrics (mobility, lifetime distance, etc.) fill in after (build 10).

### Changed
- **Open-sourced under AGPL-3.0.** Relicensed from proprietary ahead of making the repo public. Strategy/marketing docs (target audience, ASO, launch kit, competitor research) moved to a private hub; added a `CLAUDE.md`.
- **More compact Consistency heatmap** — the year grid is tighter and less dominant (build 10).
- **Refreshed app icon** (build 10).

## [1.0.0] — 2026-06-24 — 🎉 Released on the App Store (build 8)

First public release — [App Store ID 6781303837](https://apps.apple.com/app/id6781303837).

### Fixed
- **HealthKit permission flow (App Review 5.1.1).** The pre-permission message no longer uses a "Connect" button (now neutral "Continue") and no longer offers a "Not now" escape — the user always proceeds to the system permission request after the explanation. Affects onboarding and the Today connect card. Build 8.

### Added
- **Units & adaptive goal** — Settings now has a kilometres/miles toggle (distance shows in your unit across Today and Insights), and an opt-in adaptive daily goal that nudges your target up in small steps as your recent average grows — only ever upward (#43).
- **Delightful moments** — the progress ring eases up to its value, a "Goal reached today" pill springs in when you hit your goal, and a gentle success haptic fires once a day on goal completion. All respect Reduce Motion (#10).
- **"This week" widget** — a medium Home Screen widget with a 7-day bar chart (total + average per day, bars that hit your goal in full colour) and a rectangular Lock Screen variant. Reads the on-device App Group snapshot (#44).
- **Data export (CSV) — Pro** — Settings → Your data → "Export steps (CSV)" writes your day-by-day step history to a CSV and shares it via the system share sheet. Generated entirely on-device — your data, your export (#41).
- **Longevity zone card** — Insights maps your 7-day average onto the step/mortality dose-response curve (Lancet, 2022) with a position marker. Carefully hedged ("associations from observational research — not medical advice"), and honest that the curve flattens past ~7,500–10,000 steps (#42).

## [0.2.0] — 2026-06-20 — Pro v2, widgets, coach, nudges, Aurora & accessibility (build 7)

### Fixed
- **Apple Health re-prompt on every launch.** `authState` is in-memory and read authorization can't be queried back, so a cold launch always showed the "Connect Apple Health" card again instead of the dashboard. The app now re-establishes authorization on launch (idempotent — no system prompt if access is already granted), so the dashboard and data appear immediately. Build 7.
- **White screen on launch when upgrading from v0.1.** `AppSettings`' new properties lacked inline default values, so SwiftData's lightweight migration couldn't open an existing store. Added inline defaults to every property (a default in `init()` is not enough for migration). Build 3.

### Added
- **Insight → action** — Insights opens with a contextual card that turns a pattern into a next step: turn on reminders for your weakest weekday, keep an active streak alive, or plan around your best time of day (#6).
- **Accessibility** — full Dynamic Type (scalable text styles), VoiceOver support (decorative charts hidden, labelled ring, meaningful text equivalents), Reduced Motion, and verified contrast in light + dark (#9).
- **Pro: Records & monthly recap** — Insights now has a records gallery (best day, best week, best month, longest streak, most floors) and a calm monthly recap (this month's steps + change vs last month) (#23).
- **Pro: Mobility & fitness** — Insights now shows walking speed, walking steadiness, cardio fitness (VO₂max) and resting heart rate. Apple Watch-derived metrics hide gracefully when absent (#22).
- **Pro: Trends & history** — Insights now has week/month/year step trends with an average line, and a full-year consistency heatmap (replacing the 30-day grid). History extended to ~1 year (#21).
- **Walkful Pro** — a one-time (non-consumable) StoreKit 2 unlock for Insights and the interval-walking coach. Calm paywall, restore purchases, on-device entitlement check (no subscription, no server). Today stays free; the gated parts (Insights, interval coach) show a paywall. Includes a local `Walkful.storekit` config for testing (#5).
- **Home Screen & Lock Screen widgets** (WidgetKit) — a step-progress widget in `systemSmall` plus Lock Screen accessory families (circular, inline, rectangular). The app publishes today's snapshot to a shared App Group; the widget reads it. On-device (#3).
- **Smarter, sedentary-aware nudges** — a background check (BackgroundTasks + HealthKit) fires a gentle reminder only when you've actually been still, within a user-set active-hours window, rate-limited to ~once per 2h. Quiet-hours pickers added to Settings (#2).
- **Interval-walking coach** — a guided session alternating easy/brisk phases with haptic cues and a configurable number of rounds, launched from Today. On-device, grounded in Bente Klarlund Pedersen's advice (#1).
- Today **dashboard**: progress ring with an evidence-based "meaning" line, stat chips (distance, active minutes, floors, week average), this-week bars, and a streak card.
- **Insights** tab: consistency heatmap, best time of day, resting heart rate, brisk-minute 4-week trend, lifetime distance milestone.
- Marketing **website** (`website/`) with SEO + GEO (structured data, FAQ schema) and a privacy policy page.
- Developer docs: `README.md`, `ARCHITECTURE.md`, `CONTRIBUTING.md`, this changelog.

### Changed
- **Onboarding polish** — Aurora backdrop, a gradient progress indicator, a per-step icon, and a smooth fade between steps (#7).
- **Aurora visual refresh** — a premium layer over the IAMJARL tokens: gradient progress ring with a soft glow, frosted glass cards, gradient-filled trend/week bars, rounded numerals, and a subtle aurora backdrop on Today/Insights. Light = purple→pink, dark = lime→teal→blue (#30).
- Tabs are now **Today / Insights / Settings** (the standalone Week tab was folded into Today + Insights).
- Design tokens now come from the real `IAMJARLDesignTokens` SPM package (was a local copy).

## [0.1.0] — 2026-06-17 — first TestFlight build

### Added
- App skeleton with the IAMJARL theme (light/dark), tab navigation.
- HealthKit integration (read-only): today's steps/distance/floors, weekly history, live updates.
- Onboarding (welcome → connect Apple Health → goal → nudges) with goal persisted in SwiftData.
- Personal records: best week, current/longest streak ("compete with yourself").
- Local movement nudges (UserNotifications).
- Layered app icon (light/dark/tinted); MetricKit diagnostics; privacy "Data Not Collected".

[1.1.0]: https://github.com/JarlLyng/walkful/compare/v1.0.5...v1.1.0
[1.0.5]: https://github.com/JarlLyng/walkful/compare/v1.0.4...v1.0.5
[1.0.4]: https://github.com/JarlLyng/walkful/compare/v1.0.3...v1.0.4
[1.0.3]: https://github.com/JarlLyng/walkful/compare/v1.0.2...v1.0.3
[1.0.2]: https://github.com/JarlLyng/walkful/compare/v1.0.0...v1.0.2
[1.0.0]: https://github.com/JarlLyng/walkful/compare/v0.2.0...v1.0.0
[0.2.0]: https://github.com/JarlLyng/walkful/compare/v0.1.0...v0.2.0
[0.1.0]: https://github.com/JarlLyng/walkful/releases/tag/v0.1.0
