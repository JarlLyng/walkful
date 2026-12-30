# Sentry: anonymous crash reports and two counts

Walkful sends anonymous crash reports, diagnostics and two feature counts to Sentry (#222). It
follows the portfolio's anonymous recipe. Health data never leaves the device, and nothing read
from HealthKit, or derived from it, goes into anything Sentry receives.

This page is about the iPhone app until "Android", further down, which says what differs there.

The code is one file, [`Walkful/Core/Diagnostics/Telemetry.swift`](../Walkful/Core/Diagnostics/Telemetry.swift),
and its rules are tested in [`Tests/TelemetryTests.swift`](../Tests/TelemetryTests.swift).

## What leaves the phone

| Kind | What it is | Why |
|---|---|---|
| Crash reports | Crashes and hangs, with a stack trace, the app and iOS version, and the device model | To find and fix crashes |
| Sessions | One per app launch, so Sentry can show the share of crash-free sessions | To see whether a release made things worse |
| MetricKit diagnostics | Apple's own daily reports of hangs, disk writes and CPU use | Performance problems that don't crash |
| `screen.opened` | A count, with `screen` set to `today`, `insights`, `settings`, `coach` or `paywall` | Which parts of the app get used |
| `reminders.turned_on` | A count of 1 when move reminders are switched on. No hours, no other setting | Whether reminders are worth more work |

Nothing else. In particular:

- **Nothing that identifies a person or a phone.** Every install reports as the same user,
  `anonymous`. No installation ID, no vendor-ID hash, no device ID. With `sendDefaultPii` off the
  SDK tells Sentry `infer_ip: never`, so no IP address is stored either.
- **The IDs that are sent are random, per launch or per report.** Each session gets a new `sid`
  (`UUID()` in `SentrySession`), each launch a new `trace_id` that its events and counts carry,
  and each event its own `event_id`. They tie one launch's reports together and nothing else, so
  say "nothing identifies you", never "no ID" (#231). Images in a crash report carry the
  binaries' debug IDs, the same for everyone on a build.
- **Nothing from HealthKit or derived from it:** no steps, distance, goals, streaks, dates or
  records, in any event, breadcrumb, tag, attribute or count.
- **No screenshots, no view hierarchy, no session replay, no automatic breadcrumbs.** Today shows
  the day's steps, and an automatic breadcrumb can carry a control's on-screen text.
- **No performance traces** (`tracesSampleRate = 0`).

The App Store label for this is Diagnostics (Crash Data, Performance Data, Other Diagnostic
Data) and Usage Data (Product Interaction), all "Data Not Linked to You" and not used for
tracking. Other Diagnostic Data is MetricKit's diagnostics and hangs. The same four types are
declared in [`Walkful/PrivacyInfo.xcprivacy`](../Walkful/PrivacyInfo.xcprivacy).

## The recipe

Out of the box, sentry-cocoa is not anonymous. It sends a random installation ID as the user, as
every session's `did` and on every metric, and a hash of the vendor ID on every event. Each line
below closes one of those.

| Sentry's default | What Walkful does |
|---|---|
| The user is a random installation ID | `SentrySDK.setUser(User(userId: "anonymous"))` right after start, and `beforeSend` sets it again on every event |
| Every session's `did` is the installation ID, read from the `INSTALLATION` file in the SDK's cache directory | Before `SentrySDK.start`, `pinInstallationID` writes `anonymous` into that file. Sessions can't be given a user any other way |
| `contexts.app.device_app_hash` and `contexts.device.id` on every event | `beforeSend` removes both |
| Metrics carry `user.id` and whatever else the SDK adds | `beforeSendMetric` keeps only an allowlist: the SDK's name and version, environment, release, OS, device brand, model and family, and `screen` |
| Binary paths name the install's container (`/private/var/containers/Bundle/Application/<UUID>/…`) | `beforeSend` cuts every image's `code_file` and every frame's `package` to the file name |
| `sendDefaultPii`, screenshots, view hierarchy, breadcrumbs, network capture | All off |

`environment` is `simulator`, `debug`, `testflight` (a sandbox receipt) or `production`, so test
runs aren't read as real crashes.

Sentry is never started under XCTest or in the screenshot mode (`-screenshots`).

## The DSN

The DSN never goes in git.

- **Locally:** copy `Config/Sentry.local.xcconfig.example` to `Config/Sentry.local.xcconfig`
  (git-ignored) and fill in the DSN from Sentry, under Settings, Projects, walkful, Client Keys.
  Without that file the DSN is empty and the app never starts Sentry, which is the normal state
  for a local build.
- **On Xcode Cloud:** `SENTRY_DSN` has to be a secret environment variable that the workflow
  which archives (Default) can read. Walkful keeps it, with `SENTRY_AUTH_TOKEN`, under Shared
  Environment Variables in Xcode Cloud's settings, with both used in Default. A custom
  environment variable in the workflow's own Environment section works too, with Secret (App
  Store Connect) or Keep value redacted (Xcode) ticked so it never shows in a log.
  `ci_scripts/ci_post_clone.sh` writes it into `Config/Sentry.local.xcconfig`, and its log line
  says whether it found one: "wrote Config/Sentry.local.xcconfig from SENTRY_DSN" or
  "SENTRY_DSN is not set".

`Config/Sentry.xcconfig` includes the local file, and `project.yml` passes `$(SENTRY_DSN)` into
Info.plist as `SentryDSN`, where `Telemetry` reads it.

**An xcconfig reads `//` as the start of a comment**, so a DSN written plainly is cut off after
`https:`. That is why the slashes are written `https:$(SLASH)$(SLASH)…`, with `SLASH = /` set in
`Config/Sentry.xcconfig`. `ci_post_clone.sh` does the replacement itself.

**An archive without a DSN stops.** `ci_scripts/ci_pre_xcodebuild.sh` fails the archive if
`SENTRY_DSN` is unset, isn't shaped like `https://<key>@<host>/<project>`, or didn't make it into
`Config/Sentry.local.xcconfig` with the `$(SLASH)` form. Otherwise a release would ship with crash
reports silently off. Builds and tests without an archive still run without it.

**Xcode Cloud runs these scripts from `ci_scripts/`**, as Apple's "Writing custom build scripts"
says, so every path in them comes from the repo root (`CI_PRIMARY_REPOSITORY_PATH`, or the
script's parent folder locally). A relative `Config/` path stopped the first 1.1.5 archive. Test a
script change by running it from inside `ci_scripts/`, not only from the root.

**And the value the archive actually holds.** After the archive, `ci_scripts/ci_post_xcodebuild.sh`
reads `SentryDSN` from the built app's Info.plist inside the archive and fails the build unless it
is shaped `https://<key>@<host>/<project>`. That is the check that counts: it catches a DSN lost
anywhere between the secret and the binary, however Xcode Cloud happens to build. A failed
post-build script fails the build, so nothing goes on to TestFlight.

## Symbols

After an archive, `ci_scripts/ci_post_xcodebuild.sh` uploads the dSYMs with sentry-cli (pinned
version, checked against its SHA-256), so stack traces arrive readable. It needs
`SENTRY_AUTH_TOKEN` as a secret on the workflow. The token never goes in the repo. Without it the
release still builds, with a warning, and its crashes arrive unsymbolicated. `SENTRY_ORG` and
`SENTRY_PROJECT` default to `iamjarl` and `walkful`.

## The envelope check, after every SDK upgrade

The recipe leans on how sentry-cocoa behaves inside (the `INSTALLATION` file above all), so a new
SDK version can quietly undo it. After every upgrade, read what actually leaves the phone:

1. Run a small local stand-in for Sentry that saves every envelope it receives:

   ```python
   # fake_sentry.py: python3 fake_sentry.py <folder>
   import gzip, http.server, os, sys, time, zlib
   OUT = sys.argv[1]
   class H(http.server.BaseHTTPRequestHandler):
       def do_POST(self):
           body = self.rfile.read(int(self.headers.get("Content-Length", 0)))
           enc = (self.headers.get("Content-Encoding") or "").lower()
           if enc == "gzip": body = gzip.decompress(body)
           elif enc == "deflate": body = zlib.decompress(body)
           open(os.path.join(OUT, f"{time.time():.3f}.envelope"), "wb").write(body)
           self.send_response(200); self.end_headers(); self.wfile.write(b"{}")
       def log_message(self, *a): pass
   http.server.ThreadingHTTPServer(("127.0.0.1", 8971), H).serve_forever()
   ```

2. Build Debug for a simulator and install it. To prove the pin replaces an existing ID, write a
   recognisable fake one into the app's data container first, at `Library/Caches/INSTALLATION`
   (the default `options.cacheDirectoryPath`; check it hasn't moved in the new version). Get the
   container with `xcrun simctl get_app_container booted com.iamjarl.walkful data`, and check the
   path is inside the simulator's container before writing: if simctl fails, an empty result
   points at the Mac's own `/Library/Caches`.

3. Launch it pointed at the stand-in, with the DEBUG-only flag that sends one test event and both
   counts:

   ```bash
   SIMCTL_CHILD_SENTRY_DSN="http://0123456789abcdef0123456789abcdef@127.0.0.1:8971/1" xcrun simctl launch booted com.iamjarl.walkful -telemetryCheck
   ```

4. Read the envelopes. Pass means all of these hold:
   - the session's `did` is `anonymous`, and its attributes are only release and environment;
   - the event's user is `{"id":"anonymous"}`, with no `device_app_hash`, no `device.id`, no
     breadcrumbs, and empty tags and extra;
   - every `code_file` and frame `package` is a bare file name;
   - the SDK's settings say `"infer_ip":"never"`;
   - each `trace_metric` carries only allowlisted attributes, with no `user.*`;
   - neither the fake installation ID nor the container's UUID appears anywhere in any envelope.

`app_id` in the event is the binary's UUID (it matches `dwarfdump --uuid`), the same for everyone
on a build, so it isn't an install ID. The trace ID changes every launch.

**Last checked:** sentry-cocoa 9.34.0, 2026-11-15. Passed.

## Android

The Android app (in development, #234) sends the same things under the same rules, except MetricKit's
diagnostics, which only Apple has. The code is
[`Telemetry.kt`](../android/app/src/main/kotlin/com/iamjarl/walkful/Telemetry.kt), its rules are tested in
[`TelemetryTest.kt`](../android/app/src/test/kotlin/com/iamjarl/walkful/TelemetryTest.kt), and it's the
core SDK only (`sentry-android-core`): no NDK, no replay, no Gradle plugin.

**A list of what may go, not of what may not.** sentry-android collects more than sentry-cocoa, so
`beforeSend` builds the phone's, the system's and the app's part of a report from scratch:

| Part | What goes |
|---|---|
| App | ID, name, version, build, whether it was in front |
| Phone | Make, model, processor type, memory, screen size, whether it's an emulator, language and time zone |
| System | Android's version and build |
| The error | Type, stack trace, and its text with every number as `#` |
| The build | The ID of its R8 mapping, the same on every phone, as iOS sends its dSYM's |

Two of those are Walkful's own, because of Health Connect:

- **The app's permissions stay on the phone.** The SDK sends each one and whether it's granted, which would
  say what health data someone let Walkful read.
- **Errors lose their numbers.** Health Connect puts the figure it refuses in the message ("must not be more
  than 300, currently 301").

| Sentry's default | What Walkful does |
|---|---|
| The user, every session's `did` and the phone's ID are a random installation ID, kept in the file `INSTALLATION` | `anonymous` is in that file before the SDK starts, so no such ID is ever made; it's also `distinctId` and the user, set again on every event |
| The time the phone and the app started, battery, free storage, the network, root, tags, the open screen's name | Not on the list. Most of it isn't even looked up (`isCollectAdditionalContext`, `isEnableRootCheck`) |
| Paths name the install (`/data/app/~~<random>==/…`) | Cut to the file name, as on iOS |
| Breadcrumbs, screenshots, view hierarchy | Off |
| Tracing starts when `tracesSampleRate` has any value, 0 too | It's never set |

`sendDefaultPii` is deprecated and still the strictest switch. Setting any part of its successor,
`dataCollection`, turns the parts left unset **on**. Version 9 removes the old one, so turn every part off by
name then.

iOS and Android share the Sentry project. The release is named `com.iamjarl.walkful.android@…`, so an
Android version is never counted with the iOS version of the same number. `environment` is `debug`,
`internal` (a release build, unless told otherwise) or `production`.

**The DSN** comes from `SENTRY_DSN` in the environment, else from `sentry.dsn` in the git-ignored
`android/local.properties`. Without one the app never starts Sentry. A DSN with the wrong shape stops the
build, and so does a signed build without one.

**Reading a crash.** R8 renames the code in a release build, so a stack trace says `s2.a` until Sentry has the
bundle's mapping. `android/scripts/bundle-release.sh` gives each bundle an ID, which the app sends as a debug
image of type `proguard`, and keeps the mapping as `~/.android/mappings/walkful/<versionCode>-<ID>-mapping.txt`.
Upload it when the bundle goes to Google Play:

```bash
sentry-cli upload-proguard --org iamjarl --project walkful --uuid <ID> <mapping file>
```

`sentry-cli` 3.4.0 has `--uuid` but leaves it out of its help. Without it Sentry files the mapping under another ID
and never finds it. To read a trace by hand: `retrace <mapping file> <trace file>`, from
the Android SDK's command-line tools.

**The envelope check,** after every SDK upgrade, with the stand-in from above on port 8971 (the emulator
reaches the Mac at `10.0.2.2`, and only debug builds may talk to it without encryption):

```bash
cd android && SENTRY_DSN="http://0123456789abcdef0123456789abcdef@10.0.2.2:8971/1" ./gradlew :app:installDebug
adb -s emulator-5620 shell am start -n com.iamjarl.walkful/.MainActivity --es telemetryCheck event
```

`event` sends an error and a count, `crash` crashes and `anr` hangs the app (tap the screen, let Android close
it). A crash and a hang arrive when the app is opened again. Before the first start, put a recognisable ID in
`files/INSTALLATION` with `adb shell run-as`. Pass means the list above for iOS, and also: no permission, no
`7646` (the number in the test errors), no path from `/data/app`, and nothing outside the tables here.

Check a release build too, since R8 changes only that one. It has no `telemetryCheck` and can't send without
encryption, so give `src/release` the debug build's `DebugTelemetry.kt`, its `network_security_config.xml` and a
manifest that names it, build with `-PsentryProguardUuid=<any UUID in lower case>`, and take all three out again
before you commit.

**One limit, the SDK's own:** a crash is saved after the reports already on their way, and the SDK waits 4
seconds for that. A crash just after launch, on a network that takes the connection and never answers, is
lost. With no connection at all it's saved, and sent the next time.

**Google's own logging is out.** The Play Billing library logs to `firebaselogging.googleapis.com` through
`com.google.android.datatransport`. Measured with 9.2.1 on 2026-12-30: at launch, with the app's name, the
phone's model and build, language, country, time zone, network type and carrier. `app/build.gradle.kts` leaves
that group out, and the library then logs "Skipping logging since initialization failed" and works on. After
an upgrade of the billing library, look for that line in `logcat`, and check that the app has no database
called `com.google.android.datatransport.events`.

**Last checked:** sentry-android 8.69.1, 2026-12-30, on API 36: an error, a crash, a hang, a crash with no
connection, sessions and both counts. Passed. The same day a release build after R8: an error, a crash, a hang,
sessions and both counts. Passed, and the crash and the error read back to file and line with the mapping.

## Changing what is sent

Any change to telemetry goes through `Telemetry.swift`, `Telemetry.kt` and this file. A new kind of data also
needs, in the same pull request:

- `Walkful/PrivacyInfo.xcprivacy`,
- the privacy policy (`website/privacy.html`), in a separate pull request merged on the day
  the release goes live, since the site deploys on every push to main,
- the in-app privacy caption in Settings,
- and the App Store privacy label, changed on the day the release goes out
  (`docs/app-store-release.md`).

A new count may only carry a fixed value from a list in the code, never a value from the user's
data.
