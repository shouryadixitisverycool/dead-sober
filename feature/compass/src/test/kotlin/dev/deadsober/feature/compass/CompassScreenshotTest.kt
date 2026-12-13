package dev.deadsober.feature.compass

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.text.TextLayoutResult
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
import org.junit.Assert.assertTrue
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
    @Config(sdk = [35], qualifiers = "w320dp-h568dp-xhdpi", fontScale = 2f)
    fun largeTextSettingsUseTwoRowsPerPicker() {
        compose.setContent {
            DeadSoberTheme {
                SettingsSheet(
                    UserPreferences(), emptyList(), null,
                    onTheme = {}, onDynamic = {}, onMystery = {}, onTrueNorth = {},
                    onHaptics = {}, onDemo = {}, onCity = {}, onReplay = {}, onDismiss = {},
                )
            }
        }
        for (labels in listOf(listOf("System", "Light", "Dark", "AMOLED"), HapticIntensity.entries.map { it.label })) {
            val positions = labels.map { label ->
                assertTextFits(label)
                compose.onNodeWithText(label).fetchSemanticsNode().positionInRoot.y
            }
            assertEquals(positions[0], positions[1])
            assertEquals(positions[2], positions[3])
            assertTrue(positions[2] > positions[0])
        }
        compose.onNodeWithText("Crisp").performScrollTo().assertIsDisplayed()
        save("large_settings", "THEME")
    }

    @Test
    @Config(sdk = [35], qualifiers = "w393dp-h852dp-xxhdpi")
    fun categorySheetHidesLockedNameAndHoursUntilRevealed() {
        val venue = Poi(1, "Secret spot", PoiCategory.LIQUOR_STORE, GeoPoint(40.73, -73.99))
        val spots = OpeningStatus.entries.mapIndexed { index, status ->
            val spot = if (index == 0) venue else venue.copy(id = 1L + index, name = "Spot ${index + 1}")
            RankedPoi(spot, 38.4 + index * 20, 109f, status, 1)
        }
        var revealed by mutableStateOf(false)
        compose.setContent {
            DeadSoberTheme {
                CategorySheet(UserPreferences(), spots, venue.id, revealed, {}, {}, {}, {})
            }
        }
        compose.onNodeWithText("Hidden").assertIsDisplayed()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Reveal on the compass"))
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
        compose.onNodeWithText("Re-downloading needs a connection.").assertIsDisplayed()
        assertEquals(false, cleared)
    }

    @Test
    @Config(sdk = [35], qualifiers = "w320dp-h568dp-xhdpi", fontScale = 2f)
    fun largeTextOfflineShowsFailureAndFullPackName() {
        val pack = OfflineRegionPack("nyc", "NYC East Village South", GeoPoint(40.73, -73.99), 15, 144, 2400000, 0, 0)
        compose.setContent {
            DeadSoberTheme {
                OfflinePacksSheet(
                    OfflineStorageStats(1246, 8, 2400000, 15000000, listOf(pack)),
                    SyncProgress.Failed("Network unavailable", hasCachedFallback = true),
                    located = true, refreshing = false, downloading = false, autoPrefetch = true,
                    onPrefetch = {}, onDownload = {}, onDelete = {}, onClear = {},
                    onRefresh = {}, onSoftTap = {}, onDismiss = {},
                )
            }
        }
        compose.onNodeWithText("Network unavailable", substring = true)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
        save("large_offline", "Offline")
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(3)
        save("large_pack", pack.name)
        assertTextFits(pack.name)
        assertTextFits("15 km · 144")
        compose.onNodeWithContentDescription("Delete ${pack.name}, 15 km").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [35], qualifiers = "w393dp-h852dp-xxhdpi")
    fun calibrationAnnouncesLiveAccuracy() {
        var accuracy by mutableStateOf(SensorAccuracy.UNRELIABLE)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            DeadSoberTheme { CalibrationDialog(accuracy, simulated = false, onDismiss = {}) }
        }
        val meter = compose.onNodeWithContentDescription("Compass accuracy")
        for (level in SensorAccuracy.entries) {
            accuracy = level
            compose.mainClock.advanceTimeBy(700)
            val label = level.name.lowercase().replaceFirstChar { it.uppercase() }
            meter.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, label))
            meter.assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Text))
            save("calibration_${level.name.lowercase()}", "Calibrate")
        }
        compose.onNodeWithContentDescription("You're all set").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [35], qualifiers = "w320dp-h568dp-xhdpi", fontScale = 2f)
    fun largeTextCalibrationFitsLongestLabel() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            DeadSoberTheme { CalibrationDialog(SensorAccuracy.UNRELIABLE, simulated = false, onDismiss = {}) }
        }
        compose.mainClock.advanceTimeBy(700)
        save("large_calibration", "Calibrate")
        assertTextFits("Calibrate")
        assertTextFits("Unreliable")
        assertTextFits("Done")
        compose.onNodeWithText("Done").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [35], qualifiers = "w320dp-h568dp-xhdpi")
    fun manualDialRespondsToDragWithoutVisibleInstructions() {
        var turns = 0
        compose.setContent {
            DeadSoberTheme {
                CompassScreen(
                    CompassUiState(preferences = UserPreferences(demoModeEnabled = true)),
                    onOpenPacks = {}, onCalibrate = {}, onSettings = {}, onChangeCategory = {},
                    onShowAll = {}, onRequestLocationPermission = {}, onSimulateHeadingDrag = { turns++ },
                    onNextTarget = {}, onPreviousTarget = {}, onToggleReveal = {}, onToggleUnit = {},
                    onDirections = {}, onShare = {},
                )
            }
        }
        compose.onNodeWithContentDescription("Settings. Choose a demo city").assertIsDisplayed()
        compose.onNodeWithText("Drag dial to turn").assertDoesNotExist()
        compose.onNodeWithTag("dialDragCue").assertIsDisplayed()
        save("manual_dial")
        compose.onNodeWithContentDescription("Simulated compass. Drag dial to turn.")
            .performTouchInput { swipe(center * 0.5f, Offset(centerX * 1.5f, centerY * 0.5f)) }
        compose.onNodeWithTag("dialDragCue").assertDoesNotExist()
        assertTrue(turns > 0)
        save("manual_dragged")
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
        compose.onNodeWithContentDescription("Liquor Store. Change category").assertIsDisplayed()
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.StateDescription))
        compose.onNodeWithContentDescription("Directions in Maps").assertIsDisplayed()
    }

    private fun assertTextFits(label: String) {
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(label, useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val layout = layouts.single()
        assertEquals(label.length, layout.getLineEnd(layout.lineCount - 1))
        for (line in 0 until layout.lineCount) {
            val right = layout.getLineRight(line)
            val bottom = layout.getLineBottom(line)
            assertTrue(
                "$label line $line ends at $right, $bottom in ${layout.size}",
                !layout.isLineEllipsized(line) && right <= layout.size.width + 1 && bottom <= layout.size.height + 1,
            )
        }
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
