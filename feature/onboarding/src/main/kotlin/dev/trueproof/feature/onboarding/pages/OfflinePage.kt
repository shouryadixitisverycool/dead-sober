package dev.trueproof.feature.onboarding.pages

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.trueproof.core.designsystem.components.RedactedRevealBar
import dev.trueproof.core.designsystem.components.TonalMetricCard
import dev.trueproof.core.designsystem.theme.LocalTrueProofHaptics
import dev.trueproof.core.designsystem.theme.eyebrow
import dev.trueproof.core.designsystem.theme.tabular
import dev.trueproof.core.model.DistanceUnit
import dev.trueproof.core.model.OpeningStatus
import dev.trueproof.feature.onboarding.OnboardingPageColumn
import dev.trueproof.feature.onboarding.parallax
import dev.trueproof.core.designsystem.theme.rememberLoopProgress
import dev.trueproof.feature.onboarding.sampleSpotSubtitle
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot

@Composable
internal fun OfflinePage(
    preCacheRequested: Boolean,
    mysteryModeEnabled: Boolean,
    distanceUnit: DistanceUnit,
    onTogglePreCache: (Boolean) -> Unit,
    onToggleMysteryMode: (Boolean) -> Unit,
    active: Boolean,
    pageOffset: () -> Float,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalTrueProofHaptics.current
    OnboardingPageColumn(modifier, spacing = 16.dp) {
        PageHeader(
            eyebrow = "OFFLINE FIRST",
            title = "Works in airplane mode.",
            body = "Nearby spots live on your phone in tiny map tiles. Zero bars and it still points.",
            pageOffset = pageOffset,
        )
        TonalCard(Modifier.parallax(pageOffset, depth = 0.42f)) {
            RadarGrid(active = active)
            CacheStats()
            SwitchRow(
                title = "Auto-cache nearby on Wi-Fi",
                subtitle = "Refreshes the blocks around you while you're on Wi-Fi.",
                checked = preCacheRequested,
                onCheckedChange = onTogglePreCache,
            )
        }
        TonalCard(Modifier.parallax(pageOffset, depth = 0.6f)) {
            var revealed by rememberSaveable { mutableStateOf(false) }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    "TRY MYSTERY MODE",
                    style = MaterialTheme.typography.eyebrow,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    "Names stay hidden until you tap. Go on, tap it.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            RedactedRevealBar(
                revealed = revealed,
                revealedTitle = "Astor Wines & Spirits",
                revealedSubtitle = sampleSpotSubtitle(distanceUnit),
                openingStatus = OpeningStatus.OPEN,
                // The bar plays nothing itself. The playground owns the toggle, so it plays the feel.
                onToggleReveal = {
                    revealed = !revealed
                    if (revealed) haptics.onMysteryReveal() else haptics.onMysteryHide()
                },
                active = active,
            )
            SwitchRow(
                title = "Keep names hidden by default",
                subtitle = "Walk blind. Peek when you're curious.",
                checked = mysteryModeEnabled,
                onCheckedChange = onToggleMysteryMode,
            )
        }
    }
}

/** Three stat cards, or one line of text when the phone is too narrow for cards to read well. */
@Composable
private fun CacheStats() {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth >= 280.dp) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TonalMetricCard(label = "Per spot", value = "~80 B", modifier = Modifier.weight(1f))
                TonalMetricCard(label = "Cache cap", value = "15 MB", modifier = Modifier.weight(1f))
                TonalMetricCard(label = "API keys", value = "0", modifier = Modifier.weight(1f))
            }
        } else {
            Text(
                "~80 bytes per spot · 15 MB cap · zero API keys",
                style = MaterialTheme.typography.labelLarge.tabular(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun TonalCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            content = content,
        )
    }
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val haptics = LocalTrueProofHaptics.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(value = checked, role = Role.Switch) { next ->
                // Rising on, falling off.
                haptics.onSwitchToggle(next)
                onCheckedChange(next)
            }
            .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        // The row owns the toggle, so the switch itself stays out of the touch and semantics tree.
        Switch(checked = checked, onCheckedChange = null)
    }
}

private const val GridCols = 9
private const val GridRows = 4

/** Cells that already hold cached spots. Fixed, so the picture is the same every time. */
private val CachedCells: Set<Int> = setOf(3, 4, 5, 11, 12, 13, 14, 15, 20, 21, 22, 23, 24, 25, 30, 31, 32)

/**
 * A grid of offline tiles with a radar sweep circling the user. Tiles brighten as the sweep
 * passes them. One canvas, geometry cached per size; only the sweep angle changes per frame.
 */
@Composable
private fun RadarGrid(active: Boolean, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val sweep = rememberLoopProgress(active, periodMillis = 3600)
    val cached = scheme.secondary
    val empty = scheme.onSurfaceVariant.copy(alpha = 0.10f)
    val beam = scheme.primary
    val you = scheme.primary
    val ring = scheme.outlineVariant

    Spacer(
        modifier
            .fillMaxWidth()
            .height(132.dp)
            .clipToBounds()
            .semantics { contentDescription = "Map tiles cached on your phone" }
            .drawWithCache {
                val gap = 5.dp.toPx()
                val cellW = (size.width - gap * (GridCols - 1)) / GridCols
                val cellH = (size.height - gap * (GridRows - 1)) / GridRows
                val radius = CornerRadius(6.dp.toPx())
                val c = Offset(size.width / 2f, size.height / 2f)
                val cells = List(GridCols * GridRows) { i ->
                    val col = i % GridCols
                    val row = i / GridCols
                    Offset(col * (cellW + gap), row * (cellH + gap))
                }
                // Compass angle of each cell from the center, 0 at 3 o'clock to match the sweep.
                val angles = cells.map {
                    val cx = it.x + cellW / 2f - c.x
                    val cy = it.y + cellH / 2f - c.y
                    ((atan2(cy, cx) * 180f / PI.toFloat()) + 360f) % 360f
                }
                val reach = hypot(size.width, size.height) / 2f
                val beamBrush = Brush.sweepGradient(
                    0f to Color.Transparent,
                    0.78f to Color.Transparent,
                    1f to beam.copy(alpha = 0.38f),
                    center = c,
                )
                val cellSize = Size(cellW, cellH)
                onDrawBehind {
                    val angle = sweep.value * 360f
                    cells.forEachIndexed { i, topLeft ->
                        val behind = ((angle - angles[i]) + 360f) % 360f
                        val lit = (1f - behind / 110f).coerceIn(0f, 1f)
                        val isCached = i in CachedCells
                        val base = if (isCached) cached.copy(alpha = 0.30f + 0.55f * lit) else empty
                        drawRoundRect(base, topLeft, cellSize, radius)
                    }
                    rotate(angle, c) { drawCircle(beamBrush, reach, c) }
                    drawCircle(ring, 28.dp.toPx(), c, style = Stroke(1.dp.toPx()))
                    drawCircle(you.copy(alpha = 0.25f), 11.dp.toPx(), c)
                    drawCircle(you, 5.dp.toPx(), c)
                }
            },
    )
}
