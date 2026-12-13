package dev.deadsober.feature.compass

import dev.deadsober.core.model.CompassReading
import dev.deadsober.core.model.DemoCity
import dev.deadsober.core.model.GeoMath
import dev.deadsober.core.model.LocationReading
import dev.deadsober.core.model.OfflineStorageStats
import dev.deadsober.core.model.PoiQueryResult
import dev.deadsober.core.model.RankedPoi
import dev.deadsober.core.model.SyncProgress
import dev.deadsober.core.model.UserPreferences

data class CompassUiState(
    val preferences: UserPreferences = UserPreferences(),
    val demoCities: List<DemoCity> = emptyList(),
    val hasLocationPermission: Boolean = false,
    val location: LocationReading? = null,
    val compassReading: CompassReading? = null,
    val queryResult: PoiQueryResult? = null,
    val targetIndex: Int = 0,
    val isTargetRevealed: Boolean = !preferences.mysteryModeDefault,
    val isAligned: Boolean = false,
    val hasArrived: Boolean = false,
    val storageStats: OfflineStorageStats = OfflineStorageStats(0, 0, 0, 0, emptyList()),
    val syncProgress: SyncProgress = SyncProgress.Idle,
    val isRefreshing: Boolean = false,
    val isDownloading: Boolean = false,
    val errorMessage: String? = null,
) {
    val demoCity: DemoCity?
        get() = if (preferences.demoModeEnabled) {
            demoCities.firstOrNull { it.id == preferences.demoCityId } ?: demoCities.firstOrNull()
        } else null
    val canSimulateHeading get() = preferences.demoModeEnabled || compassReading?.hasCompassHardware == false
    val nearby: List<RankedPoi> get() = queryResult?.items.orEmpty()
    val target: RankedPoi? get() = nearby.getOrNull(targetIndex)
    val headingDegrees get() = GeoMath.normalizeAngle360(compassReading?.headingDegrees ?: 0f)
    val targetBearingDegrees get() = GeoMath.normalizeAngle360(target?.bearingDegrees ?: 0f)
    val relativeBearingDegrees get() = GeoMath.shortestAngularDeltaDegrees(headingDegrees, targetBearingDegrees)
}
