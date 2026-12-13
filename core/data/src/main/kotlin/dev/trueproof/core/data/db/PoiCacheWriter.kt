package dev.trueproof.core.data.db

import dev.trueproof.core.data.SpatialGrid
import dev.trueproof.core.model.GeoPoint

internal class PoiCacheWriter(
    private val database: TrueProofDatabase,
) {
    suspend fun cellsAreFresh(cells: List<SpatialGrid.Cell>, nowEpochMs: Long): Boolean {
        if (cells.isEmpty()) return true
        val rows = database.loadCells(cells.map { it.key })
        if (rows.size < cells.size) return false
        return rows.all { CachePolicy.isFresh(it.fetchedAtEpochMs, nowEpochMs) }
    }

    suspend fun replaceCells(
        cells: List<SpatialGrid.Cell>,
        pois: List<PoiEntity>,
        nowEpochMs: Long,
    ) {
        if (cells.isEmpty()) return
        val allowed = cells.mapTo(HashSet()) { it.key }
        val filtered = mergePois(pois.filter { cellKeyOf(it) in allowed })
        val grouped = filtered.groupBy { cellKeyOf(it) }
        database.poiDao().runInTransaction {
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
    }

    private companion object {
        const val INSERT_CHUNK = 80
    }
}

internal class StorageBudgetEnforcer(
    private val database: TrueProofDatabase,
) {
    suspend fun enforce(budgetMb: Int) {
        val budgetBytes = StorageEstimate.budgetBytes(budgetMb)
        var remaining = database.offlinePackDao().totalEstimatedBytes()
        if (remaining <= budgetBytes) {
            recomputePacks()
            return
        }
        val victims = database.offlinePackDao().cellsByLru()
        database.poiDao().runInTransaction {
            for (cell in victims) {
                if (remaining <= budgetBytes) break
                database.poiDao().deleteCachedInCell(cell.cellLat, cell.cellLon)
                database.offlinePackDao().deleteCell(cell.cellKey)
                remaining -= cell.estimatedBytes
                if (remaining < 0L) remaining = 0L
            }
        }
        recomputePacks()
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
            database.offlinePackDao().upsertPack(
                pack.copy(
                    poiCount = rows.sumOf { it.poiCount },
                    estimatedBytes = rows.sumOf { it.estimatedBytes },
                ),
            )
        }
    }
}
