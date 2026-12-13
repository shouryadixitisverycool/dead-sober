package dev.trueproof.core.data

import android.content.Context
import androidx.work.WorkManager
import dev.trueproof.core.data.db.PoiCacheWriter
import dev.trueproof.core.data.db.StorageBudgetEnforcer
import dev.trueproof.core.data.db.TrueProofDatabase
import dev.trueproof.core.data.hours.OsmOpeningHoursEvaluator
import dev.trueproof.core.data.osm.OverpassClient
import dev.trueproof.core.data.repo.DataStorePreferencesRepository
import dev.trueproof.core.data.repo.DefaultOfflinePackManager
import dev.trueproof.core.data.repo.DefaultPoiRepository
import dev.trueproof.core.data.repo.trueProofDataStore
import dev.trueproof.core.model.OfflinePackManager
import dev.trueproof.core.model.OpeningHoursEvaluator
import dev.trueproof.core.model.PoiRepository
import dev.trueproof.core.model.PreferencesRepository
import dev.trueproof.core.data.db.CacheGate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class TrueProofDataGraph private constructor(
    context: Context,
    appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {
    val openingHoursEvaluator: OpeningHoursEvaluator = OsmOpeningHoursEvaluator()
    val preferencesRepository: PreferencesRepository
    val poiRepository: PoiRepository
    val offlinePackManager: OfflinePackManager

    init {
        val appContext = context.applicationContext
        val database = TrueProofDatabase.get(appContext)
        val remote = OverpassClient()
        val seedAtlasLoader = dev.trueproof.core.data.seed.SeedAtlasLoader(appContext, database)
        val prefs = DataStorePreferencesRepository(appContext.trueProofDataStore)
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
        private var instance: TrueProofDataGraph? = null

        fun create(
            context: Context,
            scope: CoroutineScope? = null,
        ): TrueProofDataGraph {
            instance?.let { return it }
            return synchronized(this) {
                instance ?: TrueProofDataGraph(
                    context.applicationContext,
                    scope ?: CoroutineScope(SupervisorJob() + Dispatchers.IO),
                ).also { instance = it }
            }
        }
    }
}
