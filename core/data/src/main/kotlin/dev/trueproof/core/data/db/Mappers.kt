package dev.trueproof.core.data.db

import dev.trueproof.core.data.SpatialGrid
import dev.trueproof.core.model.GeoPoint
import dev.trueproof.core.model.OfflineRegionPack
import dev.trueproof.core.model.Poi
import dev.trueproof.core.model.PoiCategory

internal fun PoiEntity.toPoi(displayCategory: PoiCategory): Poi = Poi(
    id = id,
    name = name,
    category = displayCategory,
    location = GeoPoint(latitude, longitude),
    address = address,
    openingHoursRaw = openingHoursRaw,
    phone = phone,
    website = website,
    updatedAtEpochMs = updatedAtEpochMs,
    isSeedData = isSeedData,
)

internal fun OfflineRegionPackEntity.toModel(): OfflineRegionPack = OfflineRegionPack(
    id = id,
    name = name,
    center = GeoPoint(centerLat, centerLon),
    radiusKm = radiusKm,
    poiCount = poiCount,
    estimatedBytes = estimatedBytes,
    downloadedAtEpochMs = downloadedAtEpochMs,
    expiresAtEpochMs = expiresAtEpochMs,
)

internal fun mergePois(pois: List<PoiEntity>): List<PoiEntity> {
    if (pois.size < 2) return pois
    val merged = LinkedHashMap<Long, PoiEntity>(pois.size)
    for (poi in pois) {
        val previous = merged[poi.id]
        if (previous == null) {
            merged[poi.id] = poi
        } else {
            merged[poi.id] = previous.copy(
                categoryBitmask = previous.categoryBitmask or poi.categoryBitmask,
                name = previous.name.ifBlank { poi.name },
                address = previous.address ?: poi.address,
                openingHoursRaw = previous.openingHoursRaw ?: poi.openingHoursRaw,
                phone = previous.phone ?: poi.phone,
                website = previous.website ?: poi.website,
            )
        }
    }
    return merged.values.toList()
}

internal suspend fun TrueProofDatabase.loadCells(keys: Collection<String>): List<SpatialCellEntity> {
    if (keys.isEmpty()) return emptyList()
    return keys.toList().chunked(CELL_QUERY_CHUNK).flatMap { chunk ->
        offlinePackDao().cellsByKeys(chunk)
    }
}

internal suspend fun TrueProofDatabase.touchCells(keys: Collection<String>, accessedAt: Long) {
    if (keys.isEmpty()) return
    keys.toList().chunked(CELL_QUERY_CHUNK).forEach { chunk ->
        offlinePackDao().touch(chunk, accessedAt)
    }
}

internal fun cellKeyOf(entity: PoiEntity): String = SpatialGrid.cellKey(entity.cellLat, entity.cellLon)

private const val CELL_QUERY_CHUNK = 400
