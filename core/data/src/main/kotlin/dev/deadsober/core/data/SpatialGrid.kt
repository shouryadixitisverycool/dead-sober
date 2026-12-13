package dev.deadsober.core.data

import dev.deadsober.core.model.GeoBoundingBox
import dev.deadsober.core.model.GeoMath
import dev.deadsober.core.model.GeoPoint
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * Quantizes WGS84 coordinates into a fixed 0.05° grid.
 * At the equator a cell is about 5.5 km on a side.
 */
object SpatialGrid {
    const val CELL_DEGREES: Double = 0.05

    private const val BOUNDS_EPSILON: Double = 1e-8

    data class Cell(
        val cellLat: Int,
        val cellLon: Int,
    ) {
        val key: String get() = cellKey(cellLat, cellLon)
    }

    fun cellLat(latitude: Double): Int = quantize(latitude)

    fun cellLon(longitude: Double): Int = quantize(longitude)

    fun cellKey(cellLat: Int, cellLon: Int): String = "$cellLat:$cellLon"

    fun cellKey(latitude: Double, longitude: Double): String = cellKey(cellLat(latitude), cellLon(longitude))

    fun cellOf(point: GeoPoint): Cell = Cell(cellLat(point.latitude), cellLon(point.longitude))

    fun cellOf(latitude: Double, longitude: Double): Cell = Cell(cellLat(latitude), cellLon(longitude))

    fun cellsCovering(box: GeoBoundingBox): List<Cell> {
        if (box.minLat > box.maxLat) return emptyList()
        val latStart = quantize(box.minLat)
        val latEnd = quantize(box.maxLat)
        if (latStart > latEnd) return emptyList()
        if (box.minLon <= box.maxLon) {
            return rectangle(latStart, latEnd, quantize(box.minLon), quantize(box.maxLon))
        }
        val east = rectangle(latStart, latEnd, quantize(box.minLon), quantize(180.0))
        val west = rectangle(latStart, latEnd, quantize(-180.0), quantize(box.maxLon))
        return (east + west).distinct()
    }

    fun cellsCovering(center: GeoPoint, radiusMeters: Double): List<Cell> {
        return cellsCovering(GeoMath.boundingBoxForRadiusMeters(center, radiusMeters))
    }

    /**
     * Geographic bounds of [cells]. The north and east edges are pulled in by a
     * millimeter so an inclusive Overpass bbox does not spill into the next cell.
     */
    fun boundsOf(cells: List<Cell>): GeoBoundingBox {
        require(cells.isNotEmpty()) { "boundsOf requires at least one cell" }
        var minLat = Double.POSITIVE_INFINITY
        var maxLat = Double.NEGATIVE_INFINITY
        var minLon = Double.POSITIVE_INFINITY
        var maxLon = Double.NEGATIVE_INFINITY
        for (cell in cells) {
            val south = cell.cellLat * CELL_DEGREES
            val west = cell.cellLon * CELL_DEGREES
            minLat = min(minLat, south)
            maxLat = max(maxLat, south + CELL_DEGREES)
            minLon = min(minLon, west)
            maxLon = max(maxLon, west + CELL_DEGREES)
        }
        return GeoBoundingBox(
            minLat = minLat,
            maxLat = (maxLat - BOUNDS_EPSILON).coerceAtLeast(minLat),
            minLon = minLon,
            maxLon = (maxLon - BOUNDS_EPSILON).coerceAtLeast(minLon),
        )
    }

    /**
     * Groups cells into square tiles of [span] by [span] indexes.
     * Negative indexes stay in the correct tile via floor division.
     */
    fun chunk(cells: List<Cell>, span: Int): List<List<Cell>> {
        if (cells.isEmpty()) return emptyList()
        val size = span.coerceAtLeast(1)
        return cells.groupBy { cell ->
            Math.floorDiv(cell.cellLat, size) to Math.floorDiv(cell.cellLon, size)
        }.values.toList()
    }

    private fun quantize(degrees: Double): Int = floor(degrees / CELL_DEGREES).toInt()

    private fun rectangle(lat0: Int, lat1: Int, lon0: Int, lon1: Int): List<Cell> {
        if (lat0 > lat1 || lon0 > lon1) return emptyList()
        val rows = lat1 - lat0 + 1
        val cols = lon1 - lon0 + 1
        val out = ArrayList<Cell>(rows * cols)
        for (lat in lat0..lat1) {
            for (lon in lon0..lon1) {
                out += Cell(lat, lon)
            }
        }
        return out
    }
}
