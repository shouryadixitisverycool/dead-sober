package dev.trueproof.core.model

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

data class PoiQueryResult(
    val items: List<RankedPoi>,
    val freshness: DataFreshness,
    val isOffline: Boolean,
    val lastSyncedEpochMs: Long?,
)

interface CompassEngine {
    val readings: Flow<CompassReading>
    fun updateLocationForDeclination(point: GeoPoint)
    fun setTrueNorthEnabled(enabled: Boolean)
    fun setSimulatedHeading(degrees: Float?)
}

interface LocationEngine {
    val locations: Flow<LocationReading>
    fun getLastKnownLocation(): LocationReading?
    fun setSimulatedLocation(point: GeoPoint?)
    fun hasLocationPermission(): Boolean
}

interface HapticGuidanceController {
    fun onTargetAlignedLock()
    fun onCardinalDetent()
    fun onMysteryReveal()
    fun onTargetArrived()
    fun onCategorySelect()
    fun setEnabled(enabled: Boolean)
}

interface OpeningHoursEvaluator {
    fun evaluate(openingHoursRaw: String?, epochMillis: Long = System.currentTimeMillis()): OpeningStatus
}

interface PoiRepository {
    fun observeNearestPois(
        origin: GeoPoint,
        category: PoiCategory,
        openNowOnly: Boolean = false,
        radiusMeters: Double = 15_000.0,
        limit: Int = 25,
    ): Flow<PoiQueryResult>

    suspend fun refreshNearby(
        origin: GeoPoint,
        radiusMeters: Double = 5_000.0,
        forceNetwork: Boolean = false,
    ): Result<Int>

    suspend fun ensureSeedLoaded()

    fun availableDemoCities(): List<DemoCity>
}

interface OfflinePackManager {
    val storageStats: Flow<OfflineStorageStats>
    val syncProgress: StateFlow<SyncProgress>

    suspend fun downloadRegionPack(
        name: String,
        center: GeoPoint,
        radiusKm: Int,
    ): Result<OfflineRegionPack>

    suspend fun deletePack(packId: String)

    suspend fun clearAllCachedData()

    suspend fun enforceStorageBudget(budgetMb: Int)

    fun scheduleBackgroundPrefetch(origin: GeoPoint)
}

interface PreferencesRepository {
    val preferences: Flow<UserPreferences>
    suspend fun update(transform: (UserPreferences) -> UserPreferences)
}
