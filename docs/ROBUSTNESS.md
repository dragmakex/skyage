# Robustness

Defined behaviour for the cases in `SPEC.md` §7. The adsb.lol migration passed 170 JVM tests;
the debug app also followed a real aircraft on the API 37 emulator. The exact checks and limits
are recorded in `docs/RELEASE.md`. Pure provider helpers live in `data/AdsbLolClient.kt`;
unit tests do not establish regional coverage or production availability.

| # | Case | Defined behaviour | Source / test references |
| --- | --- | --- | --- |
| 1 | No network | Keep last-seen hints, not a claim of current positions; show the connection notice. | `FeedNoticeTest`, `AdsbLolClientTest`; device recheck required |
| 2 | DNS failure | Connection notice; failures must not erase persisted hints or fabricate current fixes. | `FeedNoticeTest`; device recheck required |
| 3 | 429 / quota spent | Respect remaining/reset/retry headers; cooldown survives force refresh. A spent allowance blocks until reset or a 15-minute fallback. Batch followed callsigns and aliases within 500 requests/day per public IP. | `pollIntervalMs`, `FeedRefusalTest`, `PollIntervalTest`, `AdsbLolClientTest` |
| 4 | Malformed aircraft object | Normalize independent fields; missing or invalid coordinates remove the position, not the aircraft identity. No estimated-position fallback. | `stateFromAircraft`, `decodeSnapshot`, `FeedRowTest` |
| 5 | Missing, corrupt or foreign file | Store guard returns the empty store on missing/read/decode failure; staged writes avoid truncating the followed list. Preserve existing followed flights and trips during provider migration. | `StoreReadTest`, `StoreWriteTest`, `SeenCacheTest`, `VoyageTest`; followed-list JSON decoding gap below |
| 6 | Clock skew / old position | Convert response epoch milliseconds and age seconds correctly; only position ages 0–60 seconds inclusive are live, including transport lag. Cached hints retain their original timestamp. | `stateFromAircraft`, `FeedRowTest`, `NoSignalCopyTest` |
| 7 | Aircraft with no position | Retain aircraft identity, but no current marker, progress or distance; do not persist a missing/stale position to the last-seen cache. `lastContact` describes position time when positioned, otherwise last-message time. | `stateFromAircraft`, `FeedRowTest`, `SeenCacheTest`, `LiveStatsTest` |
| 8 | Ground evidence missing or present | Numeric barometric altitude means airborne; `"ground"` means on ground; absent evidence stays nullable. A fresh positioned unknown-ground aircraft is `POSITION ONLY`. Cache `?` preserves unknown; old `0`/`1` flags remain readable. Do not infer a landing from unknown ground state. | `FeedRowTest`, `PhaseTest`, `ArrivedTest`, `LiveStatsTest`, `SeenCacheTest` |
| 9 | Zero-length route | No progress or distance; count one visited airport and avoid division by zero. | `VoyageTest`, `GeoTest` |

`callsignAliases` supplies numeric-padding variants; `AdsbLolClientTest` uses a fake transport for
query batching, requested-set caching and cooldown behaviour. All listed test suites passed in
the migration run. Coverage is best-effort with known regional gaps; no unit test can establish
live coverage or availability.

Last-seen provenance is explicit: `last-seen.dat` begins with `# adsb.lol`. Untagged legacy caches
are ignored and replaced after a successful refresh, rather than relabelling earlier positions;
followed flights and Voyage history are unaffected. `SeenCacheTest` covers provenance and unknown
ground flags; `hasFreshPosition` and `PhaseTest` cover fresh-position and POSITION ONLY decisions.

## Gaps, stated rather than hidden

- **Row 5: the JSON *shape* of `flights.json` is not decoded in a test.** `org.json` is a stub on the
  JVM test classpath and adding the real jar would be a new dependency. What the truncation and the
  foreign field actually throw is therefore stood in for by a throwing decoder in `StoreReadTest`,
  which pins the half that decides the outcome: a decode that throws — for any reason — yields the
  empty store instead of a failed launch, and a missing file is not decoded at all. The seen-cache
  and trip-log decoders, which are plain Kotlin, are driven with real malformed input instead.
- **The two text fields on the follow form report no accessible name in the dump.** The caption
  above each field is a static `Text`, and an `EditText` node with neither `text` nor `content-desc`
  is announced as an unlabelled edit box. The icon controls were fixed this pass; a field is not the
  same problem, because a `contentDescription` on an editable node can replace the value TalkBack
  reads back to the user, and this host cannot hear TalkBack. Named here instead of guessed at.
  Tried and reverted, so the next pass does not repeat it: `Modifier.semantics { contentDescription
  = label }` on the `BasicTextField` — and on the `OutlinedTextField` before it — does not land on
  the editable node. The dump shows the `EditText` with `content-desc=""` and a same-bounds `View`
  *inside it* carrying `Flight number`, which names nothing a screen reader focuses. What actually
  labels a Compose text field needs a TalkBack run, not another guess.
- **The bundled datasets are the other half of row 5, and they fail at build time instead.**
  `DatasetParserTest` parses the exact files that ship, so a truncated or foreign `airports.dat`
  cannot reach a device; if one did, `BundledData` would throw and the app would sit with an empty
  sheet and no words.

## Historical emulator observations — not current migration evidence

The notes below predate the provider migration. All previous-provider-specific runtime and quota
evidence is stale and cannot establish adsb.lol behaviour. The old transport's row, retry and
credit-budget assertions have been replaced above, not reused as proof. The remaining UI/store
observations are historical too: they must be rechecked before claiming current behaviour.
Sizes and timings live in `docs/RELEASE.md`; no new emulator checks were run for this update.

- **200 % font scale** (`settings put system font_scale 2.0`): every screen was dumped with
  `uiautomator` and every text node was present at 200 % — home peek (`Skyage` 62 → 105 px tall,
  `Flights`/`1 tracked`, both icon buttons), the follow form (`FLIGHT NUMBER`, the field, the
  hint, `FROM`/`TO`, `Optional`, `Follow flight`), Voyage with three seeded trips (filter pills,
  all five totals, the dated-by line, each visit row) and the flight detail (`NO SIGNAL`, airline,
  `LHR`/`JFK`, cities, `9%`, `5,014 km to go`, the no-signal paragraph) in portrait *and*
  landscape. Text that the fold cuts in landscape is inside a `verticalScroll` column (form, detail)
  or a `LazyColumn` (Voyage), not clipped by a fixed height.
- **48 dp targets**: measured from node bounds at density 420 — each icon-only control is a
  126 × 126 px clickable node (48 dp) with the 24 dp icon inside it, and the sheet's `Voyage` and
  `Follow a flight` buttons likewise (e.g. `[775,2251][901,2377]`).
- **Content descriptions**: every icon-only control has one (`Back`, `Refresh`, `Voyage`,
  `Follow a flight`, `Stop following`), and it now sits on the node a screen reader moves focus to
  rather than on the `Icon` inside it — an unnamed clickable node is WCAG 4.1.2 no matter what its
  child says. Measured from the dump on the release build: on the home screen all three clickable
  nodes report their own `content-desc` (`Refresh` `[892,190][1018,316]`, `Voyage`
  `[775,2251][901,2377]`, `Follow a flight` `[912,2251][1038,2377]`), each 126 × 126 px = 48 dp at
  density 420; on the follow form `Back` and `Close` report theirs on the 48 dp node too. What
  TalkBack actually says, and in what order, is still not driven here — that needs a human.
- **TalkBack order** on the detail screen follows the composition order — verdict badge, route,
  progress, live stats, then the explanation. Not driven with TalkBack itself: that needs a human.
- **Process death restores the followed list.** Followed `UA123` through the form on
  `emulator-5554`, then `am force-stop com.skyage.app` (pid 27265 gone) and a cold `am start`
  (new pid 29479, so no process state survived). The sheet came back with `1 tracked` and the row
  `NO SIGNAL / UA / UA123 / United Airlines / Route unknown`, decoded from `files/flights.json`.
  `am kill` is not the command for this: it leaves a package alone while its task still holds the
  activity, so the pid never changed and nothing was proved. The flight was unfollowed afterwards.
- **Contrast** was sampled from screenshots inside our own window, cross-checked against the node
  bounds from the dump, and re-derived from the colour alphas independently. The two grey label
  roles failed AA and were raised: secondary 4.04:1 → 5.20:1 over the globe and 4.15:1 → 5.23:1
  over the sheet; tertiary 4.61:1 and 5.11:1 after the change, from about 2.5:1 before it (that
  one is arithmetic only — the old colour was already gone when it was measured). 11 sp is small
  text, so both need the full 4.5:1. `Label` measures 17.55:1, and the accent is 5.10:1 over the
  night backdrop by the same arithmetic.
