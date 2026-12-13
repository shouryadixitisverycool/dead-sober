package dev.trueproof.feature.compass

import androidx.compose.animation.animateColorAsState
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.trueproof.core.designsystem.components.OpeningStatusPill
import dev.trueproof.core.designsystem.components.visual
import dev.trueproof.core.designsystem.theme.ScallopedCookieShape
import dev.trueproof.core.designsystem.theme.TrueProofMotion
import dev.trueproof.core.designsystem.theme.eyebrow
import dev.trueproof.core.designsystem.theme.readoutMedium
import dev.trueproof.core.model.DistanceFormatter
import dev.trueproof.core.model.PoiCategory
import dev.trueproof.core.model.RankedPoi
import dev.trueproof.core.model.UserPreferences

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
                Text("What's the plan?", Modifier.padding(bottom = 10.dp), style = MaterialTheme.typography.headlineMedium)
            }
            items(PoiCategory.entries, key = { it.id }) { category ->
                val selected = preferences.selectedCategory == category
                val visual = category.visual
                val background by animateColorAsState(
                    if (selected) visual.tone.container(scheme) else scheme.surfaceContainerHigh,
                    TrueProofMotion.ExpressiveEffects(), label = "Category",
                )
                Surface(
                    selected = selected,
                    onClick = { onSelectCategory(category) },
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
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(
                    Modifier.fillMaxWidth().padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("NEARBY", Modifier.weight(1f), style = MaterialTheme.typography.eyebrow)
                    FilterChip(
                        selected = preferences.openNowOnly,
                        onClick = onToggleOpen,
                        label = { Text("Open now only") },
                        leadingIcon = if (preferences.openNowOnly) {
                            { Icon(Icons.Rounded.Check, null, Modifier.size(18.dp)) }
                        } else null,
                    )
                }
            }
            if (spots.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                Text(if (preferences.openNowOnly) "Nothing open nearby. Try turning off the filter." else "No spots nearby yet.")
            }
            items(spots, key = { it.poi.id }, span = { GridItemSpan(maxLineSpan) }) { spot ->
                val selected = spot.poi.id == targetId
                Surface(
                    selected = selected,
                    onClick = { onSelectSpot(spot.poi.id) },
                    shape = MaterialTheme.shapes.medium,
                    color = if (selected) scheme.primaryContainer else scheme.surfaceContainerHigh,
                ) {
                    Row(
                        Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (selected && !isTargetRevealed) {
                                Text("Hidden target", style = MaterialTheme.typography.titleMedium)
                                Text("Reveal on the compass", style = MaterialTheme.typography.bodySmall)
                            } else {
                                Text(spot.poi.name, style = MaterialTheme.typography.titleMedium)
                                OpeningStatusPill(spot.openingStatus)
                            }
                        }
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
