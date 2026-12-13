package dev.deadsober.feature.onboarding.pages

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.SdCard
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.deadsober.core.designsystem.components.RedactedRevealBar
import dev.deadsober.core.designsystem.theme.DeadSoberMotion
import dev.deadsober.core.designsystem.theme.LocalDeadSoberHaptics
import dev.deadsober.core.designsystem.theme.rememberLoopProgress
import dev.deadsober.core.designsystem.theme.tabular
import dev.deadsober.core.model.DistanceUnit
import dev.deadsober.core.model.OpeningStatus
import dev.deadsober.feature.onboarding.OnboardingPageColumn
import dev.deadsober.feature.onboarding.parallax
import dev.deadsober.feature.onboarding.sampleSpotSubtitle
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
    val haptics = LocalDeadSoberHaptics.current
    OnboardingPageColumn(modifier, spacing = 16.dp) {
        PageHeader(title = "Works offline.", pageOffset = pageOffset)
        TonalCard(Modifier.parallax(pageOffset, depth = 0.42f)) {
            RadarGrid(active = active)
            CacheStats()
            SwitchRow(
                icon = Icons.Rounded.Wifi,
                // A zero-width space after the hyphen gives the line breaker a legal break there.
                // Without it, large text split the word as "Auto-cac" / "he".
                title = "Auto-\u200Bcache",
                spokenLabel = "Auto-cache nearby spots on Wi-Fi",
                checked = preCacheRequested,
                onCheckedChange = onTogglePreCache,
            )
        }
        TonalCard(Modifier.parallax(pageOffset, depth = 0.6f)) {
            var revealed by rememberSaveable { mutableStateOf(false) }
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
                icon = Icons.Rounded.VisibilityOff,
                title = "Mystery mode",
                spokenLabel = "Mystery mode. Hide venue names until you tap.",
                checked = mysteryModeEnabled,
                onCheckedChange = onToggleMysteryMode,
            )
        }
    }
}

private class CacheStat(val icon: ImageVector, val value: String, val spoken: String)

private val Stats = listOf(
    CacheStat(Icons.Rounded.Place, "~80 B", "About 80 bytes per spot"),
    CacheStat(Icons.Rounded.SdCard, "15 MB", "15 megabyte cache cap"),
    CacheStat(Icons.Rounded.Key, "0 keys", "No API keys"),
)

/**
 * Three small icon-and-number pills, centered on one row at normal text sizes. Each keeps its
 * natural width, since weighting them would split a row evenly and squeeze the widest value.
 *
 * On a narrow card at normal text the icons drop out so all three still share one row. At large
 * font scales the pills wrap onto more rows anyway, so the icons stay.
 */
@Composable
private fun CacheStats() {
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val showIcons = maxWidth >= 280.dp || fontScale >= 1.3f
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Stats.forEach { stat ->
                Row(
                    modifier = Modifier
                        .heightIn(min = 36.dp)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape)
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .clearAndSetSemantics { contentDescription = stat.spoken },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (showIcons) {
                        Icon(
                            stat.icon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    Text(
                        stat.value,
                        style = MaterialTheme.typography.labelLarge.tabular(),
                        color = MaterialTheme.colorScheme.onSurface,
                        softWrap = false,
                    )
                }
            }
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

/**
 * A switch with a leading icon and a short label. The icon lights up with the switch. TalkBack
 * reads [spokenLabel], which can say more than the two words on screen.
 */
@Composable
private fun SwitchRow(
    icon: ImageVector,
    title: String,
    spokenLabel: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val haptics = LocalDeadSoberHaptics.current
    val scheme = MaterialTheme.colorScheme
    val badge by animateColorAsState(
        if (checked) scheme.primaryContainer else scheme.surfaceContainerHighest,
        DeadSoberMotion.ExpressiveEffects(),
        label = "switchBadge",
    )
    val tint by animateColorAsState(
        if (checked) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
        DeadSoberMotion.ExpressiveEffects(),
        label = "switchIcon",
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .semantics { contentDescription = spokenLabel }
            .toggleable(value = checked, role = Role.Switch) { next ->
                // Rising on, falling off.
                haptics.onSwitchToggle(next)
                onCheckedChange(next)
            }
            .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier
                .size(36.dp)
                .background(badge, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        }
        Text(
            title,
            style = MaterialTheme.typography.titleSmall,
            color = scheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .clearAndSetSemantics {},
        )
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
