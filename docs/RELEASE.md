# Building a release

The release build is signed from a key that is not in this repo, and shrunk by R8. Both are
configured in `app/build.gradle.kts`; this file records how they are set up and what they measured
on the last run, so the numbers have a date and a machine instead of being folklore.

## Lint and write-path fixes (2026-11-26)

Lint joined CI alongside `assembleRelease`, and the pass it found was fixed rather than baselined:

- `ui/Globe.kt` guarded the AGSL plate draw at the call site as well as at construction, so the
  API-33 requirement is visible where the call happens and older devices keep the ocean gradient.
- `writeAtomic` now stages and `Files.move`s with `ATOMIC_MOVE`/`REPLACE_EXISTING`, falling back to
  a plain move, and deletes the staged file on any failure; a failed write no longer leaves a
  `.tmp` beside the store.
- Detail navigation no longer writes `screen` from inside composition; it moves in a
  `LaunchedEffect` keyed on the flight key.
- The live-data cache is read on IO and merged on the main thread, instead of mutating the shared
  map from the IO block.
- Lint's modifier-order, monochrome-icon and autoboxing findings were fixed; the one `ObsoleteSdkInt`
  warning that remains is a deliberate `tools:ignore` on the adaptive icon, because minSdk is 26 and
  the file stays in `mipmap-anydpi-v26` so AAPT keeps resolving `@mipmap/ic_launcher`.

Verification:

- `./gradlew :app:lintDebug :app:testDebugUnitTest :app:assembleRelease` succeeded; Lint reported no
  errors. 181 tests across 26 suites passed.

## Share a flight (2026-11-26)

The detail screen gained a share action that opens the system chooser with a plain-text summary
built by `flightShareText` from the same facts the screen prints, and nothing more: the route the
user typed, the progress and remaining distance the route allows, and the altitude and speed only
while a live fix is fresh. `FlightShareTest` pins the live, no-fix, no-route, unknown-airline and
changed-route cases.

## adsb.lol cutover (2026-11-24)

The only live provider is adsb.lol. Requests batch followed callsigns and numeric-padding aliases;
there is no fallback provider, key or backend. Remaining/reset/retry headers govern request pacing
and cooldown, including forced refresh. Positions expire locally after 60 seconds without spending
an extra request. Unknown ground status is POSITION ONLY, not a claim that an aircraft is airborne.

Verification:

- `./gradlew --offline :app:assembleDebug :app:testDebugUnitTest :app:assembleRelease :app:bundleRelease`
  succeeded. All 170 tests across 25 suites passed, with no failures, errors or skipped tests.
  Coverage includes provider unit conversions, missing/stale fields, aliases, request scope,
  batching, cancellation, relative quota reset, Retry-After and force-resistant cooldown.
- The release APK passed `apksigner verify`; the release AAB was built with R8/resource shrinking.
- Updated the existing debug app on `emulator-5554` (Pixel_10, Android 17/API 37). Followed the
  real flight BA2203 through the form without entering a route; the expanded sheet showed IN AIR
  and the detail displayed live telemetry. The stored fix began with `# adsb.lol` and retained
  the observation timestamp. A separate live API request confirmed the same transponder and
  32,000 ft altitude; speed samples were taken at different times, not treated as exact equality.
- UI Automator dumps in `/data/local/tmp` showed linked source/licence text at the foot of flight
  detail; the globe and sheet header carry none. Layout evidence is node bounds, not an aesthetic
  or TalkBack judgement.
- After correcting the attribution placement, rebuilt debug/release APKs and the AAB successfully.
  A final UI dump confirmed one attribution line at the foot of flight detail.

The smoke test backed up emulator files first. Its temporary followed flight was removed and
the pre-test cache and Voyage bytes were restored and compared afterward; no route was entered
and no Voyage trip was added. The migration intentionally ignores untagged old-provider hints, rather
than attributing them to adsb.lol. Followed flights and Voyage history retain their existing format.

Limits: runtime smoke used the debug APK on API 37, not a Play-installed release, Android 16 image
or physical device. Network failure and rate limits are exercised by deterministic transport tests,
not by exhausting the public API. Best-effort coverage gaps and the ODbL derivative-database review
in `DATA-SOURCES.md` remain release considerations; this cutover is not production certification.

## SDK 36 migration (2026-11-24)

The app compiles against and targets API 36; minimum SDK remains 26. Android Gradle Plugin is
8.10.1, which supports API 36, with the existing Gradle 8.13 and JDK 17. No SDK compatibility
suppression or platform behavior opt-outs were added.

Verification:

- `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:assembleRelease :app:bundleRelease`
  succeeded. The first offline attempt could not resolve the updated plugin; the successful run
  fetched the required build tooling online.
- 128 unit tests across 24 suites passed, with no failures, errors or skipped tests.
- `aapt2 dump badging` confirmed compile/target SDK 36 in the release APK; `apksigner verify`
  succeeded. The build warned that `libandroidx.graphics.path.so` could not be stripped and was
  packaged unchanged.
- Updated the existing debug install in place on `emulator-5554` (Pixel_10, Android 17/API 37,
  1080 x 2424, density 420). Package inspection confirmed target SDK 36. Home, the follow form
  and Voyage were inspected using UI Automator dumps in `/data/local/tmp`.
- Entered `BA286` character by character; the field retained it across portrait to landscape
  and back. System edge-back gestures returned both the follow form and Voyage to Home.
- Home's icon controls remained inside the display with 126 x 126 px bounds (48 dp at density
  420). Layout evidence is accessibility bounds, not an aesthetic judgement.

Limits: runtime checks used the debug APK on API 37, not an Android 16/API 36 image or a physical
device. The minified release artifacts were built and the APK signature checked, but not installed
in this pass. No new flight or trip was saved and no store files were seeded. Cold-start timing,
live-flight correctness, TalkBack and predictive-back animation quality were not verified here.
The older measurements below are historical, not measurements of this migration.

## The upload key

```bash
mkdir -p signing
keytool -genkeypair -keystore signing/upload.jks -alias skyage-upload \
  -keyalg RSA -keysize 2048 -validity 10000 \
  -dname "CN=Skyage Upload, O=Skyage, C=DE"
```

Then `keystore.properties` in the repository root — gitignored, and the `.jks` beside it is too:

```properties
storeFile=signing/upload.jks
storePassword=…
keyAlias=skyage-upload
keyPassword=…
```

Without `keystore.properties` the release build still runs and produces an **unsigned** bundle;
that is the path CI takes when the two repository secrets are not set. Losing this key means the
app can never be updated on a device that installed a signed build, so back it up somewhere that is
not this machine and not this repo.

## Build and install

```bash
./gradlew --offline -q :app:assembleRelease        # APK, signed, minified
./gradlew --offline -q :app:bundleRelease          # AAB, what the store wants
adb install -r app/build/outputs/apk/release/app-release.apk
```

An `.aab` cannot be installed with `adb`; it needs `bundletool build-apks --local-testing` or the
Play Console. The release APK is the same code and the same shrinking, so it is what gets installed
on a device for testing.

A release APK does **not** replace a debug install: the two are signed with different keys, so
`INSTALL_FAILED_UPDATE_INCOMPATIBLE` means uninstall first — and that deletes
`/data/data/com.skyage.app/files/`, i.e. the followed flights.

## What R8 is allowed to touch

`app/proguard-rules.pro` holds no `-keep` lines on purpose and explains why. The short version:
no reflection, no serialisation library, no JNI, and the manifest names the only entry point. If a
release-only crash appears, read `app/build/outputs/mapping/release/mapping.txt` before adding a
rule — a keep rule that hides a real bug is worse than the bug.

## Last measured (2026-11-12, emulator-5554, Pixel_10)

| Artefact | Size |
| --- | --- |
| `app-debug.apk` | 18.8 MB |
| `app-release.apk` (R8 + resource shrinking) | 2.68 MB |
| `app-release.aab` | 3.95 MB |
| bundled imagery, inside the 2.68 MB | 732 KB (globe plate 208 KB + Voyage grain 236 KB + empty-state mark 185 KB + lost-feed mark 103 KB, of a 3 MB budget) |

`apksigner verify` reports one signer, `CN=Skyage Upload, O=Skyage, C=DE`. The packaged manifest
declares `INTERNET` and `ACCESS_NETWORK_STATE`, plus the signature-level
`com.skyage.app.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` that `androidx.core` adds for its own
non-exported dynamic receivers — it grants nothing to anyone else and is not a runtime permission.
On the emulator image measured here (Android 17, `sdk_gphone16k_arm64`, SDK 37) the platform also
adds `android.permission.ACCESS_LOCAL_NETWORK` to the *requested* list and grants it without a
dialog, because the app holds `INTERNET` and targets SDK 35 — the platform's compatibility grant,
not something the app asks for. `dumpsys package com.skyage.app` shows it under both `requested
permissions` and `runtime permissions: … granted=true`; the same entry is on GMS and Chrome on this
image. It is still absent from the merged manifest
(`app/build/intermediates/merged_manifests/release/processReleaseManifest/AndroidManifest.xml`
lists only `INTERNET`, `ACCESS_NETWORK_STATE` and the androidx signature permission), so the hygiene
claim in `SPEC.md` §7 holds as "declared by us: two", and the third is not ours to remove. An app
targeting SDK 36+ would have to request it explicitly to reach a local network; this one only talks
to a public host.

The release APK installs and runs: it drew, the sheet showed live data after the first poll, and
`logcat` held no `FATAL EXCEPTION` for the process.

## Budgets: the one this host can measure, and the one it cannot

**Dataset parse** is measured where a GPU cannot get in the way. `DatasetParserTest` reads the two
files that ship and prints the pass time: **10 ms and 11 ms** per pass over 9,000 airports and
1,000 airlines, on the host JVM and with the host already loaded, against the **20 ms** budget in
`SPEC.md` §7. The parse runs on `Dispatchers.IO`
either way, so even a slow pass costs a late sheet, never a blocked frame.

**First frame** is not measurable on this machine, and this file will not quote a number as if it
were. The same release APK, the same device, the same `verify` dexopt state, cold `am start -W`:

| Set | Cold start, back to back | Host load average |
| --- | --- | --- |
| `verify` dexopt, before reboot | 5.2 s, 7.2 s, 7.7 s, 9.5 s, 7.5 s, 7.9 s, 7.7 s, 6.5 s, 9.5 s, 6.4 s, 6.3 s (and one 0.8 s) | 7 – 13 |
| `compile -m speed` (dex AOT-compiled) | 6.2 s, 6.1 s, 7.1 s | 10 |
| straight after `adb reboot` | 16.3 s, 12.5 s, 15.4 s, 14.7 s, 13.6 s | 12 – 15 |
| the platform's own `com.android.settings`, for scale | 3.9 s, 3.6 s, 4.5 s | 7 – 13 |

The spread inside one set is larger than the 2 s budget itself, and the app did not change between
rows; the number tracks host contention and the software GPU (`ro.kernel.qemu.gles = emulation`,
`GPU missed frame count` in the hundreds), exactly as `AGENTS.md` warns. AOT-compiling the whole dex
moved nothing, so the time is not dex verification, and the platform's own Settings app takes a
comparable 3.6–4.5 s cold on this host, so it is not our composition either. The 3492 ms recorded
here before was one sample out of this same noise.

**Verdict: the 2 s cold-start budget is not verified, and cannot be, on `emulator-5554` on this
host.** It is handed to a human with a real device; `am start -W` after a force-stop is the command,
and the app already starts nothing on the main thread that a real device would feel — the datasets
and the saved list parse on IO, the plates decode on IO, and the globe composes before either is
ready.
