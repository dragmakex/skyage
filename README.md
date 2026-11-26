# Skyage

A native Android app for tracking flights: open it and see every flight you follow on a live world
globe, with a slidable Liquid Glass sheet holding the list.

## What it does

- **Globe root screen** — hand-built orthographic projection: pan, pinch, double-tap to zoom, live
  aircraft drawn where they actually are. No map SDK, no tile server.
- **Follow a flight** by IATA number (`UA123`), its flight date, and optional origin/destination
  airports; the app maps the airline to its ICAO callsign (`UAL123`) and matches it against a live
  ADS-B snapshot.
- **Progress, altitude, speed, remaining distance** along the great circle, with a
  **route-unknown** state when you skip the airports and an **off-route** warning when the matched
  aircraft is more than 400 km off your line (a callsign is not route-unique).
- **Liquid Glass UI** — real backdrop blur (Haze) plus a four-pass edge treatment: tint, refraction
  band, specular rim, drop shadow.
- **Share a flight** from the detail screen as plain text: the route, the progress and the telemetry
  the feed proves, and nothing it does not.
- Flights and Voyage history persist locally. Foreground refreshes adapt to the provider's quota
  and cooldown headers; manual refresh never bypasses a cooldown.

## Tech stack

| | |
|---|---|
| Language | Kotlin 2.1.10, single-activity, `minSdk 26` / `targetSdk 36` |
| UI | Jetpack Compose (BOM 2025.06.00), Material 3, no navigation library — a sealed `Screen` type |
| State | `ViewModel` + `StateFlow`, manual DI, no Hilt |
| Glass | [Haze](https://github.com/chrisbanes/haze) 1.6.10 for blur, hand-rolled rim/refraction drawing in `ui/Glass.kt` |
| Maps | None. `geo/Globe.kt` (orthographic) + `ui/FlightMap.kt` (Web Mercator), pure Canvas + math |
| Network | `HttpURLConnection` + `org.json`, no Retrofit/OkHttp |
| Storage | One JSON file via `FlightStore`; datasets are `|`-delimited assets parsed in ~8 ms |
| Build | AGP 8.10.1, Gradle 8.13 |

## Data

- **Live positions:** [adsb.lol](https://www.adsb.lol/) only, under
  [ODbL 1.0](https://opendatacommons.org/licenses/odbl/1-0/). Anonymous requests batch followed
  callsigns and numeric-padding aliases at `https://api.adsb.lol/v2/callsign/{callsigns}`;
  allowance is 500 requests/day per public IP, shared across that IP. Coverage is best-effort,
  with known regional gaps and no guarantee or fallback. See `docs/DATA-SOURCES.md` for field
  conversion, freshness, attribution and the ODbL derivative-database release gate.
- **Airports:** [OurAirports](https://ourairports.com/data/) (public domain), ~9,000 with IATA codes.
- **Airlines:** [Wikidata](https://www.wikidata.org) (CC0), ~1,100 with IATA→ICAO pairs.
- Airline logos are **not** included: the IATA code is rendered as a badge instead.

## Build

```bash
./gradlew :app:assembleDebug          # app/build/outputs/apk/debug/app-debug.apk
./gradlew :app:testDebugUnitTest      # geo, globe and dataset-parser tests
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Requires JDK 17 and `local.properties` pointing at your SDK (`sdk.dir=...`). Regenerating the
datasets needs Python 3 and network access — the commands live in `docs/DATA-SOURCES.md`.

## Status

Routes are typed by hand; there is no schedule source, API key or backend proxy. Live positions
older than 60 seconds or missing coordinates are not plotted as current; a fresh position with
unknown ground status is **POSITION ONLY**, not an invented airborne verdict. Existing saved
flights and Voyage entries remain local. Direct requests reveal queried callsigns, IP address and
User-Agent to adsb.lol, not private histories, airport searches or device location; see `PRIVACY.md`.
Legacy untagged last-heard hints are deliberately invalidated, not relabelled as adsb.lol data;
the next successful refresh writes a provider-tagged cache. Saved flights and Voyage are unchanged.

Commercial use is permitted by ODbL 1.0, subject to its conditions. Before release, review
derivative-database obligations and the published transformation method described in
`docs/DATA-SOURCES.md`; this documentation is not legal clearance. Runtime and release evidence
must be checked separately; see `docs/ROBUSTNESS.md` and `docs/RELEASE.md`.

Project: [github.com/dragmakex/skyage](https://github.com/dragmakex/skyage).
