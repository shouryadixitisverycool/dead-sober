package dev.trueproof.feature.onboarding.pages

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.trueproof.core.designsystem.components.visual
import dev.trueproof.core.designsystem.theme.LocalTrueProofHaptics
import dev.trueproof.core.designsystem.theme.TrueProofMotion
import dev.trueproof.core.designsystem.theme.TrueProofPolygons
import dev.trueproof.core.designsystem.theme.addTo
import dev.trueproof.core.designsystem.theme.eyebrow
import dev.trueproof.core.designsystem.theme.tabular
import dev.trueproof.core.model.DistanceFormatter
import dev.trueproof.core.model.DistanceUnit
import dev.trueproof.core.model.PoiCategory
import dev.trueproof.feature.onboarding.OnboardingPageColumn
import dev.trueproof.feature.onboarding.SampleSpotMeters
import dev.trueproof.feature.onboarding.parallax
import dev.trueproof.feature.onboarding.toggleLabel

@Composable
internal fun PourPage(
    selectedCategory: PoiCategory,
    distanceUnit: DistanceUnit,
    onSelectCategory: (PoiCategory) -> Unit,
    onSelectDistanceUnit: (DistanceUnit) -> Unit,
    pageOffset: () -> Float,
    modifier: Modifier = Modifier,
) {
    OnboardingPageColumn(modifier, spacing = 20.dp) {
        PageHeader(
            eyebrow = "YOUR TARGET",
            title = "Pick your first pour.",
            body = "Liquor is the default. You can switch from the compass any time.",
            pageOffset = pageOffset,
        )
        CategoryGrid(
            selected = selectedCategory,
            onSelect = onSelectCategory,
            modifier = Modifier.parallax(pageOffset, depth = 0.45f),
        )
        UnitToggle(
            unit = distanceUnit,
            onSelect = onSelectDistanceUnit,
            modifier = Modifier.parallax(pageOffset, depth = 0.6f),
        )
    }
}

@Composable
private fun CategoryGrid(
    selected: PoiCategory,
    onSelect: (PoiCategory) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalTrueProofHaptics.current
    val rows = remember { PoiCategory.entries.chunked(2) }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { category ->
                    CategoryCard(
                        category = category,
                        selected = category == selected,
                        onClick = {
                            // Like the unit toggle, re-tapping the current pick stays silent.
                            if (category != selected) haptics.onCategorySelect()
                            onSelect(category)
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

/**
 * One selectable category. On selection the container takes the category's tonal color, the
 * border thickens, the icon badge morphs from a circle into a scalloped cookie and turns a little,
 * and the card springs up a touch.
 */
@Composable
private fun CategoryCard(
    category: PoiCategory,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val visual = category.visual
    val effects = TrueProofMotion.ExpressiveEffects<Color>()

    val container by animateColorAsState(
        if (selected) visual.tone.container(scheme) else scheme.surfaceContainerLow,
        effects,
        label = "cardContainer",
    )
    val content by animateColorAsState(
        if (selected) visual.tone.onContainer(scheme) else scheme.onSurface,
        effects,
        label = "cardContent",
    )
    val borderColor by animateColorAsState(
        if (selected) visual.tone.accent(scheme) else scheme.outlineVariant.copy(alpha = 0.6f),
        effects,
        label = "cardBorder",
    )
    val borderWidth by animateDpAsState(
        if (selected) 2.dp else 1.dp,
        TrueProofMotion.ExpressiveFastSpatial(),
        label = "cardBorderWidth",
    )
    val badgeColor by animateColorAsState(
        if (selected) visual.tone.accent(scheme) else scheme.surfaceContainerHighest,
        effects,
        label = "badgeColor",
    )
    val iconColor by animateColorAsState(
        if (selected) visual.tone.container(scheme) else scheme.onSurfaceVariant,
        effects,
        label = "iconColor",
    )
    val morph by animateFloatAsState(
        if (selected) 1f else 0f,
        TrueProofMotion.ExpressiveSpatial(),
        label = "badgeMorph",
    )
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        when {
            pressed -> 0.95f
            selected -> 1.02f
            else -> 1f
        },
        TrueProofMotion.ExpressiveFastSpatial(),
        label = "cardScale",
    )

    Surface(
        selected = selected,
        onClick = onClick,
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .semantics { role = Role.RadioButton; this.selected = selected },
        shape = MaterialTheme.shapes.large,
        color = container,
        contentColor = content,
        border = BorderStroke(borderWidth, borderColor),
        interactionSource = interaction,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.Top) {
                Box(
                    Modifier
                        .size(44.dp)
                        .graphicsLayer { rotationZ = morph * 30f }
                        .drawWithCache {
                            val path = Path()
                            onDrawBehind {
                                path.rewind()
                                TrueProofPolygons.CircleToCookie.addTo(path, morph, size)
                                drawPath(path, badgeColor)
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = visual.icon,
                        contentDescription = null,
                        tint = iconColor,
                        modifier = Modifier
                            .size(22.dp)
                            .graphicsLayer { rotationZ = -morph * 30f },
                    )
                }
                Box(Modifier.weight(1f), contentAlignment = Alignment.TopEnd) {
                    androidx.compose.animation.AnimatedVisibility(
                        visible = selected,
                        enter = scaleIn(TrueProofMotion.ExpressiveFastSpatial()) + fadeIn(TrueProofMotion.ExpressiveFastEffects()),
                        exit = scaleOut(TrueProofMotion.ExpressiveFastSpatial()) + fadeOut(TrueProofMotion.ExpressiveFastEffects()),
                    ) {
                        Box(
                            Modifier
                                .size(22.dp)
                                .background(borderColor, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Rounded.Check,
                                contentDescription = null,
                                tint = visual.tone.container(scheme),
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = category.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = visual.vibe,
                    style = MaterialTheme.typography.bodySmall,
                    color = content.copy(alpha = 0.72f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun UnitToggle(
    unit: DistanceUnit,
    onSelect: (DistanceUnit) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalTrueProofHaptics.current
    val example = DistanceFormatter.format(SampleSpotMeters, unit)
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "DISTANCES IN",
                style = MaterialTheme.typography.eyebrow,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Text(
                "Nearest pour: ${example.valueText} ${example.unitLabel}",
                style = MaterialTheme.typography.labelLarge.tabular(),
                color = MaterialTheme.colorScheme.primary,
            )
        }
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().height(48.dp)) {
            val options = DistanceUnit.entries
            options.forEachIndexed { index, option ->
                SegmentedButton(
                    selected = option == unit,
                    onClick = {
                        // Tapping the segment that's already on changes nothing, so it stays silent.
                        if (option != unit) haptics.onUnitToggle()
                        onSelect(option)
                    },
                    shape = SegmentedButtonDefaults.itemShape(index, options.size),
                ) {
                    Text(option.toggleLabel(), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}
