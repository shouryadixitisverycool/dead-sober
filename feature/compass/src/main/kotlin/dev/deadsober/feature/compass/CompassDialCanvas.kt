package dev.deadsober.feature.compass

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import dev.deadsober.core.designsystem.theme.LocalDeadSoberColors
import dev.deadsober.core.designsystem.theme.DeadSoberMotion
import dev.deadsober.core.model.GeoMath
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private class Winding(var last: Float)

internal fun nextDialAngle(last: Float, degrees: Float) =
    last + GeoMath.shortestAngularDeltaDegrees(last, degrees)

@Composable
private fun springAngle(degrees: Float, label: String): State<Float> {
    // Keep the last committed *goal*, not the lagging spring position, on the same winding.
    val winding = remember { Winding(degrees) }
    val goal = nextDialAngle(winding.last, degrees)
    SideEffect { winding.last = goal }
    return animateFloatAsState(goal, DeadSoberMotion.NeedleSpring(), label = label)
}

@Composable
internal fun CompassDialCanvas(
    heading: Float,
    relativeBearing: Float?,
    aligned: Boolean,
    simulated: Boolean,
    onHeading: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val rose = springAngle(-heading, "Compass rose")
    val needle = springAngle(relativeBearing ?: 0f, "Target needle")
    val glow = animateFloatAsState(if (aligned) 1f else 0f, DeadSoberMotion.ExpressiveEffects(), label = "Lock")
    val currentHeading by rememberUpdatedState(heading)
    val turn by rememberUpdatedState(onHeading)
    var showCue by remember(simulated) { mutableStateOf(simulated) }
    val gesture = if (!simulated) Modifier else Modifier.pointerInput(Unit) {
        var aim = 0f
        detectDragGestures(onDragStart = { aim = currentHeading }) { change, delta ->
            change.consume()
            val now = change.position - Offset(size.width / 2f, size.height / 2f)
            val before = now - delta
            // Ignore the hub: a few pixels there can otherwise turn the dial by half a revolution.
            if (now.getDistance() > size.width * 0.08f && before.getDistance() > size.width * 0.08f) {
                showCue = false
                val radians = atan2(now.y, now.x) - atan2(before.y, before.x)
                aim = GeoMath.normalizeAngle360(aim - radians * (180f / PI.toFloat()))
                turn(aim)
            }
        }
    }
    Box(
        modifier.then(gesture).semantics {
            contentDescription = if (simulated) "Simulated compass. Drag dial to turn." else "Compass"
            stateDescription = when {
                relativeBearing == null -> "Heading ${heading.roundToInt() % 360} degrees"
                aligned -> "Straight ahead"
                relativeBearing < 0 -> "Turn left ${(-relativeBearing).roundToInt()} degrees"
                else -> "Turn right ${relativeBearing.roundToInt()} degrees"
            }
            if (simulated) customActions = listOf(
                CustomAccessibilityAction("Turn left") { turn(currentHeading - 15f); true },
                CustomAccessibilityAction("Turn right") { turn(currentHeading + 15f); true },
            )
        },
    ) {
        DialArt(rose, needle, glow, relativeBearing != null, Modifier.matchParentSize())
        AnimatedVisibility(
            visible = showCue, exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomEnd).padding(3.dp),
        ) {
            Icon(
                Icons.AutoMirrored.Rounded.RotateRight, null, Modifier.fillMaxSize(0.13f).testTag("dialDragCue"),
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
            )
        }
    }
}

@Composable
private fun DialArt(
    rose: State<Float>,
    needle: State<Float>,
    glow: State<Float>,
    hasTarget: Boolean,
    modifier: Modifier,
) {
    val colors = LocalDeadSoberColors.current
    val scheme = MaterialTheme.colorScheme
    // Retain the cache modifier across sensor updates. Only the draw phase observes the springs.
    val art = remember(colors, scheme, rose, needle, glow, hasTarget) {
        Modifier.drawWithCache {
            val c = Offset(size.width / 2, size.height / 2)
            val r = (size.minDimension * 0.476f).coerceAtLeast(1f)
            val accent = colors.needlePrimary
            val lock = colors.alignedGlow
            val rim = Stroke(1.dp.toPx())
            val fine = Stroke(r * 0.009f, cap = StrokeCap.Round)
            val bold = Stroke(r * 0.019f, cap = StrokeCap.Round)
            val halo = Stroke(r * 0.064f, cap = StrokeCap.Round)
            val arc = Stroke(r * 0.026f, cap = StrokeCap.Round)
            val arcSize = Size(2 * r, 2 * r)
            val origin = Offset(c.x - r, c.y - r)
            fun wash(color: Color) = Brush.radialGradient(
                0f to color.copy(alpha = 0.04f),
                0.74f to color.copy(alpha = 0.16f),
                1f to Color.Transparent,
                center = c, radius = r * 1.2f,
            )
            val ambient = wash(scheme.primary)
            val aligned = wash(lock)
            val beam = Brush.radialGradient(
                0.48f to Color.Transparent, 1f to accent.copy(alpha = 0.2f),
                center = c, radius = r,
            )
            val minor = Path()
            val major = Path()
            repeat(72) { i ->
                val thick = i % 6 == 0
                val path = if (thick) major else minor
                val theta = i * PI / 36
                val x = sin(theta).toFloat() * r
                val y = -cos(theta).toFloat() * r
                val inset = if (thick) 0.84f else 0.9f
                path.moveTo(c.x + x * inset, c.y + y * inset)
                path.lineTo(c.x + x * 0.946f, c.y + y * 0.946f)
            }
            val labels = arrayOf("N", "E", "S", "W")
            val lettering = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.DEFAULT_BOLD
                textSize = r * 0.118f
                textAlign = Paint.Align.CENTER
            }
            val baseline = -(lettering.ascent() + lettering.descent()) / 2
            val north = accent.toArgb()
            val ink = scheme.onSurfaceVariant.toArgb()
            val index = Path().apply {
                moveTo(c.x - 0.045f * r, c.y - 1.045f * r)
                lineTo(c.x + 0.045f * r, c.y - 1.045f * r)
                lineTo(c.x, c.y - 0.976f * r)
                close()
            }
            fun facet(width: Float, length: Float) = Path().apply {
                moveTo(c.x, c.y + r * length)
                lineTo(c.x + r * width, c.y)
                lineTo(c.x, c.y)
                close()
            }
            val tipLeft = facet(-0.113f, -0.65f)
            val tipRight = facet(0.113f, -0.65f)
            val tailLeft = facet(-0.113f, 0.52f)
            val tailRight = facet(0.113f, 0.52f)
            val shine = lerp(accent, Color.White, 0.32f)
            val tail = lerp(colors.needleTail, scheme.onSurfaceVariant, 0.33f)
            val cap = Brush.linearGradient(
                listOf(scheme.onSurface, scheme.outline, scheme.outlineVariant, scheme.onSurfaceVariant),
                start = c - Offset(r * 0.08f, r * 0.08f), end = c + Offset(r * 0.08f, r * 0.08f),
            )
            val hot = Offset(c.x, c.y - r * 0.52f)
            val bloom = Brush.radialGradient(
                listOf(accent.copy(alpha = 0.42f), Color.Transparent), center = hot, radius = r * 0.25f,
            )
            val pin = Offset(c.x, c.y - r)
            onDrawBehind {
                val strength = glow.value
                val rotation = rose.value
                val aim = needle.value
                val sweep = GeoMath.shortestAngularDeltaDegrees(0f, aim)
                val signal = lerp(accent, lock, strength)
                drawCircle(ambient, r * 1.2f, c, alpha = 1f - strength)
                if (strength > 0f) drawCircle(aligned, r * 1.2f, c, alpha = strength)
                drawCircle(scheme.outlineVariant, r, c, style = rim)
                drawCircle(scheme.outlineVariant, r * 0.62f, c, alpha = 0.42f, style = rim)
                if (hasTarget) {
                    drawArc(beam, -90f, sweep, true, origin, arcSize)
                    drawArc(signal, -90f, sweep, false, origin, arcSize, alpha = 0.17f, style = halo)
                    drawArc(signal, -90f, sweep, false, origin, arcSize, style = arc)
                    if (strength > 0f) drawCircle(lock, r, c, alpha = strength * 0.72f, style = bold)
                }
                rotate(rotation, c) {
                    drawPath(minor, scheme.onSurfaceVariant, alpha = 0.52f, style = fine)
                    drawPath(major, scheme.onSurface, style = bold)
                }
                drawPath(index, scheme.onSurface)
                val canvas = drawContext.canvas.nativeCanvas
                for (i in 0..3) {
                    val theta = (rotation + i * 90f) * (PI / 180)
                    lettering.color = if (i == 0) north else ink
                    canvas.drawText(
                        labels[i], c.x + sin(theta).toFloat() * r * 0.748f,
                        c.y - cos(theta).toFloat() * r * 0.748f + baseline, lettering,
                    )
                }
                if (hasTarget) rotate(aim, c) {
                    drawCircle(signal, r * 0.045f, pin)
                    drawCircle(bloom, r * 0.25f, hot)
                    drawPath(tailLeft, colors.needleTail)
                    drawPath(tailRight, tail)
                    drawPath(tipLeft, shine)
                    drawPath(tipRight, accent)
                }
                drawCircle(cap, r * 0.107f, c)
                drawCircle(scheme.surfaceContainerHighest, r * 0.083f, c)
                drawCircle(if (hasTarget) signal else scheme.outline, r * 0.035f, c)
            }
        }
    }
    Canvas(modifier.then(art)) {}
}
