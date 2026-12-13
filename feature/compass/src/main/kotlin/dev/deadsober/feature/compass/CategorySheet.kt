package dev.deadsober.feature.compass

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.deadsober.core.designsystem.components.visual
import dev.deadsober.core.designsystem.theme.ScallopedCookieShape
import dev.deadsober.core.designsystem.theme.DeadSoberMotion
import dev.deadsober.core.designsystem.theme.DeadSoberTheme
import dev.deadsober.core.designsystem.theme.readoutMedium
import dev.deadsober.core.model.DistanceFormatter
import dev.deadsober.core.model.OpeningStatus
import dev.deadsober.core.model.PoiCategory
import dev.deadsober.core.model.RankedPoi
import dev.deadsober.core.model.UserPreferences

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CategorySheet(
    preferences: UserPreferences,
    spots: List<RankedPoi>,
    targetId: Long?,
    isTargetRevealed: Boolean,
    onSelectCategory: (PoiCategory) -> Unit,
    onToggleOpen: () -> Unit,
    onSelectSpot: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    ModalBottomSheet(onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(78.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Category", Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium)
                    FilterChip(
                        selected = preferences.openNowOnly,
                        onClick = onToggleOpen,
                        label = { Text("Open now") },
                        leadingIcon = if (preferences.openNowOnly) {
                            { Icon(Icons.Rounded.Check, null, Modifier.size(18.dp)) }
                        } else null,
                        modifier = Modifier.semantics { contentDescription = "Open now only" },
                    )
                }
            }
            items(PoiCategory.entries, key = { it.id }) { category ->
                val selected = preferences.selectedCategory == category
                val visual = category.visual
                val background by animateColorAsState(
                    if (selected) visual.tone.container(scheme) else scheme.surfaceContainerHigh,
                    DeadSoberMotion.ExpressiveEffects(), label = "Category",
                )
                Surface(
                    selected = selected,
                    onClick = { onSelectCategory(category) },
                    modifier = Modifier.semantics { contentDescription = category.displayName },
                    color = background,
                    shape = MaterialTheme.shapes.large,
                ) {
                    Column(
                        Modifier.padding(vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Box(
                            Modifier.size(46.dp).background(
                                if (selected) visual.tone.onContainer(scheme) else scheme.surfaceContainer,
                                if (selected) ScallopedCookieShape else CircleShape,
                            ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                visual.icon, null,
                                tint = if (selected) visual.tone.container(scheme) else visual.tone.accent(scheme),
                            )
                        }
                        Text(category.shortLabel, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
                    }
                }
            }
            if (spots.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    if (preferences.openNowOnly) "No open spots" else "No spots nearby",
                    Modifier.padding(vertical = 16.dp), textAlign = TextAlign.Center, color = scheme.onSurfaceVariant,
                )
            }
            items(spots, key = { it.poi.id }, span = { GridItemSpan(maxLineSpan) }) { spot ->
                val selected = spot.poi.id == targetId
                val locked = selected && !isTargetRevealed
                val colors = DeadSoberTheme.colors
                val (status, tint) = when (spot.openingStatus) {
                    OpeningStatus.OPEN -> "Open" to colors.openBadge
                    OpeningStatus.CLOSING_SOON -> "Closing soon" to colors.closingSoonBadge
                    OpeningStatus.CLOSED -> "Closed" to colors.closedBadge
                    OpeningStatus.UNKNOWN -> "Hours unknown" to colors.offlineBadge
                }
                Surface(
                    selected = selected,
                    onClick = { onSelectSpot(spot.poi.id) },
                    modifier = Modifier.semantics {
                        stateDescription = if (locked) "Reveal on the compass" else status
                    },
                    shape = MaterialTheme.shapes.medium,
                    color = if (selected) scheme.primaryContainer else scheme.surfaceContainerHigh,
                ) {
                    Row(
                        Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (!locked) OpeningMark(spot.openingStatus, tint)
                        Text(
                            if (locked) "Hidden" else spot.poi.name,
                            Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            DistanceFormatter.format(spot.distanceMeters, preferences.distanceUnit).compactText,
                            style = MaterialTheme.typography.readoutMedium,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OpeningMark(status: OpeningStatus, tint: Color) {
    Canvas(Modifier.size(12.dp)) {
        when (status) {
            OpeningStatus.OPEN -> drawCircle(tint, 5.dp.toPx())
            OpeningStatus.CLOSING_SOON -> drawCircle(tint, 4.dp.toPx(), style = Stroke(2.dp.toPx()))
            OpeningStatus.CLOSED -> drawLine(
                tint, Offset(2.dp.toPx(), center.y), Offset(size.width - 2.dp.toPx(), center.y),
                strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round,
            )
            OpeningStatus.UNKNOWN -> repeat(3) { index ->
                drawCircle(tint, 1.25.dp.toPx(), Offset((2 + index * 4).dp.toPx(), center.y))
            }
        }
    }
}
