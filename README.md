# Dead Sober

A Material 3 Expressive Android compass that points straight to the nearest liquor store.

The name is a riff on dead reckoning, the old trick of navigating with no landmarks, just a heading and a distance. That's the whole app. It started with a late-night street photo of a phone pointing down a dark sidewalk with nothing on screen except a glowing needle, `126ft`, and a redacted `TAP TO REVEAL` bar. Dead Sober takes that joke completely seriously and wraps a fast, offline-first navigation engine around it.

## Download

Grab `dead-sober-<version>.apk` from the [latest release](https://github.com/shouryadixitisverycool/dead-sober/releases/latest) and open it on your phone. It needs Android 8.0 or newer, and you'll have to allow installs from your browser or file manager the first time.

## Screenshots

### The compass

Follow the needle blind, or tap the censor bar to unmask the spot, its address, and walking ETA (spots are assumed open; accented badges appear only when a spot is closing soon or closed).

![Dead Sober compass in mystery mode and revealed mode](docs/screenshots/compass_showcase.png)

### Four-step Material 3 onboarding

Drag the living compass dial on page one, pick your default quest and distance units, test Mystery Mode on page three, and launch with live GPS or a simulated demo city.

![Dead Sober Material 3 Expressive onboarding](docs/screenshots/onboarding_showcase.png)

## Why it feels fast (and works in airplane mode)

- **Automatic spatial cache.** Nearby places are cached silently in Room quantized into 0.05-degree (~5.5 km) grid cells with category bitmasks. Each spot takes about 96 bytes of fixed row overhead plus venue text, and LRU eviction trims old cells automatically to the `CACHE LIMIT` you pick in Settings (5, 15, or 25 MB; 15 MB default).
- **4.8 KB starter atlas.** A gzipped seed atlas of 144 curated venues across 6 demo cities (NYC East Village, London Soho, Tokyo Shibuya, San Francisco Mission, Chicago West Loop, Austin 6th Street) lets you try the full compass immediately indoors or with no network. Once real Overpass data covers a cell, seed rows step aside automatically.
- **No API keys, no Play Services.** Regional 5 km, 15 km, and 30 km offline packs pull straight from OpenStreetMap Overpass mirrors (`overpass-api.de`, `overpass.kumi.systems`, `maps.mail.ru`) with automatic failover and response size guards. Location runs on Android's native `LocationManager`, so Dead Sober runs cleanly on stock Android, GrapheneOS, and de-Googled builds.
- **Offline opening hours.** A pure-Kotlin OSM `opening_hours` evaluator handles `24/7`, weekday overrides, overnight spans past midnight, merged contiguous windows, 45-minute closing-soon badges, and per-city demo timezones without touching the network.
- **Real compass physics.** Tilt-compensated `TYPE_ROTATION_VECTOR` fusion (with accelerometer + magnetometer fallback), True North correction via `GeomagneticField`, an unbounded critically damped spring solver so crossing 359/0 degrees never spins backward, alignment lock (8 deg enter / 12 deg exit), and 25 m / 45 m arrival hysteresis.
- **Material 3 Expressive.** Android 12+ Dynamic Color alongside three handcrafted fallback palettes (Warm Amber Dark, Warm Amber Light, and true-black AMOLED Night), `graphics-shapes` scalloped polygons, tabular numerals (`tnum, lnum`) on every live readout, and an adaptive vector launcher icon with a themed monochrome layer.

## Haptics you can navigate by

You should be able to find the door with the phone in your pocket. Every event has its own signature, built from Android's `VibrationEffect.Composition` primitives (click, tick, low tick, quick rise, quick fall, thud, spin).

- **Bezel detents.** Turning the phone plays a light tick every 15 degrees, a firmer detent on E, S, and W, and a double pulse on North. A fast turn that crosses several marks in one sensor sample plays only the strongest one.
- **Lock-on.** When the needle lines up with the target, a rise, click, and thud confirm it once. Cooldowns stop it from stuttering at the edge of the lock band.
- **Proximity heartbeat.** Between 150 m and 25 m, while you're facing within 20 degrees of the target, a two-beat pulse plays and gets stronger and faster as you close in. It goes from every 3.4 s to about every 1.5 s at 30 m.
- **Arrival.** A five-pulse flourish, followed by a short quiet window so ambient ticks don't step on it.
- **Everything else.** Mystery reveal and hide, category picks, unit toggles, switches (rising on, falling off), page settles in onboarding, offline pack downloads, calibration, and errors each have their own pattern.

Phones without a given primitive fall back to the nearest one they support. Phones without composition support at all, or running below Android 12, get an amplitude waveform with the same rhythm.

The `HAPTICS` row in Settings picks the feel: Off, Subtle, Balanced (the default), or Crisp. Tapping an option plays a preview at that strength, even if haptic guidance is switched off.

## Switchable quests

Liquor stores are the default. Tap the category pill to pick a different quest:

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
  model/              Pure Kotlin geo math, distance formatting, haptic intensity, and module contracts
  sensors/            Sensor fusion, circular spring solver, native LocationManager, haptic engine
  data/               Room spatial cache, Overpass mirrors, opening_hours evaluator, offline packs
  designsystem/       Material 3 Expressive palettes, WCAG contrast checks, shapes, motion, shared UI
feature/
  onboarding/         4-step interactive onboarding pager with drag-to-spin hero dial
  compass/            Cached Canvas dial, mystery reveal bar, category and settings sheets
```

## Building and testing

Requires JDK 21 and Android SDK 36 (`compileSdk = 36`, `targetSdk = 36`, `minSdk = 26`).

```bash
# Run unit tests across all 7 modules (168 test cases, including multi-SDK Robolectric checks)
./gradlew :core:model:test testDebugUnitTest

# Render Compose screenshots locally (adds 18 screenshot and semantics tests)
DEADSOBER_SCREENSHOTS=1 ./gradlew :feature:onboarding:testDebugUnitTest :feature:compass:testDebugUnitTest

# Assemble the debug APK
./gradlew assembleDebug

# Assemble a signed, R8-minified release APK
DEADSOBER_KEYSTORE_PROPERTIES=/path/to/keystore.properties ./gradlew assembleRelease
```

The keystore properties file holds `storeFile`, `storePassword`, `keyAlias`, and `keyPassword` and never goes in the repo. A relative `storeFile` resolves against the properties file's folder. Without `DEADSOBER_KEYSTORE_PROPERTIES`, `assembleRelease` still runs R8 but leaves the APK unsigned. CI runs that unsigned R8 build on every PR, so R8 errors like missing classes fail the PR instead of the release. If the variable is set and the file or any key is missing, the build fails.

Gradle writes `app/build/outputs/apk/release/app-release.apk`. Rename it to `dead-sober-<version>.apk` when you attach it to a GitHub release.

No `.env` files, API keys, or account logins required.
