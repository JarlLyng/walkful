# Architecture

This is the iPhone app. The Android app in `android/` is a separate one, described in [AGENTS.md](AGENTS.md) and [docs/android.md](docs/android.md).

Walkful is a small, single-target SwiftUI app with **no backend**. Privacy is an architectural property: there are no accounts and no database beyond on-device storage, and health data never leaves the device. The one thing that talks to the network is the anonymous crash and diagnostics reporting in `Core/Diagnostics/Telemetry.swift` (Sentry), which never carries an ID or anything from HealthKit ([docs/SENTRY.md](docs/SENTRY.md)).

## Principles

1. **On-device only** — health data is read from HealthKit and used in memory / on-device; nothing is transmitted.
2. **Tokens, not hardcoded values** — all colors/spacing/radius/typography come from `Tokens` (backed by the IAMJARL design system). Views never hardcode a hex or a pixel value, and everything supports light + dark.
3. **Meaning over vanity metrics** — features must help the user move more, not maximize screen time.
4. **Localizable UI strings** — English is the source language, Danish ships alongside it (see Localization). Code comments may be Danish.

## App flow

```
WalkfulApp (@main)
  └─ .modelContainer(for: AppSettings.self)        // SwiftData
     └─ RootContainer                               // ensures one AppSettings row
        ├─ OnboardingView   (if !hasOnboarded)      // welcome → connect → goal → nudges
        └─ RootView         (if hasOnboarded)        // TabView: Today / Insights / Settings
```

- `WalkfulApp.init()` starts `Telemetry` (anonymous Sentry, only when the build has a DSN) and registers the `SedentaryMonitor` background task.
- `RootContainer` owns the single `HealthKitService` and `Store` instances and injects them into the tabs (and `HealthKitService` into onboarding), so authorization and Pro entitlement are shared app-wide. It calls `store.load()` on appear.

## Modules

| Path | Responsibility |
|------|----------------|
| `Core/Health/HealthKitService.swift` | `@MainActor @Observable` service. Read-only HealthKit access (steps, distance, flights, active minutes, resting HR, walking speed/steadiness, VO₂max). Today's totals, ~1 year of daily history, monthly totals, trends, records (best day/week/month, streaks, most floors), best time of day, lifetime distance. Live updates via `HKObserverQuery`. |
| `Core/Persistence/AppSettings.swift` | SwiftData `@Model` singleton: `dailyGoal`, `nudgesEnabled`, `hasOnboarded`, `nudgeStartHour`/`nudgeEndHour` (active-hours window), `useImperial` (km/mi), `adaptiveGoal` + `lastGoalAdjustmentDay` (at most one auto-adjust per day, never overriding a same-day manual change), `lastGoalCelebrationDay` (goal haptic once/day), `hasRequestedReview` (review prompt once ever). **New properties need a default on the property itself** (see Settings and updates). |
| `Core/Notifications/NudgeScheduler.swift` | Local `UserNotifications`. Notification permission + keeps `SedentaryMonitor`'s mirrored settings in sync; clears pre-1.0.4 clock-based reminders. All nudges come from the sedentary monitor — nothing fires on a fixed clock (#113). |
| `Core/Notifications/SedentaryMonitor.swift` | `BackgroundTasks` (`BGAppRefreshTask`) + HealthKit. The only source of nudges: fires only when actually sedentary, in-window, rate-limited (~2h). A failed read is not a still hour. |
| `Core/Store/Store.swift` | StoreKit 2 (`@MainActor @Observable`). One-time "Walkful Pro" unlock; `isPro` from `Transaction.currentEntitlements`; `purchase()`/`restore()` + updates listener; `purchaseError` surfaces failed/unverified/pending purchases to the paywall. |
| `Core/CSVExport.swift` | Builds the step-history CSV for the Pro export in Settings (share sheet). |
| `Core/Haptics.swift` | Small haptics helpers (goal celebration, coach phase changes). |
| `Shared/SharedStore.swift` | Writes today's snapshot (steps + goal) to the App Group (`group.com.iamjarl.walkful`) for the widget. Compiled into both the app and the widget. |
| `Core/Diagnostics/Telemetry.swift` | Anonymous Sentry: crashes, hangs, crash-free sessions, MetricKit diagnostics, and two counts (`screen.opened` from a fixed list, `reminders.turned_on`). One shared user, device IDs dropped, binary paths cut to file names, automatic breadcrumbs off, nothing from HealthKit. Off without a DSN, under XCTest and in screenshot mode. |
| `Core/Theme/WalkfulTheme.swift` | `Tokens` facade over `IAMJARLDesignTokens`; light/dark-adaptive `Color`s, the **Aurora** layer (`Tokens.Gradient.ring/bars/heroBackdrop`), and scalable `Tokens.TextStyle.*` (Dynamic Type). |
| `Core/Theme/Components.swift` | Reusable views: `Card`/`.glassCard()`, `PrimaryButton`, `ProgressRing` (gradient + glow, respects Reduce Motion), `StatChip`, `WeekBars`, `TrendChartView`. |
| `Core/Screenshots/ScreenshotSupport.swift` | `LaunchArgs` — `-screenshots`/`-screen` flags for DEBUG sample-data captures (`-screen paywall` shows the locked Insights state). |
| `Core/Localization/DisplayStrings.swift` | Localized display forms for modelled cases (`TimeOfDay`), kept out of the service so it stays free of presentation concerns. |
| `Core/Formatters.swift` | `Int.stepsFormatted` (grouping follows the reader's locale) + `Units` for km/mi. Also compiled into the widget. |
| `Features/Onboarding` | 4-step onboarding; writes goal/nudges to `AppSettings`. |
| `Features/Today` | Dashboard: ring + meaning line, stat chips, this-week bars, streak, interval-coach CTA. Publishes the widget snapshot. Coach is **Pro-gated** (→ paywall). |
| `Features/Insights` | **Pro-gated.** Week/month/year trends + year heatmap, best time / longest streak, mobility & fitness (walking speed/steadiness/VO₂max/resting HR), longevity-zone card, brisk-minute trend, records gallery, monthly recap, lifetime milestone. Two-phase load behind a skeleton: the screen appears as soon as history is ready; heavier metrics fill in after. |
| `Features/Coach` | `IntervalCoach` (model) + `CoachView`: guided easy/brisk interval walk with haptics. Time comes from the wall clock, never from counting ticks, since SwiftUI stops ticking when the phone is locked. `CoachCues` schedules every change of pace as a notification when the walk starts, so the cues reach a locked phone (#174). |
| `Features/Share` | `ShareCardView`: the progress card, drawn to a PNG on the device with `ImageRenderer`. Its colours are fixed (`Tokens.Gradient.export*`), because `ImageRenderer` has no dependable light or dark. |
| `Features/Paywall` | `PaywallView` — calm one-time-unlock paywall + restore. |
| `Features/Settings` | Goal stepper + adaptive-goal toggle, units (km/mi), nudge toggle + active-hours window, Walkful Pro section, CSV export (Pro), Rate & Share, privacy note. |
| `WalkfulWidget/` | WidgetKit extension — `systemSmall` Steps + `systemMedium` "This week" + Lock Screen accessory families. Reads the App Group snapshot via `SharedStore`; a stale (pre-midnight) snapshot renders as 0, and the timeline resets itself at midnight. |

## Data flow

```
Apple Health ──(read-only, granular consent)──▶ HealthKitService (@Observable)
                                                      │  publishes todaySteps, weekDays,
                                                      │  lifetimeDistanceKm, …
                                                      ▼
                                              SwiftUI views (Today / Insights)

AppSettings (@Model, @Bindable) ──▶ goal & prefs drive the ring, streaks, nudges
```

- Step data is **never copied** into our storage — we read live from HealthKit (the source of truth) and only derive values (records, averages) in memory.
- `AppSettings` is the only persisted state.

### Reading Apple Health

- **iOS never tells an app that reading was refused.** A refusal looks like no data, so Today shows a hint card when everything is empty instead of an error.
- **`authState` lives in memory only.** `RootView` asks for access again on every cold launch. iOS doesn't show its sheet twice, and without the call Today would go back to the "Connect Apple Health" card.
- **Totals come from `.cumulativeSum`, never `.separateBySource`.** HealthKit then drops the iPhone steps that overlap the Watch's, as the Health app does. A total that differs from Apple's Fitness app has been the Watch not having synced yet (#53), so there is no de-duplication of our own.
- **The screen before Apple's permission sheet has one button, "Continue", and no way past it.** App Review refused "Connect" and "Not now" there (guideline 5.1.1(iv)).

### Settings and updates

A new property on `AppSettings` needs its default **on the property**, written in full: `var day: Date = Date.distantPast`. A default only in `init` leaves everyone who updates with a white screen, because SwiftData can't open the store they have, and it doesn't crash or log why. A fresh install works, so test the update: install over the previous version ([docs/device-checklist.md](docs/device-checklist.md)). The macro also refuses the short form, `.distantPast`.

## Concurrency

- `HealthKitService` is `@MainActor` so its `@Observable` properties mutate on the main actor.
- HealthKit query callbacks run on arbitrary queues; we bridge them with `withCheckedContinuation`, which resumes back on the main actor.
- Pure helpers used inside those callbacks (e.g. `weekStart`) are marked `nonisolated` to avoid main-actor isolation warnings.

## Adding a new metric (recipe)

1. Add the `HKQuantityType`/`HKObjectType` to the `readTypes` set in `requestAuthorization()`.
2. Add an `@Observable` property + a query method on `HealthKitService` (reuse `sum(_:unit:from:)` or add an `HKStatisticsCollectionQuery`).
3. Surface it in a view using `Tokens` + an existing component (`StatChip`, `WeekBars`, `Card`).
4. Handle the empty/zero state gracefully (no Apple Watch → some metrics are absent).

## Freemium & gating

- `Store.isPro` is the single source of truth. The **Today dashboard is free**; the **interval coach** and the **Insights tab** are gated. Locked entry points present `PaywallView`.
- Entitlement is checked on-device via StoreKit 2 (`Transaction.currentEntitlements`) — no server. A local `Walkful.storekit` config (wired into the run scheme) drives purchases in the simulator; the real IAP (`com.iamjarl.walkful.pro`) must exist in App Store Connect for TestFlight/production.

## Widget & App Group

The app writes a small `DailySnapshot` (steps + goal) to the shared App Group (`group.com.iamjarl.walkful`) via `SharedStore`, then calls `WidgetCenter.reloadAllTimelines()`. The widget reads that snapshot — it does **not** access HealthKit itself. `SharedStore` and `Formatters` are compiled into both targets.

## Visual design (Aurora)

A premium layer **derived from** the IAMJARL tokens, not hardcoded one-offs:
- `Tokens.Gradient.ring` / `.bars` / `.heroBackdrop` — adaptive gradients (light purple→pink, dark lime→teal→blue) built from the brand colors.
- `ProgressRing` strokes with the gradient + a soft glow; `Card`/`StatChip` use `.glassCard()` (`.ultraThinMaterial`); charts fill with the gradient; Today/Insights sit on the aurora backdrop.
- Keep new UI on these — don't reintroduce flat solid fills or hardcoded hex.

## Localization

The UI ships in **English and Danish**. Translations live in **String Catalogs**
(`Walkful/Resources/Localizable.xcstrings` for the app, `WalkfulWidget/Localizable.xcstrings`
for the widget — an extension has its own bundle and cannot read the app's catalog).
`SWIFT_EMIT_LOC_STRINGS` makes the compiler extract literals, and `knownRegions` in
`project.yml` is what gets a `da.lproj` compiled into the bundle.

The rule that matters: **only text SwiftUI sees as a localizable literal gets extracted.**
A `String`-typed property or function parameter is invisible to extraction and silently
stays English, so anything user-facing is typed `LocalizedStringResource` — including
`StatChip.label`, `PrimaryButton.title`, `Insight`, `LongevityZone`, `IntervalCoach.Phase.title`
and `TrendRange.label`. Outside SwiftUI (notification bodies, `Store.purchaseError`) use
`String(localized:)`.

Two related traps this codebase already hit:
- **Don't inject a translated noun into a fixed sentence.** `TimeOfDay` therefore carries a
  whole localized sentence per case (`DisplayStrings.swift`) rather than a word dropped into
  "You move most in the …", which no Danish grammar survives.
- **Don't build plurals in code.** Appending an English `"s"` can't produce "maratoner";
  plural variations belong in the catalog.

Numbers, dates and weekday names follow `Locale.current` (`Int.stepsFormatted`,
`weakestWeekday()`), so a Danish screen reads 8.682 and "onsdag". `LocalizationTests`
guards all of this: Danish is bundled, the plural table exists, and no Danish value is
still identical to its English source unless deliberately so.

## Accessibility

- **Dynamic Type:** use `Tokens.TextStyle.*` (scalable) for all text — never fixed `.system(size:)`. Verified at `accessibility-extra-large`.
- **VoiceOver:** decorative charts (week/trend bars, year heatmap) are `accessibilityHidden` because their values exist as text; the progress ring carries a label + value; stat chips combine into single elements.
- **Reduce Motion:** `ProgressRing` disables its animation when the setting is on.
- App Store Accessibility labels declared: VoiceOver, Larger Text, Reduced Motion, Dark Interface, Sufficient Contrast.

## Screenshots

A DEBUG-only screenshot mode (`-screenshots [-screen today|insights|settings|coach|paywall]`, with `-site` for the marketing site's captures) injects sample data (`HealthKitService.loadSampleData`) and unlocks Pro (`Store.forcePro`); guards skip live HealthKit loads and the notification prompt. Capture on an iPhone 16 Pro Max sim (1320×2868) — see [CONTRIBUTING.md](CONTRIBUTING.md).

## Build & generation

The `.xcodeproj` is generated from `project.yml` by XcodeGen and is git-ignored, along with the generated `Walkful/Info.plist` and `WalkfulWidget/Info.plist`. Two targets: the **app** and the **`WalkfulWidget`** extension (embedded). Capabilities (HealthKit, App Groups), Info.plist keys (usage strings, export-compliance, `BGTaskSchedulerPermittedIdentifiers`, `UIBackgroundModes`, widget `NSExtension`), signing team, the SPM dependency, and the run scheme's StoreKit config all live in `project.yml`. Because `BGTaskSchedulerPermittedIdentifiers` has no `INFOPLIST_KEY_` build setting, both targets use a **managed Info.plist** (`GENERATE_INFOPLIST_FILE: NO`).
