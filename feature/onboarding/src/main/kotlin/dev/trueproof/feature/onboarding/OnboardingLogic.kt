package dev.trueproof.feature.onboarding

import dev.trueproof.core.model.DemoCity
import dev.trueproof.core.model.DistanceFormatter
import dev.trueproof.core.model.DistanceUnit
import dev.trueproof.core.model.GeoMath
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.roundToInt

/** The four onboarding steps, in order. */
internal enum class OnboardingPage {
    Hero,
    Pour,
    Offline,
    Launch,
    ;

    companion object {
        val Count: Int = entries.size
        val LastIndex: Int = Count - 1
    }
}

/** What the big pill in the bottom bar does on a given page. */
internal enum class PrimaryAction {
    Advance,
    RequestPermission,
    FinishLive,
}

internal fun primaryActionFor(page: Int, hasLocationPermission: Boolean): PrimaryAction = when {
    page < OnboardingPage.LastIndex -> PrimaryAction.Advance
    hasLocationPermission -> PrimaryAction.FinishLive
    else -> PrimaryAction.RequestPermission
}

/** [compact] drops the tail of long labels so the pill fits next to Back on a 320dp phone. */
internal fun primaryActionLabel(page: Int, action: PrimaryAction, compact: Boolean = false): String = when (action) {
    PrimaryAction.RequestPermission -> if (compact) "Allow location" else "Allow location & start"
    PrimaryAction.FinishLive -> "Point me there"
    PrimaryAction.Advance -> if (page == OnboardingPage.Hero.ordinal) "Show me how" else "Next"
}

internal fun canGoBack(page: Int): Boolean = page > 0

internal fun canSkip(page: Int): Boolean = page < OnboardingPage.LastIndex

/**
 * Picks the demo city to launch. Keeps the user's pick when it exists, otherwise falls back to
 * the first city on offer, otherwise trusts the stored id so the data layer can resolve it.
 */
internal fun resolveDemoCityId(available: List<DemoCity>, selectedId: String): String = when {
    available.isEmpty() -> selectedId
    available.any { it.id == selectedId } -> selectedId
    else -> available.first().id
}

/**
 * Compass angle of a point relative to a center: 0 is straight up, increasing clockwise, in
 * `[0, 360)`. Screen y grows downward, hence the swapped `atan2` arguments.
 */
internal fun angleFromCenterDegrees(dx: Float, dy: Float): Float {
    if (dx == 0f && dy == 0f) return 0f
    val radians = atan2(dx.toDouble(), (-dy).toDouble())
    return GeoMath.normalizeAngle360(Math.toDegrees(radians).toFloat())
}

/**
 * Next unbounded needle angle for a finger at [touchDegrees]. Takes the short way round, so
 * dragging across north never spins the needle backwards through 359 degrees.
 */
internal fun nextNeedleAngle(currentUnbounded: Float, touchDegrees: Float): Float {
    val current = GeoMath.normalizeAngle360(currentUnbounded)
    return currentUnbounded + GeoMath.shortestAngularDeltaDegrees(current, touchDegrees)
}

internal fun isAligned(needleDegrees: Float, targetDegrees: Float, toleranceDegrees: Float = 8f): Boolean {
    val delta = GeoMath.shortestAngularDeltaDegrees(GeoMath.normalizeAngle360(needleDegrees), targetDegrees)
    return kotlin.math.abs(delta) <= toleranceDegrees
}

private val Winds = arrayOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")

/** Eight-wind label for a heading, e.g. 42 degrees is `NE`. */
internal fun cardinalFor(degrees: Float): String {
    val normalized = GeoMath.normalizeAngle360(degrees)
    val index = ((normalized + 22.5f) / 45f).toInt() % Winds.size
    return Winds[index]
}

/** Three-digit heading with a degree sign, e.g. `042°`. Always the same width. */
internal fun formatHeading(degrees: Float): String {
    val whole = GeoMath.normalizeAngle360(degrees).roundToInt() % 360
    return String.format(Locale.US, "%03d°", whole)
}

/** Distance to the sample shop in the Mystery Mode playground, in meters (about 126 ft). */
internal const val SampleSpotMeters: Double = 38.4

/** Subtitle for the sample shop, honoring the unit the user just picked: `126 ft · 1 min walk`. */
internal fun sampleSpotSubtitle(unit: DistanceUnit): String {
    val distance = DistanceFormatter.format(SampleSpotMeters, unit)
    val minutes = GeoMath.walkingMinutesEstimate(SampleSpotMeters)
    return "${distance.valueText} ${distance.unitLabel} · $minutes min walk"
}

/** Short label for the unit toggle, e.g. `FT / MI`. */
internal fun DistanceUnit.toggleLabel(): String = when (this) {
    DistanceUnit.IMPERIAL -> "FT / MI"
    DistanceUnit.METRIC -> "M / KM"
}
