package dev.trueproof.feature.compass

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import dev.trueproof.core.designsystem.components.ExpressivePillButton
import dev.trueproof.core.designsystem.theme.TrueProofTheme
import dev.trueproof.core.designsystem.theme.rememberLoopProgress
import dev.trueproof.core.model.SensorAccuracy
import kotlin.math.PI
import kotlin.math.sin

@Composable
internal fun CalibrationDialog(accuracy: SensorAccuracy?, simulated: Boolean, onDismiss: () -> Unit) {
    val colors = TrueProofTheme.colors
    val tint = when {
        simulated || accuracy == null -> colors.offlineBadge
        accuracy == SensorAccuracy.HIGH -> colors.openBadge
        accuracy == SensorAccuracy.UNRELIABLE -> colors.closedBadge
        else -> colors.closingSoonBadge
    }
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Column(
                Modifier.verticalScroll(rememberScrollState()).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text("Calibrate compass", style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                FigureEight()
                Text(
                    when {
                        simulated -> "Manual heading"
                        accuracy == null -> "Checking accuracy…"
                        accuracy == SensorAccuracy.UNRELIABLE -> "Unreliable reading"
                        else -> "${accuracy.name.lowercase().replaceFirstChar { it.uppercase() }} accuracy"
                    },
                    Modifier.background(tint.copy(alpha = 0.18f), CircleShape).padding(horizontal = 14.dp, vertical = 7.dp),
                    style = MaterialTheme.typography.labelLarge,
                )
                Text(
                    when {
                        simulated -> "No calibration needed. Drag the dial to turn."
                        accuracy == SensorAccuracy.HIGH -> "You're all set. Keep your phone away from magnets as you go."
                        else -> "Step away from metal and magnets. Move your phone in a wide figure eight, tilting it as you go."
                    },
                    textAlign = TextAlign.Center,
                )
                ExpressivePillButton("Done", onDismiss, Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun FigureEight() {
    val phase = rememberLoopProgress(active = true, periodMillis = 2800)
    val track = MaterialTheme.colorScheme.outlineVariant
    val orb = TrueProofTheme.colors.needlePrimary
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
