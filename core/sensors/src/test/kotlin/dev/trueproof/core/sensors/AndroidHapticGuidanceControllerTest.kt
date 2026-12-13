package dev.trueproof.core.sensors

import android.Manifest.permission.VIBRATE
import android.app.Application
import android.os.VibrationEffect.Composition.PRIMITIVE_CLICK
import android.os.VibrationEffect.Composition.PRIMITIVE_LOW_TICK
import android.os.VibrationEffect.Composition.PRIMITIVE_TICK
import android.os.VibratorManager
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@ConscryptMode(ConscryptMode.Mode.OFF)
class AndroidHapticGuidanceControllerTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val vibrator = app.getSystemService(VibratorManager::class.java).defaultVibrator
    private val shadow = shadowOf(vibrator).apply { setHasVibrator(true) }
    private val controller = AndroidHapticGuidanceController(app)

    @Test
    fun `alignment and detent enforce independent cooldowns`() {
        shadowOf(app).grantPermissions(VIBRATE)
        controller.onTargetAlignedLock()
        assertTrue(shadow.isVibrating)
        vibrator.cancel()
        controller.onCardinalDetent()
        assertTrue(shadow.isVibrating)

        vibrator.cancel()
        ShadowSystemClock.advanceBy(Duration.ofMillis(179))
        controller.onCardinalDetent()
        assertFalse(shadow.isVibrating)
        ShadowSystemClock.advanceBy(Duration.ofMillis(1))
        controller.onCardinalDetent()
        assertTrue(shadow.isVibrating)

        vibrator.cancel()
        ShadowSystemClock.advanceBy(Duration.ofMillis(1_019))
        controller.onTargetAlignedLock()
        assertFalse(shadow.isVibrating)
        ShadowSystemClock.advanceBy(Duration.ofMillis(1))
        controller.onTargetAlignedLock()
        assertTrue(shadow.isVibrating)
    }

    @Test
    fun `supported primitives compose and unsupported ones use a waveform`() {
        shadowOf(app).grantPermissions(VIBRATE)
        shadow.setSupportedPrimitives(listOf(PRIMITIVE_CLICK, PRIMITIVE_LOW_TICK, PRIMITIVE_TICK))
        controller.onTargetArrived()
        assertEquals(
            listOf(PRIMITIVE_CLICK, PRIMITIVE_TICK, PRIMITIVE_CLICK),
            shadow.primitiveSegmentsInPrimitiveEffects.map { it.id },
        )

        shadow.setSupportedPrimitives(emptyList())
        controller.onMysteryReveal()
        assertArrayEquals(longArrayOf(0, 16, 65, 26), shadow.pattern)
    }

    @Test
    fun `disabled missing permission and missing hardware are no ops`() {
        shadowOf(app).denyPermissions(VIBRATE)
        controller.onCategorySelect()
        assertFalse(shadow.isVibrating)

        shadowOf(app).grantPermissions(VIBRATE)
        controller.setEnabled(false)
        controller.onCategorySelect()
        assertFalse(shadow.isVibrating)

        controller.setEnabled(true)
        shadow.setHasVibrator(false)
        controller.onCategorySelect()
        assertFalse(shadow.isVibrating)

        shadow.setHasVibrator(true)
        controller.onCategorySelect()
        assertEquals(16L, shadow.milliseconds)
        assertTrue(shadow.isVibrating)
    }
}
