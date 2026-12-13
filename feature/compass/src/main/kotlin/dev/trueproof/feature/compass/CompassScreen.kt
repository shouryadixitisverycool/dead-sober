package dev.trueproof.feature.compass

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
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
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.LocationCity
import androidx.compose.material.icons.rounded.OfflinePin
import androidx.compose.material.icons.rounded.Settings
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.trueproof.core.designsystem.components.ExpressivePillButton
import dev.trueproof.core.designsystem.components.RedactedRevealBar
import dev.trueproof.core.designsystem.components.TonalMetricCard
import dev.trueproof.core.designsystem.components.visual
import dev.trueproof.core.designsystem.theme.TrueProofMotion
import dev.trueproof.core.designsystem.theme.TrueProofTheme
import dev.trueproof.core.designsystem.theme.eyebrow
import dev.trueproof.core.designsystem.theme.readoutHero
import dev.trueproof.core.designsystem.theme.readoutSmall
import dev.trueproof.core.model.DataFreshness
import dev.trueproof.core.model.DistanceFormatter
import dev.trueproof.core.model.DistanceUnit
import dev.trueproof.core.model.Poi
import dev.trueproof.core.model.PoiCategory
import dev.trueproof.core.model.RankedPoi
import dev.trueproof.core.model.SensorAccuracy
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun CompassScreen(
    state: CompassUiState,
    onOpenPacks: () -> Unit,
    onCalibrate: () -> Unit,
    onSettings: () -> Unit,
    onChangeCategory: () -> Unit,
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
                        if (state.hasArrived || state.canSimulateHeading) DialHint(state.hasArrived)
                        if (target != null) {
                            Readout(
                                target, prefs.distanceUnit, state.targetIndex, state.nearby.size, compact,
                                onNextTarget, onPreviousTarget,
                            )
                            // A new spot must never inherit even one frame of the previous reveal animation.
                            key(target.poi.id) {
                                Venue(
                                    target, state.isTargetRevealed, state.nearby.size > 1,
                                    onToggleReveal, onDirections, onNextTarget, onShare,
                                )
                            }
                        } else {
                            NoTarget(
                                prefs.demoModeEnabled, state.hasLocationPermission, state.location != null,
                                state.queryResult == null || state.isRefreshing, prefs.openNowOnly,
                                onRequestLocationPermission, onSettings, onOpenPacks, onChangeCategory,
                            )
                        }
                        Metrics(
                            reading?.let { state.headingDegrees.roundToInt() % 360 },
                            target?.let { state.targetBearingDegrees.roundToInt() % 360 },
                            state.isAligned, prefs.distanceUnit, prefs.hapticGuidanceEnabled, onToggleUnit,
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
    val count = remember(cached) {
        if (cached == 1) "1 spot" else String.format(Locale.US, "%,d spots", cached)
    }
    val status = when {
        demo != null && demo.isBlank() -> "Demo"
        demo != null -> "Demo · $demo"
        offline -> "Offline · $count"
        freshness == DataFreshness.LIVE -> "Live · $count"
        else -> "Cached · $count"
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) {
            Surface(
                onClick = onOpenPacks,
                shape = CircleShape,
                color = colors.surfaceContainerHigh,
                modifier = Modifier.semantics { contentDescription = "Offline packs" },
            ) {
                Row(
                    Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        when {
                            demo != null -> Icons.Rounded.LocationCity
                            offline -> Icons.Rounded.CloudOff
                            else -> Icons.Rounded.OfflinePin
                        },
                        null, Modifier.size(18.dp),
                        tint = if (offline && demo == null) TrueProofTheme.colors.offlineBadge else colors.primary,
                    )
                    BasicText(
                        status,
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
                tint = if (needsCalibration) TrueProofTheme.colors.needlePrimary else colors.onSecondaryContainer,
            )
        }
        FilledTonalIconButton(onClick = onSettings) { Icon(Icons.Rounded.Settings, "Settings") }
    }
}

@Composable
private fun DialHint(arrived: Boolean) {
    val scheme = MaterialTheme.colorScheme
    Text(
        if (arrived) "You're here · Cheers" else "Drag dial to turn",
        style = MaterialTheme.typography.labelMedium,
        color = if (arrived) scheme.onTertiaryContainer else scheme.onSurfaceVariant,
        modifier = Modifier.background(if (arrived) scheme.tertiaryContainer else scheme.surfaceContainer, CircleShape)
            .padding(horizontal = 14.dp, vertical = 6.dp),
    )
}

@Composable
private fun Readout(
    target: RankedPoi,
    unit: DistanceUnit,
    index: Int,
    count: Int,
    compact: Boolean,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
) {
    val distance = remember(target.distanceMeters, unit) { DistanceFormatter.format(target.distanceMeters, unit) }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        AnimatedContent(
            distance.compactText,
            transitionSpec = {
                (fadeIn(TrueProofMotion.ExpressiveEffects()) +
                    slideInVertically(TrueProofMotion.ExpressiveSpatial()) { it / 5 })
                    .togetherWith(fadeOut(TrueProofMotion.ExpressiveFastEffects()))
            },
            contentAlignment = Alignment.Center,
            label = "Distance",
        ) {
            val hero = MaterialTheme.typography.readoutHero
            Text(it, style = if (compact) hero else hero.copy(fontSize = 68.sp, lineHeight = 72.sp), maxLines = 1)
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "~${target.walkingMinutesEstimate} min walk",
                style = MaterialTheme.typography.readoutSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (count > 1) Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onPrevious) {
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Previous spot")
                }
                Text("#${index + 1} of $count", style = MaterialTheme.typography.readoutSmall)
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
                VenueAction("Directions") { onDirections(target.poi) }
                if (hasNext) VenueAction("Next spot", onNext)
                VenueAction("Share") { onShare(target.poi) }
            }
        }
    }
}

@Composable
private fun VenueAction(label: String, onClick: () -> Unit) {
    FilledTonalButton(onClick = onClick, contentPadding = PaddingValues(horizontal = 13.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun NoTarget(
    demo: Boolean,
    permission: Boolean,
    located: Boolean,
    loading: Boolean,
    openOnly: Boolean,
    onPermission: () -> Unit,
    onSettings: () -> Unit,
    onPacks: () -> Unit,
    onCategory: () -> Unit,
) {
    when {
        !demo && !permission -> {
            Text("Where should we start?", style = MaterialTheme.typography.titleLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
                VenueAction("Allow location", onPermission)
                VenueAction("Try demo mode", onSettings)
            }
        }
        demo && !located -> VenueAction("Pick a demo city", onSettings)
        !located -> Text("Waiting for your location. Check that location is on.")
        loading -> Text("Looking for spots nearby…")
        openOnly -> VenueAction("No open spots. Change filter", onCategory)
        else -> VenueAction("No spots nearby. Check offline packs", onPacks)
    }
}

@Composable
private fun Metrics(
    heading: Int?,
    bearing: Int?,
    aligned: Boolean,
    unit: DistanceUnit,
    haptics: Boolean,
    onToggle: () -> Unit,
) {
    val feedback = LocalHapticFeedback.current
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        TonalMetricCard("Heading", heading?.let { "$it°" } ?: "···", modifier = Modifier.weight(1f))
        TonalMetricCard("Bearing", bearing?.let { "$it°" } ?: "···", highlighted = aligned, modifier = Modifier.weight(1f))
        TonalMetricCard(
            "Unit", unit.shortLabel,
            onClick = {
                if (haptics) feedback.performHapticFeedback(HapticFeedbackType.SegmentTick)
                onToggle()
            },
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun CategoryButton(category: PoiCategory, onClick: () -> Unit) {
    ExpressivePillButton(
        onClick, Modifier.fillMaxWidth(), height = 62.dp,
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
    ) {
        Icon(category.visual.icon, null, Modifier.size(28.dp))
        Column {
            Text("CHANGE CATEGORY", style = MaterialTheme.typography.eyebrow)
            Text(category.displayName, style = MaterialTheme.typography.titleMedium)
        }
    }
}
