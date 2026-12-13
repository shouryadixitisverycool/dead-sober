package dev.deadsober.feature.onboarding

import android.graphics.Bitmap
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import dev.deadsober.core.designsystem.theme.DeadSoberTheme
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
                    onTogglePreCache = {},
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

    private fun render(prefix: String) {
        val all = shots()
        var current by mutableStateOf(all.first())
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val shot = current
            key(shot) {
                DeadSoberTheme(themeMode = shot.theme, dynamicColor = false) {
                    OnboardingContent(
                        state = shot.state,
                        pagerState = rememberPagerState(initialPage = shot.page, pageCount = { OnboardingPage.Count }),
                        onSelectCategory = {},
                        onToggleMysteryMode = {},
                        onSelectDistanceUnit = {},
                        onTogglePreCache = {},
                        onRequestLocationPermission = {},
                        onSelectDemoCity = {},
                        onFinishWithLiveLocation = {},
                        onFinishWithDemoMode = {},
                    )
                }
            }
        }
        for (shot in all) {
            current = shot
            compose.mainClock.advanceTimeBy(2_400)
            save("${prefix}_${shot.name}")
        }
    }
}
