package dev.deadsober.core.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.deadsober.core.data.db.CacheGate
import dev.deadsober.core.data.db.PoiEntity
import dev.deadsober.core.data.db.SpatialCellEntity
import dev.deadsober.core.data.db.DeadSoberDatabase
import dev.deadsober.core.data.hours.OsmOpeningHoursEvaluator
import dev.deadsober.core.data.osm.PoiRemoteSource
import dev.deadsober.core.data.repo.DataStorePreferencesRepository
import dev.deadsober.core.data.repo.DefaultOfflinePackManager
import dev.deadsober.core.data.repo.DefaultPoiRepository
import dev.deadsober.core.data.seed.SeedAtlasLoader
import dev.deadsober.core.model.DataFreshness
import dev.deadsober.core.model.DistanceUnit
import dev.deadsober.core.model.GeoBoundingBox
import dev.deadsober.core.model.GeoMath
import dev.deadsober.core.model.GeoPoint
import dev.deadsober.core.model.HapticIntensity
import dev.deadsober.core.model.OpeningStatus
import dev.deadsober.core.model.PoiCategory
import dev.deadsober.core.model.PoiQueryResult
import dev.deadsober.core.model.PreferencesRepository
import dev.deadsober.core.model.SyncProgress
import dev.deadsober.core.model.ThemeMode
import dev.deadsober.core.model.UserPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.robolectric.annotation.SQLiteMode
import java.io.File
import java.io.IOException
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
@ConscryptMode(ConscryptMode.Mode.OFF)
@SQLiteMode(SQLiteMode.Mode.LEGACY)
class DeadSoberDatabaseAndRepositoryTest {
    private val clock: Clock = Clock.fixed(Instant.parse("2026-06-15T21:00:00Z"), ZoneOffset.UTC)
    private lateinit var context: Context
    private lateinit var database: DeadSoberDatabase
    private lateinit var network: MutableNetwork
    private lateinit var remote: FakeRemote
    private lateinit var preferences: MemoryPreferences
    private lateinit var repository: DefaultPoiRepository
    private lateinit var packs: DefaultOfflinePackManager

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    private fun runDbTest(block: suspend () -> Unit) {
        val failure = AtomicReference<Throwable>()
        val worker = Thread {
            val job = SupervisorJob()
            val scope = CoroutineScope(job + Dispatchers.IO)
            try {
                runBlocking(Dispatchers.IO) {
                    database = Room.inMemoryDatabaseBuilder(context, DeadSoberDatabase::class.java)
                        .setDriver(JdbcSqliteDriver())
                        .setQueryCoroutineContext(Dispatchers.IO)
                        .build()
                    network = MutableNetwork(online = false)
                    remote = FakeRemote()
                    preferences = MemoryPreferences()
                    val seedLoader = SeedAtlasLoader(context, database)
                    val evaluator = OsmOpeningHoursEvaluator(ZoneOffset.UTC, clock)
                    val gate = CacheGate()
                    val writer = dev.deadsober.core.data.db.PoiCacheWriter(database)
                    val budget = dev.deadsober.core.data.db.StorageBudgetEnforcer(database)
                    repository = DefaultPoiRepository(
                        database = database,
                        remote = remote,
                        openingHoursEvaluator = evaluator,
                        seedAtlasLoader = seedLoader,
                        networkStatus = network,
                        storageBudget = budget,
                        cacheWriter = writer,
                        cacheGate = gate,
                        preferences = preferences,
                        clock = clock,
                        appScope = scope,
                    )
                    packs = DefaultOfflinePackManager(
                        database = database,
                        remote = remote,
                        cacheWriter = writer,
                        storageBudget = budget,
                        cacheGate = gate,
                        seedAtlasLoader = seedLoader,
                        preferences = preferences,
                        workManager = { error("WorkManager is not used in this test") },
                        clock = clock,
                    )
                    try {
                        block()
                    } finally {
                        job.cancel()
                        job.join()
                        database.close()
                    }
                }
            } catch (error: Throwable) {
                failure.set(error)
            }
        }
        worker.start()
        worker.join(60_000)
        if (worker.isAlive) {
            worker.interrupt()
            error("database test timed out")
        }
        failure.get()?.let { throw it }
    }

    @Test(timeout = 60_000)
    fun seedAtlasLoadsIdempotentlyAndCoversEveryDemoCity() = runDbTest {
        val gzBytes = openSeedAsset()
        assertTrue("seed atlas is ${gzBytes.size} bytes", gzBytes.size < 25 * 1024)
        assertTrue(gzBytes.size > 1_000)

        repository.ensureSeedLoaded()
        val seeded = database.poiDao().countSeed()
        assertTrue("expected at least 140 seed pois, got $seeded", seeded >= 140)
        repository.ensureSeedLoaded()
        assertEquals(seeded, database.poiDao().countSeed())
        assertTrue(database.poiDao().count() >= 140)

        val cities = repository.availableDemoCities()
        assertEquals(6, cities.size)
        assertEquals("nyc_east_village", cities.first().id)
        assertEquals(UserPreferences().demoCityId, cities.first().id)
        assertEquals(
            setOf(
                "nyc_east_village",
                "london_soho",
                "tokyo_shibuya",
                "sf_mission",
                "chicago_west_loop",
                "austin_sixth",
            ),
            cities.map { it.id }.toSet(),
        )

        network.online = true
        val minimums = listOf(
            PoiCategory.LIQUOR_STORE to 4,
            PoiCategory.BAR_PUB to 4,
            PoiCategory.BREWERY to 2,
            PoiCategory.WINE_SHOP to 2,
            PoiCategory.LATE_NIGHT_FOOD to 3,
            PoiCategory.COFFEE to 3,
            PoiCategory.CONVENIENCE to 2,
        )
        for (city in cities) {
            for ((category, minimum) in minimums) {
                val result = awaitPois(city.point, category, radiusMeters = 1_500.0, limit = 40)
                assertTrue(
                    "${city.id} ${category.id} returned ${result.items.size}, wanted >= $minimum",
                    result.items.size >= minimum,
                )
                assertEquals(DataFreshness.BUNDLED_SEED, result.freshness)
                assertFalse(result.isOffline)
                assertTrue(result.items.all { it.poi.isSeedData })
                assertTrue(result.items.all { it.distanceMeters in 50.0..1_200.0 })
                assertTrue(result.items.all { it.bearingDegrees in 0f..360f })
                assertTrue(result.items.all { it.walkingMinutesEstimate >= 1 })
                assertTrue(result.items.all { !it.poi.address.isNullOrBlank() })
                assertTrue(result.items.all { !it.poi.openingHoursRaw.isNullOrBlank() })
            }
        }
        val phones = awaitPois(cities.first().point, PoiCategory.LIQUOR_STORE, 1_500.0, 10)
        assertTrue(phones.items.any { !it.poi.phone.isNullOrBlank() })
    }

    @Test(timeout = 30_000)
    fun spatialQuerySortsByDistanceAndOpenNowTreatsClosingSoonAsOpen() = runDbTest {
        insert(
            name = "Unknown Hours",
            lat = 40.00008983,
            lon = -74.0,
            category = PoiCategory.BAR_PUB.bitmask,
            hours = null,
        )
        insert(
            name = "Closing Soon",
            lat = 40.0,
            lon = -73.99906187,
            category = PoiCategory.BAR_PUB.bitmask,
            hours = "Mo-Su 18:00-21:30",
        )
        insert(
            name = "Open Later",
            lat = 40.00116780,
            lon = -74.0,
            category = PoiCategory.BAR_PUB.bitmask,
            hours = "Mo-Su 18:00-23:00",
        )
        insert(
            name = "Already Closed",
            lat = 40.00089831,
            lon = -74.0,
            category = PoiCategory.BAR_PUB.bitmask,
            hours = "Mo-Fr 09:00-17:00",
        )
        insert(
            name = "Weekend Only",
            lat = 39.99820338,
            lon = -74.0,
            category = PoiCategory.BAR_PUB.bitmask,
            hours = "Sa-Su 12:00-23:00",
        )
        insert(
            name = "Brewpub",
            lat = 40.00269493,
            lon = -74.0,
            category = PoiCategory.BAR_PUB.bitmask or PoiCategory.BREWERY.bitmask,
            hours = "24/7",
        )
        insert(
            name = "Far Open",
            lat = 40.0,
            lon = -73.99530935,
            category = PoiCategory.BAR_PUB.bitmask,
            hours = "24/7",
        )
        insert(
            name = "Corner Coffee",
            lat = 40.00044916,
            lon = -73.99953094,
            category = PoiCategory.COFFEE.bitmask,
            hours = "24/7",
        )
        insert(
            name = "Way Outside",
            lat = 40.0,
            lon = -73.94136690,
            category = PoiCategory.BAR_PUB.bitmask,
            hours = "24/7",
        )

        val origin = GeoPoint(40.0, -74.0)
        val all = awaitPois(origin, PoiCategory.BAR_PUB, radiusMeters = 2_000.0, limit = 20)
        assertEquals(
            listOf(
                "Unknown Hours",
                "Closing Soon",
                "Open Later",
                "Already Closed",
                "Weekend Only",
                "Brewpub",
                "Far Open",
            ),
            all.items.map { it.poi.name },
        )
        assertEquals(OpeningStatus.UNKNOWN, all.items[0].openingStatus)
        assertEquals(OpeningStatus.CLOSING_SOON, all.items.first { it.poi.name == "Closing Soon" }.openingStatus)
        assertEquals(OpeningStatus.OPEN, all.items.first { it.poi.name == "Open Later" }.openingStatus)
        assertEquals(OpeningStatus.CLOSED, all.items.first { it.poi.name == "Already Closed" }.openingStatus)
        assertTrue(all.items.first { it.poi.name == "Closing Soon" }.bearingDegrees in 80f..100f)
        assertEquals(DataFreshness.CACHED_STALE, all.freshness)

        val openOnly = awaitPois(
            origin,
            PoiCategory.BAR_PUB,
            radiusMeters = 2_000.0,
            limit = 20,
            openNowOnly = true,
        )
        assertEquals(
            listOf("Closing Soon", "Open Later", "Brewpub", "Far Open"),
            openOnly.items.map { it.poi.name },
        )
        assertTrue(openOnly.items.all { it.openingStatus == OpeningStatus.OPEN || it.openingStatus == OpeningStatus.CLOSING_SOON })

        val breweries = awaitPois(origin, PoiCategory.BREWERY, radiusMeters = 2_000.0, limit = 10)
        assertEquals(listOf("Brewpub"), breweries.items.map { it.poi.name })
    }

    @Test(timeout = 30_000)
    fun lruEvictionRemovesOldestCellsAndNeverDeletesSeed() = runDbTest {
        repository.ensureSeedLoaded()
        val seedBefore = database.poiDao().countSeed()
        val preserved = poi(
            id = 8_000_000_000_001L,
            name = "Seed Survivor",
            lat = 0.01,
            lon = 0.01,
            category = PoiCategory.LIQUOR_STORE.bitmask,
            hours = "24/7",
            seed = true,
        )
        database.poiDao().insertAll(listOf(preserved))
        val eightMb = 8L * 1024L * 1024L
        listOf(
            Triple(0, 1_000L, "old"),
            Triple(1, 2_000L, "middle"),
            Triple(2, 3_000L, "newest"),
        ).forEach { (latIndex, accessed, label) ->
            val entity = poi(
                id = 50L + latIndex,
                name = label,
                lat = latIndex * SpatialGrid.CELL_DEGREES + 0.01,
                lon = 0.01,
                category = PoiCategory.BAR_PUB.bitmask,
                hours = "24/7",
                seed = false,
            )
            database.poiDao().insertAll(listOf(entity))
            database.offlinePackDao().upsertCells(
                listOf(
                    SpatialCellEntity(
                        cellKey = SpatialGrid.cellKey(entity.cellLat, entity.cellLon),
                        cellLat = entity.cellLat,
                        cellLon = entity.cellLon,
                        fetchedAtEpochMs = accessed,
                        lastAccessedAtEpochMs = accessed,
                        poiCount = 1,
                        estimatedBytes = eightMb,
                    ),
                ),
            )
        }

        packs.enforceStorageBudget(10)

        val remaining = database.offlinePackDao().cellsByLru()
        assertEquals(listOf(SpatialGrid.cellKey(2, 0)), remaining.map { it.cellKey })
        assertEquals(eightMb, database.offlinePackDao().totalEstimatedBytes())
        assertNotNull(database.poiDao().observeCount().first().let { count ->
            assertTrue(count >= seedBefore)
            count
        })
        assertTrue(database.poiDao().countSeed() >= seedBefore + 1)
        val cachedNames = database.poiDao().observeInCellBounds(
            minCellLat = 0,
            maxCellLat = 5,
            minCellLon = 0,
            maxCellLon = 1,
            minLat = -1.0,
            maxLat = 1.0,
            minLon = -1.0,
            maxLon = 1.0,
            mask = PoiCategory.BAR_PUB.bitmask or PoiCategory.LIQUOR_STORE.bitmask,
        ).first().map { it.name }
        assertTrue(cachedNames.contains("Seed Survivor"))
        assertTrue(cachedNames.contains("newest"))
        assertFalse(cachedNames.contains("old"))
        assertFalse(cachedNames.contains("middle"))
    }

    @Test(timeout = 30_000)
    fun storageBudgetIsCappedAtTwentyFiveMegabytes() = runDbTest {
        val eightMb = 8L * 1024L * 1024L
        repeat(4) { index ->
            database.offlinePackDao().upsertCells(
                listOf(
                    SpatialCellEntity(
                        cellKey = "$index:9",
                        cellLat = index,
                        cellLon = 9,
                        fetchedAtEpochMs = index.toLong(),
                        lastAccessedAtEpochMs = index.toLong(),
                        poiCount = 1,
                        estimatedBytes = eightMb,
                    ),
                ),
            )
        }
        packs.enforceStorageBudget(100)
        val remaining = database.offlinePackDao().cellsByLru()
        assertEquals(3, remaining.size)
        assertFalse(remaining.any { it.cellKey == "0:9" })
        assertEquals(24L * 1024L * 1024L, database.offlinePackDao().totalEstimatedBytes())
    }

    @Test(timeout = 30_000)
    fun refreshUsesFreshCellsAndPackDownloadCanBeDeleted() = runDbTest {
        network.online = true
        val origin = GeoPoint(10.0, 10.0)
        val cells = SpatialGrid.cellsCovering(origin, 1_000.0)
        val now = clock.millis()
        database.offlinePackDao().upsertCells(
            cells.map { cell ->
                SpatialCellEntity(
                    cellKey = cell.key,
                    cellLat = cell.cellLat,
                    cellLon = cell.cellLon,
                    fetchedAtEpochMs = now,
                    lastAccessedAtEpochMs = now,
                    poiCount = 0,
                    estimatedBytes = 0L,
                )
            },
        )
        val skipped = repository.refreshNearby(origin, radiusMeters = 1_000.0, forceNetwork = false)
        assertEquals(0, skipped.getOrThrow())
        assertEquals(0, remote.calls)

        val forced = repository.refreshNearby(origin, radiusMeters = 1_000.0, forceNetwork = true)
        assertEquals(0, forced.getOrThrow())
        assertEquals(1, remote.calls)

        network.online = false
        val offline = repository.refreshNearby(origin, radiusMeters = 1_000.0, forceNetwork = true)
        assertTrue(offline.isFailure)
        assertEquals(1, remote.calls)

        network.online = true
        remote.pois = listOf(
            poi(
                id = 77L,
                name = "Equator Spirits",
                lat = 0.0,
                lon = 0.0,
                category = PoiCategory.LIQUOR_STORE.bitmask,
                hours = "Mo-Su 10:00-22:00",
                seed = false,
            ),
        )
        val pack = packs.downloadRegionPack("Gulf Cache", GeoPoint(0.0, 0.0), radiusKm = 5).getOrThrow()
        assertEquals(1, pack.poiCount)
        assertTrue(pack.estimatedBytes > 0)
        assertEquals(2, remote.calls)
        val completed = packs.syncProgress.value
        assertTrue(completed is SyncProgress.Completed && !completed.fromCache)

        val again = packs.downloadRegionPack("Gulf Cache", GeoPoint(0.0, 0.0), radiusKm = 5).getOrThrow()
        assertEquals(2, remote.calls)
        assertTrue(packs.syncProgress.value is SyncProgress.Completed && (packs.syncProgress.value as SyncProgress.Completed).fromCache)
        assertEquals(again.id, pack.id)

        packs.deletePack(pack.id)
        assertEquals(null, database.offlinePackDao().packById(pack.id))
        val left = database.poiDao().observeInCellBounds(
            minCellLat = -2,
            maxCellLat = 2,
            minCellLon = -2,
            maxCellLon = 2,
            minLat = -1.0,
            maxLat = 1.0,
            minLon = -1.0,
            maxLon = 1.0,
            mask = PoiCategory.LIQUOR_STORE.bitmask,
        ).first()
        assertTrue(left.none { it.name == "Equator Spirits" && !it.isSeedData })
    }

    @Test(timeout = 30_000)
    fun clearAllCachedDataKeepsTheSeedAtlas() = runDbTest {
        repository.ensureSeedLoaded()
        val seedBefore = database.poiDao().countSeed()
        database.poiDao().insertAll(
            listOf(
                poi(
                    id = 90L,
                    name = "Downloaded",
                    lat = 1.0,
                    lon = 1.0,
                    category = PoiCategory.BAR_PUB.bitmask,
                    hours = "24/7",
                    seed = false,
                ),
            ),
        )
        packs.clearAllCachedData()
        assertEquals(seedBefore, database.poiDao().countSeed())
        assertEquals(0, database.offlinePackDao().cellCount())
        assertEquals(SyncProgress.Idle, packs.syncProgress.value)
        val names = database.poiDao().observeInCellBounds(
            minCellLat = -5000,
            maxCellLat = 5000,
            minCellLon = -5000,
            maxCellLon = 5000,
            minLat = -90.0,
            maxLat = 90.0,
            minLon = -180.0,
            maxLon = 180.0,
            mask = PoiCategory.entries.fold(0) { acc, category -> acc or category.bitmask },
        ).first()
        assertTrue(names.none { it.name == "Downloaded" })
        assertEquals(seedBefore, names.count { it.isSeedData })
    }

    @Test(timeout = 30_000)
    fun dataStoreRoundTripsEveryPreference() = runDbTest {
        withPreferenceStore { store ->
            val repo = DataStorePreferencesRepository(store)
            assertEquals(UserPreferences(), repo.preferences.first())
            val updated = UserPreferences(
                onboardingCompleted = true,
                selectedCategory = PoiCategory.BREWERY,
                distanceUnit = DistanceUnit.METRIC,
                mysteryModeDefault = false,
                openNowOnly = true,
                dynamicColorEnabled = false,
                themeMode = ThemeMode.AMOLED,
                hapticGuidanceEnabled = false,
                trueNorthEnabled = false,
                demoModeEnabled = true,
                demoCityId = "tokyo_shibuya",
                offlineStorageBudgetMb = 20,
                autoPrefetchOnWifi = false,
                hapticIntensity = HapticIntensity.OFF,
            )
            repo.update { updated }
            assertEquals(updated, repo.preferences.first())
        }
    }

    @Test(timeout = 30_000)
    fun dataStoreKeepsLegacyHapticsFlagInSyncWithEveryIntensity() = runDbTest {
        withPreferenceStore { store ->
            val intensityKey = stringPreferencesKey("haptic_intensity")
            val enabledKey = booleanPreferencesKey("haptic_guidance_enabled")
            val repo = DataStorePreferencesRepository(store)
            for (intensity in HapticIntensity.entries) {
                repo.update { it.copy(hapticIntensity = intensity) }
                val enabled = intensity != HapticIntensity.OFF
                val raw = store.data.first()
                assertEquals(intensity.name, raw[intensityKey])
                assertEquals(enabled, raw[enabledKey])
                assertEquals(
                    UserPreferences(hapticGuidanceEnabled = enabled, hapticIntensity = intensity),
                    repo.preferences.first(),
                )
            }

            repo.update { it.copy(hapticGuidanceEnabled = false) }
            assertEquals(HapticIntensity.OFF, repo.preferences.first().hapticIntensity)
            repo.update { it.copy(hapticGuidanceEnabled = true) }
            assertEquals(HapticIntensity.BALANCED, repo.preferences.first().hapticIntensity)

            repo.update { it.copy(hapticGuidanceEnabled = false, hapticIntensity = HapticIntensity.CRISP) }
            assertTrue(repo.preferences.first().hapticGuidanceEnabled)
        }
    }

    @Test(timeout = 30_000)
    fun dataStoreDerivesMissingOrUnknownIntensityFromLegacyHapticsFlag() = runDbTest {
        withPreferenceStore { store ->
            val intensityKey = stringPreferencesKey("haptic_intensity")
            val enabledKey = booleanPreferencesKey("haptic_guidance_enabled")
            val repo = DataStorePreferencesRepository(store)

            for (enabled in listOf(true, false)) {
                store.edit {
                    it.remove(intensityKey)
                    it[enabledKey] = enabled
                }
                val expected = if (enabled) HapticIntensity.BALANCED else HapticIntensity.OFF
                assertEquals(expected, repo.preferences.first().hapticIntensity)
                assertEquals(enabled, repo.preferences.first().hapticGuidanceEnabled)

                store.edit { it[intensityKey] = "FUTURE_LEVEL" }
                assertEquals(expected, repo.preferences.first().hapticIntensity)
                repo.update { it.copy(trueNorthEnabled = false) }
                assertEquals(expected.name, store.data.first()[intensityKey])
                assertEquals(enabled, store.data.first()[enabledKey])
            }

            // A valid new key wins over a stale flag (for example after using an older build).
            store.edit { it[intensityKey] = HapticIntensity.SUBTLE.name }
            assertEquals(HapticIntensity.SUBTLE, repo.preferences.first().hapticIntensity)
            assertTrue(repo.preferences.first().hapticGuidanceEnabled)
        }
    }

    private suspend fun withPreferenceStore(test: suspend (DataStore<Preferences>) -> Unit) {
        val file = File(context.cacheDir, "prefs-${System.nanoTime()}.preferences_pb")
        val job = SupervisorJob()
        try {
            test(PreferenceDataStoreFactory.create(
                scope = CoroutineScope(job + Dispatchers.IO),
                produceFile = { file },
            ))
        } finally {
            job.cancelAndJoin()
            file.delete()
        }
    }

    @Test(timeout = 30_000)
    fun packDownloadKeepsVenuesOutsideTheCircleInTheSameCell() = runDbTest {
        network.online = true
        val center = GeoPoint(0.01, 0.01)
        val far = GeoPoint(0.049, 0.01)
        assertEquals(SpatialGrid.cellOf(center), SpatialGrid.cellOf(far))
        assertTrue(GeoMath.haversineMeters(center, far) > 1_000.0)
        remote.pois = listOf(
            poi(id = 11L, name = "Inside Circle", lat = center.latitude, lon = center.longitude, category = PoiCategory.LIQUOR_STORE.bitmask, hours = "24/7", seed = false),
            poi(id = 12L, name = "Same Cell Outside", lat = far.latitude, lon = far.longitude, category = PoiCategory.LIQUOR_STORE.bitmask, hours = "24/7", seed = false),
        )
        val pack = packs.downloadRegionPack("Edge Pack", center, radiusKm = 1).getOrThrow()
        assertEquals(1, pack.poiCount)
        val stored = database.poiDao().cachedInCellSpan(
            minCellLat = SpatialGrid.cellLat(center.latitude),
            maxCellLat = SpatialGrid.cellLat(center.latitude),
            minCellLon = SpatialGrid.cellLon(center.longitude),
            maxCellLon = SpatialGrid.cellLon(center.longitude),
        )
        assertEquals(setOf("Inside Circle", "Same Cell Outside"), stored.map { it.name }.toSet())
    }

    @Test(timeout = 30_000)
    fun oversizedPackIsRejectedWithoutSaving() = runDbTest {
        network.online = true
        preferences.update { it.copy(offlineStorageBudgetMb = 1) }
        remote.pois = listOf(
            poi(
                id = 21L,
                name = "X".repeat(1_500_000),
                lat = 0.0,
                lon = 0.0,
                category = PoiCategory.LIQUOR_STORE.bitmask,
                hours = "24/7",
                seed = false,
            ),
        )
        val result = packs.downloadRegionPack("Too Big", GeoPoint(0.0, 0.0), radiusKm = 1)
        assertTrue(result.isFailure)
        assertTrue(packs.syncProgress.value is SyncProgress.Failed)
        assertEquals(0, database.offlinePackDao().cellCount())
        assertTrue(database.offlinePackDao().allPacks().isEmpty())
    }

    @Test(timeout = 30_000)
    fun liveCellHidesSeedRowsInThatCell() = runDbTest {
        val seedPoi = poi(
            id = 9_000_000_000_001L,
            name = "Seed Ghost",
            lat = 0.01,
            lon = 0.01,
            category = PoiCategory.LIQUOR_STORE.bitmask,
            hours = "24/7",
            seed = true,
        )
        val livePoi = poi(
            id = 31L,
            name = "Live Bottle",
            lat = 0.011,
            lon = 0.011,
            category = PoiCategory.LIQUOR_STORE.bitmask,
            hours = "24/7",
            seed = false,
        )
        database.poiDao().insertAll(listOf(seedPoi, livePoi))
        val cell = SpatialGrid.cellOf(seedPoi.latitude, seedPoi.longitude)
        database.offlinePackDao().upsertCells(
            listOf(
                SpatialCellEntity(
                    cellKey = cell.key,
                    cellLat = cell.cellLat,
                    cellLon = cell.cellLon,
                    fetchedAtEpochMs = clock.millis(),
                    lastAccessedAtEpochMs = clock.millis(),
                    poiCount = 1,
                    estimatedBytes = 200L,
                ),
            ),
        )
        val visible = awaitPois(GeoPoint(0.01, 0.01), PoiCategory.LIQUOR_STORE, radiusMeters = 2_000.0, limit = 10)
        assertEquals(listOf("Live Bottle"), visible.items.map { it.poi.name })
    }

    private fun openSeedAsset(): ByteArray {
        val name = listOf("seed_pois.json.gz", "seed_pois.json").firstOrNull { candidate ->
            try {
                context.assets.open(candidate).close()
                true
            } catch (_: IOException) {
                false
            }
        } ?: error("seed atlas asset missing")
        return context.assets.open(name).use { it.readBytes() }
    }

    private suspend fun awaitPois(
        origin: GeoPoint,
        category: PoiCategory,
        radiusMeters: Double,
        limit: Int,
        openNowOnly: Boolean = false,
    ): PoiQueryResult {
        return withTimeout(5_000) {
            repository.observeNearestPois(
                origin = origin,
                category = category,
                openNowOnly = openNowOnly,
                radiusMeters = radiusMeters,
                limit = limit,
            ).first()
        }
    }

    private var nextInsertedId = 1_000L

    private suspend fun insert(
        name: String,
        lat: Double,
        lon: Double,
        category: Int,
        hours: String?,
    ) {
        database.poiDao().insertAll(
            listOf(
                poi(
                    id = nextInsertedId++,
                    name = name,
                    lat = lat,
                    lon = lon,
                    category = category,
                    hours = hours,
                    seed = false,
                ),
            ),
        )
    }

    private fun poi(
        id: Long,
        name: String,
        lat: Double,
        lon: Double,
        category: Int,
        hours: String?,
        seed: Boolean,
    ): PoiEntity {
        return PoiEntity(
            id = id,
            name = name,
            categoryBitmask = category,
            latitude = lat,
            longitude = lon,
            cellLat = SpatialGrid.cellLat(lat),
            cellLon = SpatialGrid.cellLon(lon),
            address = "1 Test St",
            openingHoursRaw = hours,
            phone = null,
            website = null,
            updatedAtEpochMs = clock.millis(),
            isSeedData = seed,
        )
    }

    private class MutableNetwork(online: Boolean) : NetworkStatus {
        private val state = MutableStateFlow(online)
        var online: Boolean
            get() = state.value
            set(value) {
                state.value = value
            }

        override fun isOnline(): Boolean = state.value

        override fun observe(): Flow<Boolean> = state
    }

    private class FakeRemote : PoiRemoteSource {
        var calls: Int = 0
        var pois: List<PoiEntity> = emptyList()

        override suspend fun fetchPois(box: GeoBoundingBox): List<PoiEntity> {
            calls += 1
            return pois
        }
    }

    private class MemoryPreferences(
        initial: UserPreferences = UserPreferences(),
    ) : PreferencesRepository {
        private val state = MutableStateFlow(initial)
        override val preferences: Flow<UserPreferences> = state

        override suspend fun update(transform: (UserPreferences) -> UserPreferences) {
            state.value = transform(state.value)
        }
    }
}
