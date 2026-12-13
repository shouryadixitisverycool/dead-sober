package dev.trueproof.core.model

import kotlinx.serialization.Serializable
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

@Serializable
data class GeoPoint(
    val latitude: Double,
    val longitude: Double,
    val altitudeMeters: Double? = null,
)

data class GeoBoundingBox(
    val minLat: Double,
    val maxLat: Double,
    val minLon: Double,
    val maxLon: Double,
)

object GeoMath {
    private const val EARTH_RADIUS_METERS = 6_371_008.8
    private const val METERS_PER_DEGREE_LAT = 111_320.0

    fun haversineMeters(from: GeoPoint, to: GeoPoint): Double {
        val lat1 = Math.toRadians(from.latitude)
        val lat2 = Math.toRadians(to.latitude)
        val dLat = lat2 - lat1
        val dLon = Math.toRadians(to.longitude - from.longitude)
        val sinHalfLat = sin(dLat / 2.0)
        val sinHalfLon = sin(dLon / 2.0)
        val a = sinHalfLat * sinHalfLat + cos(lat1) * cos(lat2) * sinHalfLon * sinHalfLon
        val c = 2.0 * asin(sqrt(a.coerceIn(0.0, 1.0)))
        return EARTH_RADIUS_METERS * c
    }

    /**
     * Returns initial forward azimuth (bearing) in degrees [0, 360) from [from] to [to],
     * relative to True North.
     */
    fun initialBearingDegrees(from: GeoPoint, to: GeoPoint): Float {
        val lat1 = Math.toRadians(from.latitude)
        val lat2 = Math.toRadians(to.latitude)
        val dLon = Math.toRadians(to.longitude - from.longitude)
        val y = sin(dLon) * cos(lat2)
        val x = cos(lat1) * sin(lat2) - sin(lat1) * cos(lat2) * cos(dLon)
        val bearing = Math.toDegrees(atan2(y, x))
        return normalizeAngle360(bearing.toFloat())
    }

    fun normalizeAngle360(degrees: Float): Float {
        val mod = degrees % 360f
        return if (mod < 0f) mod + 360f else if (mod == -0f) 0f else mod
    }

    /**
     * Shortest signed angular delta in degrees in (-180, 180] to rotate from [fromDegrees] to [toDegrees].
     */
    fun shortestAngularDeltaDegrees(fromDegrees: Float, toDegrees: Float): Float {
        var delta = (toDegrees - fromDegrees) % 360f
        if (delta > 180f) delta -= 360f
        if (delta <= -180f) delta += 360f
        return if (delta == -0f) 0f else delta
    }

    fun boundingBoxForRadiusMeters(center: GeoPoint, radiusMeters: Double): GeoBoundingBox {
        val clampedRadius = radiusMeters.coerceAtLeast(0.0)
        val latDelta = clampedRadius / METERS_PER_DEGREE_LAT
        val cosLat = cos(Math.toRadians(center.latitude)).coerceAtLeast(0.01)
        val lonDelta = clampedRadius / (METERS_PER_DEGREE_LAT * cosLat)
        return GeoBoundingBox(
            minLat = (center.latitude - latDelta).coerceIn(-90.0, 90.0),
            maxLat = (center.latitude + latDelta).coerceIn(-90.0, 90.0),
            minLon = (center.longitude - lonDelta).coerceIn(-180.0, 180.0),
            maxLon = (center.longitude + lonDelta).coerceIn(-180.0, 180.0),
        )
    }

    /**
     * Estimates brisk walking time in whole minutes (approx. 1.35 m/s = 81 m/min).
     */
    fun walkingMinutesEstimate(distanceMeters: Double): Int {
        if (distanceMeters <= 40.0) return 1
        return kotlin.math.ceil(distanceMeters / 81.0).toInt().coerceAtLeast(1)
    }
}
