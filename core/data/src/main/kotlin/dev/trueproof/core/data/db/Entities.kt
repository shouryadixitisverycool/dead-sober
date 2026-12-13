package dev.trueproof.core.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "pois",
    indices = [
        Index(value = ["cellLat", "cellLon"]),
        Index(value = ["latitude", "longitude"]),
    ],
)
data class PoiEntity(
    @PrimaryKey val id: Long,
    val name: String,
    val categoryBitmask: Int,
    val latitude: Double,
    val longitude: Double,
    val cellLat: Int,
    val cellLon: Int,
    val address: String?,
    val openingHoursRaw: String?,
    val phone: String?,
    val website: String?,
    val updatedAtEpochMs: Long,
    @ColumnInfo(name = "isSeedData") val isSeedData: Boolean,
)

@Entity(tableName = "spatial_cells")
data class SpatialCellEntity(
    @PrimaryKey val cellKey: String,
    val cellLat: Int,
    val cellLon: Int,
    val fetchedAtEpochMs: Long,
    val lastAccessedAtEpochMs: Long,
    val poiCount: Int,
    val estimatedBytes: Long,
)

@Entity(tableName = "offline_region_packs")
data class OfflineRegionPackEntity(
    @PrimaryKey val id: String,
    val name: String,
    val centerLat: Double,
    val centerLon: Double,
    val radiusKm: Int,
    val poiCount: Int,
    val estimatedBytes: Long,
    val downloadedAtEpochMs: Long,
    val expiresAtEpochMs: Long,
)
