package dev.deadsober.feature.onboarding

import dev.deadsober.core.model.DemoCity
import dev.deadsober.core.model.DistanceFormatter
import dev.deadsober.core.model.DistanceUnit
import dev.deadsober.core.model.GeoMath
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.floor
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

/** Short enough that the pill never crowds Back on a 320dp phone. */
internal fun primaryActionLabel(action: PrimaryAction): String = when (action) {
    PrimaryAction.RequestPermission -> "Allow location"
    PrimaryAction.OpenSettings -> "Settings"
    PrimaryAction.FinishLive -> "Start"
    PrimaryAction.Advance -> "Next"
}

internal fun canGoBack(page: Int): Boolean = page > 0

internal fun canSkip(page: Int): Boolean = page < OnboardingPage.LastIndex

/**
 * The demo city the Launch page shows as selected and launches. Keeps the user's pick when it is
 * on offer, otherwise the first city. Null when there are no cities, which hides the demo card.
 */
internal fun resolveDemoCity(available: List<DemoCity>, selectedId: String): DemoCity? =
    available.firstOrNull { it.id == selectedId } ?: available.firstOrNull()

/** Launch page headline. Blocked location gets its own, since the button changes to Settings. */
internal fun launchTitle(hasLocationPermission: Boolean, locationPermanentlyDenied: Boolean): String =
    if (locationPermanentlyDenied && !hasLocationPermission) "Location is off." else "Lock your bearing."

/** The one line under the Launch headline. Only shown while the permission is still to ask for. */
internal fun launchFootnote(hasLocationPermission: Boolean, locationPermanentlyDenied: Boolean): String? =
    if (!hasLocationPermission && !locationPermanentlyDenied) "On-device GPS only." else null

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

internal fun isAligned(needleDegrees: Float, targetDegrees: Float, toleranceDegrees: Float = LockEnterDegrees): Boolean {
    val delta = GeoMath.shortestAngularDeltaDegrees(GeoMath.normalizeAngle360(needleDegrees), targetDegrees)
    return kotlin.math.abs(delta) <= toleranceDegrees
}

/** Spacing between dial detents, in degrees. Every sixth detent is a cardinal. */
internal const val DialDetentDegrees = 15f

/**
 * What the hero dial plays for one needle frame. [Tick], [Cardinal], and [North] are ordered
 * weakest to strongest, so when a frame crosses several detents the strongest one wins.
 */
internal enum class DialHaptic { None, Tick, Cardinal, North, Lock }

/**
 * The strongest detent the needle crossed moving from [previous] to [current], or [DialHaptic.None].
 * Both are unbounded angles, so a needle that wound past 360 still counts each crossing once.
 * Detents sit on every multiple of 15 degrees and the one at `k * 15` lies between steps `k - 1`
 * and `k`, which keeps clockwise and counterclockwise crossings symmetric.
 *
 * A fast flick can cross several detents in one frame. Only the strongest plays: North beats
 * E/S/W, which beat a plain tick. So a cardinal never gets a tick stacked on top of it.
 */
internal fun dialDetentBetween(previous: Float, current: Float): DialHaptic {
    val from = detentStep(previous)
    val to = detentStep(current)
    return strongestDetent(minOf(from, to) + 1..maxOf(from, to))
}

/** Index of the 15 degree step an unbounded angle sits in. Detent `k` is the boundary at `k * 15`. */
private fun detentStep(degrees: Float): Int = floor(degrees / DialDetentDegrees).toInt()

private fun strongestDetent(boundaries: IntRange): DialHaptic {
    var strongest = DialHaptic.None
    for (boundary in boundaries) {
        val detent = detentAt(boundary)
        if (detent > strongest) strongest = detent
        if (strongest == DialHaptic.North) break
    }
    return strongest
}

/**
 * Which way the current gesture turns the dial (+1 clockwise, -1 counterclockwise, 0 not at all)
 * and the furthest detent already played that way.
 *
 * The needle spring is underdamped, so after a tap it overshoots, swings back across the detent it
 * just played, then creeps forward over it again. Only crossings in [direction] that reach past
 * [mark] play. That hides both the rebound and the second forward pass, so each detent plays once
 * per gesture. A new gesture, or a drag that reverses, starts a fresh one with [startingAt].
 */
internal data class DetentProgress(val direction: Int, val mark: Int) {
    companion object {
        val Idle = DetentProgress(direction = 0, mark = 0)

        /** A gesture that starts with the needle at [needle] and turns it [direction] (+1 or -1). */
        fun startingAt(needle: Float, direction: Int): DetentProgress {
            val step = detentStep(needle)
            // Clockwise, the next new detent is step + 1. Counterclockwise it is step itself.
            return DetentProgress(direction, if (direction < 0) step + 1 else step)
        }
    }
}

/** The detent one frame played, if any, and the progress after it. */
internal data class DetentAdvance(val haptic: DialHaptic, val progress: DetentProgress)

/**
 * Like [dialDetentBetween], but only counts detents the needle reaches for the first time in the
 * gesture's direction. See [DetentProgress].
 */
internal fun advanceDetents(previous: Float, current: Float, progress: DetentProgress): DetentAdvance {
    val from = detentStep(previous)
    val to = detentStep(current)
    return when {
        progress.direction > 0 && to > from -> {
            val crossed = maxOf(from, progress.mark) + 1..to
            DetentAdvance(strongestDetent(crossed), progress.copy(mark = maxOf(progress.mark, to)))
        }
        progress.direction < 0 && to < from -> {
            // Going down, crossing detent k means leaving step k for step k - 1.
            val crossed = to + 1..minOf(from, progress.mark - 1)
            DetentAdvance(strongestDetent(crossed), progress.copy(mark = minOf(progress.mark, to + 1)))
        }
        else -> DetentAdvance(DialHaptic.None, progress)
    }
}

private const val DetentsPerTurn = 24 // 360 / DialDetentDegrees
private const val DetentsPerCardinal = DetentsPerTurn / 4

private fun detentAt(boundary: Int): DialHaptic {
    val step = Math.floorMod(boundary, DetentsPerTurn)
    return when {
        step == 0 -> DialHaptic.North
        step % DetentsPerCardinal == 0 -> DialHaptic.Cardinal
        else -> DialHaptic.Tick
    }
}

/** Lock-on opens within this many degrees of the target. */
internal const val LockEnterDegrees = 8f

/** Once locked, the needle has to drift this far off before the lock lets go. */
internal const val LockExitDegrees = 12f

/**
 * Lock-on latch with hysteresis. It closes inside [enterDegrees] and only opens again past
 * [exitDegrees], so a needle wobbling at the edge of the cone doesn't buzz on every frame.
 */
internal fun nextLockState(
    locked: Boolean,
    needleDegrees: Float,
    targetDegrees: Float,
    enterDegrees: Float = LockEnterDegrees,
    exitDegrees: Float = LockExitDegrees,
): Boolean = isAligned(needleDegrees, targetDegrees, if (locked) exitDegrees else enterDegrees)

/** Lock state and detent progress after one needle frame, and the haptic that frame should play. */
internal data class DialFrame(
    val locked: Boolean,
    val haptic: DialHaptic,
    val progress: DetentProgress,
)

/**
 * Runs one needle frame through the lock latch and the detents. Entering the lock plays
 * [DialHaptic.Lock] and nothing else. While locked the dial stays quiet, so the lock reads as one
 * clean latch and not a lock followed by stray ticks inside the cone. Detents crossed while
 * locked still count as played, so they don't fire later on the way back out.
 */
internal fun nextDialFrame(
    previousNeedle: Float,
    needle: Float,
    wasLocked: Boolean,
    targetDegrees: Float,
    progress: DetentProgress,
): DialFrame {
    val locked = nextLockState(wasLocked, needle, targetDegrees)
    val detents = advanceDetents(previousNeedle, needle, progress)
    val haptic = when {
        locked && !wasLocked -> DialHaptic.Lock
        locked -> DialHaptic.None
        else -> detents.haptic
    }
    return DialFrame(locked, haptic, detents.progress)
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

/** What TalkBack says for a unit toggle segment. */
internal fun DistanceUnit.spokenLabel(): String = when (this) {
    DistanceUnit.IMPERIAL -> "Feet and miles"
    DistanceUnit.METRIC -> "Meters and kilometers"
}
