package dev.deadsober.core.data.repo

import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import dev.deadsober.core.data.SpatialGrid
import dev.deadsober.core.data.db.CacheGate
import dev.deadsober.core.data.db.CachePolicy
import dev.deadsober.core.data.db.OfflineRegionPackEntity
import dev.deadsober.core.data.db.PackTooLargeException
import dev.deadsober.core.data.db.PoiCacheWriter
import dev.deadsober.core.data.db.PoiEntity
import dev.deadsober.core.data.db.StorageBudgetEnforcer
import dev.deadsober.core.data.db.StorageEstimate
import dev.deadsober.core.data.db.DeadSoberDatabase
import dev.deadsober.core.data.db.cachedPoisInCells
import dev.deadsober.core.data.db.cellKeyOf
import dev.deadsober.core.data.db.mergePois
import dev.deadsober.core.data.db.toModel
import dev.deadsober.core.model.GeoMath
import dev.deadsober.core.data.osm.PoiRemoteSource
import dev.deadsober.core.data.seed.SeedAtlasLoader
import dev.deadsober.core.data.worker.PrefetchPoiWorker
import dev.deadsober.core.model.GeoPoint
import dev.deadsober.core.model.OfflinePackManager
import dev.deadsober.core.model.OfflineRegionPack
import dev.deadsober.core.model.OfflineStorageStats
import dev.deadsober.core.model.PreferencesRepository
import dev.deadsober.core.model.SyncProgress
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
    private val database: DeadSoberDatabase,
    private val remote: PoiRemoteSource,
    private val cacheWriter: PoiCacheWriter,
    private val storageBudget: StorageBudgetEnforcer,
    private val cacheGate: CacheGate,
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
        val generation = cacheGate.generation()
        return try {
            val now = clock.millis()
            if (cacheWriter.cellsAreFresh(cells, now)) {
                val pack = cacheGate.exclusive {
                    if (cacheGate.generation() != generation) {
                        throw CacheClearedException()
                    }
                    recordPack(label, center, safeRadiusKm, now, fromNetwork = false)
                }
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
            val written = mergePois(fetched).filter { cellKeyOf(it) in allowed }
            val inRadius = written.filter { poi ->
                GeoMath.haversineMeters(center, GeoPoint(poi.latitude, poi.longitude)) <= radiusMeters
            }
            val budgetMb = preferences.preferences.first().offlineStorageBudgetMb
            var recorded: OfflineRegionPack? = null
            cacheGate.exclusive {
                if (cacheGate.generation() != generation) {
                    throw CacheClearedException()
                }
                database.poiDao().runInTransaction {
                    cacheWriter.writeCells(cells, written, now)
                    val saved = recordPack(
                        name = label,
                        center = center,
                        radiusKm = safeRadiusKm,
                        nowEpochMs = now,
                        fromNetwork = true,
                        inRadius = inRadius,
                    )
                    val fits = storageBudget.enforceLocked(
                        budgetMb = budgetMb,
                        protectedKeys = allowed,
                        evictProtected = false,
                    )
                    if (!fits) {
                        throw PackTooLargeException("Offline pack exceeds the storage budget")
                    }
                    recorded = saved
                }
            }
            val pack = checkNotNull(recorded)
            progress.value = SyncProgress.Completed(
                poiCount = pack.poiCount,
                fromCache = false,
            )
            Result.success(pack)
        } catch (cancelled: CancellationException) {
            progress.value = SyncProgress.Idle
            throw cancelled
        } catch (error: Exception) {
            val fallback = runCatching {
                database.offlinePackDao().cellCount() > 0 || database.poiDao().count() > 0
            }.getOrDefault(false)
            progress.value = SyncProgress.Failed(
                reason = error.message ?: "Download failed",
                hasCachedFallback = fallback,
            )
            Result.failure(error)
        }
    }

    override suspend fun deletePack(packId: String) {
        cacheGate.exclusive {
            val pack = database.offlinePackDao().packById(packId) ?: return@exclusive
            database.poiDao().runInTransaction {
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
                for (cell in removed) {
                    if (cell.key in stillCovered) continue
                    database.poiDao().deleteCachedInCell(cell.cellLat, cell.cellLon)
                    database.offlinePackDao().deleteCell(cell.key)
                }
            }
        }
    }

    override suspend fun clearAllCachedData() {
        cacheGate.exclusive {
            cacheGate.bumpGeneration()
            database.poiDao().runInTransaction {
                database.poiDao().deleteCached()
                database.offlinePackDao().deleteAllCells()
                database.offlinePackDao().deleteAllPacks()
            }
        }
        seedAtlasLoader.ensureSeedLoaded()
        progress.value = SyncProgress.Idle
    }

    override suspend fun enforceStorageBudget(budgetMb: Int) {
        cacheGate.exclusive {
            database.poiDao().runInTransaction {
                storageBudget.enforceLocked(budgetMb)
            }
        }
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
        inRadius: List<PoiEntity>? = null,
    ): OfflineRegionPack {
        val id = packId(name, center, radiusKm)
        val cells = SpatialGrid.cellsCovering(center, radiusKm * 1000.0)
        val radiusMeters = radiusKm * 1000.0
        val counted = inRadius ?: database.cachedPoisInCells(cells).filter { poi ->
            GeoMath.haversineMeters(center, GeoPoint(poi.latitude, poi.longitude)) <= radiusMeters
        }
        val entity = OfflineRegionPackEntity(
            id = id,
            name = name,
            centerLat = center.latitude,
            centerLon = center.longitude,
            radiusKm = radiusKm,
            poiCount = counted.size,
            estimatedBytes = StorageEstimate.bytesFor(counted),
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

private class CacheClearedException : Exception("Cache was cleared during download")
