package dev.deadsober.core.data

import android.content.Context
import androidx.work.WorkManager
import dev.deadsober.core.data.db.PoiCacheWriter
import dev.deadsober.core.data.db.StorageBudgetEnforcer
import dev.deadsober.core.data.db.DeadSoberDatabase
import dev.deadsober.core.data.hours.OsmOpeningHoursEvaluator
import dev.deadsober.core.data.osm.OverpassClient
import dev.deadsober.core.data.repo.DataStorePreferencesRepository
import dev.deadsober.core.data.repo.DefaultOfflinePackManager
import dev.deadsober.core.data.repo.DefaultPoiRepository
import dev.deadsober.core.data.repo.deadSoberDataStore
import dev.deadsober.core.model.OfflinePackManager
import dev.deadsober.core.model.OpeningHoursEvaluator
import dev.deadsober.core.model.PoiRepository
import dev.deadsober.core.model.PreferencesRepository
import dev.deadsober.core.data.db.CacheGate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class DeadSoberDataGraph private constructor(
    context: Context,
    appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {
    val openingHoursEvaluator: OpeningHoursEvaluator = OsmOpeningHoursEvaluator()
    val preferencesRepository: PreferencesRepository
    val poiRepository: PoiRepository
    val offlinePackManager: OfflinePackManager

    init {
        val appContext = context.applicationContext
        val database = DeadSoberDatabase.get(appContext)
        val remote = OverpassClient()
        val seedAtlasLoader = dev.deadsober.core.data.seed.SeedAtlasLoader(appContext, database)
        val prefs = DataStorePreferencesRepository(appContext.deadSoberDataStore)
        val cacheGate = CacheGate()
        val cacheWriter = PoiCacheWriter(database)
        val storageBudget = StorageBudgetEnforcer(database)
        preferencesRepository = prefs
        poiRepository = DefaultPoiRepository(
            database = database,
            remote = remote,
            openingHoursEvaluator = openingHoursEvaluator,
            seedAtlasLoader = seedAtlasLoader,
            networkStatus = ConnectivityNetworkStatus(appContext),
            storageBudget = storageBudget,
            cacheWriter = cacheWriter,
            cacheGate = cacheGate,
            preferences = prefs,
            appScope = appScope,
        )
        offlinePackManager = DefaultOfflinePackManager(
            database = database,
            remote = remote,
            cacheWriter = cacheWriter,
            storageBudget = storageBudget,
            cacheGate = cacheGate,
            seedAtlasLoader = seedAtlasLoader,
            preferences = prefs,
            workManager = { WorkManager.getInstance(appContext) },
        )
        appScope.launch {
            try {
                poiRepository.ensureSeedLoaded()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // A failed seed load must not cancel the rest of the graph scope.
            }
        }
    }

    companion object {
        @Volatile
        private var instance: DeadSoberDataGraph? = null

        fun create(
            context: Context,
            scope: CoroutineScope? = null,
        ): DeadSoberDataGraph {
            instance?.let { return it }
            return synchronized(this) {
                instance ?: DeadSoberDataGraph(
                    context.applicationContext,
                    scope ?: CoroutineScope(SupervisorJob() + Dispatchers.IO),
                ).also { instance = it }
            }
        }
    }
}
