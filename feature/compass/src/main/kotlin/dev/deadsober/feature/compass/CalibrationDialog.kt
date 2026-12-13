package dev.deadsober.feature.compass

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import dev.deadsober.core.designsystem.components.ExpressivePillButton
import dev.deadsober.core.designsystem.theme.DeadSoberTheme
import dev.deadsober.core.designsystem.theme.rememberLoopProgress
import dev.deadsober.core.model.SensorAccuracy
import kotlin.math.PI
import kotlin.math.sin

@Composable
internal fun CalibrationDialog(accuracy: SensorAccuracy?, simulated: Boolean, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Column(
                Modifier.verticalScroll(rememberScrollState()).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (simulated) {
                    Icon(Icons.Rounded.TouchApp, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
                    Text(
                        "Manual heading",
                        Modifier.semantics { contentDescription = "No calibration needed. Drag the dial to turn." },
                    )
                } else {
                    Text("Calibrate", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall)
                    FigureEight()
                    Text(
                        "Figure 8",
                        Modifier.clearAndSetSemantics {
                            contentDescription = if (accuracy == SensorAccuracy.HIGH) {
                                "You're all set"
                            } else {
                                "Move away from magnets and tilt your phone in a wide figure eight."
                            }
                        },
                        style = MaterialTheme.typography.labelMedium,
                    )
                    AccuracyMeter(accuracy)
                }
                ExpressivePillButton("Done", onDismiss, Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun AccuracyMeter(accuracy: SensorAccuracy?) {
    val colors = DeadSoberTheme.colors
    val (label, strength, color) = when (accuracy) {
        null -> Triple("Checking", 0, colors.offlineBadge)
        SensorAccuracy.UNRELIABLE -> Triple("Unreliable", 0, colors.closedBadge)
        SensorAccuracy.LOW -> Triple("Low", 1, colors.closedBadge)
        SensorAccuracy.MEDIUM -> Triple("Medium", 2, colors.closingSoonBadge)
        SensorAccuracy.HIGH -> Triple("High", 3, colors.openBadge)
    }
    val tint by animateColorAsState(color, label = "Accuracy")
    Row(
        Modifier.background(tint.copy(alpha = 0.16f), CircleShape).padding(horizontal = 14.dp, vertical = 7.dp)
            .clearAndSetSemantics {
                contentDescription = "Compass accuracy"
                stateDescription = label
                liveRegion = LiveRegionMode.Polite
            },
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.Bottom) {
            repeat(3) { index ->
                val bar by animateColorAsState(
                    if (index < strength) color else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                    label = "Accuracy bar",
                )
                Box(Modifier.size(4.dp, (7 + index * 4).dp).background(bar, CircleShape))
            }
        }
        Text(label, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun FigureEight() {
    val phase = rememberLoopProgress(active = true, periodMillis = 2800)
    val track = MaterialTheme.colorScheme.outlineVariant
    val orb = DeadSoberTheme.colors.needlePrimary
    Canvas(
        Modifier.fillMaxWidth().height(124.dp).drawWithCache {
            val x = size.width / 2
            val y = size.height / 2
            val radius = minOf(x * 0.82f, y * 1.55f)
            fun point(t: Float) = Offset(x + radius * sin(t), y + radius * 0.48f * sin(2 * t))
            val path = Path().apply {
                moveTo(x, y)
                for (i in 1..180) {
                    val p = point(i * PI.toFloat() / 90)
                    lineTo(p.x, p.y)
                }
            }
            val stroke = Stroke(6.dp.toPx())
            onDrawBehind {
                drawPath(path, track, style = stroke)
                val center = point(phase.value * 2 * PI.toFloat())
                drawCircle(orb, 19.dp.toPx(), center, alpha = 0.18f)
                drawCircle(orb, 10.dp.toPx(), center)
            }
        },
    ) {}
}
