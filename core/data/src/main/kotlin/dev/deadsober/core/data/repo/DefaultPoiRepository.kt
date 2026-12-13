package dev.deadsober.core.data.repo

import dev.deadsober.core.data.NetworkStatus
import dev.deadsober.core.data.SpatialGrid
import dev.deadsober.core.data.db.CacheGate
import dev.deadsober.core.data.db.CachePolicy
import dev.deadsober.core.data.db.PoiCacheWriter
import dev.deadsober.core.data.db.PoiEntity
import dev.deadsober.core.data.db.SpatialCellEntity
import dev.deadsober.core.data.db.StorageBudgetEnforcer
import dev.deadsober.core.data.db.DeadSoberDatabase
import dev.deadsober.core.data.hours.OsmOpeningHoursEvaluator
import dev.deadsober.core.data.db.cellKeyOf
import dev.deadsober.core.data.db.loadCells
import dev.deadsober.core.data.db.mergePois
import dev.deadsober.core.data.db.toPoi
import dev.deadsober.core.data.db.touchCells
import dev.deadsober.core.data.osm.PoiRemoteSource
import dev.deadsober.core.data.seed.DemoCities
import dev.deadsober.core.data.seed.SeedAtlasLoader
import dev.deadsober.core.model.DataFreshness
import dev.deadsober.core.model.DemoCity
import dev.deadsober.core.model.GeoBoundingBox
import dev.deadsober.core.model.GeoMath
import dev.deadsober.core.model.GeoPoint
import dev.deadsober.core.model.OpeningHoursEvaluator
import dev.deadsober.core.model.OpeningStatus
import dev.deadsober.core.model.PoiCategory
import dev.deadsober.core.model.PoiQueryResult
import dev.deadsober.core.model.PoiRepository
import dev.deadsober.core.model.PreferencesRepository
import dev.deadsober.core.model.RankedPoi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import java.io.IOException
import java.time.Clock
import java.time.ZoneId

class DefaultPoiRepository internal constructor(
    private val database: DeadSoberDatabase,
    private val remote: PoiRemoteSource,
    private val openingHoursEvaluator: OpeningHoursEvaluator,
    private val seedAtlasLoader: SeedAtlasLoader,
    private val networkStatus: NetworkStatus,
    private val storageBudget: StorageBudgetEnforcer,
    private val cacheWriter: PoiCacheWriter,
    private val cacheGate: CacheGate,
    private val preferences: PreferencesRepository,
    private val clock: Clock = Clock.systemUTC(),
    private val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) : PoiRepository {

    override fun observeNearestPois(
        origin: GeoPoint,
        category: PoiCategory,
        openNowOnly: Boolean,
        radiusMeters: Double,
        limit: Int,
    ): Flow<PoiQueryResult> {
        val box = GeoMath.boundingBoxForRadiusMeters(origin, radiusMeters)
        val cells = SpatialGrid.cellsCovering(box)
        val cellKeys = cells.mapTo(HashSet()) { it.key }
        return combine(
            observeInBox(box, category.bitmask),
            database.offlinePackDao().observeCells(),
            networkStatus.observe().distinctUntilChanged(),
            preferences.preferences,
        ) { entities, allCells, online, prefs ->
            val now = clock.millis()
            val zone = if (prefs.demoModeEnabled) DemoCities.zoneId(prefs.demoCityId) else null
            val candidates = rank(entities, origin, category, radiusMeters, now, zone)
            val visible = if (openNowOnly) candidates.filter { isOpenish(it.openingStatus) } else candidates
            val sorted = visible.sortedWith(
                compareBy<RankedPoi> { rankKey(it) }
                    .thenBy { it.distanceMeters }
                    .thenBy { it.poi.id },
            )
            val limited = if (limit > 0) sorted.take(limit) else emptyList()
            val relevant = if (cellKeys.isEmpty()) {
                emptyList()
            } else {
                allCells.filter { it.cellKey in cellKeys }
            }
            PoiQueryResult(
                items = limited,
                freshness = freshnessOf(candidates, relevant, cellKeys.size, online, now),
                isOffline = !online,
                lastSyncedEpochMs = relevant.maxOfOrNull { it.fetchedAtEpochMs },
            )
        }.onStart {
            if (cellKeys.isEmpty()) return@onStart
            appScope.launch {
                try {
                    database.touchCells(cellKeys, clock.millis())
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // A freshness touch must not fail the query.
                }
            }
        }
    }

    override suspend fun refreshNearby(
        origin: GeoPoint,
        radiusMeters: Double,
        forceNetwork: Boolean,
    ): Result<Int> {
        return try {
            val cells = SpatialGrid.cellsCovering(origin, radiusMeters)
            val now = clock.millis()
            if (!forceNetwork && cacheWriter.cellsAreFresh(cells, now)) {
                database.touchCells(cells.map { it.key }, now)
                val count = database.loadCellPoiCount(cells)
                return Result.success(count)
            }
            if (!networkStatus.isOnline()) {
                return Result.failure(IOException("Offline"))
            }
            val generation = cacheGate.generation()
            val written = fetchCells(cells)
            cacheGate.exclusive {
                if (cacheGate.generation() != generation) {
                    return@exclusive Result.failure(IllegalStateException("Cache was cleared during refresh"))
                }
                val budgetMb = preferences.preferences.first().offlineStorageBudgetMb
                database.poiDao().runInTransaction {
                    cacheWriter.writeCells(cells, written, now)
                    storageBudget.enforceLocked(
                        budgetMb = budgetMb,
                        protectedKeys = cells.mapTo(HashSet()) { it.key },
                        evictProtected = true,
                    )
                }
                Result.success(written.size)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Result.failure(error)
        }
    }

    override suspend fun ensureSeedLoaded() {
        seedAtlasLoader.ensureSeedLoaded()
    }

    override fun availableDemoCities(): List<DemoCity> = DemoCities.all

    private suspend fun fetchCells(cells: List<SpatialGrid.Cell>): List<PoiEntity> {
        if (cells.isEmpty()) return emptyList()
        val chunks = if (cells.size <= SINGLE_REQUEST_CELL_LIMIT) {
            listOf(cells)
        } else {
            SpatialGrid.chunk(cells, TILE_SPAN)
        }
        val allowed = cells.mapTo(HashSet()) { it.key }
        val fetched = ArrayList<PoiEntity>()
        for (chunk in chunks) {
            if (chunk.isEmpty()) continue
            fetched += remote.fetchPois(SpatialGrid.boundsOf(chunk))
        }
        return mergePois(fetched).filter { cellKeyOf(it) in allowed }
    }

    private suspend fun DeadSoberDatabase.loadCellPoiCount(cells: List<SpatialGrid.Cell>): Int {
        return loadCells(cells.map { it.key }).sumOf { it.poiCount }
    }

    private fun observeInBox(box: GeoBoundingBox, mask: Int): Flow<List<PoiEntity>> {
        if (box.minLon <= box.maxLon) {
            return observeSlice(box.minLat, box.maxLat, box.minLon, box.maxLon, mask)
        }
        return combine(
            observeSlice(box.minLat, box.maxLat, box.minLon, 180.0, mask),
            observeSlice(box.minLat, box.maxLat, -180.0, box.maxLon, mask),
        ) { east, west -> east + west }
    }

    private fun observeSlice(
        minLat: Double,
        maxLat: Double,
        minLon: Double,
        maxLon: Double,
        mask: Int,
    ): Flow<List<PoiEntity>> {
        val slice = GeoBoundingBox(minLat, maxLat, minLon, maxLon)
        val cells = SpatialGrid.cellsCovering(slice)
        if (cells.isEmpty()) return flowOf(emptyList())
        return database.poiDao().observeInCellBounds(
            minCellLat = cells.minOf { it.cellLat },
            maxCellLat = cells.maxOf { it.cellLat },
            minCellLon = cells.minOf { it.cellLon },
            maxCellLon = cells.maxOf { it.cellLon },
            minLat = minLat,
            maxLat = maxLat,
            minLon = minLon,
            maxLon = maxLon,
            mask = mask,
        )
    }

    private fun rank(
        entities: List<PoiEntity>,
        origin: GeoPoint,
        category: PoiCategory,
        radiusMeters: Double,
        nowEpochMs: Long,
        zoneId: ZoneId?,
    ): List<RankedPoi> {
        val ranked = ArrayList<RankedPoi>(entities.size)
        for (entity in entities) {
            val poi = entity.toPoi(category)
            val distance = GeoMath.haversineMeters(origin, poi.location)
            if (distance > radiusMeters) continue
            ranked += RankedPoi(
                poi = poi,
                distanceMeters = distance,
                bearingDegrees = GeoMath.initialBearingDegrees(origin, poi.location),
                openingStatus = openingStatus(poi.openingHoursRaw, nowEpochMs, zoneId),
                walkingMinutesEstimate = GeoMath.walkingMinutesEstimate(distance),
            )
        }
        return ranked
    }

    private fun openingStatus(raw: String?, epochMillis: Long, zoneId: ZoneId?): OpeningStatus {
        val evaluator = openingHoursEvaluator
        return if (zoneId != null && evaluator is OsmOpeningHoursEvaluator) {
            evaluator.evaluate(raw, epochMillis, zoneId)
        } else {
            evaluator.evaluate(raw, epochMillis)
        }
    }

    private fun freshnessOf(
        candidates: List<RankedPoi>,
        relevantCells: List<SpatialCellEntity>,
        expectedCellCount: Int,
        online: Boolean,
        nowEpochMs: Long,
    ): DataFreshness {
        val complete = expectedCellCount > 0 &&
            relevantCells.size >= expectedCellCount &&
            relevantCells.all { CachePolicy.isFresh(it.fetchedAtEpochMs, nowEpochMs) }
        if (complete) {
            return if (online) DataFreshness.LIVE else DataFreshness.CACHED_FRESH
        }
        if (relevantCells.isNotEmpty()) return DataFreshness.CACHED_STALE
        if (candidates.isNotEmpty() && candidates.all { it.poi.isSeedData }) return DataFreshness.BUNDLED_SEED
        if (candidates.isEmpty()) return DataFreshness.EMPTY
        return DataFreshness.CACHED_STALE
    }

    private fun isOpenish(status: OpeningStatus): Boolean {
        return status == OpeningStatus.OPEN || status == OpeningStatus.CLOSING_SOON
    }

    private fun rankKey(poi: RankedPoi): Double {
        val boost = if (isOpenish(poi.openingStatus)) CachePolicy.OPEN_TIE_BREAK_METERS else 0.0
        return poi.distanceMeters - boost
    }

    private companion object {
        const val SINGLE_REQUEST_CELL_LIMIT = 9
        const val TILE_SPAN = 3
    }
}
