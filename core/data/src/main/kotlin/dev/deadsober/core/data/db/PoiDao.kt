package dev.deadsober.core.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface PoiDao {
    @Query(
        """
        SELECT * FROM pois
        WHERE cellLat BETWEEN :minCellLat AND :maxCellLat
          AND cellLon BETWEEN :minCellLon AND :maxCellLon
          AND latitude BETWEEN :minLat AND :maxLat
          AND longitude BETWEEN :minLon AND :maxLon
          AND (categoryBitmask & :mask) != 0
          AND (
            isSeedData = 0
            OR NOT EXISTS (
              SELECT 1 FROM spatial_cells AS s
              WHERE s.cellLat = pois.cellLat AND s.cellLon = pois.cellLon
            )
          )
        """,
    )
    fun observeInCellBounds(
        minCellLat: Int,
        maxCellLat: Int,
        minCellLon: Int,
        maxCellLon: Int,
        minLat: Double,
        maxLat: Double,
        minLon: Double,
        maxLon: Double,
        mask: Int,
    ): Flow<List<PoiEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(pois: List<PoiEntity>)

    @Query(
        """
        DELETE FROM pois
        WHERE cellLat = :cellLat AND cellLon = :cellLon AND isSeedData = 0
        """,
    )
    suspend fun deleteCachedInCell(cellLat: Int, cellLon: Int): Int

    @Query("DELETE FROM pois WHERE isSeedData = 0")
    suspend fun deleteCached(): Int

    @Query("SELECT COUNT(*) FROM pois")
    fun observeCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM pois")
    suspend fun count(): Int

    @Query("SELECT COUNT(*) FROM pois WHERE isSeedData = 1")
    suspend fun countSeed(): Int

    @Query(
        """
        SELECT * FROM pois
        WHERE isSeedData = 0
          AND cellLat BETWEEN :minCellLat AND :maxCellLat
          AND cellLon BETWEEN :minCellLon AND :maxCellLon
        """,
    )
    suspend fun cachedInCellSpan(
        minCellLat: Int,
        maxCellLat: Int,
        minCellLon: Int,
        maxCellLon: Int,
    ): List<PoiEntity>

    @Transaction
    suspend fun runInTransaction(block: suspend () -> Unit) {
        block()
    }
}
