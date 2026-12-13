package dev.deadsober.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GeoMathAndFormatterTest {
    @Test
    fun haversineMatchesKnownDistanceBetweenNycLandmarks() {
        val washingtonSquare = GeoPoint(40.7308, -73.9973)
        val astorPlace = GeoPoint(40.7298, -73.9910)
        val meters = GeoMath.haversineMeters(washingtonSquare, astorPlace)
        assertTrue("Expected ~540m, got $meters", meters in 500.0..590.0)
    }

    @Test
    fun bearingPointsDueEastAndNorthCorrectly() {
        val origin = GeoPoint(40.7300, -74.0000)
        val north = GeoPoint(40.7400, -74.0000)
        val east = GeoPoint(40.7300, -73.9900)
        assertEquals(0f, GeoMath.initialBearingDegrees(origin, north), 0.2f)
        assertEquals(90f, GeoMath.initialBearingDegrees(origin, east), 0.5f)
    }

    @Test
    fun shortestAngularDeltaHandles360Wraparound() {
        assertEquals(4f, GeoMath.shortestAngularDeltaDegrees(358f, 2f), 0.001f)
        assertEquals(-4f, GeoMath.shortestAngularDeltaDegrees(2f, 358f), 0.001f)
        assertEquals(180f, GeoMath.shortestAngularDeltaDegrees(0f, 180f), 0.001f)
    }

    @Test
    fun distanceFormatterSwitchesFeetToMilesAndMetersToKm() {
        val shortImp = DistanceFormatter.format(38.4, DistanceUnit.IMPERIAL)
        assertEquals("126ft", shortImp.compactText)

        val longImp = DistanceFormatter.format(2_414.0, DistanceUnit.IMPERIAL)
        assertEquals("1.5mi", longImp.compactText)

        val shortMet = DistanceFormatter.format(126.0, DistanceUnit.METRIC)
        assertEquals("126m", shortMet.compactText)

        val longMet = DistanceFormatter.format(2_450.0, DistanceUnit.METRIC)
        assertEquals("2.5km", longMet.compactText)
    }
}
