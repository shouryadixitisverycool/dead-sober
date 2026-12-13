package dev.trueproof.feature.onboarding.pages

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.LocationCity
import androidx.compose.material.icons.rounded.LocationOff
import androidx.compose.material.icons.rounded.NearMe
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.trueproof.core.designsystem.components.ExpressivePillButton
import dev.trueproof.core.designsystem.components.PillEmphasis
import dev.trueproof.core.designsystem.theme.CompassBadgeShape
import dev.trueproof.core.designsystem.theme.LocalTrueProofHaptics
import dev.trueproof.core.designsystem.theme.TrueProofMotion
import dev.trueproof.core.designsystem.theme.TrueProofTheme
import dev.trueproof.core.designsystem.theme.eyebrow
import dev.trueproof.core.model.DemoCity
import dev.trueproof.feature.onboarding.OnboardingPageColumn
import dev.trueproof.feature.onboarding.launchEyebrow
import dev.trueproof.feature.onboarding.parallax
import dev.trueproof.core.designsystem.theme.rememberLoopProgress

@Composable
internal fun LaunchPage(
    hasLocationPermission: Boolean,
    locationPermanentlyDenied: Boolean,
    availableDemoCities: List<DemoCity>,
    selectedDemoCity: DemoCity?,
    onSelectDemoCity: (String) -> Unit,
    onLaunchDemo: () -> Unit,
    active: Boolean,
    pageOffset: () -> Float,
    modifier: Modifier = Modifier,
) {
    OnboardingPageColumn(modifier, spacing = 20.dp) {
        PinBeacon(
            granted = hasLocationPermission,
            blocked = locationPermanentlyDenied && !hasLocationPermission,
            active = active,
            modifier = Modifier.parallax(pageOffset, depth = 0.5f),
        )
        PageHeader(
            eyebrow = launchEyebrow(hasLocationPermission, locationPermanentlyDenied),
            title = "Lock your bearing.",
            body = if (locationPermanentlyDenied && !hasLocationPermission) {
                "Location is blocked for TrueProof. Turn it on in Settings, or borrow a demo city below."
            } else {
                "GPS and compass readings never leave your phone. No Play Services, no tracking, no account."
            },
            pageOffset = pageOffset,
            centered = true,
        )
        // No cities means nothing to launch, so no card rather than an empty one.
        if (availableDemoCities.isNotEmpty() && selectedDemoCity != null) {
            DemoCard(
                cities = availableDemoCities,
                selected = selectedDemoCity,
                onSelect = onSelectDemoCity,
                onLaunch = onLaunchDemo,
                modifier = Modifier.parallax(pageOffset, depth = 0.62f),
            )
        }
    }
}

/**
 * Compass-rosette pin with tonal rings pulsing out of it. Turns green with a check once location
 * is allowed.
 */
@Composable
private fun PinBeacon(granted: Boolean, blocked: Boolean, active: Boolean, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val pulse = rememberLoopProgress(active, periodMillis = 2600)
    val spin = rememberLoopProgress(active, periodMillis = 30_000)
    val ringColor by animateColorAsState(
        if (granted) TrueProofTheme.colors.alignedGlow else scheme.primary,
        TrueProofMotion.ExpressiveEffects(),
        label = "ringColor",
    )
    val badge by animateColorAsState(
        if (granted) scheme.tertiaryContainer else scheme.primaryContainer,
        TrueProofMotion.ExpressiveEffects(),
        label = "badgeColor",
    )
    val onBadge by animateColorAsState(
        if (granted) scheme.onTertiaryContainer else scheme.onPrimaryContainer,
        TrueProofMotion.ExpressiveEffects(),
        label = "onBadge",
    )

    Box(
        modifier = modifier
            .size(176.dp)
            .semantics {
                contentDescription = when {
                    granted -> "Location allowed"
                    blocked -> "Location blocked in settings"
                    else -> "Location not allowed yet"
                }
            }
            .drawWithCache {
                val minR = 46.dp.toPx()
                val maxR = size.minDimension / 2f
                val stroke = Stroke(2.dp.toPx())
                onDrawBehind {
                    for (i in 0 until 3) {
                        val phase = (pulse.value + i / 3f) % 1f
                        val r = minR + (maxR - minR) * phase
                        val alpha = (1f - phase) * 0.55f
                        drawCircle(ringColor.copy(alpha = alpha * 0.35f), r)
                        drawCircle(ringColor.copy(alpha = alpha), r, style = stroke)
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(96.dp)
                .graphicsLayer { rotationZ = spin.value * 360f }
                .background(badge, CompassBadgeShape),
        )
        AnimatedContent(
            targetState = when {
                granted -> Icons.Rounded.Check
                blocked -> Icons.Rounded.LocationOff
                else -> Icons.Rounded.NearMe
            },
            transitionSpec = {
                (scaleIn(spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = 500f), initialScale = 0.4f) +
                    fadeIn(TrueProofMotion.ExpressiveFastEffects()))
                    .togetherWith(scaleOut(TrueProofMotion.ExpressiveFastSpatial(), targetScale = 0.6f) + fadeOut(TrueProofMotion.ExpressiveFastEffects()))
            },
            label = "pinIcon",
        ) { icon ->
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = onBadge,
                modifier = Modifier.size(40.dp),
            )
        }
    }
}

@Composable
private fun DemoCard(
    cities: List<DemoCity>,
    selected: DemoCity,
    onSelect: (String) -> Unit,
    onLaunch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalTrueProofHaptics.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(
            modifier = Modifier.padding(vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    "INDOORS OR JUST EXPLORING?",
                    style = MaterialTheme.typography.eyebrow,
                    color = MaterialTheme.colorScheme.secondary,
                )
                Text(
                    "Borrow a city. The compass works the same. We just fake the GPS.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(cities, key = { it.id }) { city ->
                    val isSelected = city.id == selected.id
                    FilterChip(
                        selected = isSelected,
                        onClick = {
                            haptics.onSoftTap()
                            onSelect(city.id)
                        },
                        label = { Text(city.name, maxLines = 1) },
                        leadingIcon = {
                            Icon(
                                if (isSelected) Icons.Rounded.Check else Icons.Rounded.LocationCity,
                                contentDescription = null,
                                modifier = Modifier.size(FilterChipDefaults.IconSize),
                            )
                        },
                        shape = CircleShape,
                    )
                }
            }
            if (selected.subtitle.isNotBlank()) {
                AnimatedContent(
                    targetState = selected.subtitle,
                    transitionSpec = {
                        fadeIn(TrueProofMotion.ExpressiveEffects()) togetherWith fadeOut(TrueProofMotion.ExpressiveFastEffects())
                    },
                    modifier = Modifier.padding(horizontal = 20.dp),
                    label = "citySubtitle",
                ) { subtitle ->
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Row(Modifier.padding(horizontal = 20.dp)) {
                ExpressivePillButton(
                    text = "Launch demo compass",
                    // Same latch as locking onto the hero dial's target, in place of the pill's soft tap.
                    onClick = {
                        haptics.onTargetAlignedLock()
                        onLaunch()
                    },
                    enableHaptics = false,
                    emphasis = PillEmphasis.Tonal,
                    leadingIcon = Icons.Rounded.RocketLaunch,
                    height = 48.dp,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}
