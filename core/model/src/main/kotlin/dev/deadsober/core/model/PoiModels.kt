package dev.deadsober.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class PoiCategory(
    val id: String,
    val displayName: String,
    val shortLabel: String,
    val bitmask: Int,
    val tagline: String,
) {
    LIQUOR_STORE(
        id = "liquor_store",
        displayName = "Liquor Store",
        shortLabel = "Liquor",
        bitmask = 1 shl 0,
        tagline = "Spirits, bottles & cold beer runs",
    ),
    BAR_PUB(
        id = "bar_pub",
        displayName = "Bar & Pub",
        shortLabel = "Bars",
        bitmask = 1 shl 1,
        tagline = "Draft taps, cocktails & neon glow",
    ),
    BREWERY(
        id = "brewery",
        displayName = "Brewery",
        shortLabel = "Breweries",
        bitmask = 1 shl 2,
        tagline = "Fresh pours & local taprooms",
    ),
    WINE_SHOP(
        id = "wine_shop",
        displayName = "Wine Shop",
        shortLabel = "Wine",
        bitmask = 1 shl 3,
        tagline = "Vintages & cellar bottles",
    ),
    LATE_NIGHT_FOOD(
        id = "late_night_food",
        displayName = "Late-Night Bites",
        shortLabel = "Food",
        bitmask = 1 shl 4,
        tagline = "Post-pour tacos, slices & diners",
    ),
    COFFEE(
        id = "coffee",
        displayName = "Coffee",
        shortLabel = "Coffee",
        bitmask = 1 shl 5,
        tagline = "Morning recovery & espresso",
    ),
    CONVENIENCE(
        id = "convenience",
        displayName = "Corner Store",
        shortLabel = "Corner",
        bitmask = 1 shl 6,
        tagline = "Ice, mixers & quick stops",
    ),
    ;

    companion object {
        fun fromId(id: String): PoiCategory = entries.firstOrNull { it.id == id } ?: LIQUOR_STORE
    }
}

@Serializable
enum class OpeningStatus {
    OPEN,
    CLOSING_SOON,
    CLOSED,
    UNKNOWN,
}

@Serializable
data class Poi(
    val id: Long,
    val name: String,
    val category: PoiCategory,
    val location: GeoPoint,
    val address: String? = null,
    val openingHoursRaw: String? = null,
    val phone: String? = null,
    val website: String? = null,
    val updatedAtEpochMs: Long = 0L,
    val isSeedData: Boolean = false,
)

data class RankedPoi(
    val poi: Poi,
    val distanceMeters: Double,
    val bearingDegrees: Float,
    val openingStatus: OpeningStatus,
    val walkingMinutesEstimate: Int,
)
