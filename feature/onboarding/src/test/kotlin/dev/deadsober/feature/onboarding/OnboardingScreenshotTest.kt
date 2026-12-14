package dev.deadsober.feature.onboarding

import android.graphics.Bitmap
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.deadsober.core.designsystem.components.RedactedRevealBar
import dev.deadsober.core.designsystem.theme.DeadSoberTheme
import dev.deadsober.core.model.OpeningStatus
import dev.deadsober.core.model.PoiCategory
import dev.deadsober.core.model.ThemeMode
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Renders every onboarding page in each fallback theme to PNGs under
 * `feature/onboarding/build/screenshots/`. Handy for eyeballing layout on a machine without an
 * emulator. Gradle excludes this class unless DEADSOBER_SCREENSHOTS is set, because the first run
 * downloads a Robolectric Android image:
 *
 * ```
 * DEADSOBER_SCREENSHOTS=1 ./gradlew :feature:onboarding:testDebugUnitTest --tests '*Screenshot*'
 * ```
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OnboardingScreenshotTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private data class Shot(val theme: ThemeMode, val page: Int, val state: OnboardingUiState, val name: String)

    private fun shots(): List<Shot> {
        val base = OnboardingUiState(availableDemoCities = PreviewCities)
        return listOf(ThemeMode.DARK, ThemeMode.LIGHT, ThemeMode.AMOLED).flatMap { theme ->
            (0 until OnboardingPage.Count).map { page ->
                Shot(theme, page, base, "${theme.name.lowercase()}_page$page")
            }
        } + Shot(ThemeMode.DARK, 3, base.copy(hasLocationPermission = true), "dark_page3_granted") +
            Shot(ThemeMode.DARK, 1, base.copy(selectedCategory = PoiCategory.BREWERY), "dark_page1_brewery") +
            Shot(ThemeMode.LIGHT, 3, base.copy(locationPermanentlyDenied = true), "light_page3_blocked") +
            Shot(ThemeMode.DARK, 3, OnboardingUiState(), "dark_page3_no_cities")
    }

    @Test
    @Config(sdk = [35], qualifiers = "w393dp-h852dp-xxhdpi")
    fun renderTallPhone() = render("tall")

    @Test
    @Config(sdk = [35], qualifiers = "w320dp-h568dp-xhdpi")
    fun renderSmallPhone() = render("small")

    /** 200% text on the narrowest supported phone: nothing should clip or run off screen. */
    @Test
    @Config(sdk = [35], qualifiers = "w320dp-h568dp-xhdpi")
    fun renderSmallPhoneLargeFont() {
        val base = OnboardingUiState(availableDemoCities = PreviewCities)
        val shots = (0 until OnboardingPage.Count).map { Shot(ThemeMode.DARK, it, base, "dark_page$it") } +
            Shot(ThemeMode.LIGHT, 3, base.copy(locationPermanentlyDenied = true), "light_page3_blocked")
        render("small_font200", fontScale = 2f, all = shots)
    }

    @Test
    @Config(sdk = [35], qualifiers = "w393dp-h852dp-xxhdpi")
    fun talkBackReadsEachIconLedControlOnce() {
        setPage(3)
        // The demo pill announces the city once and keeps its button role and click action.
        compose.onNodeWithContentDescription("Try demo in NYC East Village")
            .assertHasClickAction()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
        // TalkBack reads the merged tree, where the cleared label must not surface a second time.
        compose.onAllNodesWithText("Try demo").assertCountEquals(0)

        compose.runOnUiThread { pagerPage = 1 }
        compose.mainClock.advanceTimeBy(2_400)
        // "FT / MI" would be spelled out letter by letter, so the segment carries spoken names.
        compose.onNodeWithContentDescription("Feet and miles").assertIsSelected()
        compose.onNodeWithContentDescription("Meters and kilometers").assertIsNotSelected()
    }

    @Test
    @Config(sdk = [35], qualifiers = "w393dp-h852dp-xxhdpi")
    fun revealedOpenVenueShowsNoStatusBadge() {
        setPage(2)
        compose.onNodeWithContentDescription("Hidden venue. Tap to reveal.").performClick()
        compose.mainClock.advanceTimeBy(1_500)
        compose.onNode(hasText("Astor Wines & Spirits", substring = true)).assertExists()
        // Open is the assumed state, so the playground venue carries no badge at all.
        compose.onAllNodes(hasText("Open"), useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    @Config(sdk = [35], qualifiers = "w393dp-h852dp-xxhdpi")
    fun revealedClosedVenueReadsNameAndBadgeTogether() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            DeadSoberTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        RedactedRevealBar(
                            revealed = true,
                            revealedTitle = "Astor Wines & Spirits",
                            revealedSubtitle = "126 ft",
                            openingStatus = OpeningStatus.CLOSED,
                            onToggleReveal = {},
                        )
                        RedactedRevealBar(
                            revealed = true,
                            revealedTitle = "Sunny's Bar",
                            revealedSubtitle = "0.4 mi",
                            openingStatus = OpeningStatus.CLOSING_SOON,
                            onToggleReveal = {},
                        )
                        RedactedRevealBar(
                            revealed = true,
                            revealedTitle = "Bodega 24",
                            revealedSubtitle = "0.2 mi",
                            openingStatus = OpeningStatus.UNKNOWN,
                            onToggleReveal = {},
                        )
                    }
                }
            }
        }
        compose.mainClock.advanceTimeBy(1_500)
        // The badge exposes text, not a content description, so the merged card keeps the venue
        // name alongside it instead of the badge's description replacing everything.
        compose.onNode(hasText("Astor Wines & Spirits", substring = true) and hasText("Closed")).assertExists()
        compose.onNode(hasText("Sunny's Bar", substring = true) and hasText("Closing soon")).assertExists()
        compose.onAllNodes(hasText("Hours unknown"), useUnmergedTree = true).assertCountEquals(0)
        save("tall_dark_status_badges")
    }

    private var pagerPage by mutableStateOf(0)

    private fun setPage(initial: Int) {
        pagerPage = initial
        compose.mainClock.autoAdvance = false
        compose.setContent {
            key(pagerPage) {
                DeadSoberTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
                    OnboardingContent(
                        state = OnboardingUiState(availableDemoCities = PreviewCities),
                        pagerState = rememberPagerState(initialPage = pagerPage, pageCount = { OnboardingPage.Count }),
                        onSelectCategory = {},
                        onToggleMysteryMode = {},
                        onSelectDistanceUnit = {},
                        onRequestLocationPermission = {},
                        onSelectDemoCity = {},
                        onFinishWithLiveLocation = {},
                        onFinishWithDemoMode = {},
                    )
                }
            }
        }
        compose.mainClock.advanceTimeBy(1_000)
    }

    @Test
    @Config(sdk = [35], qualifiers = "w393dp-h852dp-xxhdpi")
    fun renderMysteryRevealed() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            DeadSoberTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
                OnboardingContent(
                    state = OnboardingUiState(availableDemoCities = PreviewCities),
                    pagerState = rememberPagerState(initialPage = 2, pageCount = { OnboardingPage.Count }),
                    onSelectCategory = {},
                    onToggleMysteryMode = {},
                    onSelectDistanceUnit = {},
                    onRequestLocationPermission = {},
                    onSelectDemoCity = {},
                    onFinishWithLiveLocation = {},
                    onFinishWithDemoMode = {},
                )
            }
        }
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithContentDescription("Hidden venue. Tap to reveal.").performClick()
        compose.mainClock.advanceTimeBy(1_500)
        save("tall_dark_page2_revealed")
    }

    private fun save(name: String) {
        val out = File(System.getProperty("user.dir"), "build/screenshots").apply { mkdirs() }
        lateinit var bitmap: Bitmap
        compose.runOnUiThread {
            val view = compose.activity.window.decorView
            bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
        }
        File(out, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun render(prefix: String, fontScale: Float = 1f, all: List<Shot> = shots()) {
        var current by mutableStateOf(all.first())
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val shot = current
            // Same pixel density, scaled text, like raising Font size in system settings.
            val density = Density(LocalDensity.current.density, fontScale)
            key(shot) {
                CompositionLocalProvider(LocalDensity provides density) {
                    DeadSoberTheme(themeMode = shot.theme, dynamicColor = false) {
                        OnboardingContent(
                            state = shot.state,
                            pagerState = rememberPagerState(initialPage = shot.page, pageCount = { OnboardingPage.Count }),
                            onSelectCategory = {},
                            onToggleMysteryMode = {},
                            onSelectDistanceUnit = {},
                            onRequestLocationPermission = {},
                            onSelectDemoCity = {},
                            onFinishWithLiveLocation = {},
                            onFinishWithDemoMode = {},
                        )
                    }
                }
            }
        }
        for (shot in all) {
            current = shot
            // A write from the test thread only reaches the composition once snapshot changes are
            // applied. With no animation on screen nothing else applies them, and the shot would
            // capture the previous page.
            Snapshot.sendApplyNotifications()
            compose.mainClock.advanceTimeBy(2_400)
            save("${prefix}_${shot.name}")
        }
    }
}
