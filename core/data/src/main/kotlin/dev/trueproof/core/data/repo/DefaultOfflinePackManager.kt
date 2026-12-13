package dev.trueproof.core.data.repo

import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import dev.trueproof.core.data.SpatialGrid
import dev.trueproof.core.data.db.CachePolicy
import dev.trueproof.core.data.db.OfflineRegionPackEntity
import dev.trueproof.core.data.db.PoiCacheWriter
import dev.trueproof.core.data.db.PoiEntity
import dev.trueproof.core.data.db.StorageBudgetEnforcer
import dev.trueproof.core.data.db.StorageEstimate
import dev.trueproof.core.data.db.TrueProofDatabase
import dev.trueproof.core.data.db.cellKeyOf
import dev.trueproof.core.data.db.loadCells
import dev.trueproof.core.data.db.mergePois
import dev.trueproof.core.data.db.toModel
import dev.trueproof.core.data.osm.PoiRemoteSource
import dev.trueproof.core.data.seed.SeedAtlasLoader
import dev.trueproof.core.data.worker.PrefetchPoiWorker
import dev.trueproof.core.model.GeoPoint
import dev.trueproof.core.model.OfflinePackManager
import dev.trueproof.core.model.OfflineRegionPack
import dev.trueproof.core.model.OfflineStorageStats
import dev.trueproof.core.model.PreferencesRepository
import dev.trueproof.core.model.SyncProgress
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException
import java.time.Clock
import java.util.Locale

class DefaultOfflinePackManager internal constructor(
    private val database: TrueProofDatabase,
    private val remote: PoiRemoteSource,
    private val cacheWriter: PoiCacheWriter,
    private val storageBudget: StorageBudgetEnforcer,
    private val seedAtlasLoader: SeedAtlasLoader,
    private val preferences: PreferencesRepository,
    private val workManager: () -> WorkManager,
    private val clock: Clock = Clock.systemUTC(),
) : OfflinePackManager {

    private val progress = MutableStateFlow<SyncProgress>(SyncProgress.Idle)

    override val syncProgress: StateFlow<SyncProgress> = progress.asStateFlow()

    override val storageStats: Flow<OfflineStorageStats> = combine(
        database.poiDao().observeCount(),
        database.offlinePackDao().observeCells(),
        database.offlinePackDao().observePacks(),
        preferences.preferences.map { it.offlineStorageBudgetMb },
    ) { poiCount, cells, packs, budgetMb ->
        val cachedPois = cells.sumOf { it.poiCount }
        val unpackedPois = (poiCount - cachedPois).coerceAtLeast(0)
        OfflineStorageStats(
            totalPois = poiCount,
            totalCells = cells.size,
            estimatedBytes = cells.sumOf { it.estimatedBytes } + unpackedPois * StorageEstimate.BYTES_PER_POI,
            budgetBytes = StorageEstimate.budgetBytes(budgetMb),
            packs = packs.map { it.toModel() },
        )
    }.distinctUntilChanged()

    override suspend fun downloadRegionPack(
        name: String,
        center: GeoPoint,
        radiusKm: Int,
    ): Result<OfflineRegionPack> {
        val safeRadiusKm = radiusKm.coerceAtLeast(1)
        val radiusMeters = safeRadiusKm * 1000.0
        val cells = SpatialGrid.cellsCovering(center, radiusMeters)
        val label = name.ifBlank { "Offline region" }
        return try {
            val now = clock.millis()
            if (cacheWriter.cellsAreFresh(cells, now)) {
                val pack = recordPack(label, center, safeRadiusKm, now, fromNetwork = false)
                progress.value = SyncProgress.Completed(
                    poiCount = pack.poiCount,
                    fromCache = true,
                )
                return Result.success(pack)
            }
            progress.value = SyncProgress.Downloading(
                regionName = label,
                progressFraction = 0f,
                statusMessage = "Contacting map mirrors",
            )
            val chunks = chunkForRadius(cells, safeRadiusKm)
            val fetched = ArrayList<PoiEntity>()
            val allowed = cells.mapTo(HashSet()) { it.key }
            chunks.forEachIndexed { index, chunk ->
                if (chunk.isNotEmpty()) {
                    fetched += remote.fetchPois(SpatialGrid.boundsOf(chunk))
                }
                progress.value = SyncProgress.Downloading(
                    regionName = label,
                    progressFraction = (index + 1f) / chunks.size.coerceAtLeast(1),
                    statusMessage = "Fetching area ${index + 1} of ${chunks.size.coerceAtLeast(1)}",
                )
            }
            val written = mergePois(fetched).filter { poi ->
                cellKeyOf(poi) in allowed &&
                    GeoMathDistance.within(center, poi.latitude, poi.longitude, radiusMeters)
            }
            cacheWriter.replaceCells(cells, written, now)
            val pack = recordPack(label, center, safeRadiusKm, now, fromNetwork = true)
            val budgetMb = preferences.preferences.first().offlineStorageBudgetMb
            storageBudget.enforce(budgetMb)
            val stored = database.offlinePackDao().packById(pack.id)?.toModel() ?: pack
            progress.value = SyncProgress.Completed(
                poiCount = stored.poiCount,
                fromCache = false,
            )
            Result.success(stored)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            val fallback = database.offlinePackDao().cellCount() > 0 || database.poiDao().count() > 0
            progress.value = SyncProgress.Failed(
                reason = error.message ?: "Download failed",
                hasCachedFallback = fallback,
            )
            Result.failure(error)
        }
    }

    override suspend fun deletePack(packId: String) {
        val pack = database.offlinePackDao().packById(packId) ?: return
        database.offlinePackDao().deletePack(packId)
        val removed = SpatialGrid.cellsCovering(
            GeoPoint(pack.centerLat, pack.centerLon),
            pack.radiusKm * 1000.0,
        )
        val stillCovered = database.offlinePackDao().allPacks().flatMap { other ->
            SpatialGrid.cellsCovering(
                GeoPoint(other.centerLat, other.centerLon),
                other.radiusKm * 1000.0,
            ).map { it.key }
        }.toHashSet()
        database.poiDao().runInTransaction {
            for (cell in removed) {
                if (cell.key in stillCovered) continue
                database.poiDao().deleteCachedInCell(cell.cellLat, cell.cellLon)
                database.offlinePackDao().deleteCell(cell.key)
            }
        }
    }

    override suspend fun clearAllCachedData() {
        database.poiDao().runInTransaction {
            database.poiDao().deleteCached()
            database.offlinePackDao().deleteAllCells()
            database.offlinePackDao().deleteAllPacks()
        }
        seedAtlasLoader.ensureSeedLoaded()
        progress.value = SyncProgress.Idle
    }

    override suspend fun enforceStorageBudget(budgetMb: Int) {
        storageBudget.enforce(budgetMb)
    }

    override fun scheduleBackgroundPrefetch(origin: GeoPoint) {
        val request = OneTimeWorkRequestBuilder<PrefetchPoiWorker>()
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build(),
            )
            .setInputData(
                workDataOf(
                    PrefetchPoiWorker.KEY_LAT to origin.latitude,
                    PrefetchPoiWorker.KEY_LON to origin.longitude,
                ),
            )
            .build()
        workManager().enqueueUniqueWork(
            PrefetchPoiWorker.UNIQUE_WORK_NAME,
            ExistingWorkPolicy.KEEP,
            request,
        )
    }

    private fun chunkForRadius(cells: List<SpatialGrid.Cell>, radiusKm: Int): List<List<SpatialGrid.Cell>> {
        if (cells.isEmpty()) return emptyList()
        if (radiusKm <= 5 || cells.size <= 9) return listOf(cells)
        return SpatialGrid.chunk(cells, span = 3)
    }

    private suspend fun recordPack(
        name: String,
        center: GeoPoint,
        radiusKm: Int,
        nowEpochMs: Long,
        fromNetwork: Boolean,
    ): OfflineRegionPack {
        val id = packId(name, center, radiusKm)
        val cells = SpatialGrid.cellsCovering(center, radiusKm * 1000.0)
        val rows = database.loadCells(cells.map { it.key })
        val entity = OfflineRegionPackEntity(
            id = id,
            name = name,
            centerLat = center.latitude,
            centerLon = center.longitude,
            radiusKm = radiusKm,
            poiCount = rows.sumOf { it.poiCount },
            estimatedBytes = rows.sumOf { it.estimatedBytes },
            downloadedAtEpochMs = if (fromNetwork) {
                nowEpochMs
            } else {
                database.offlinePackDao().packById(id)?.downloadedAtEpochMs ?: nowEpochMs
            },
            expiresAtEpochMs = nowEpochMs + CachePolicy.PACK_RETENTION_MS,
        )
        database.offlinePackDao().upsertPack(entity)
        return entity.toModel()
    }

    private fun packId(name: String, center: GeoPoint, radiusKm: Int): String {
        val slug = name.lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
            .ifBlank { "region" }
        return "%s:%.4f:%.4f:%d".format(
            Locale.US,
            slug,
            center.latitude,
            center.longitude,
            radiusKm,
        )
    }
}

private object GeoMathDistance {
    fun within(center: GeoPoint, latitude: Double, longitude: Double, radiusMeters: Double): Boolean {
        return dev.trueproof.core.model.GeoMath.haversineMeters(
            center,
            GeoPoint(latitude, longitude),
        ) <= radiusMeters
    }
}
