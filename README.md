# TrueProof

A Material 3 Expressive Android compass that points straight to the nearest liquor store.

It started with a late-night street photo of a phone pointing down a dark sidewalk with nothing on screen except a glowing needle, `126ft`, and a redacted `TAP TO REVEAL` bar. TrueProof takes that joke completely seriously and wraps a fast, offline-first navigation engine around it.

## Screenshots

### The compass

Follow the glowing needle blind, or tap the censor bar to unmask the spot, its open status, address, and walking ETA.

![TrueProof compass in mystery mode and revealed mode](docs/screenshots/compass_showcase.png)

### Four-step Material 3 onboarding

Drag the living compass dial on page one, pick your default quest and distance units, test Mystery Mode on the airplane-mode screen, and launch with live GPS or a simulated demo city.

![TrueProof Material 3 Expressive onboarding](docs/screenshots/onboarding_showcase.png)

## Why it feels fast (and works in airplane mode)

- **Compact spatial tiles.** Places live in Room quantized into 0.05-degree (~5.5 km) grid cells with category bitmasks. Each spot takes about 96 bytes of fixed row overhead plus venue text, and LRU eviction keeps cached data under a strict user-configurable cap (15 MB default, 25 MB hard cap) while keeping user-downloaded region packs ahead of loose cells.
- **4.8 KB starter atlas.** A gzipped seed atlas of 144 curated venues across 6 demo cities (NYC East Village, London Soho, Tokyo Shibuya, San Francisco Mission, Chicago West Loop, Austin 6th Street) lets you try the full compass immediately indoors or with no network. Once real Overpass data covers a cell, seed rows step aside automatically.
- **No API keys, no Play Services.** Regional 5 km, 15 km, and 30 km offline packs pull straight from OpenStreetMap Overpass mirrors (`overpass-api.de`, `overpass.kumi.systems`, `maps.mail.ru`) with automatic failover and response size guards. Location runs on Android's native `LocationManager`, so TrueProof runs cleanly on stock Android, GrapheneOS, and de-Googled builds.
- **Offline opening hours.** A pure-Kotlin OSM `opening_hours` evaluator handles `24/7`, weekday overrides, overnight spans past midnight, merged contiguous windows, 45-minute closing-soon badges, and per-city demo timezones without touching the network.
- **Real compass physics.** Tilt-compensated `TYPE_ROTATION_VECTOR` fusion (with accelerometer + magnetometer fallback), True North correction via `GeomagneticField`, an unbounded critically damped spring solver so crossing 359/0 degrees never spins backward, alignment lock haptics (8 deg enter / 12 deg exit), and 25 m / 45 m arrival hysteresis.
- **Material 3 Expressive.** Android 12+ Dynamic Color alongside three handcrafted fallback palettes (Amber Proof Dark, Amber Proof Light, and true-black AMOLED Night), `graphics-shapes` scalloped polygons, tabular numerals (`tnum, lnum`) on every live readout, and an adaptive vector launcher icon with a themed monochrome layer.

## Switchable quests

Liquor stores are the default. One tap on `CHANGE CATEGORY` switches the needle to:

- Liquor Store
- Bar & Pub
- Brewery
- Wine Shop
- Late-Night Bites
- Coffee
- Corner Store

## Module layout

```text
app/                  MainActivity, AppViewModel, edge-to-edge host, adaptive launcher icon
core/
  model/              Pure Kotlin geo math, distance formatting, and module contracts
  sensors/            Sensor fusion, circular spring solver, native LocationManager, haptics
  data/               Room spatial cache, Overpass mirrors, opening_hours evaluator, offline packs
  designsystem/       Material 3 Expressive palettes, WCAG contrast checks, shapes, motion, shared UI
feature/
  onboarding/         4-step interactive onboarding pager with drag-to-spin hero dial
  compass/            Cached Canvas dial, mystery reveal bar, category/offline/settings sheets
```

## Building and testing

Requires JDK 21 and Android SDK 36 (`compileSdk = 36`, `targetSdk = 36`, `minSdk = 26`).

```bash
# Run unit tests across all 7 modules (117 unit tests)
./gradlew :core:model:test testDebugUnitTest

# Render Compose screenshots locally (adds 7 screenshot tests)
TRUEPROOF_SCREENSHOTS=1 ./gradlew :feature:onboarding:testDebugUnitTest :feature:compass:testDebugUnitTest

# Assemble the debug APK
./gradlew assembleDebug
```

No `.env` files, API keys, or account logins required.
