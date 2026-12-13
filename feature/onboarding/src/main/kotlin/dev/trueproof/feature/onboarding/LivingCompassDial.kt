package dev.trueproof.feature.onboarding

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
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.trueproof.core.designsystem.theme.ScallopedCookieShape
import dev.trueproof.core.designsystem.theme.TrueProofMotion
import dev.trueproof.core.designsystem.theme.TrueProofTheme
import dev.trueproof.core.designsystem.theme.eyebrow
import dev.trueproof.core.designsystem.theme.tabular
import dev.trueproof.core.model.GeoMath
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Bearing of the pretend liquor store on the hero dial. */
internal const val HeroTargetBearing = 42f

/**
 * Needle state for the hero dial. The angle is unbounded (it can be 725 degrees) so the spring
 * always takes the short way round; [heading] is the 0..360 view of it.
 */
@Stable
internal class CompassDialState(private val target: Float) {
    val needle = Animatable(0f)
    var dragging by mutableStateOf(false)
    var interactions by mutableIntStateOf(0)
    var rest by mutableFloatStateOf(target)

    val heading: Float get() = GeoMath.normalizeAngle360(needle.value)
    val wholeDegrees: State<Int> = derivedStateOf { Math.round(heading) % 360 }
    val aligned: State<Boolean> = derivedStateOf { isAligned(needle.value, target) }
}

/**
 * Hero centerpiece: a slow-turning scalloped badge around a live compass dial. Drag or tap
 * anywhere on it and the needle springs to your finger. Left alone, it swings back toward the
 * target and breathes a few degrees either way, like a real needle that never quite settles.
 */
@Composable
internal fun LivingCompassDial(
    state: CompassDialState,
    active: Boolean,
    dialSize: Dp,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current

    // Intro sweep, then idle breathing. Restarts after every drag; a new drag cancels it.
    LaunchedEffect(state.interactions, active) {
        if (!active) return@LaunchedEffect
        if (state.interactions == 0) {
            delay(220)
            state.needle.animateTo(state.rest, TrueProofMotion.NeedleSpring())
        } else {
            delay(1400)
        }
        while (true) {
            state.needle.animateTo(state.rest + 4f, tween(2600, easing = FastOutSlowInEasing))
            state.needle.animateTo(state.rest - 4f, tween(2600, easing = FastOutSlowInEasing))
        }
    }

    // Ticks while dragging: a light detent every 45 degrees, a firmer one on lock-on.
    LaunchedEffect(Unit) {
        launch {
            snapshotFlow { (state.heading / 45f).toInt() }
                .distinctUntilChanged()
                .drop(1)
                .collect { if (state.dragging) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick) }
        }
        snapshotFlow { state.aligned.value }
            .distinctUntilChanged()
            .drop(1)
            .collect { aligned ->
                if (aligned && state.dragging) haptics.performHapticFeedback(HapticFeedbackType.Confirm)
            }
    }

    val badgeSpin = rememberLoopProgress(active, periodMillis = 48_000)
    val aligned by state.aligned
    val glow by animateFloatAsState(
        targetValue = if (aligned) 1f else 0f,
        animationSpec = TrueProofMotion.ExpressiveEffects(),
        label = "alignedGlow",
    )
    val badgeColor = MaterialTheme.colorScheme.primaryContainer

    fun pointAt(position: Offset, width: Float, height: Float) {
        val angle = angleFromCenterDegrees(position.x - width / 2f, position.y - height / 2f)
        val next = nextNeedleAngle(state.needle.value, angle)
        scope.launch { state.needle.animateTo(next, TrueProofMotion.NeedleSpring()) }
    }

    Box(
        modifier = modifier
            .size(dialSize)
            .semantics { contentDescription = "Compass dial. Drag to turn the needle." }
            .pointerInput(state) {
                detectTapGestures { offset ->
                    pointAt(offset, size.width.toFloat(), size.height.toFloat())
                    state.rest = GeoMath.normalizeAngle360(angleFromCenterDegrees(offset.x - size.width / 2f, offset.y - size.height / 2f))
                    state.interactions++
                }
            }
            .pointerInput(state) {
                detectDragGestures(
                    onDragStart = { offset ->
                        state.dragging = true
                        pointAt(offset, size.width.toFloat(), size.height.toFloat())
                    },
                    onDrag = { change, _ ->
                        change.consume()
                        pointAt(change.position, size.width.toFloat(), size.height.toFloat())
                    },
                    onDragEnd = {
                        state.dragging = false
                        state.rest = state.heading
                        state.interactions++
                    },
                    onDragCancel = {
                        state.dragging = false
                        state.rest = state.heading
                        state.interactions++
                    },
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
    }
}

@Composable
private fun DialFace(state: CompassDialState, glow: () -> Float, modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    val tokens = TrueProofTheme.colors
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

/** Live heading under the dial. Recomposes only when the whole-degree value changes. */
@Composable
internal fun DialReadout(state: CompassDialState, modifier: Modifier = Modifier) {
    val degrees by state.wholeDegrees
    val aligned by state.aligned
    val accent by animateColorAsState(
        targetValue = if (aligned) TrueProofTheme.colors.alignedGlow else MaterialTheme.colorScheme.primary,
        animationSpec = TrueProofMotion.ExpressiveEffects(),
        label = "readoutAccent",
    )
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
        Text(
            text = if (aligned) "LOCKED ON. WALK THAT WAY." else "DRAG THE NEEDLE",
            style = MaterialTheme.typography.eyebrow,
            color = accent,
        )
    }
}
