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
    OpenSettings,
    FinishLive,
}

/**
 * A granted permission always wins. A permanently denied one can't be asked for again from the
 * app, so the button sends people to system settings instead of a dialog that never shows.
 */
internal fun primaryActionFor(
    page: Int,
    hasLocationPermission: Boolean,
    locationPermanentlyDenied: Boolean = false,
): PrimaryAction = when {
    page < OnboardingPage.LastIndex -> PrimaryAction.Advance
    hasLocationPermission -> PrimaryAction.FinishLive
    locationPermanentlyDenied -> PrimaryAction.OpenSettings
    else -> PrimaryAction.RequestPermission
}

/** [compact] drops the tail of long labels so the pill fits next to Back on a 320dp phone. */
internal fun primaryActionLabel(page: Int, action: PrimaryAction, compact: Boolean = false): String = when (action) {
    PrimaryAction.RequestPermission -> if (compact) "Allow location" else "Allow location & start"
    PrimaryAction.OpenSettings -> "Open settings"
    PrimaryAction.FinishLive -> "Point me there"
    PrimaryAction.Advance -> if (page == OnboardingPage.Hero.ordinal) "Show me how" else "Next"
}

internal fun canGoBack(page: Int): Boolean = page > 0

internal fun canSkip(page: Int): Boolean = page < OnboardingPage.LastIndex

/**
 * The demo city the Launch page shows as selected and launches. Keeps the user's pick when it is
 * on offer, otherwise the first city. Null when there are no cities, which hides the demo card.
 */
internal fun resolveDemoCity(available: List<DemoCity>, selectedId: String): DemoCity? =
    available.firstOrNull { it.id == selectedId } ?: available.firstOrNull()

/** Eyebrow above the Launch page headline for the current permission state. */
internal fun launchEyebrow(hasLocationPermission: Boolean, locationPermanentlyDenied: Boolean): String = when {
    hasLocationPermission -> "YOU'RE ALL SET"
    locationPermanentlyDenied -> "LOCATION IS OFF"
    else -> "LAST STEP"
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

private val SpokenWinds = arrayOf(
    "north", "northeast", "east", "southeast", "south", "southwest", "west", "northwest",
)

/** Heading as TalkBack should say it, e.g. `42 degrees, northeast, locked on`. */
internal fun spokenHeading(degrees: Float, aligned: Boolean): String {
    val whole = GeoMath.normalizeAngle360(degrees).roundToInt() % 360
    val wind = SpokenWinds[Winds.indexOf(cardinalFor(degrees))]
    return if (aligned) "$whole degrees, $wind, locked on" else "$whole degrees, $wind"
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
