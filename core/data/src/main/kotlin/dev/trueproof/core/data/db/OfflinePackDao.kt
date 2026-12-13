package dev.trueproof.core.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface OfflinePackDao {
    @Query("SELECT * FROM spatial_cells")
    fun observeCells(): Flow<List<SpatialCellEntity>>

    @Query("SELECT * FROM offline_region_packs ORDER BY downloadedAtEpochMs DESC")
    fun observePacks(): Flow<List<OfflineRegionPackEntity>>

    @Query("SELECT COALESCE(SUM(estimatedBytes), 0) FROM spatial_cells")
    suspend fun totalEstimatedBytes(): Long

    @Query("SELECT COALESCE(SUM(estimatedBytes), 0) FROM spatial_cells")
    fun observeEstimatedBytes(): Flow<Long>

    @Query("SELECT COUNT(*) FROM spatial_cells")
    suspend fun cellCount(): Int

    @Query("SELECT COUNT(*) FROM spatial_cells")
    fun observeCellCount(): Flow<Int>

    @Query("SELECT * FROM spatial_cells WHERE cellKey IN (:keys)")
    suspend fun cellsByKeys(keys: List<String>): List<SpatialCellEntity>

    @Query(
        """
        SELECT * FROM spatial_cells
        ORDER BY lastAccessedAtEpochMs ASC, cellKey ASC
        """,
    )
    suspend fun cellsByLru(): List<SpatialCellEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCells(cells: List<SpatialCellEntity>)

    @Query(
        """
        UPDATE spatial_cells
        SET lastAccessedAtEpochMs = :accessedAt
        WHERE cellKey IN (:keys)
        """,
    )
    suspend fun touch(keys: List<String>, accessedAt: Long)

    @Query("DELETE FROM spatial_cells WHERE cellKey = :cellKey")
    suspend fun deleteCell(cellKey: String)

    @Query("DELETE FROM spatial_cells")
    suspend fun deleteAllCells()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPack(pack: OfflineRegionPackEntity)

    @Query("SELECT * FROM offline_region_packs WHERE id = :id")
    suspend fun packById(id: String): OfflineRegionPackEntity?

    @Query("SELECT * FROM offline_region_packs")
    suspend fun allPacks(): List<OfflineRegionPackEntity>

    @Query("DELETE FROM offline_region_packs WHERE id = :id")
    suspend fun deletePack(id: String)

    @Query("DELETE FROM offline_region_packs")
    suspend fun deleteAllPacks()
}
