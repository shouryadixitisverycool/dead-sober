package dev.deadsober.core.model

import kotlinx.serialization.Serializable

enum class SensorAccuracy {
    UNRELIABLE,
    LOW,
    MEDIUM,
    HIGH,
}

data class CompassReading(
    val headingDegrees: Float,
    val rawHeadingDegrees: Float,
    val magneticDeclinationDegrees: Float,
    val isTrueNorth: Boolean,
    val pitchDegrees: Float,
    val rollDegrees: Float,
    val accuracy: SensorAccuracy,
    val hasCompassHardware: Boolean = true,
    val timestampNanos: Long = 0L,
)

data class LocationReading(
    val point: GeoPoint,
    val accuracyMeters: Float,
    val speedMetersPerSecond: Float? = null,
    val provider: String,
    val timestampEpochMs: Long,
    val isSimulated: Boolean = false,
)

data class DemoCity(
    val id: String,
    val name: String,
    val subtitle: String,
    val point: GeoPoint,
)

enum class DataFreshness {
    LIVE,
    CACHED_FRESH,
    CACHED_STALE,
    BUNDLED_SEED,
    EMPTY,
}

data class OfflineRegionPack(
    val id: String,
    val name: String,
    val center: GeoPoint,
    val radiusKm: Int,
    val poiCount: Int,
    val estimatedBytes: Long,
    val downloadedAtEpochMs: Long,
    val expiresAtEpochMs: Long,
)

data class OfflineStorageStats(
    val totalPois: Int,
    val totalCells: Int,
    val estimatedBytes: Long,
    val budgetBytes: Long,
    val packs: List<OfflineRegionPack>,
)

sealed interface SyncProgress {
    data object Idle : SyncProgress
    data class Downloading(
        val regionName: String,
        val progressFraction: Float,
        val statusMessage: String,
    ) : SyncProgress

    data class Completed(
        val poiCount: Int,
        val fromCache: Boolean,
    ) : SyncProgress

    data class Failed(
        val reason: String,
        val hasCachedFallback: Boolean,
    ) : SyncProgress
}

@Serializable
enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
    AMOLED,
}

@Serializable
enum class HapticIntensity(val label: String, val scale: Float) {
    OFF("Off", 0f),
    SUBTLE("Subtle", 0.65f),
    BALANCED("Balanced", 1.0f),
    CRISP("Crisp", 1.25f),
}

@Serializable
data class UserPreferences(
    val onboardingCompleted: Boolean = false,
    val selectedCategory: PoiCategory = PoiCategory.LIQUOR_STORE,
    val distanceUnit: DistanceUnit = DistanceUnit.IMPERIAL,
    val mysteryModeDefault: Boolean = true,
    val openNowOnly: Boolean = false,
    val dynamicColorEnabled: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.DARK,
    val hapticGuidanceEnabled: Boolean = true,
    val trueNorthEnabled: Boolean = true,
    val demoModeEnabled: Boolean = false,
    val demoCityId: String = "nyc_east_village",
    val offlineStorageBudgetMb: Int = 15,
    val autoPrefetchOnWifi: Boolean = true,
    val hapticIntensity: HapticIntensity = HapticIntensity.BALANCED,
)
