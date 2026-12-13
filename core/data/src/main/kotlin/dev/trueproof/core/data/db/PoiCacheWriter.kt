package dev.trueproof.core.data.db

import dev.trueproof.core.data.SpatialGrid
import dev.trueproof.core.model.GeoMath
import dev.trueproof.core.model.GeoPoint
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicLong

internal class CacheGate {
    private val mutex = Mutex()
    private val generation = AtomicLong(0)

    fun generation(): Long = generation.get()

    fun bumpGeneration(): Long = generation.incrementAndGet()

    suspend fun <T> exclusive(block: suspend () -> T): T = mutex.withLock { block() }
}

internal class PoiCacheWriter(
    private val database: TrueProofDatabase,
) {
    suspend fun cellsAreFresh(cells: List<SpatialGrid.Cell>, nowEpochMs: Long): Boolean {
        if (cells.isEmpty()) return true
        val rows = database.loadCells(cells.map { it.key })
        if (rows.size < cells.size) return false
        return rows.all { CachePolicy.isFresh(it.fetchedAtEpochMs, nowEpochMs) }
    }

    suspend fun writeCells(
        cells: List<SpatialGrid.Cell>,
        pois: List<PoiEntity>,
        nowEpochMs: Long,
    ) {
        if (cells.isEmpty()) return
        val allowed = cells.mapTo(HashSet()) { it.key }
        val filtered = mergePois(pois.filter { cellKeyOf(it) in allowed })
        val grouped = filtered.groupBy { cellKeyOf(it) }
        for (cell in cells) {
            database.poiDao().deleteCachedInCell(cell.cellLat, cell.cellLon)
        }
        filtered.chunked(INSERT_CHUNK).forEach { chunk ->
            database.poiDao().insertAll(chunk)
        }
        val rows = cells.map { cell ->
            val inCell = grouped[cell.key].orEmpty()
            SpatialCellEntity(
                cellKey = cell.key,
                cellLat = cell.cellLat,
                cellLon = cell.cellLon,
                fetchedAtEpochMs = nowEpochMs,
                lastAccessedAtEpochMs = nowEpochMs,
                poiCount = inCell.size,
                estimatedBytes = StorageEstimate.bytesFor(inCell),
            )
        }
        database.offlinePackDao().upsertCells(rows)
    }

    private companion object {
        const val INSERT_CHUNK = 80
    }
}

internal class StorageBudgetEnforcer(
    private val database: TrueProofDatabase,
) {
    /**
     * @param evictProtected when false, cells in [protectedKeys] are kept even if the
     * budget is still exceeded. Returns false in that case so the caller can roll back.
     */
    suspend fun enforceLocked(
        budgetMb: Int,
        protectedKeys: Set<String> = emptySet(),
        evictProtected: Boolean = true,
    ): Boolean {
        val budgetBytes = StorageEstimate.budgetBytes(budgetMb)
        var remaining = database.offlinePackDao().totalEstimatedBytes()
        if (remaining <= budgetBytes) {
            recomputePacks()
            return true
        }
        val cells = database.offlinePackDao().cellsByLru()
        val packKeys = cellsCoveredByPacks()
        val loose = cells.filter { it.cellKey !in packKeys && it.cellKey !in protectedKeys }
        val otherPacks = cells.filter { it.cellKey in packKeys && it.cellKey !in protectedKeys }
        val protected = if (evictProtected) {
            cells.filter { it.cellKey in protectedKeys }
        } else {
            emptyList()
        }
        for (cell in loose + otherPacks + protected) {
            if (remaining <= budgetBytes) break
            database.poiDao().deleteCachedInCell(cell.cellLat, cell.cellLon)
            database.offlinePackDao().deleteCell(cell.cellKey)
            remaining -= cell.estimatedBytes
            if (remaining < 0L) remaining = 0L
        }
        val fits = database.offlinePackDao().totalEstimatedBytes() <= budgetBytes
        if (fits) recomputePacks()
        return fits
    }

    private suspend fun cellsCoveredByPacks(): Set<String> {
        return database.offlinePackDao().allPacks().flatMap { pack ->
            SpatialGrid.cellsCovering(
                GeoPoint(pack.centerLat, pack.centerLon),
                pack.radiusKm * 1000.0,
            ).map { it.key }
        }.toSet()
    }

    private suspend fun recomputePacks() {
        val packs = database.offlinePackDao().allPacks()
        if (packs.isEmpty()) return
        for (pack in packs) {
            val cells = SpatialGrid.cellsCovering(
                GeoPoint(pack.centerLat, pack.centerLon),
                pack.radiusKm * 1000.0,
            )
            val rows = database.loadCells(cells.map { it.key })
            val center = GeoPoint(pack.centerLat, pack.centerLon)
            val radiusMeters = pack.radiusKm * 1000.0
            val inRadius = database.cachedPoisInCells(cells).filter { poi ->
                GeoMath.haversineMeters(center, GeoPoint(poi.latitude, poi.longitude)) <= radiusMeters
            }
            database.offlinePackDao().upsertPack(
                pack.copy(
                    poiCount = inRadius.size,
                    estimatedBytes = if (inRadius.isEmpty() && rows.isEmpty()) {
                        0L
                    } else {
                        StorageEstimate.bytesFor(inRadius)
                    },
                ),
            )
        }
    }
}

internal suspend fun TrueProofDatabase.cachedPoisInCells(cells: List<SpatialGrid.Cell>): List<PoiEntity> {
    if (cells.isEmpty()) return emptyList()
    val keys = cells.mapTo(HashSet()) { it.key }
    val rows = poiDao().cachedInCellSpan(
        minCellLat = cells.minOf { it.cellLat },
        maxCellLat = cells.maxOf { it.cellLat },
        minCellLon = cells.minOf { it.cellLon },
        maxCellLon = cells.maxOf { it.cellLon },
    )
    return rows.filter { cellKeyOf(it) in keys }
}

internal class PackTooLargeException(message: String) : Exception(message)
