# Robustness

Every case in `SPEC.md` §7 that has to have a defined behaviour, what the app does in it, and the
test that pins it down. A row without a test says so instead of implying one.

Unit tests run off-device (`./gradlew --offline -q :app:testDebugUnitTest`); the device notes come
from `emulator-5554` (Pixel_10, 1080×2424, density 420).

| # | Case | What the app does | Pinned by |
| --- | --- | --- | --- |
| 1 | No network | The sheet keeps the last known fix and says `Can't reach the live feed. Check your connection.` above the list. Nothing is claimed to be current, and the notice is marked as an error so the sheet draws the lost-feed mark rather than treating it like a refused save. | `FeedNoticeTest.unreachableHostSendsTheUserToTheConnection`, `everyFailedRefreshIsMarkedAsAnError`; seen on the release build with Wi-Fi and data off |
| 2 | DNS failure | Same sentence and same state as no network: to the user it is one thing. One retry two seconds later, because an answer cached negative during a Wi-Fi/LTE handoff clears almost immediately. | `FeedNoticeTest.unreachableHostSendsTheUserToTheConnection` |
| 3 | 429 / quota spent | The feed's own words (`Live feed limit reached. Try again later.`), never the connection sentence, and **no retry**: a second ask costs another credit and hears the same refusal. The poll interval backs off to 15 minutes once the remaining-credit header says the day is spent (5 minutes below 150, 1 minute above). | `FeedRefusalTest.aSpentQuotaNamesItselfAndStopsAskingSoOften` pins the 429 → sentence → 15-minute interval chain, `anyOtherBadStatusIsTheServersAndKeepsTheBudgetCount` that a 503 does not claim the budget, plus `FeedNoticeTest.aServerThatAnsweredKeepsItsOwnWords`, `aRefusedRequestIsNotWorthRetrying`, `PollIntervalTest.*` |
| 4 | Malformed feed row | A truncated row is dropped; a null or wrongly typed field costs that field, not the aircraft, because losing a real fix over one bad column is worse than showing the columns that are known. | `FeedRowTest.aTruncatedRowIsSkippedRatherThanRead`, `aWronglyTypedFieldCostsThatFieldAndNotTheRow` |
| 5 | Missing, corrupt or foreign file | Every store read goes through one guard that returns the store's empty value: a flight list, a trip log or a seen-cache that is missing, unreadable or will not parse costs the data in it and never the app. Writes go to a staged file and are renamed over the target, so a kill mid-write cannot truncate the followed list. | `StoreReadTest.*` (the guard, for all three stores), `SeenCacheTest.a truncated or foreign line is skipped, not fatal`, `VoyageTest.malformed lines are skipped, not fatal` / `a half written line at the end is dropped, not fatal`, `StoreWriteTest.*`. The JSON *shape* of the followed list is not decoded in a test — see the gap note below. |
| 6 | Clock skew | A fix stamped in the future is never described as today: it falls to the dated form (`on 7 Nov at 13:51Z`), so a skewed clock reads as an old fix instead of a fresh one. | `NoSignalCopyTest.a fix dated in the future is not claimed as today`, `a fix from yesterday says so`, `an older fix names the day` |
| 7 | Aircraft with no position | The aircraft is kept (it can still be on its way) but reports no fix: no marker, no progress, no distance — and it is not written to the seen cache, so it cannot become a stale position later. | `FeedRowTest.anAircraftWithNoPositionIsKeptButReportsNoFix`, `SeenCacheTest.a flight with no position is not written`, `LiveStatsTest.aFixWithNothingReportedProducesNoCellsAtAll` |
| 8 | On-ground aircraft | `ON GROUND` badge, and the two cells an on-ground aircraft cannot report (altitude, vertical rate) are absent rather than dashed; touching down at the destination is `LANDED`, on the ground elsewhere is not. | `LiveStatsTest.anOnGroundFixWithNoAltitudeShowsOnlyWhatItKnows`, `ArrivedTest.*`, `PhaseTest.*` |
| 9 | Zero-length route | A route whose two ends are the same point has no progress and no distance: it counts as one airport visited, not two, and nothing divides by zero. | `VoyageTest.a trip that starts and ends at the same airport is one airport, no distance`, `GeoTest.degenerate route has no progress` |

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

## Checked on the emulator

Sizes and timings live in `docs/RELEASE.md`; these are the accessibility checks from this pass.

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
