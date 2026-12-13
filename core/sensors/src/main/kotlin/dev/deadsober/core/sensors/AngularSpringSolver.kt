package dev.deadsober.core.sensors

import dev.deadsober.core.model.GeoMath.normalizeAngle360
import dev.deadsober.core.model.GeoMath.shortestAngularDeltaDegrees
import kotlin.math.abs
import kotlin.math.exp

/** Stateful heading filter. Call [step] from a single sensor or frame loop. */
class AngularSpringSolver {
    private var target = 0f
    private var filteredTarget = 0f
    private var velocity = 0f
    private var initialized = false

    var headingDegrees: Float = 0f
        private set

    /** Seeds the filter without animating in from north. */
    fun reset(degrees: Float) {
        if (!degrees.isFinite()) return
        headingDegrees = normalizeHeading(degrees)
        filteredTarget = headingDegrees
        target = headingDegrees
        velocity = 0f
        initialized = true
    }

    fun step(targetDegrees: Float, deltaSeconds: Float): Float {
        if (!targetDegrees.isFinite()) return headingDegrees
        if (!initialized) {
            reset(targetDegrees)
            return headingDegrees
        }
        if (!deltaSeconds.isFinite() || deltaSeconds <= 0f) return headingDegrees

        val sample = normalizeHeading(targetDegrees)
        val motion = (abs(velocity) / 80f).coerceIn(0f, 1f)
        val deadband = 0.4f - 0.36f * motion
        if (abs(shortestAngularDeltaDegrees(target, sample)) >= deadband) target = sample

        val dt = deltaSeconds.coerceAtMost(0.25f)
        val inputDelta = shortestAngularDeltaDegrees(filteredTarget, target)
        val response = maxOf(motion, (abs(inputDelta) / 20f).coerceIn(0f, 1f))
        val timeConstant = 0.065f - 0.055f * response
        filteredTarget = normalizeHeading(filteredTarget + inputDelta * (1f - exp(-dt / timeConstant)))

        // Exact solution of x'' + 2ωx' + ω²x = 0 for this step's target.
        val omega = 24f + 16f * response
        val displacement = shortestAngularDeltaDegrees(filteredTarget, headingDegrees)
        val coefficient = velocity + omega * displacement
        val decay = exp(-omega * dt)
        val nextDisplacement = (displacement + coefficient * dt) * decay
        if (displacement == 0f || (displacement < 0f) != (nextDisplacement < 0f)) {
            // Momentum from an earlier target or damping rate must not carry the needle past this one.
            headingDegrees = filteredTarget
            velocity = 0f
        } else {
            headingDegrees = normalizeHeading(filteredTarget + nextDisplacement)
            velocity = (velocity - omega * coefficient * dt) * decay
        }
        return headingDegrees
    }
}

// Adding 360 to a tiny negative Float can round back up to 360.
internal fun normalizeHeading(degrees: Float): Float = normalizeAngle360(degrees).let {
    if (it >= 360f) 0f else it
}
