package dev.deadsober.core.data.seed

import android.content.Context
import dev.deadsober.core.data.SpatialGrid
import dev.deadsober.core.data.db.PoiEntity
import dev.deadsober.core.data.db.DeadSoberDatabase
import dev.deadsober.core.model.DemoCity
import dev.deadsober.core.model.GeoPoint
import java.time.ZoneId
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.util.zip.GZIPInputStream

internal object DemoCities {
    fun zoneId(cityId: String): ZoneId = when (cityId) {
        "nyc_east_village" -> ZoneId.of("America/New_York")
        "london_soho" -> ZoneId.of("Europe/London")
        "tokyo_shibuya" -> ZoneId.of("Asia/Tokyo")
        "sf_mission" -> ZoneId.of("America/Los_Angeles")
        "chicago_west_loop", "austin_sixth" -> ZoneId.of("America/Chicago")
        else -> ZoneId.systemDefault()
    }

    val all: List<DemoCity> = listOf(
        DemoCity(
            id = "nyc_east_village",
            name = "East Village",
            subtitle = "New York",
            point = GeoPoint(40.7264, -73.9818),
        ),
        DemoCity(
            id = "london_soho",
            name = "Soho",
            subtitle = "London",
            point = GeoPoint(51.5135, -0.1310),
        ),
        DemoCity(
            id = "tokyo_shibuya",
            name = "Shibuya",
            subtitle = "Tokyo",
            point = GeoPoint(35.6595, 139.7004),
        ),
        DemoCity(
            id = "sf_mission",
            name = "The Mission",
            subtitle = "San Francisco",
            point = GeoPoint(37.7599, -122.4148),
        ),
        DemoCity(
            id = "chicago_west_loop",
            name = "West Loop",
            subtitle = "Chicago",
            point = GeoPoint(41.8826, -87.6448),
        ),
        DemoCity(
            id = "austin_sixth",
            name = "Sixth Street",
            subtitle = "Austin",
            point = GeoPoint(30.2672, -97.7431),
        ),
    )
}

class SeedAtlasLoader(
    private val context: Context,
    private val database: DeadSoberDatabase,
    private val json: Json = Json { ignoreUnknownKeys = true },
) {
    private val mutex = Mutex()
    private var cached: SeedAtlas? = null

    suspend fun ensureSeedLoaded() {
        mutex.withLock {
            val atlas = cached ?: readAtlas().also { cached = it }
            if (database.poiDao().countSeed() >= atlas.pois.size) return
            val entities = atlas.pois.map { it.toEntity() }
            database.poiDao().runInTransaction {
                entities.chunked(INSERT_CHUNK).forEach { chunk ->
                    database.poiDao().insertAll(chunk)
                }
            }
        }
    }

    private fun readAtlas(): SeedAtlas {
        val bytes = openSeed().use { input ->
            val buffered = input.buffered()
            buffered.mark(4)
            val header = ByteArray(2)
            val read = buffered.read(header)
            buffered.reset()
            if (read == 2 && header[0] == GZIP_MAGIC_0 && header[1] == GZIP_MAGIC_1) {
                GZIPInputStream(buffered).readBytes()
            } else {
                buffered.readBytes()
            }
        }
        return json.decodeFromString(SeedAtlas.serializer(), bytes.toString(Charsets.UTF_8))
    }

    /**
     * The source asset is `seed_pois.json.gz`. Android's asset merger unpacks `*.gz`
     * and drops the extension, so a packaged build exposes `seed_pois.json` instead.
     */
    private fun openSeed(): InputStream {
        var lastMissing: IOException? = null
        for (name in ASSET_NAMES) {
            try {
                return context.assets.open(name)
            } catch (missing: IOException) {
                lastMissing = missing
            }
            val fromClasspath = SeedAtlasLoader::class.java.classLoader?.getResourceAsStream(name)
                ?: Thread.currentThread().contextClassLoader?.getResourceAsStream(name)
            if (fromClasspath != null) return fromClasspath
        }
        throw lastMissing ?: FileNotFoundException(ASSET_NAMES.first())
    }

    private companion object {
        val ASSET_NAMES = listOf("seed_pois.json.gz", "seed_pois.json")
        const val INSERT_CHUNK = 80
        val GZIP_MAGIC_0 = 0x1f.toByte()
        val GZIP_MAGIC_1 = 0x8b.toByte()
    }
}

@Serializable
internal data class SeedAtlas(
    val pois: List<SeedPoi> = emptyList(),
)

@Serializable
internal data class SeedPoi(
    @SerialName("i") val id: Long,
    @SerialName("n") val name: String,
    @SerialName("c") val categoryBitmask: Int,
    @SerialName("a") val latitude: Double,
    @SerialName("o") val longitude: Double,
    @SerialName("d") val address: String? = null,
    @SerialName("h") val openingHoursRaw: String? = null,
    @SerialName("p") val phone: String? = null,
    @SerialName("w") val website: String? = null,
)

internal fun SeedPoi.toEntity(): PoiEntity {
    val cellLat = SpatialGrid.cellLat(latitude)
    val cellLon = SpatialGrid.cellLon(longitude)
    return PoiEntity(
        id = id,
        name = name,
        categoryBitmask = categoryBitmask,
        latitude = latitude,
        longitude = longitude,
        cellLat = cellLat,
        cellLon = cellLon,
        address = address,
        openingHoursRaw = openingHoursRaw,
        phone = phone,
        website = website,
        updatedAtEpochMs = 0L,
        isSeedData = true,
    )
}
