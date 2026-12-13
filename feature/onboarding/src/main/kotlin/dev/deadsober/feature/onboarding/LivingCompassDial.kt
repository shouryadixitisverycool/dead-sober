package dev.deadsober.feature.onboarding

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.deadsober.core.designsystem.theme.LocalDeadSoberHaptics
import dev.deadsober.core.designsystem.theme.ScallopedCookieShape
import dev.deadsober.core.designsystem.theme.DeadSoberMotion
import dev.deadsober.core.designsystem.theme.rememberLoopProgress
import dev.deadsober.core.designsystem.theme.DeadSoberTheme
import dev.deadsober.core.designsystem.theme.tabular
import dev.deadsober.core.model.GeoMath
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Bearing of the pretend liquor store on the hero dial. */
internal const val HeroTargetBearing = 42f

/**
 * Needle controller for the hero dial. Drag, tap, and accessibility actions all go through it.
 *
 * Both [needle] and [rest] are unbounded angles on the same winding (a needle that went round
 * once sits near 400, not 40). Keeping [rest] unbounded is what stops the idle sway from
 * unwinding a full turn backwards after you drag across north.
 */
@Stable
internal class CompassDialState(private val target: Float) {
    val needle = Animatable(0f)

    var dragging by mutableStateOf(false)
        private set

    /** Bumped after every gesture or action. Restarts the idle sway timer. */
    var interactions by mutableIntStateOf(0)
        private set

    /** Unbounded angle the needle settles on and sways around. Also the latest aim. */
    var rest by mutableFloatStateOf(target)
        private set

    /**
     * True from the moment someone drags, taps, or nudges the dial until the idle sway takes over.
     * Haptics only play while steering, so the intro sweep and the sway stay silent.
     */
    var steering by mutableStateOf(false)
        private set

    private val locked = mutableStateOf(false)
    private var lastNeedle = needle.value
    private var detents = DetentProgress.Idle

    /** Set by [beginDrag] so the drag's first aim starts a fresh [DetentProgress]. */
    private var dragJustStarted = false

    val heading: Float get() = GeoMath.normalizeAngle360(needle.value)
    val wholeDegrees: State<Int> = derivedStateOf { Math.round(heading) % 360 }

    /** Locked onto the target. Latches with hysteresis, see [nextLockState]. */
    val aligned: State<Boolean> get() = locked

    /** Aims at a compass angle, the short way from the current aim. Returns the new goal. */
    fun retarget(compassDegrees: Float): Float {
        val previous = rest
        rest = nextNeedleAngle(rest, compassDegrees)
        if (dragging && !dragJustStarted) {
            // Mid-drag the detent mark carries over, unless the finger turned back.
            val fingerDirection = rest.compareTo(previous).coerceIn(-1, 1)
            if (fingerDirection != 0 && fingerDirection != detents.direction) {
                detents = DetentProgress.startingAt(lastNeedle, fingerDirection)
            }
        } else {
            startGesture()
        }
        dragJustStarted = false
        steering = true
        return rest
    }

    /** Turns the aim by [deltaDegrees], positive is clockwise. Returns the new goal. */
    fun nudgeBy(deltaDegrees: Float): Float {
        rest += deltaDegrees
        startGesture()
        steering = true
        return rest
    }

    /** A tap, a nudge, or the start of a drag: every detent between here and [rest] may play again. */
    private fun startGesture() {
        detents = DetentProgress.startingAt(lastNeedle, rest.compareTo(lastNeedle).coerceIn(-1, 1))
    }

    /** The needle has come to rest and the idle sway is starting. */
    fun settle() {
        steering = false
    }

    /**
     * Feeds the latest needle angle through the lock latch and detents. Returns the haptic to
     * play, or [DialHaptic.None] when nobody is steering.
     */
    fun onNeedleFrame(value: Float): DialHaptic {
        val frame = nextDialFrame(lastNeedle, value, locked.value, target, detents)
        lastNeedle = value
        detents = frame.progress
        // Only a person can break the lock. Released inside the 8 to 12 degree band, the idle
        // sway would otherwise carry the needle past 12 and flicker the glow on every swing.
        locked.value = if (steering) frame.locked else locked.value || frame.locked
        return if (steering) frame.haptic else DialHaptic.None
    }

    /** The two ends of the idle sway, on the same winding as [rest]. */
    fun swayTargets(amplitude: Float = SwayDegrees): Pair<Float, Float> = (rest + amplitude) to (rest - amplitude)

    fun beginDrag() {
        dragging = true
        dragJustStarted = true
        steering = true
    }

    fun endInteraction() {
        dragging = false
        interactions++
    }

    companion object {
        const val SwayDegrees = 4f
        const val AccessibilityStepDegrees = 15f
    }
}

/**
 * Hero centerpiece: a slow-turning scalloped badge around a live compass dial. Drag or tap
 * anywhere on it and the needle springs to your finger. Left alone, it settles and sways a few
 * degrees either way, like a real needle that never quite stops. TalkBack users get the heading
 * read out and two actions to turn it.
 */
@Composable
internal fun LivingCompassDial(
    state: CompassDialState,
    active: Boolean,
    dialSize: Dp,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val haptics = LocalDeadSoberHaptics.current

    // Intro sweep, then idle sway. Paused while a finger is down; restarts after every interaction.
    LaunchedEffect(state.interactions, active, state.dragging) {
        // Swiped away mid-turn: a spring still settling off-screen shouldn't tick in the hand.
        if (!active) state.settle()
        if (!active || state.dragging) return@LaunchedEffect
        if (state.interactions == 0) {
            delay(220)
            state.needle.animateTo(state.rest, DeadSoberMotion.NeedleSpring())
        } else {
            delay(1400)
        }
        state.settle()
        while (true) {
            val (high, low) = state.swayTargets()
            state.needle.animateTo(high, tween(2600, easing = FastOutSlowInEasing))
            state.needle.animateTo(low, tween(2600, easing = FastOutSlowInEasing))
        }
    }

    // Detents while someone turns the dial: a tick every 15 degrees, a firmer notch on E/S/W,
    // the richest one on North, and a latch on lock-on. Runs every frame the needle moves.
    LaunchedEffect(state, haptics) {
        snapshotFlow { state.needle.value }.collect { value ->
            when (state.onNeedleFrame(value)) {
                DialHaptic.None -> Unit
                DialHaptic.Tick -> haptics.onDialTick()
                DialHaptic.Cardinal -> haptics.onCardinalDetent(isNorth = false)
                DialHaptic.North -> haptics.onCardinalDetent(isNorth = true)
                DialHaptic.Lock -> haptics.onTargetAlignedLock()
            }
        }
    }

    val badgeSpin = rememberLoopProgress(active, periodMillis = 48_000)
    val aligned by state.aligned
    val glow by animateFloatAsState(
        targetValue = if (aligned) 1f else 0f,
        animationSpec = DeadSoberMotion.ExpressiveEffects(),
        label = "alignedGlow",
    )
    val badgeColor = MaterialTheme.colorScheme.primaryContainer
    val hint by animateFloatAsState(
        targetValue = if (state.interactions == 0 && !state.dragging) 1f else 0f,
        animationSpec = DeadSoberMotion.ExpressiveEffects(),
        label = "dragHint",
    )
    val hintColor = MaterialTheme.colorScheme.onSurfaceVariant

    // Every source of movement ends here, so there is only ever one live goal for the spring.
    fun springTo(goal: Float) {
        scope.launch { state.needle.animateTo(goal, DeadSoberMotion.NeedleSpring()) }
    }

    fun aimAt(position: Offset, width: Float, height: Float) {
        springTo(state.retarget(angleFromCenterDegrees(position.x - width / 2f, position.y - height / 2f)))
    }

    fun nudge(delta: Float) {
        springTo(state.nudgeBy(delta))
        state.endInteraction()
    }

    Box(
        modifier = modifier
            .size(dialSize)
            .pointerInput(state) {
                detectTapGestures { offset ->
                    aimAt(offset, size.width.toFloat(), size.height.toFloat())
                    state.endInteraction()
                }
            }
            .pointerInput(state) {
                detectDragGestures(
                    onDragStart = { offset ->
                        state.beginDrag()
                        aimAt(offset, size.width.toFloat(), size.height.toFloat())
                    },
                    onDrag = { change, _ ->
                        change.consume()
                        aimAt(change.position, size.width.toFloat(), size.height.toFloat())
                    },
                    // The needle keeps springing to the last aim; release only restarts the sway timer.
                    onDragEnd = { state.endInteraction() },
                    onDragCancel = { state.endInteraction() },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        // Scalloped tonal badge, turning slowly and breathing in scale.
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val t = badgeSpin.value
                    rotationZ = t * 360f
                    val breathe = 1f + 0.018f * sin(t * 2f * PI.toFloat() * 8f)
                    scaleX = breathe
                    scaleY = breathe
                }
                .background(badgeColor, ScallopedCookieShape),
        )
        DialFace(
            state = state,
            glow = { glow },
            modifier = Modifier
                .fillMaxSize()
                .padding(dialSize * 0.1f),
        )
        DragHintArcs(
            color = hintColor,
            alpha = {
                // Breathes between 70% and 100%, which keeps the arrows at 3:1 or better on every
                // palette, then fades out for good after the first touch. Once faded, the spin clock
                // is never read, so the layer stops redrawing every frame.
                if (hint <= 0.01f) {
                    0f
                } else {
                    hint * (0.85f + 0.15f * sin(badgeSpin.value * 2f * PI.toFloat() * 12f))
                }
            },
            modifier = Modifier.matchParentSize(),
        )
        DialSemantics(state = state, onNudge = ::nudge, modifier = Modifier.matchParentSize())
    }
}

/**
 * Two clockwise arrows hugging the upper-left and lower-right of the dial, the usual "rotate"
 * symbol. They stand in for a "drag the needle" caption. Drawn outside the bounds, in the margin
 * the hero page leaves around the dial, and skipped entirely once [alpha] reaches zero.
 */
@Composable
private fun DragHintArcs(color: Color, alpha: () -> Float, modifier: Modifier) {
    Spacer(
        modifier.drawWithCache {
            val gap = 14.dp.toPx()
            val radius = size.minDimension / 2f + gap
            val c = Offset(size.width / 2f, size.height / 2f)
            val half = 20f
            val head = 6.dp.toPx()
            val stroke = Stroke(2.dp.toPx(), cap = StrokeCap.Round)
            fun point(deg: Float, r: Float = radius): Offset {
                val rad = deg * PI.toFloat() / 180f
                return Offset(c.x + r * cos(rad), c.y + r * sin(rad))
            }
            // Arrowhead at the clockwise end of an arc, pointing along it.
            fun arrow(path: Path, deg: Float) {
                val tip = point(deg)
                val back = deg - (head / radius) * 180f / PI.toFloat() * 1.1f
                val outer = point(back, radius + head * 0.7f)
                val inner = point(back, radius - head * 0.7f)
                path.moveTo(outer.x, outer.y)
                path.lineTo(tip.x, tip.y)
                path.lineTo(inner.x, inner.y)
            }
            val path = Path()
            // Screen angles, clockwise from 3 o'clock: 225 is upper-left, 45 is lower-right. Both clear
            // the target, which sits up and to the right.
            val rect = Rect(c, radius)
            for (center in floatArrayOf(225f, 45f)) {
                path.arcTo(rect, center - half, half * 2f, forceMoveTo = true)
                arrow(path, center + half)
            }
            onDrawBehind {
                val a = alpha()
                if (a <= 0.01f) return@onDrawBehind
                drawPath(path, color.copy(alpha = a.coerceIn(0f, 1f)), style = stroke)
            }
        },
    )
}

/**
 * Accessibility layer over the dial. Lives in its own small composable so the per-degree
 * recomposition it needs for [stateDescription] stays out of the dial itself.
 */
@Composable
private fun DialSemantics(state: CompassDialState, onNudge: (Float) -> Unit, modifier: Modifier) {
    val degrees by state.wholeDegrees
    val aligned by state.aligned
    val step = CompassDialState.AccessibilityStepDegrees
    Box(
        modifier.semantics {
            contentDescription = "Compass dial"
            stateDescription = spokenHeading(degrees.toFloat(), aligned)
            customActions = listOf(
                CustomAccessibilityAction("Turn clockwise") {
                    onNudge(step)
                    true
                },
                CustomAccessibilityAction("Turn counterclockwise") {
                    onNudge(-step)
                    true
                },
            )
        },
    )
}

@Composable
private fun DialFace(state: CompassDialState, glow: () -> Float, modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    val tokens = DeadSoberTheme.colors
    val measurer = rememberTextMeasurer(cacheSize = 8)
    val face = scheme.surfaceContainerLow
    val rim = scheme.outlineVariant
    val tick = scheme.onSurfaceVariant
    val north = tokens.needlePrimary
    val needleHead = tokens.needlePrimary
    val needleTail = tokens.needleTail
    val alignedGlow = tokens.alignedGlow
    val pin = scheme.secondary
    val hub = scheme.surfaceContainerHighest

    Spacer(
        modifier.drawWithCache {
            val r = size.minDimension / 2f
            val c = Offset(size.width / 2f, size.height / 2f)
            val labelStyle = TextStyle(fontSize = (r * 0.11f).toSp(), fontWeight = FontWeight.Bold, letterSpacing = 0.sp)
            val cardinals = listOf("N", "E", "S", "W").map { measurer.measure(it, labelStyle) }

            // Static tick ring, built once per size.
            val minor = Path()
            val major = Path()
            for (i in 0 until 72) {
                val deg = i * 5f
                if (i % 18 == 0) continue // cardinal letters sit here
                val isMajor = i % 6 == 0
                val outer = r * 0.9f
                val inner = if (isMajor) r * 0.8f else r * 0.85f
                val rad = (deg - 90f) * (PI / 180f).toFloat()
                val target = if (isMajor) major else minor
                target.moveTo(c.x + cos(rad) * inner, c.y + sin(rad) * inner)
                target.lineTo(c.x + cos(rad) * outer, c.y + sin(rad) * outer)
            }

            val headPath = Path().apply {
                moveTo(c.x, c.y - r * 0.66f)
                lineTo(c.x + r * 0.085f, c.y)
                lineTo(c.x - r * 0.085f, c.y)
                close()
            }
            val tailPath = Path().apply {
                moveTo(c.x, c.y + r * 0.48f)
                lineTo(c.x + r * 0.085f, c.y)
                lineTo(c.x - r * 0.085f, c.y)
                close()
            }
            val headBrush = Brush.verticalGradient(
                0f to needleHead,
                1f to needleHead.copy(alpha = 0.75f),
                startY = c.y - r * 0.66f,
                endY = c.y,
            )
            val tipGlowCenter = Offset(c.x, c.y - r * 0.5f)
            val tipGlow = Brush.radialGradient(
                0f to needleHead.copy(alpha = 0.45f),
                1f to Color.Transparent,
                center = tipGlowCenter,
                radius = r * 0.32f,
            )
            val pinRad = (HeroTargetBearing - 90f) * (PI / 180f).toFloat()
            val pinCenter = Offset(c.x + cos(pinRad) * r * 0.9f, c.y + sin(pinRad) * r * 0.9f)

            onDrawBehind {
                drawCircle(face, r, c)
                drawCircle(rim, r - 1.dp.toPx(), c, style = Stroke(1.dp.toPx()))

                val g = glow()
                if (g > 0.01f) {
                    drawCircle(
                        Brush.radialGradient(
                            0.6f to Color.Transparent,
                            0.92f to alignedGlow.copy(alpha = 0.28f * g),
                            1f to Color.Transparent,
                            center = c,
                            radius = r,
                        ),
                        r,
                        c,
                    )
                    drawCircle(alignedGlow.copy(alpha = g), r - 2.dp.toPx(), c, style = Stroke(3.dp.toPx()))
                }

                drawPath(minor, tick.copy(alpha = 0.35f), style = Stroke(1.dp.toPx(), cap = StrokeCap.Round))
                drawPath(major, tick.copy(alpha = 0.8f), style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))

                cardinals.forEachIndexed { i, layout ->
                    val rad = (i * 90f - 90f) * (PI / 180f).toFloat()
                    val at = Offset(c.x + cos(rad) * r * 0.82f, c.y + sin(rad) * r * 0.82f)
                    drawText(
                        layout,
                        color = if (i == 0) north else tick,
                        topLeft = Offset(at.x - layout.size.width / 2f, at.y - layout.size.height / 2f),
                    )
                }

                // Target pin: where the "store" is.
                drawCircle(pin.copy(alpha = 0.25f + 0.25f * g), r * 0.075f, pinCenter)
                drawCircle(pin, r * 0.04f, pinCenter)

                rotate(state.needle.value, c) {
                    drawCircle(tipGlow, r * 0.32f, tipGlowCenter)
                    drawPath(tailPath, needleTail)
                    drawPath(headPath, headBrush)
                }
                drawCircle(hub, r * 0.085f, c)
                drawCircle(needleHead, r * 0.085f, c, style = Stroke(2.dp.toPx()))
                drawCircle(needleHead, r * 0.03f, c)
            }
        },
    )
}

/**
 * Live heading under the dial. Recomposes only when the whole-degree value changes. The cardinal
 * turns emerald on lock-on, alongside the dial's glow and the latch haptic, so no caption is needed.
 */
@Composable
internal fun DialReadout(state: CompassDialState, modifier: Modifier = Modifier) {
    val degrees by state.wholeDegrees
    val aligned by state.aligned
    val accent by animateColorAsState(
        targetValue = if (aligned) DeadSoberTheme.colors.alignedGlow else MaterialTheme.colorScheme.primary,
        animationSpec = DeadSoberMotion.ExpressiveEffects(),
        label = "readoutAccent",
    )
    // The dial already speaks the heading, so the readout stays out of TalkBack.
    Row(
        modifier.clearAndSetSemantics {},
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = formatHeading(degrees.toFloat()),
            style = MaterialTheme.typography.headlineLarge.tabular(),
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = cardinalFor(degrees.toFloat()),
            style = MaterialTheme.typography.titleMedium.tabular(),
            color = accent,
            modifier = Modifier.padding(bottom = 4.dp),
        )
    }
}
