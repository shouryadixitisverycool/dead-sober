package dev.deadsober.core.designsystem.theme

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.remember

/**
 * Spring tokens. Springs keep their velocity when a target changes mid-flight, so a fast swipe
 * or a second tap never produces a visible hitch the way a restarted tween does.
 *
 * Spatial springs move things (position, size, rotation, scale) and may overshoot a little.
 * Effects springs change color and alpha and are critically damped, because a color that
 * overshoots looks like a flicker.
 */
object DeadSoberMotion {
    /** Small, snappy moves: press scale, chip selection, indicator dots. */
    fun <T> ExpressiveFastSpatial(): SpringSpec<T> =
        spring(dampingRatio = 0.6f, stiffness = 800f)

    /** Default for layout and container moves: card expansion, page content. */
    fun <T> ExpressiveSpatial(): SpringSpec<T> =
        spring(dampingRatio = 0.8f, stiffness = 380f)

    /** Large, slow, deliberate moves such as a hero entering the screen. */
    fun <T> ExpressiveSlowSpatial(): SpringSpec<T> =
        spring(dampingRatio = 0.8f, stiffness = 200f)

    /** Color and alpha changes. No overshoot. */
    fun <T> ExpressiveEffects(): SpringSpec<T> =
        spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 1600f)

    /** Fast color and alpha changes, for pressed and selected states. */
    fun <T> ExpressiveFastEffects(): SpringSpec<T> =
        spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 3800f)

    /**
     * Compass needle. Just enough wobble to feel like a magnetized needle settling, stiff enough
     * that it tracks a turning wrist without lag.
     */
    fun <T> NeedleSpring(): SpringSpec<T> =
        spring(dampingRatio = 0.55f, stiffness = 140f)
}

/**
 * A 0..1 sawtooth that only ticks while [active]. Callers pass `active = false` when they are off
 * screen, so ambient loops stop costing frames. Pausing keeps the current value, so a loop picks
 * up where it left off.
 */
@Composable
fun rememberLoopProgress(active: Boolean, periodMillis: Int): State<Float> {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(active, periodMillis) {
        if (!active) return@LaunchedEffect
        while (true) {
            val remaining = ((1f - progress.value) * periodMillis).toInt().coerceAtLeast(1)
            progress.animateTo(1f, tween(remaining, easing = LinearEasing))
            progress.snapTo(0f)
        }
    }
    return progress.asState()
}
