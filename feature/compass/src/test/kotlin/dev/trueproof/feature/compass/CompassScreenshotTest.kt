package dev.trueproof.feature.compass

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import dev.trueproof.core.model.ThemeMode
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** TRUEPROOF_SCREENSHOTS=1 ./gradlew :feature:compass:testDebugUnitTest --tests '*Screenshot*' */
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

    private fun render(name: String, theme: ThemeMode) {
        var revealed by mutableStateOf(false)
        compose.mainClock.autoAdvance = false
        compose.setContent { CompassPreview(theme, revealed) }
        compose.mainClock.advanceTimeBy(800)
        compose.onNodeWithText("126ft").assertIsDisplayed()
        compose.onNodeWithText("CHANGE CATEGORY").assertIsDisplayed()
        compose.onNodeWithText("Astor Wines & Spirits").assertDoesNotExist()
        save("${name}_hidden")
        revealed = true
        compose.mainClock.advanceTimeBy(1200)
        compose.onNodeWithText("Astor Wines & Spirits").assertIsDisplayed()
        save("${name}_revealed")
        compose.onNode(hasScrollAction()).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 1000f) }
        compose.mainClock.advanceTimeBy(1000)
        compose.onNodeWithText("CHANGE CATEGORY").assertIsDisplayed()
        compose.onNodeWithText("Directions").assertIsDisplayed()
    }

    private fun save(name: String) {
        compose.runOnUiThread {
            val view = compose.activity.window.decorView
            val image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(image))
            val folder = File("build/screenshots").apply { mkdirs() }
            File(folder, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }
}
