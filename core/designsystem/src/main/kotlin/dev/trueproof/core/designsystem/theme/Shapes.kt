package dev.trueproof.core.designsystem.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.CornerRounding
import androidx.graphics.shapes.Cubic
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import androidx.graphics.shapes.circle
import androidx.graphics.shapes.star

val TrueProofShapes: Shapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

/**
 * Polygons from `androidx.graphics.shapes`, all normalized to a 0..1 box so they scale to any
 * layout size without recomputing geometry.
 */
object TrueProofPolygons {
    /** Twelve soft scallops. The hero badge and selected category icons use it. */
    val ScallopedCookie: RoundedPolygon = RoundedPolygon.star(
        numVerticesPerRadius = 12,
        radius = 1f,
        innerRadius = 0.84f,
        rounding = CornerRounding(radius = 0.28f, smoothing = 0.4f),
        innerRounding = CornerRounding(radius = 0.28f, smoothing = 0.4f),
    ).normalized()

    /** Four plump leaves. Used for ambient background blobs. */
    val SoftClover: RoundedPolygon = RoundedPolygon.star(
        numVerticesPerRadius = 4,
        radius = 1f,
        innerRadius = 0.48f,
        rounding = CornerRounding(radius = 0.62f, smoothing = 0.2f),
        innerRounding = CornerRounding(radius = 0.18f),
    ).normalized()

    /** Eight-point rosette with blunt tips, like the rim of a pocket compass. */
    val CompassBadge: RoundedPolygon = RoundedPolygon.star(
        numVerticesPerRadius = 8,
        radius = 1f,
        innerRadius = 0.78f,
        rounding = CornerRounding(radius = 0.16f, smoothing = 0.6f),
        innerRounding = CornerRounding(radius = 0.08f),
    ).normalized()

    /** Circle with enough vertices to morph cleanly into [ScallopedCookie]. */
    val Circle: RoundedPolygon = RoundedPolygon.circle(numVertices = 12).normalized()

    /** Circle to cookie. Progress 0 is round, 1 is scalloped. */
    val CircleToCookie: Morph by lazy(LazyThreadSafetyMode.NONE) { Morph(Circle, ScallopedCookie) }
}

/**
 * Appends a normalized polygon to [path], scaled to [size]. Callers own the path so a single
 * instance can be reused across frames without allocating.
 */
fun RoundedPolygon.addTo(path: Path, size: Size) {
    appendCubics(path, cubics, size)
}

/** Morph flavour of [addTo]. [progress] runs from 0 (start shape) to 1 (end shape). */
fun Morph.addTo(path: Path, progress: Float, size: Size) {
    appendCubics(path, asCubics(progress), size)
}

private fun appendCubics(path: Path, cubics: List<Cubic>, size: Size) {
    if (cubics.isEmpty()) return
    val w = size.width
    val h = size.height
    val first = cubics.first()
    path.moveTo(first.anchor0X * w, first.anchor0Y * h)
    for (cubic in cubics) {
        path.cubicTo(
            cubic.control0X * w, cubic.control0Y * h,
            cubic.control1X * w, cubic.control1Y * h,
            cubic.anchor1X * w, cubic.anchor1Y * h,
        )
    }
    path.close()
}

/** Compose [Shape] backed by a normalized [RoundedPolygon]. */
@Immutable
open class RoundedPolygonShape(private val polygon: RoundedPolygon) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val path = Path()
        polygon.addTo(path, size)
        return Outline.Generic(path)
    }
}

/** Compose [Shape] for a point along a [Morph]. Equal inputs produce equal shapes, so clips cache. */
@Immutable
class MorphShape(private val morph: Morph, private val progress: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val path = Path()
        morph.addTo(path, progress.coerceIn(0f, 1f), size)
        return Outline.Generic(path)
    }

    override fun equals(other: Any?): Boolean =
        other is MorphShape && other.morph === morph && other.progress == progress

    override fun hashCode(): Int = 31 * System.identityHashCode(morph) + progress.hashCode()
}

data object ScallopedCookieShape : RoundedPolygonShape(TrueProofPolygons.ScallopedCookie)

data object SoftCloverShape : RoundedPolygonShape(TrueProofPolygons.SoftClover)

data object CompassBadgeShape : RoundedPolygonShape(TrueProofPolygons.CompassBadge)
