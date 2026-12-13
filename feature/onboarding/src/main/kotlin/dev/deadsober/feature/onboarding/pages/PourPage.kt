package dev.deadsober.feature.onboarding.pages

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.deadsober.core.designsystem.components.visual
import dev.deadsober.core.designsystem.theme.LocalDeadSoberHaptics
import dev.deadsober.core.designsystem.theme.DeadSoberMotion
import dev.deadsober.core.designsystem.theme.DeadSoberPolygons
import dev.deadsober.core.designsystem.theme.addTo
import dev.deadsober.core.model.DistanceUnit
import dev.deadsober.core.model.PoiCategory
import dev.deadsober.feature.onboarding.OnboardingPageColumn
import dev.deadsober.feature.onboarding.parallax
import dev.deadsober.feature.onboarding.spokenLabel
import dev.deadsober.feature.onboarding.toggleLabel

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
        PageHeader(title = "Pick your pour.", pageOffset = pageOffset)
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
    val haptics = LocalDeadSoberHaptics.current
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(modifier.fillMaxWidth()) {
        // Two columns need about 230dp of width per unit of font scale. Below that (a 320dp phone
        // at 130% text, or most phones at 200%) names can't fit side by side, so stack them.
        val columns = if (maxWidth / fontScale >= 230.dp) 2 else 1
        val rows = remember(columns) { PoiCategory.entries.chunked(columns) }
        Column(
            modifier = Modifier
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
                            singleColumn = columns == 1,
                            modifier = Modifier.weight(1f),
                        )
                    }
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
    singleColumn: Boolean,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val visual = category.visual
    val effects = DeadSoberMotion.ExpressiveEffects<Color>()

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
        DeadSoberMotion.ExpressiveFastSpatial(),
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
        DeadSoberMotion.ExpressiveSpatial(),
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
        DeadSoberMotion.ExpressiveFastSpatial(),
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
                .padding(horizontal = 14.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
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
                                DeadSoberPolygons.CircleToCookie.addTo(path, morph, size)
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
                        enter = scaleIn(DeadSoberMotion.ExpressiveFastSpatial()) + fadeIn(DeadSoberMotion.ExpressiveFastEffects()),
                        exit = scaleOut(DeadSoberMotion.ExpressiveFastSpatial()) + fadeOut(DeadSoberMotion.ExpressiveFastEffects()),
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
            // Side by side, the name shrinks a step or two rather than wrap, so paired cards stay the
            // same height. Stacked (large text), it can take a second line instead.
            val nameStyle = MaterialTheme.typography.titleMedium
            BasicText(
                text = category.displayName,
                style = nameStyle,
                color = { content },
                maxLines = if (singleColumn) 2 else 1,
                overflow = TextOverflow.Ellipsis,
                autoSize = TextAutoSize.StepBased(
                    minFontSize = 12.sp,
                    maxFontSize = nameStyle.fontSize,
                    stepSize = 0.5.sp,
                ),
            )
        }
    }
}

@Composable
private fun UnitToggle(
    unit: DistanceUnit,
    onSelect: (DistanceUnit) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalDeadSoberHaptics.current
    val options = DistanceUnit.entries
    SingleChoiceSegmentedButtonRow(
        modifier
            .fillMaxWidth()
            .height(48.dp),
    ) {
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
                // "FT / MI" reads as letters to TalkBack, so it gets the spoken unit names instead.
                Text(
                    option.toggleLabel(),
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.clearAndSetSemantics { contentDescription = option.spokenLabel() },
                )
            }
        }
    }
}
