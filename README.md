# TrueProof

A Material 3 Android compass that points straight to the nearest liquor store.

Inspired by that late-night street photo of a phone pointing down a dark sidewalk with nothing on screen except a needle, `126ft`, and a redacted `TAP TO REVEAL` bar. TrueProof takes that single joke seriously and builds a fast, offline-first navigation tool around it.

## What it does

- **Points without nagging.** Open the app and the needle locks onto the closest liquor store. No map clutter, no account wall, no API keys.
- **Mystery mode.** Venue names stay redacted behind a segmented `TAP TO REVEAL` bar by default. Walk blind for the fun of it, or tap to unmask the name, open status, walking ETA, and address.
- **Switchable quests.** Defaults to liquor stores, with one-tap switches for bars and pubs, breweries, wine shops, late-night food, coffee, and corner stores.
- **Works in airplane mode.** Spatial grid tiles in Room keep roughly 80 bytes per place. A tiny bundled seed atlas gets you running on cold start, and downloadable 5 km, 15 km, or 30 km regional packs pull straight from OpenStreetMap Overpass mirrors while staying under a strict LRU storage cap (15 MB default).
- **Real compass math.** Tilt-compensated sensor fusion (`TYPE_ROTATION_VECTOR` with accelerometer + magnetometer fallback), True North correction via `GeomagneticField`, circular spring smoothing so the needle never spins backward across 360 degrees, and subtle haptic lock-on ticks when you face dead ahead.
- **Material 3 Expressive.** Dynamic Color on Android 12+, warm Amber Proof and AMOLED Night fallback palettes, tabular numerals on every live readout, and a choreographed 4-step onboarding flow.

## Architecture

TrueProof is split into focused Gradle modules so sensor physics, offline storage, design tokens, and screens stay independent:

```text
app/                  Application shell, navigation, and dependency wiring
core/
  model/              Pure Kotlin geo math, contracts, distance formatting, and domain models
  sensors/            Sensor fusion, circular spring solver, native LocationManager, haptics
  data/               Room spatial grid cache, Overpass multi-mirror client, opening_hours parser, offline packs
  designsystem/       Material 3 Expressive theme, shapes, typography, motion tokens, and shared UI
feature/
  onboarding/         4-step interactive Material 3 onboarding and permission launchpad
  compass/            Live Canvas compass, mystery reveal bar, category sheet, offline manager, settings
```

Zero Google Play Services dependencies. Location runs on Android's built-in `LocationManager`, so the APK runs cleanly on standard Android, GrapheneOS, and de-Googled builds.

## Building locally

Requires JDK 21 and Android SDK 36 (`compileSdk = 36`, `minSdk = 26`).

```bash
# Run unit tests across all modules
./gradlew test testDebugUnitTest

# Build the debug APK
./gradlew assembleDebug
```

No `.env` files or API keys needed. OpenStreetMap Overpass queries run against public mirrors with automatic failover and offline fallback.
