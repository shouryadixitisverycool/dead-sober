package dev.trueproof.core.data.db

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
abstract class TrueProofDatabase : RoomDatabase() {
    abstract fun poiDao(): PoiDao

    abstract fun offlinePackDao(): OfflinePackDao

    companion object {
        private const val FILE_NAME = "trueproof.db"

        @Volatile
        private var instance: TrueProofDatabase? = null

        fun get(context: Context): TrueProofDatabase {
            instance?.let { return it }
            return synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    TrueProofDatabase::class.java,
                    FILE_NAME,
                ).build().also { instance = it }
            }
        }
    }
}
