package dev.trueproof.core.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import dev.trueproof.core.designsystem.theme.CompassBadgeShape
import dev.trueproof.core.designsystem.theme.ScallopedCookieShape
import dev.trueproof.core.designsystem.theme.SoftCloverShape
import dev.trueproof.core.designsystem.theme.TrueProofTheme
import dev.trueproof.core.designsystem.theme.readoutHero
import dev.trueproof.core.model.OpeningStatus
import dev.trueproof.core.model.PoiCategory
import dev.trueproof.core.model.ThemeMode

@Composable
private fun ComponentSheet() {
    var revealed by remember { mutableStateOf(false) }
    Column(
        Modifier
            .background(MaterialTheme.colorScheme.background)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("126 ft", style = MaterialTheme.typography.readoutHero, color = MaterialTheme.colorScheme.onSurface)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TonalMetricCard(label = "Heading", value = "042°", modifier = Modifier.weight(1f))
            TonalMetricCard(label = "Bearing", value = "038°", highlighted = true, modifier = Modifier.weight(1f))
            TonalMetricCard(label = "Unit", value = "FT", onClick = {}, modifier = Modifier.weight(1f))
        }
        RedactedRevealBar(
            revealed = revealed,
            revealedTitle = "Astor Wines & Spirits",
            revealedSubtitle = "126 ft · 1 min walk",
            openingStatus = OpeningStatus.CLOSING_SOON,
            onToggleReveal = { revealed = !revealed },
        )
        RedactedRevealBar(
            revealed = true,
            revealedTitle = "Sunny's Bar",
            revealedSubtitle = "0.4 mi · 9 min walk",
            openingStatus = OpeningStatus.OPEN,
            onToggleReveal = {},
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OpeningStatus.entries.forEach { OpeningStatusPill(it) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            listOf(ScallopedCookieShape, SoftCloverShape, CompassBadgeShape).forEach { shape ->
                Box(
                    Modifier
                        .size(56.dp)
                        .background(MaterialTheme.colorScheme.primaryContainer, shape),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                PoiCategory.entries.take(4).forEach {
                    val visual = it.visual
                    Icon(visual.icon, contentDescription = null, tint = visual.tone.accent(MaterialTheme.colorScheme))
                }
            }
        }
        ExpressivePageIndicator(pageCount = 4, currentPage = 1, currentPageOffsetFraction = 0.3f)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ExpressivePillButton(text = "Launch demo", onClick = {}, emphasis = PillEmphasis.Tonal)
            ExpressivePillButton(onClick = {}) {
                Text("Next")
                Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null)
            }
        }
    }
}

@Preview(name = "Amber Proof Dark", widthDp = 400)
@Composable
private fun DarkComponentsPreview() = TrueProofTheme(ThemeMode.DARK, dynamicColor = false) { ComponentSheet() }

@Preview(name = "Amber Proof Light", widthDp = 400)
@Composable
private fun LightComponentsPreview() = TrueProofTheme(ThemeMode.LIGHT, dynamicColor = false) { ComponentSheet() }

@Preview(name = "AMOLED Night", widthDp = 400)
@Composable
private fun AmoledComponentsPreview() = TrueProofTheme(ThemeMode.AMOLED, dynamicColor = false) { ComponentSheet() }
