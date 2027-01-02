# Working on the Android app

What the app does, its permissions and its rules are in [AGENTS.md](../AGENTS.md), "Android". This page
is how to build it, see it run, and the traps we've hit. The work is tracked in
[#234](https://github.com/JarlLyng/walkful/issues/234).

## Build and check

```bash
cd android
./gradlew :core:testDebugUnitTest :app:testDebugUnitTest :app:assembleDebug :app:assembleRelease :app:lintDebug
```

- **JDK 17.** A Mac with only Homebrew's Java has no system Java, so Gradle needs
  `export JAVA_HOME=/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home`.
- **`android/local.properties`** (git-ignored) says where the SDK is: `sdk.dir=/path/to/Android/sdk`.
- **Lint's report** is
  `app/build/intermediates/lint_intermediate_text_report/debug/lintReportDebug/lint-results-debug.txt`.
  One warning is expected, `OldTargetApi`: targetSdk stays at 36 for now.
- **Read the release build's permissions** when a library or the manifest changes. There must be no
  `ACCESS_NETWORK_STATE` and no Health Connect `WRITE_…`; `INTERNET` is there for Sentry:
  `aapt2 dump permissions app/build/outputs/apk/release/app-release-unsigned.apk`
  (`aapt2` is in the SDK's `build-tools/<version>/`).
- **If the Android check fails while fetching a plugin from Maven,** run it again before you look at
  the code. It has happened once.

## A bundle for Google Play

```bash
android/scripts/bundle-release.sh internal
```

It builds and signs the bundle, checks the signature, and prints the version and where the bundle is. It
uploads nothing. Write `production` instead for the bundle meant for the store: the word is the environment
Sentry files its crash reports under, and a bundle keeps it when it's promoted from a test track.

- **Raise `versionCode`** in `android/app/build.gradle.kts` before each upload. Play takes every number once.
- **The upload key** is `~/.android/keystores/walkful-upload.jks` (alias `upload`) on the owner's Mac, and its
  password is in the macOS keychain under `walkful-android-upload`. Neither belongs in the repo or in a log.
  Its certificate's SHA-256, which is public and which Play Console shows after the first upload:
  `DA:AE:E1:31:6E:66:94:73:6A:03:D4:78:73:F4:35:1F:57:BD:62:5A:D1:EE:DF:9D:52:09:37:06:EF:6D:A0:42`
- **Google holds the key the phones check** (Play App Signing). This one only proves that an upload comes from
  us, so if it's lost it can be reset in Play Console.
- **Without a Sentry DSN it stops** ([SENTRY.md](SENTRY.md), "Android"), so no version ships with crash
  reports silently off.
- **It keeps the bundle's R8 mapping** in `~/.android/mappings/walkful/`. A crash can't be read without it, so
  upload it to Sentry when the bundle goes to Google Play ([SENTRY.md](SENTRY.md), "Android").
- **Google's automatic protection is off on purpose,** for the whole app (Play Console, "Protected with
  Play"). It would add Google's own code to the app we built, to check where it was installed from. After an
  upload, hold the pointer over "Enhanced" under "All app bundles": only "signed by Google Play" may be on.

**What has been uploaded**

| Version | Track | Date | Built from |
| --- | --- | --- | --- |
| 1.0 (1) | Internal test | 2027-01-02 | `4b4eb1e` |

## The release build is not the debug build

R8 shrinks, optimizes and renames the release build, and only that one (`app/proguard-rules.pro`). What works
in debug can break there, so walk through a release build after a new library, a library upgrade or a new
rule. It can go on the emulator over the debug app, and keeps its data and permissions:

```bash
cd android && ./gradlew :app:assembleRelease
zipalign -f -P 16 4 app/build/outputs/apk/release/app-release-unsigned.apk /tmp/walkful.apk
apksigner sign --ks ~/.android/debug.keystore --ks-pass pass:android /tmp/walkful.apk
adb -s emulator-5620 install -r /tmp/walkful.apk
```

(`zipalign` and `apksigner` are in the SDK's `build-tools/<version>/`.)

- **It has none of the debug switches.** For Pro, after `adb root`, write `ownsPro` as `true` in
  `shared_prefs/store.xml` while the app is closed. A move reminder comes at once when the app is opened again
  with the clock set 30 minutes ahead, if the last hour is still.
- **"Missing class" stops the build.** The rule R8 suggests is in
  `app/build/outputs/mapping/release/missing_rules.txt`. Find out why the class is missing before you add it.
- **A class whose name is saved on the phone** needs a rule to keep it, or the next version can't find it again.
- **How much R8 may change** is in the bundle, `BUNDLE-METADATA/com.android.tools/r8.json`. Google Play asks for at
  least 25% on each of the three from 2027-02-15, for apps with more than 10 MB of code. Walkful is above 90%
  and well below 10 MB.

**Last walked through:** 2026-12-30, API 36. Health Connect from the first question on, Today, Insights, a coach
walk in the background, both widgets and their previews, a move reminder, the CSV export, the shared picture,
the feedback mail, the paywall without Google Play, Danish and dark, an update from one R8 build to another,
and what Sentry gets.

## The emulator

Walkful has its own: AVD `Walkful_Pixel` (Pixel 7, API 36), always on port 5620.

```bash
~/Library/Android/sdk/emulator/emulator -avd Walkful_Pixel -port 5620
```

- **Always `adb -s emulator-5620`.** Another app's emulator or a real phone may be connected too. Before
  `emu kill`, check that `adb -s emulator-5620 emu avd name` answers `Walkful_Pixel`.
- **Put it back when you're done:** English, light, and not kept awake.

An emulator has no steps, so the debug build has its own switches. A store build has none of them
(`src/release` holds empty versions):

| To see | Where in the debug build |
|---|---|
| A year of walks, with resting heart rate and VO₂max | the bottom of Today. Asks for write access first |
| Pro, on or off | the bottom of Insights |
| A coach walk with 10-second phases | the coach's first screen |
| A move reminder in 10 seconds | Settings, with move reminders on. Close the app while you wait |

**Nothing can be bought on the emulator.** It has no Google Play, so the paywall always says it can't be
reached. That is also what a phone without a connection shows.

The sample walks are at 08:00, 12:30 and 18:00 each day. A move reminder needs a still hour, so none comes
within the hour after one of them, by the emulator's clock.

## Useful commands

All of them after `adb -s emulator-5620`, and `<app>` is `com.iamjarl.walkful`:

| To | Command |
|---|---|
| Take a screenshot when `screencap` hangs | `emu screenrecord screenshot /absolute/path.png` |
| Find where to tap | `shell uiautomator dump`, never by scaling a screenshot |
| Switch the app to Danish | `shell cmd locale set-app-locales <app> --locales da-DK` (back: `en-US`) |
| Switch to dark | `shell cmd uimode night yes` |
| Read what the app has saved | `shell run-as <app> cat shared_prefs/settings.xml` (also `goal.xml`, `nudges.xml`, `store.xml`, `widgets.xml`) |
| Give a Health Connect permission | `shell pm grant <app> android.permission.health.READ_HEALTH_DATA_IN_BACKGROUND` |
| Redraw a widget now | `shell am broadcast -a androidx.glance.appwidget.action.DEBUG_UPDATE -n <app>/.StepsWidgetReceiver` (or `.WeekWidgetReceiver`) |
| Take a widget off the Home Screen | `shell input motionevent DOWN`, `MOVE` and `UP` onto "Remove". `draganddrop` doesn't work |

## Traps we've hit

- **Every Health Connect call goes off the main thread,** also the ones that look instant.
  `getSdkStatus` and `getGrantedPermissions` ask another process, and called on the main thread they were
  part of why the app froze at launch. `Health.kt` runs all of them in `io { }`; keep new ones there.
- **"Open Health Connect" uses `HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS`.** The platform's
  `ACTION_MANAGE_HEALTH_PERMISSIONS` is for the system only, and starting it from an app crashes with a
  `SecurityException`. It compiles without a warning.
- **After two refusals Health Connect stops showing its dialog,** and the request comes straight back.
  That is why Settings opens Health Connect instead of asking again, and why the card on Today and in
  Insights does the same once it has been refused.
- **A sleeping emulator swallows taps without a word,** and `uiautomator` still reads the app behind the
  dark screen. Raise `screen_off_timeout` before a long check, and look at a screenshot when nothing happens.
- **Glance draws at most 10 children in a row or a column** and drops the rest without a word. The week
  widget lost two days that way. Use padding for the gaps, not spacers.
- **WorkManager won't run a periodic job before its time,** not even when `cmd jobscheduler run` forces it.
  Use the debug button for reminders, and test the widgets' refresh after its 30 minutes.
- **"Walkful isn't responding" isn't always the app.** On a busy Mac the emulator stalls, and a
  `uiautomator dump` can be enough to cause it. Look before you blame the code:
  `logcat` for a new "Input dispatching timed out", and
  `shell dumpsys dropbox --print data_app_anr` for the main thread's stack. An old dialog also stays on
  screen until it's answered; a cold start (`-no-snapshot-load`) clears them. If `kswapd0` is at the top of
  `shell top`, the emulator is out of memory: start it with `-memory 4096`.
- **Changing the theme and the text size while the app is open** can stall the emulator for minutes: black
  screens and taps that go nowhere. Set both right after it starts, before Walkful is opened.
- **The widget picker shows only the icon** after another build with the same `versionCode` is installed on top.
  Android drops the drawn previews, and the app draws them once per version. A real update has a new number.
- **"Running multiple emulators with the same AVD", when none is running,** means lock files left from a
  crash. Check that no `qemu` process has the AVD, then remove `hardware-qemu.ini.lock` and
  `multiinstance.lock` from `~/.android/avd/Walkful_Pixel.avd`.

## Not checked yet

- A real phone: steps the phone counts itself, the coach locked in a pocket, and how late Android runs
  the reminders and the widgets' refresh when the phone has been still for long.
- Android 14 and 15. Everything so far ran on API 36.
- Home Screens other than the Pixel's.
- **A real purchase:** the price, buying, a pending payment, restoring and a refund, all against Google Play.
  It needs the product in Play Console and a license tester. The build on the internal test has gone
  through R8, so it's also the first real purchase with it. The rules are tested
  in `core`, and the screen has been seen with a made-up price and a pending payment.
- That the billing library works with Google Play with its logging left out. Without Google Play it behaves
  the same with and without. Check it in the first purchase.
- Google Play's question about a review. Without Google Play it's asked for and nothing shows.
- The feedback mail in a real mail app. The emulator's Gmail has no account, so the draft itself has only
  been checked by the tests.

## Left before Google Play

- The product `com.iamjarl.walkful.pro` in Play Console, with the owner's price. The build it needs, one with
  the billing library on a track, is there. Then buy it as a license tester, before anyone else gets the app.
- Rating and sharing the app, once there is a page on Google Play to link to.
- `connect-client` 1.2.0 as a stable release, or a decision to ship on the alpha.
- Play's declarations: Health apps (a reason for each permission) and the `health` foreground service (with a
  video of the coach).
- The privacy page and Data safety, which have to name what the site doesn't mention today: the physical
  activity permission, which reads nothing; the steps read in the background for the widgets and the move
  reminders; the widgets' snapshot, kept on the phone while a widget is placed; Android's backup of the
  settings; and what Sentry gets from Android ([SENTRY.md](SENTRY.md), "Android").
