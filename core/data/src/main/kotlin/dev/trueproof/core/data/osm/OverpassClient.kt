package dev.trueproof.core.data.osm

import dev.trueproof.core.data.SpatialGrid
import dev.trueproof.core.data.db.PoiEntity
import dev.trueproof.core.model.GeoBoundingBox
import dev.trueproof.core.model.PoiCategory
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException

fun interface PoiRemoteSource {
    suspend fun fetchPois(box: GeoBoundingBox): List<PoiEntity>
}

class OverpassClient(
    private val httpClient: OkHttpClient = sharedClient,
    private val mirrors: List<String> = DEFAULT_MIRRORS,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val nowEpochMs: () -> Long = System::currentTimeMillis,
) : PoiRemoteSource {

    override suspend fun fetchPois(box: GeoBoundingBox): List<PoiEntity> = withContext(ioDispatcher) {
        if (mirrors.isEmpty()) throw IOException("No Overpass mirrors configured")
        val query = buildOverpassQuery(box)
        var lastError: IOException? = null
        for (mirror in mirrors) {
            try {
                when (val attempt = execute(mirror, query)) {
                    is Attempt.Ok -> return@withContext parseElements(attempt.body, nowEpochMs())
                    Attempt.Retry -> {
                        lastError = IOException("Overpass mirror unavailable: $mirror")
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (fatal: FatalHttpStatus) {
                throw fatal
            } catch (io: IOException) {
                lastError = io
            } catch (badJson: SerializationException) {
                lastError = IOException("Overpass response from $mirror was not usable", badJson)
            }
        }
        throw lastError ?: IOException("Overpass request failed")
    }

    /**
     * HTTP 429 and 5xx are retryable. Other HTTP errors fail the request.
     * Socket failures throw [IOException] so the caller can try the next mirror.
     */
    private fun execute(mirror: String, query: String): Attempt {
        val request = Request.Builder()
            .url(mirror)
            .header("User-Agent", USER_AGENT)
            .post(FormBody.Builder().add("data", query).build())
            .build()
        httpClient.newCall(request).execute().use { response ->
            val code = response.code
            if (code == 429 || code in 500..599) return Attempt.Retry
            if (!response.isSuccessful) {
                throw FatalHttpStatus("Overpass HTTP $code from $mirror")
            }
            return Attempt.Ok(response.body?.string().orEmpty())
        }
    }

    private fun parseElements(body: String, fetchedAtEpochMs: Long): List<PoiEntity> {
        val payload = json.decodeFromString(OverpassResponse.serializer(), body)
        val merged = LinkedHashMap<Long, PoiEntity>()
        for (element in payload.elements) {
            val entity = element.toEntity(fetchedAtEpochMs) ?: continue
            val previous = merged[entity.id]
            merged[entity.id] = if (previous == null) {
                entity
            } else {
                previous.copy(categoryBitmask = previous.categoryBitmask or entity.categoryBitmask)
            }
        }
        return merged.values.toList()
    }

    companion object {
        const val USER_AGENT: String = "TrueProof-Android/1.0"

        val DEFAULT_MIRRORS: List<String> = listOf(
            "https://overpass-api.de/api/interpreter",
            "https://overpass.kumi.systems/api/interpreter",
            "https://maps.mail.ru/osm/tools/overpass/api/interpreter",
        )

        private val sharedClient: OkHttpClient by lazy { newClient() }

        fun newClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
            .build()

        private val json = Json {
            ignoreUnknownKeys = true
            isLenient = true
        }

        internal fun buildOverpassQuery(box: GeoBoundingBox): String {
            val bbox = String.format(
                Locale.US,
                "%.6f,%.6f,%.6f,%.6f",
                box.minLat,
                box.minLon,
                box.maxLat,
                box.maxLon,
            )
            return buildString {
                append("[out:json][timeout:20];\n(\n")
                for ((key, value) in TAG_FILTERS) {
                    append("node[\"").append(key).append("\"=\"").append(value).append("\"](")
                    append(bbox).append(");\n")
                    append("way[\"").append(key).append("\"=\"").append(value).append("\"](")
                    append(bbox).append(");\n")
                }
                append(");\nout center tags;")
            }
        }

        private val TAG_FILTERS: List<Pair<String, String>> = listOf(
            "shop" to "alcohol",
            "amenity" to "bar",
            "amenity" to "pub",
            "craft" to "brewery",
            "shop" to "wine",
            "amenity" to "fast_food",
            "amenity" to "cafe",
            "shop" to "coffee",
            "shop" to "convenience",
        )
    }
}

internal fun categoryBitmask(tags: Map<String, String>): Int {
    var mask = 0
    val shop = tags["shop"]
    val amenity = tags["amenity"]
    val craft = tags["craft"]
    if (shop == "alcohol") mask = mask or PoiCategory.LIQUOR_STORE.bitmask
    if (amenity == "bar" || amenity == "pub") mask = mask or PoiCategory.BAR_PUB.bitmask
    if (craft == "brewery") mask = mask or PoiCategory.BREWERY.bitmask
    if (shop == "wine") mask = mask or PoiCategory.WINE_SHOP.bitmask
    if (amenity == "fast_food") mask = mask or PoiCategory.LATE_NIGHT_FOOD.bitmask
    if (amenity == "cafe" || shop == "coffee") mask = mask or PoiCategory.COFFEE.bitmask
    if (shop == "convenience") mask = mask or PoiCategory.CONVENIENCE.bitmask
    return mask
}

internal fun stableOsmId(type: String, osmId: Long): Long {
    if (!type.equals("way", ignoreCase = true)) return osmId
    if (osmId == Long.MIN_VALUE) return osmId
    return -osmId
}

@Serializable
private data class OverpassResponse(
    val elements: List<OverpassElement> = emptyList(),
)

@Serializable
private data class OverpassCenter(
    val lat: Double = Double.NaN,
    val lon: Double = Double.NaN,
)

@Serializable
private data class OverpassElement(
    val type: String = "",
    val id: Long = 0L,
    val lat: Double? = null,
    val lon: Double? = null,
    val center: OverpassCenter? = null,
    val tags: Map<String, String> = emptyMap(),
) {
    fun toEntity(fetchedAtEpochMs: Long): PoiEntity? {
        val name = tags["name"]?.trim().orEmpty()
        if (name.isEmpty()) return null
        val latitude = lat ?: center?.lat
        val longitude = lon ?: center?.lon
        if (latitude == null || longitude == null || latitude.isNaN() || longitude.isNaN()) return null
        val mask = categoryBitmask(tags)
        if (mask == 0) return null
        val cellLat = SpatialGrid.cellLat(latitude)
        val cellLon = SpatialGrid.cellLon(longitude)
        return PoiEntity(
            id = stableOsmId(type, id),
            name = name,
            categoryBitmask = mask,
            latitude = latitude,
            longitude = longitude,
            cellLat = cellLat,
            cellLon = cellLon,
            address = formatAddress(tags),
            openingHoursRaw = tags["opening_hours"]?.trim()?.ifEmpty { null },
            phone = (tags["phone"] ?: tags["contact:phone"])?.trim()?.ifEmpty { null },
            website = (tags["website"] ?: tags["contact:website"])?.trim()?.ifEmpty { null },
            updatedAtEpochMs = fetchedAtEpochMs,
            isSeedData = false,
        )
    }
}

private class FatalHttpStatus(message: String) : IOException(message)

private sealed interface Attempt {
    data class Ok(val body: String) : Attempt
    data object Retry : Attempt
}

private fun formatAddress(tags: Map<String, String>): String? {
    val full = tags["addr:full"]?.trim().orEmpty()
    if (full.isNotEmpty()) return full
    val house = tags["addr:housenumber"]?.trim().orEmpty()
    val street = tags["addr:street"]?.trim().orEmpty()
    val city = tags["addr:city"]?.trim().orEmpty()
    val line = listOf(house, street).filter { it.isNotEmpty() }.joinToString(" ")
    val formatted = listOf(line, city).filter { it.isNotEmpty() }.joinToString(", ")
    return formatted.ifEmpty { null }
}
