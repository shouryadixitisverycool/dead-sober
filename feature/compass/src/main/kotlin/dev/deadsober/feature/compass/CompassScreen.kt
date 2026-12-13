package dev.deadsober.feature.compass

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Directions
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.GpsNotFixed
import androidx.compose.material.icons.rounded.LocationCity
import androidx.compose.material.icons.rounded.LocationOff
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.OfflinePin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.deadsober.core.designsystem.components.ExpressivePillButton
import dev.deadsober.core.designsystem.components.RedactedRevealBar
import dev.deadsober.core.designsystem.components.TonalMetricCard
import dev.deadsober.core.designsystem.components.visual
import dev.deadsober.core.designsystem.theme.DeadSoberMotion
import dev.deadsober.core.designsystem.theme.DeadSoberTheme
import dev.deadsober.core.designsystem.theme.readoutHero
import dev.deadsober.core.designsystem.theme.readoutSmall
import dev.deadsober.core.designsystem.theme.rememberLoopProgress
import dev.deadsober.core.model.DataFreshness
import dev.deadsober.core.model.DistanceFormatter
import dev.deadsober.core.model.DistanceUnit
import dev.deadsober.core.model.Poi
import dev.deadsober.core.model.PoiCategory
import dev.deadsober.core.model.RankedPoi
import dev.deadsober.core.model.SensorAccuracy
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun CompassScreen(
    state: CompassUiState,
    onOpenPacks: () -> Unit,
    onCalibrate: () -> Unit,
    onSettings: () -> Unit,
    onChangeCategory: () -> Unit,
    onShowAll: () -> Unit,
    onRequestLocationPermission: () -> Unit,
    onSimulateHeadingDrag: (Float) -> Unit,
    onNextTarget: () -> Unit,
    onPreviousTarget: () -> Unit,
    onToggleReveal: () -> Unit,
    onToggleUnit: () -> Unit,
    onDirections: (Poi) -> Unit,
    onShare: (Poi) -> Unit,
    modifier: Modifier = Modifier,
) {
    val prefs = state.preferences
    val target = state.target
    val reading = state.compassReading
    Surface(modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        BoxWithConstraints(
            Modifier.windowInsetsPadding(WindowInsets.safeDrawing),
            contentAlignment = Alignment.TopCenter,
        ) {
            val gutter = if (maxWidth < 360.dp) 12.dp else 20.dp
            val compact = maxHeight < 660.dp || maxWidth < 360.dp
            val inlineReadout = maxHeight < 640.dp && state.isTargetRevealed
            // Measure real text and venue heights first. Only scroll once the dial hits its minimum.
            Layout(
                modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth()
                    .verticalScroll(rememberScrollState()).heightIn(min = maxHeight)
                    .padding(horizontal = gutter, vertical = 8.dp),
                content = {
                    Chrome(
                        demo = if (prefs.demoModeEnabled) state.demoCity?.name.orEmpty() else null,
                        freshness = state.queryResult?.freshness,
                        offline = state.queryResult?.isOffline == true,
                        cached = state.storageStats.totalPois,
                        needsCalibration = !state.canSimulateHeading &&
                            (reading?.accuracy == SensorAccuracy.UNRELIABLE || reading?.accuracy == SensorAccuracy.LOW),
                        onOpenPacks, onCalibrate, onSettings,
                    )
                    CompassDialCanvas(
                        state.headingDegrees, if (target != null) state.relativeBearingDegrees else null,
                        state.isAligned, state.canSimulateHeading, onSimulateHeadingDrag,
                    )
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 10.dp),
                    ) {
                        if (target != null) {
                            Readout(
                                target, prefs.distanceUnit, state.targetIndex, state.nearby.size, compact,
                                inlineReadout, state.hasArrived, onNextTarget, onPreviousTarget,
                            )
                            // A new spot must never inherit even one frame of the previous reveal animation.
                            key(target.poi.id) {
                                Venue(
                                    target, state.isTargetRevealed, state.nearby.size > 1,
                                    onToggleReveal, onDirections, onNextTarget, onShare,
                                )
                            }
                        } else {
                            NoTarget(state, onRequestLocationPermission, onSettings, onOpenPacks, onShowAll)
                        }
                        Metrics(
                            reading?.let { state.headingDegrees.roundToInt() % 360 },
                            target?.let { state.targetBearingDegrees.roundToInt() % 360 },
                            state.isAligned, prefs.distanceUnit, onToggleUnit,
                        )
                        CategoryButton(prefs.selectedCategory, onChangeCategory)
                    }
                },
            ) { children, constraints ->
                val width = constraints.maxWidth
                val loose = Constraints(maxWidth = width)
                val top = children[0].measure(loose)
                val bottom = children[2].measure(loose)
                val remaining = constraints.minHeight - top.height - bottom.height
                val diameter = (remaining - 16.dp.roundToPx()).coerceAtLeast(140.dp.roundToPx()).coerceAtMost(width)
                val dial = children[1].measure(Constraints.fixed(diameter, diameter))
                val gap = ((remaining - diameter) / 2).coerceAtLeast(8.dp.roundToPx())
                val height = maxOf(constraints.minHeight, top.height + diameter + bottom.height + gap * 2)
                layout(width, height) {
                    top.placeRelative(0, 0)
                    dial.placeRelative((width - diameter) / 2, top.height + gap)
                    bottom.placeRelative(0, height - bottom.height)
                }
            }
        }
    }
}

@Composable
private fun Chrome(
    demo: String?,
    freshness: DataFreshness?,
    offline: Boolean,
    cached: Int,
    needsCalibration: Boolean,
    onOpenPacks: () -> Unit,
    onCalibrate: () -> Unit,
    onSettings: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val count = remember(cached) { String.format(Locale.US, "%,d", cached) }
    val spots = if (cached == 1) "1 spot" else "$count spots"
    val live = demo == null && !offline && freshness == DataFreshness.LIVE
    val status = when {
        demo != null && demo.isBlank() -> "Demo"
        demo != null -> "Demo · $demo"
        offline -> "Offline · $spots"
        live -> "Live · $spots"
        else -> "Cached · $spots"
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) {
            Surface(
                onClick = onOpenPacks,
                shape = CircleShape,
                color = colors.surfaceContainerHigh,
                modifier = Modifier.semantics { contentDescription = "$status. Offline packs" },
            ) {
                Row(
                    Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (live) LiveDot() else Icon(
                        when {
                            demo != null -> Icons.Rounded.LocationOn
                            offline -> Icons.Rounded.CloudOff
                            else -> Icons.Rounded.OfflinePin
                        },
                        null, Modifier.size(18.dp),
                        tint = if (offline && demo == null) DeadSoberTheme.colors.offlineBadge else colors.primary,
                    )
                    BasicText(
                        demo?.ifBlank { "Demo" } ?: count,
                        style = MaterialTheme.typography.readoutSmall.copy(color = colors.onSurface),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        autoSize = TextAutoSize.StepBased(11.sp, 14.sp),
                    )
                }
            }
        }
        FilledTonalIconButton(onClick = onCalibrate) {
            Icon(
                Icons.Rounded.Explore, if (needsCalibration) "Low accuracy. Calibrate compass" else "Calibrate compass",
                tint = if (needsCalibration) DeadSoberTheme.colors.needlePrimary else colors.onSecondaryContainer,
            )
        }
        FilledTonalIconButton(onClick = onSettings) { Icon(Icons.Rounded.Settings, "Settings") }
    }
}

@Composable
private fun LiveDot() {
    val phase = rememberLoopProgress(active = true, periodMillis = 1600)
    val color = DeadSoberTheme.colors.openBadge
    Canvas(Modifier.size(18.dp)) {
        drawCircle(color, (4f + 5f * phase.value).dp.toPx(), alpha = 0.4f * (1f - phase.value))
        drawCircle(color, 4.dp.toPx())
    }
}

@Composable
private fun ArrivalChip() {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier.background(scheme.tertiaryContainer, CircleShape).padding(horizontal = 12.dp, vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Check, null, Modifier.size(16.dp), tint = scheme.onTertiaryContainer)
        Text("Arrived", style = MaterialTheme.typography.labelMedium, color = scheme.onTertiaryContainer)
    }
}

@Composable
private fun Readout(
    target: RankedPoi,
    unit: DistanceUnit,
    index: Int,
    count: Int,
    compact: Boolean,
    inlineReadout: Boolean,
    arrived: Boolean,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
) {
    val distance = remember(target.distanceMeters, unit) { DistanceFormatter.format(target.distanceMeters, unit) }
    FlowRow(
        maxItemsInEachRow = if (inlineReadout) 2 else 1,
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        AnimatedContent(
            distance.compactText,
            transitionSpec = {
                (fadeIn(DeadSoberMotion.ExpressiveEffects()) +
                    slideInVertically(DeadSoberMotion.ExpressiveSpatial()) { it / 5 })
                    .togetherWith(fadeOut(DeadSoberMotion.ExpressiveFastEffects()))
            },
            contentAlignment = Alignment.Center,
            label = "Distance",
        ) {
            val hero = MaterialTheme.typography.readoutHero
            val style = when {
                inlineReadout -> hero.copy(fontSize = 40.sp, lineHeight = 44.sp)
                compact -> hero
                else -> hero.copy(fontSize = 68.sp, lineHeight = 72.sp)
            }
            Text(it, style = style, maxLines = 1)
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            if (arrived) ArrivalChip() else Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                val minutes = target.walkingMinutesEstimate
                val tint = MaterialTheme.colorScheme.onSurfaceVariant
                Icon(Icons.AutoMirrored.Rounded.DirectionsWalk, null, Modifier.size(18.dp), tint = tint)
                Text(
                    "$minutes min",
                    Modifier.semantics { contentDescription = "About $minutes min walk" },
                    style = MaterialTheme.typography.readoutSmall,
                    color = tint,
                )
            }
            if (count > 1) Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onPrevious) {
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Previous spot")
                }
                Text(
                    "${index + 1}/$count",
                    Modifier.semantics { contentDescription = "Spot ${index + 1} of $count" },
                    style = MaterialTheme.typography.readoutSmall,
                )
                IconButton(onClick = onNext) {
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Next spot")
                }
            }
        }
    }
}

@Composable
private fun Venue(
    target: RankedPoi,
    revealed: Boolean,
    hasNext: Boolean,
    onReveal: () -> Unit,
    onDirections: (Poi) -> Unit,
    onNext: () -> Unit,
    onShare: (Poi) -> Unit,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        RedactedRevealBar(revealed, target.poi.name, target.poi.address, target.openingStatus, onReveal)
        if (revealed) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally)) {
                ActionPill(Icons.Rounded.Directions, "Maps", "Get directions") { onDirections(target.poi) }
                if (hasNext) ActionPill(Icons.Rounded.SkipNext, "Next", "Next spot", onClick = onNext)
                ActionPill(Icons.Rounded.Share, "Share", "Share spot") { onShare(target.poi) }
            }
        }
    }
}

@Composable
internal fun ActionPill(
    icon: ImageVector,
    label: String,
    description: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    FilledTonalButton(
        onClick = onClick, enabled = enabled,
        modifier = Modifier.semantics { contentDescription = description },
        contentPadding = PaddingValues(horizontal = 10.dp),
    ) {
        Icon(icon, null, Modifier.size(18.dp))
        Text(label, Modifier.padding(start = 5.dp), style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun NoTarget(
    state: CompassUiState,
    onPermission: () -> Unit,
    onSettings: () -> Unit,
    onPacks: () -> Unit,
    onShowAll: () -> Unit,
) {
    val demo = state.preferences.demoModeEnabled
    when {
        !demo && !state.hasLocationPermission ->
            EmptySpot(Icons.Rounded.LocationOff, "Location off", "Allow", "Allow location access", onPermission)
        demo && state.location == null ->
            EmptySpot(Icons.Rounded.LocationCity, "No demo city", "Settings", "Choose a demo city", onSettings)
        state.location == null ->
            EmptySpot(Icons.Rounded.GpsNotFixed, "Finding signal", "Settings", "Open compass settings", onSettings)
        state.queryResult == null || state.isRefreshing ->
            EmptySpot(Icons.Rounded.Search, "Finding spots", "Offline packs", onClick = onPacks)
        state.preferences.openNowOnly ->
            EmptySpot(Icons.Rounded.SearchOff, "No open spots", "Show all", "Show all spots", onShowAll)
        state.queryResult.isOffline ->
            EmptySpot(Icons.Rounded.CloudOff, "No spots cached", "Offline packs", onClick = onPacks)
        else -> EmptySpot(Icons.Rounded.SearchOff, "No spots nearby", "Offline packs", onClick = onPacks)
    }
}

@Composable
private fun EmptySpot(icon: ImageVector, title: String, action: String, description: String = action, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Icon(icon, null, Modifier.size(36.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(title, style = MaterialTheme.typography.titleMedium)
        FilledTonalButton(onClick, Modifier.semantics { contentDescription = description }) { Text(action) }
    }
}

@Composable
private fun Metrics(
    heading: Int?,
    bearing: Int?,
    aligned: Boolean,
    unit: DistanceUnit,
    onToggle: () -> Unit,
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        TonalMetricCard("Heading", heading?.let { "$it°" } ?: "···", modifier = Modifier.weight(1f))
        TonalMetricCard("Bearing", bearing?.let { "$it°" } ?: "···", highlighted = aligned, modifier = Modifier.weight(1f))
        TonalMetricCard("Unit", unit.shortLabel, onClick = onToggle, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun CategoryButton(category: PoiCategory, onClick: () -> Unit) {
    ExpressivePillButton(
        onClick, Modifier.fillMaxWidth().semantics {
            contentDescription = "Change category"
            stateDescription = category.displayName
        },
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
    ) {
        Icon(category.visual.icon, null, Modifier.size(24.dp))
        Text(
            category.displayName, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        Icon(Icons.Rounded.ExpandMore, null, Modifier.size(20.dp))
    }
}
