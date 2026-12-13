package dev.deadsober.feature.compass

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import dev.deadsober.core.designsystem.theme.DeadSoberTheme
import dev.deadsober.core.model.DataFreshness
import dev.deadsober.core.model.GeoPoint
import dev.deadsober.core.model.HapticIntensity
import dev.deadsober.core.model.LocationReading
import dev.deadsober.core.model.OfflineRegionPack
import dev.deadsober.core.model.OfflineStorageStats
import dev.deadsober.core.model.OpeningStatus
import dev.deadsober.core.model.Poi
import dev.deadsober.core.model.PoiCategory
import dev.deadsober.core.model.PoiQueryResult
import dev.deadsober.core.model.RankedPoi
import dev.deadsober.core.model.SensorAccuracy
import dev.deadsober.core.model.SyncProgress
import dev.deadsober.core.model.ThemeMode
import dev.deadsober.core.model.UserPreferences
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** DEADSOBER_SCREENSHOTS=1 ./gradlew :feature:compass:testDebugUnitTest --tests '*Screenshot*' */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CompassScreenshotTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    @Config(sdk = [35], qualifiers = "w320dp-h568dp-xhdpi")
    fun compact() = render("compact", ThemeMode.LIGHT)

    @Test
    @Config(sdk = [35], qualifiers = "w393dp-h852dp-xxhdpi")
    fun tall() = render("tall", ThemeMode.DARK)

    @Test
    @Config(sdk = [35], qualifiers = "w320dp-h568dp-xhdpi")
    fun arrivalReplacesWalkTime() {
        compose.mainClock.autoAdvance = false
        compose.setContent { CompassPreview(ThemeMode.DARK, revealed = true, arrived = true) }
        compose.mainClock.advanceTimeBy(800)
        compose.onNodeWithText("Arrived").assertIsDisplayed()
        compose.onNodeWithText("1 min").assertDoesNotExist()
        save("compact_arrived")
        compose.onNodeWithText("Liquor Store").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [35])
    fun geoUriEscapesParenthesesInsideLabelOnly() {
        assertEquals(
            "geo:40.73,-73.99?q=40.73,-73.99(Bar%20%26%20Grill%20%28SoHo%29)",
            directionsUri("40.73,-73.99", "Bar & Grill (SoHo)").toString(),
        )
    }

    @Test
    @Config(sdk = [35], qualifiers = "w320dp-h568dp-xhdpi")
    fun compactSettingsLetsYouSampleEachHapticLevelIncludingTheCurrentOne() {
        var preferences by mutableStateOf(UserPreferences())
        val selections = mutableListOf<HapticIntensity>()
        compose.setContent {
            DeadSoberTheme {
                SettingsSheet(
                    preferences, emptyList(), null,
                    onTheme = {}, onDynamic = {}, onMystery = {}, onTrueNorth = {},
                    onHaptics = {
                        selections += it
                        preferences = preferences.copy(hapticIntensity = it, hapticGuidanceEnabled = it != HapticIntensity.OFF)
                    },
                    onDemo = {}, onCity = {}, onReplay = {}, onDismiss = {},
                )
            }
        }
        compose.onNodeWithText("Balanced").performScrollTo().assertIsSelected().performClick()
        HapticIntensity.entries.forEach { intensity ->
            compose.onNodeWithText(intensity.label).assertIsDisplayed().performClick().assertIsSelected()
        }
        assertEquals(listOf(HapticIntensity.BALANCED) + HapticIntensity.entries, selections)
        save("compact_settings", "Settings")
    }

    @Test
    @Config(sdk = [35], qualifiers = "w393dp-h852dp-xxhdpi")
    fun categorySheetHidesLockedNameAndHoursUntilRevealed() {
        val venue = Poi(1, "Secret spot", PoiCategory.LIQUOR_STORE, GeoPoint(40.73, -73.99))
        val spots = listOf(RankedPoi(venue, 38.4, 109f, OpeningStatus.OPEN, 1))
        var revealed by mutableStateOf(false)
        compose.setContent {
            DeadSoberTheme {
                CategorySheet(UserPreferences(), spots, venue.id, revealed, {}, {}, {}, {})
            }
        }
        compose.onNodeWithText("Hidden").assertIsDisplayed()
        compose.onNodeWithText(venue.name).assertDoesNotExist()
        val open = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Open")
        compose.onNode(open).assertDoesNotExist()
        revealed = true
        compose.onNodeWithText(venue.name).assertIsDisplayed().assert(open)
        save("categories", "Category")
    }

    @Test
    @Config(sdk = [35], qualifiers = "w320dp-h568dp-xhdpi")
    fun offlinePacksKeepRadiusAndClearActionsDistinct() {
        val pack = OfflineRegionPack("nyc", "NYC East Village", GeoPoint(40.73, -73.99), 15, 144, 2400000, 0, 0)
        var radius = 0
        var cleared = false
        compose.setContent {
            DeadSoberTheme {
                OfflinePacksSheet(
                    OfflineStorageStats(144, 8, 2400000, 15000000, listOf(pack)), SyncProgress.Idle,
                    located = true, refreshing = false, downloading = false, autoPrefetch = true,
                    onPrefetch = {}, onDownload = { radius = it }, onDelete = {}, onClear = { cleared = true },
                    onRefresh = {}, onSoftTap = {}, onDismiss = {},
                )
            }
        }
        compose.onNodeWithText("2.4 / 15 MB").assertIsDisplayed()
        save("compact_offline", "Offline")
        compose.onNodeWithContentDescription("Download 15 km around you").performClick()
        assertEquals(15, radius)
        compose.onNodeWithContentDescription("Clear offline data").performClick()
        compose.onNodeWithText("Clear cache and packs?").assertIsDisplayed()
        assertEquals(false, cleared)
    }

    @Test
    @Config(sdk = [35], qualifiers = "w393dp-h852dp-xxhdpi")
    fun calibrationAnnouncesLiveAccuracy() {
        var accuracy by mutableStateOf(SensorAccuracy.LOW)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            DeadSoberTheme { CalibrationDialog(accuracy, simulated = false, onDismiss = {}) }
        }
        compose.mainClock.advanceTimeBy(500)
        val meter = compose.onNodeWithContentDescription("Compass accuracy")
        meter.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Low"))
        accuracy = SensorAccuracy.HIGH
        compose.mainClock.advanceTimeBy(700)
        meter.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "High"))
        save("calibration", "Figure 8")
    }

    @Test
    @Config(sdk = [35], qualifiers = "w393dp-h852dp-xxhdpi")
    fun noOpenSpotsCanClearFilterDirectly() {
        var showAll = false
        val state = CompassUiState(
            preferences = UserPreferences(openNowOnly = true),
            hasLocationPermission = true,
            location = LocationReading(GeoPoint(40.73, -73.99), 0f, provider = "gps", timestampEpochMs = 0L),
            queryResult = PoiQueryResult(emptyList(), DataFreshness.LIVE, false, null),
            storageStats = OfflineStorageStats(48, 2, 12000, 15000000, emptyList()),
        )
        compose.mainClock.autoAdvance = false
        compose.setContent {
            DeadSoberTheme {
                CompassScreen(
                    state, onOpenPacks = {}, onCalibrate = {}, onSettings = {}, onChangeCategory = {},
                    onShowAll = { showAll = true }, onRequestLocationPermission = {}, onSimulateHeadingDrag = {},
                    onNextTarget = {}, onPreviousTarget = {}, onToggleReveal = {}, onToggleUnit = {},
                    onDirections = {}, onShare = {},
                )
            }
        }
        compose.mainClock.advanceTimeBy(800)
        compose.onNodeWithContentDescription("Live · 48 spots. Offline packs").assertIsDisplayed()
        compose.onNodeWithText("No open spots").assertIsDisplayed()
        save("no_open_spots")
        compose.onNodeWithText("Show all").performClick()
        assertEquals(true, showAll)
    }

    private fun render(name: String, theme: ThemeMode) {
        var revealed by mutableStateOf(false)
        compose.mainClock.autoAdvance = false
        compose.setContent { CompassPreview(theme, revealed) }
        compose.mainClock.advanceTimeBy(800)
        compose.onNodeWithText("126ft").assertIsDisplayed()
        compose.onNodeWithText("1,246").assertIsDisplayed()
        compose.onNodeWithContentDescription("Cached · 1,246 spots. Offline packs").assertIsDisplayed()
        compose.onNodeWithText("1 min").assertIsDisplayed()
        compose.onNodeWithText("1/8").assertIsDisplayed()
        compose.onNodeWithText("Liquor Store").assertIsDisplayed()
        compose.onNodeWithText("Astor Wines & Spirits").assertDoesNotExist()
        save("${name}_hidden")
        revealed = true
        compose.mainClock.advanceTimeBy(1200)
        compose.onNodeWithText("Astor Wines & Spirits").assertIsDisplayed()
        save("${name}_revealed")
        compose.onNodeWithText("Liquor Store").assertIsDisplayed()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Liquor Store"))
        compose.onNodeWithContentDescription("Get directions").assertIsDisplayed()
    }

    private fun save(name: String, dialogText: String? = null) {
        // Sheets and dialogs have their own window, outside the activity's decor view.
        val dialog = dialogText?.let { compose.onNodeWithText(it).fetchSemanticsNode().root as View }
        compose.runOnUiThread {
            val view = dialog?.rootView ?: compose.activity.window.decorView
            val image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(image))
            val folder = File("build/screenshots").apply { mkdirs() }
            File(folder, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }
}
