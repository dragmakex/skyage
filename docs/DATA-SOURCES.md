# Data sources

Everything the app ships is either public domain, CC0, or the OpenSky Network under their terms.
No asset is extracted from another app.

| What | Where it ships | Source | Licence |
| --- | --- | --- | --- |
| Airports (name, IATA/ICAO code, city, country, coordinates) | `app/src/main/assets/airports.dat` | [OurAirports](https://ourairports.com/data/) — `airports.csv` + `countries.csv` | Public domain |
| Airlines (name, IATA → ICAO designator) | `app/src/main/assets/airlines.dat` | [Wikidata](https://www.wikidata.org) SPARQL: airlines with P229 (IATA) and P230 (ICAO) | CC0 |
| Live aircraft positions | fetched at runtime from `https://opensky-network.org/api/states/all` | [OpenSky Network](https://opensky-network.org) | See their [terms](https://openskynetwork.org/about/terms-of-use) — commercial use needs a licence, research use requires a citation |
| Airline marks | *not shipped* | — | Airline logos are trademarks; the UI shows the IATA code in a tile instead |
| Globe plate | `app/src/main/assets/globe_plate.jpg` (2048×1024, 208 KB) | [NASA GIBS](https://gibs.earthdata.nasa.gov/) — Blue Marble Next Generation, the MODIS 500 m mosaic, equirectangular (EPSG:4326) tiles at level 3 | Public domain (NASA imagery, no copyright); credit **NASA EOSDIS GIBS / Blue Marble Next Generation**. The same file is warped onto the route map for its land/sea split — one plate, one licence |
| Voyage page grain | `app/src/main/assets/passport_grain.jpg` (1024×600, 236 KB) | [ambientCG Paper001](https://ambientcg.com/view?id=Paper001), a scanned white paper — colour map only, stretched to full contrast by `tools/BuildPassport.java` and drawn at 6 % alpha | CC0 1.0 (ambientCG, Lennart Demes); no attribution required, credited here anyway |
| Voyage page postmark | *not shipped* — drawn in `ui/Postmark.kt` | Generated: two rings and two lines of type, tilted, in the page's stamp ink. Nothing is scanned, so no one else's ink and no file to decode | — |
| Empty-state mark | `app/src/main/assets/night_mark.png` (1000×500, 185 KB) | [NASA GIBS](https://gibs.earthdata.nasa.gov/) — Earth at Night (2012, VIIRS, Suomi NPP) `VIIRS_CityLights_2012`, level 3 of the 500 m equirectangular matrix, cropped around Europe and the Mediterranean by `tools/BuildMarks.java`. Desaturated to a blue cast and faded top and bottom at build time, so it reads as a horizon of lights rather than a photograph | Public domain (NASA imagery, no copyright); credit **NASA EOSDIS GIBS / Earth at Night (VIIRS, Suomi NPP)** |
| Lost-feed mark | `app/src/main/assets/night_world.png` (1200×440, 103 KB) | The same NASA GIBS product and the same tool, at a wider window: the whole lit world from 55° S to 78° N, downscaled so the lights are averaged and then given the contrast they lose. Shown only when the feed cannot be reached, above the sentence that says so | Public domain (NASA imagery, no copyright); credit **NASA EOSDIS GIBS / Earth at Night (VIIRS, Suomi NPP)** |

## Regenerating the bundled datasets
```bash
curl -sSL -o tools/raw/ourairports.csv https://davidmegginson.github.io/ourairports-data/airports.csv
curl -sSL -o tools/raw/ourairports_countries.csv https://davidmegginson.github.io/ourairports-data/countries.csv
curl -sS -A 'Skyage/0.1' -H 'Accept: application/sparql-results+json' \
  --data-urlencode query@tools/airlines.rq https://query.wikidata.org/sparql \
  -o tools/raw/wikidata_airlines.json
python3 tools/build_dataset.py
```

`tools/build_dataset.py` writes the `|`-delimited files and prints the row counts; the column order
is documented in `data/DatasetParser.kt` and asserted by `DatasetParserTest`.

Choosing rows:

* **Airports** — every OurAirports entry with a three-letter IATA code (what a user can type).
  `relevance` is derived: `large_airport` 300, `medium_airport` 200, `small_airport` 100, plus 50 for
  scheduled airline service, so hubs rank above grass strips in search. OurAirports carries no
  timezone, and the app does not display one.
* **Airlines** — one row per IATA designator, keeping the ICAO prefix that turns `UA123` into the
  ADS-B callsign `UAL123`. Where several Wikidata items share a code (Ted vs United, Song vs Delta)
  the entry with the most sitelinks wins; airlines without an English label (Korean Air) fall back
  to another latin-script label rather than a bare Q-id.

## Regenerating the bundled plate

The globe plate is stitched from 50 NASA GIBS tiles and downscaled at build time — never on the
device. Tiles are cached in `tools/raw/` (gitignored), so the command is cheap to re-run:

```bash
java tools/BuildPlates.java     # writes app/src/main/assets/globe_plate.jpg
```

It is left at 2048×1024 because the disc can be zoomed: at the default zoom the plate is decoded
well above the drawn diameter, and past ~4× the disc goes soft rather than costing 30 MB of bitmap.

## Regenerating the empty-state and lost-feed marks

```bash
java tools/BuildMarks.java     # writes night_mark.png and night_world.png
```

The same GIBS tiles, the city-lights product instead of the day plate: Earth at Night (VIIRS, Suomi
NPP) cached in `tools/raw/gibs-night/` (gitignored). The tool crops a window over Europe and the Mediterranean for
the empty state, and the whole lit world for a lost feed, then drops the plate's warm colour for a
cool luminance — the city lights are amber, and this app has exactly one accent — and bakes a soft
fade into the alpha channel so the band dissolves at its top and bottom edges instead of ending on a
rectangle. Posterising to 15 levels costs nothing at the opacity it is drawn and keeps the two files
at 288 KB together instead of 800 KB.

## Regenerating the Voyage page grain

```bash
java tools/BuildPassport.java     # writes app/src/main/assets/passport_grain.jpg
```

It downloads the ambientCG scan into `tools/raw/ambientcg/` (gitignored) and maps the scan's grey
onto a fixed mean and spread, so the fibres survive being drawn at 6 % over the navy backdrop. The
map is per-pixel, which keeps the source tile tileable; `ui/Imagery.kt` repeats one tile with an
`ImageShader` instead of shipping a plate the size of a screen.

## Attribution in the app

`HomeScreen` renders a `DataCredit` line at the foot of the flight list (and under the empty
state), naming OpenSky, NASA GIBS, OurAirports and Wikidata. It is `Sky.FinePrint` at 11 sp rather
than `SecondaryLabel`, because the 60 % blue measures 4.35:1 over the sheet and a licence line under
4.5:1 is not an attribution. Measured on the emulator: 6.9:1. OpenSky also asks research users to
cite (the citation lives in this file, not in the app, because it is a paragraph):

> Matthias Schäfer, Martin Strohmeier, Vincent Lenders, Ivan Martinovic and Matthias Wilhelm.
> "Bringing Up OpenSky: A Large-scale ADS-B Sensor Network for Research".
> In Proceedings of the 13th IEEE/ACM International Symposium on Information Processing in Sensor
> Networks (IPSN), pages 83–94, April 2014.

## Live data caveats

ADS-B positions are radio observations: they can lag, drift, or go missing, and they say nothing
about schedules, gates or delays. The app only claims what the feed proves, which is why progress
is withheld when the aircraft is more than 400 km off the great-circle route.
