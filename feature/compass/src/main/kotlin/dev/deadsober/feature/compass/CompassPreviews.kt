package dev.deadsober.feature.compass

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import dev.deadsober.core.designsystem.theme.DeadSoberTheme
import dev.deadsober.core.model.CompassReading
import dev.deadsober.core.model.DataFreshness
import dev.deadsober.core.model.GeoPoint
import dev.deadsober.core.model.OfflineStorageStats
import dev.deadsober.core.model.OpeningStatus
import dev.deadsober.core.model.Poi
import dev.deadsober.core.model.PoiCategory
import dev.deadsober.core.model.PoiQueryResult
import dev.deadsober.core.model.RankedPoi
import dev.deadsober.core.model.SensorAccuracy
import dev.deadsober.core.model.ThemeMode

@Composable
internal fun CompassPreview(theme: ThemeMode, revealed: Boolean = false, arrived: Boolean = false) {
    val venue = Poi(1, "Astor Wines & Spirits", PoiCategory.LIQUOR_STORE, GeoPoint(40.73, -73.99), "399 Lafayette St")
    val spots = List(8) {
        RankedPoi(venue.copy(id = it.toLong()), (if (arrived) 18.0 else 38.4) + 25 * it, 109f, OpeningStatus.OPEN, 1)
    }
    val heading = if (arrived) 109f else 123f
    val state = CompassUiState(
        compassReading = CompassReading(heading, heading, 0f, true, 0f, 0f, SensorAccuracy.HIGH),
        hasLocationPermission = true,
        queryResult = PoiQueryResult(spots, DataFreshness.CACHED_FRESH, false, null),
        storageStats = OfflineStorageStats(1246, 32, 512000, 15000000, emptyList()),
        isTargetRevealed = revealed,
        isAligned = arrived,
        hasArrived = arrived,
    )
    DeadSoberTheme(theme) {
        CompassScreen(
            state, onOpenPacks = {}, onCalibrate = {}, onSettings = {}, onChangeCategory = {}, onShowAll = {},
            onRequestLocationPermission = {}, onSimulateHeadingDrag = {}, onNextTarget = {},
            onPreviousTarget = {}, onToggleReveal = {}, onToggleUnit = {}, onDirections = {}, onShare = {},
        )
    }
}

@Preview(name = "Dark", widthDp = 390, heightDp = 844)
@Composable
private fun DarkPreview() = CompassPreview(ThemeMode.DARK)

@Preview(name = "Light", widthDp = 360, heightDp = 800)
@Composable
private fun LightPreview() = CompassPreview(ThemeMode.LIGHT)

@Preview(name = "AMOLED", widthDp = 412, heightDp = 915)
@Composable
private fun AmoledPreview() = CompassPreview(ThemeMode.AMOLED)

@Preview(name = "Mystery hidden", widthDp = 320, heightDp = 640)
@Composable
private fun HiddenPreview() = CompassPreview(ThemeMode.DARK)

@Preview(name = "Revealed", widthDp = 390, heightDp = 844)
@Composable
private fun RevealedPreview() = CompassPreview(ThemeMode.DARK, revealed = true)

@Preview(name = "Arrived", widthDp = 412, heightDp = 915)
@Composable
private fun ArrivedPreview() = CompassPreview(ThemeMode.AMOLED, revealed = true, arrived = true)
