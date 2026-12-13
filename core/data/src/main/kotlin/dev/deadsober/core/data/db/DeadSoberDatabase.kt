package dev.deadsober.core.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        PoiEntity::class,
        SpatialCellEntity::class,
        OfflineRegionPackEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class DeadSoberDatabase : RoomDatabase() {
    abstract fun poiDao(): PoiDao

    abstract fun offlinePackDao(): OfflinePackDao

    companion object {
        private const val FILE_NAME = "dead_sober.db"

        @Volatile
        private var instance: DeadSoberDatabase? = null

        fun get(context: Context): DeadSoberDatabase {
            instance?.let { return it }
            return synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    DeadSoberDatabase::class.java,
                    FILE_NAME,
                ).build().also { instance = it }
            }
        }
    }
}
