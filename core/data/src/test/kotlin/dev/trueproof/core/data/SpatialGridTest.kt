package dev.trueproof.core.data

import dev.trueproof.core.model.GeoBoundingBox
import dev.trueproof.core.model.GeoPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpatialGridTest {
    @Test
    fun quantizesNycEastVillageIntoExpectedCell() {
        assertEquals(814, SpatialGrid.cellLat(40.7264))
        assertEquals(-1480, SpatialGrid.cellLon(-73.9818))
        assertEquals("814:-1480", SpatialGrid.cellKey(40.7264, -73.9818))
        assertEquals(
            SpatialGrid.Cell(814, -1480),
            SpatialGrid.cellOf(GeoPoint(40.7264, -73.9818)),
        )
    }

    @Test
    fun cellEdgesUseFloorIncludingNegativeCoordinates() {
        assertEquals(814, SpatialGrid.cellLat(40.70))
        assertEquals(815, SpatialGrid.cellLat(40.75))
        assertEquals(-1480, SpatialGrid.cellLon(-74.0))
        assertEquals(-1479, SpatialGrid.cellLon(-73.95))
        assertEquals(-1481, SpatialGrid.cellLon(-74.0001))
        assertEquals(-1, SpatialGrid.cellLat(-0.0001))
        assertEquals(0, SpatialGrid.cellLat(0.0))
    }

    @Test
    fun boundingBoxCoverIncludesEveryOverlappedCell() {
        val cells = SpatialGrid.cellsCovering(
            GeoBoundingBox(
                minLat = 40.70,
                maxLat = 40.76,
                minLon = -74.0,
                maxLon = -73.94,
            ),
        )
        assertEquals(4, cells.size)
        assertTrue(cells.contains(SpatialGrid.Cell(814, -1480)))
        assertTrue(cells.contains(SpatialGrid.Cell(814, -1479)))
        assertTrue(cells.contains(SpatialGrid.Cell(815, -1480)))
        assertTrue(cells.contains(SpatialGrid.Cell(815, -1479)))
    }

    @Test
    fun radiusCoverIncludesTheCenterCell() {
        val center = GeoPoint(40.7264, -73.9818)
        val cells = SpatialGrid.cellsCovering(center, radiusMeters = 5_000.0)
        assertTrue(cells.contains(SpatialGrid.cellOf(center)))
        assertTrue(cells.size in 4..25)
        assertEquals(listOf(SpatialGrid.cellOf(center)), SpatialGrid.cellsCovering(center, 0.0))
    }

    @Test
    fun invertedBoxIsEmptyAndAntimeridianSplits() {
        assertTrue(
            SpatialGrid.cellsCovering(GeoBoundingBox(10.0, 9.0, 0.0, 1.0)).isEmpty(),
        )
        val wrapped = SpatialGrid.cellsCovering(
            GeoBoundingBox(minLat = 0.0, maxLat = 0.01, minLon = 179.95, maxLon = -179.95),
        )
        assertTrue(wrapped.any { it.cellLon > 0 })
        assertTrue(wrapped.any { it.cellLon < 0 })
    }

    @Test
    fun chunkGroupsNeighborsAndKeepsNegativeTiles() {
        val chunks = SpatialGrid.chunk(
            cells = listOf(
                SpatialGrid.Cell(0, 0),
                SpatialGrid.Cell(1, 1),
                SpatialGrid.Cell(2, 0),
                SpatialGrid.Cell(-1, -1),
            ),
            span = 2,
        )
        assertEquals(3, chunks.size)
        assertTrue(chunks.any { chunk -> chunk.size == 2 })
    }

    @Test
    fun boundsStayInsideTheCells() {
        val bounds = SpatialGrid.boundsOf(listOf(SpatialGrid.Cell(814, -1480)))
        assertEquals(40.7, bounds.minLat, 1e-9)
        assertEquals(-74.0, bounds.minLon, 1e-9)
        assertTrue(bounds.maxLat < 40.75)
        assertTrue(bounds.maxLat > 40.749)
        assertTrue(bounds.maxLon < -73.95)
    }
}
