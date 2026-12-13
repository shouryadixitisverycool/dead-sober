package dev.trueproof.feature.compass

import dev.trueproof.core.model.CompassReading
import dev.trueproof.core.model.DemoCity
import dev.trueproof.core.model.GeoMath
import dev.trueproof.core.model.LocationReading
import dev.trueproof.core.model.OfflineStorageStats
import dev.trueproof.core.model.PoiQueryResult
import dev.trueproof.core.model.RankedPoi
import dev.trueproof.core.model.SyncProgress
import dev.trueproof.core.model.UserPreferences
import kotlin.math.abs

data class CompassUiState(
    val preferences: UserPreferences = UserPreferences(),
    val demoCities: List<DemoCity> = emptyList(),
    val hasLocationPermission: Boolean = false,
    val location: LocationReading? = null,
    val compassReading: CompassReading? = null,
    val queryResult: PoiQueryResult? = null,
    val targetIndex: Int = 0,
    val isTargetRevealed: Boolean = !preferences.mysteryModeDefault,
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
    val isAligned get() = target != null && compassReading != null && abs(relativeBearingDegrees) <= 8f
}
