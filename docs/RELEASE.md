# Building a release

The release build is signed from a key that is not in this repo, and shrunk by R8. Both are
configured in `app/build.gradle.kts`; this file records how they are set up and what they measured
on the last run, so the numbers have a date and a machine instead of being folklore.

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
On Android 16 the platform also lists `ACCESS_LOCAL_NETWORK` among the *requested* permissions of
any app holding `INTERNET`; it is not in our manifest and is not granted.

The release APK installs and runs: cold `am start -W` reported 3492 ms to the first frame (software
GPU, emulator — that is not a device number), the sheet showed live data after the first poll, and
`logcat` held no `FATAL EXCEPTION` for the process. First frame is above the 2 s budget in `SPEC.md`
§7, which is the next thing to measure and fix.
