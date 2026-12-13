package dev.trueproof.core.sensors

import android.Manifest.permission.VIBRATE
import android.app.Application
import android.media.AudioAttributes
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.VibrationEffect.Composition.PRIMITIVE_CLICK
import android.os.VibrationEffect.Composition.PRIMITIVE_LOW_TICK
import android.os.VibrationEffect.Composition.PRIMITIVE_QUICK_FALL
import android.os.VibrationEffect.Composition.PRIMITIVE_QUICK_RISE
import android.os.VibrationEffect.Composition.PRIMITIVE_SPIN
import android.os.VibrationEffect.Composition.PRIMITIVE_THUD
import android.os.VibrationEffect.Composition.PRIMITIVE_TICK
import android.os.Vibrator
import android.os.VibratorManager
import androidx.test.core.app.ApplicationProvider
import dev.trueproof.core.model.HapticIntensity
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.ClassName
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowSystemClock
import org.robolectric.shadows.ShadowSystemVibrator
import org.robolectric.shadows.ShadowVibrator.PrimitiveEffect
import org.robolectric.util.ReflectionHelpers
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], shadows = [AndroidHapticGuidanceControllerTest.RecordingVibratorShadow::class])
@ConscryptMode(ConscryptMode.Mode.OFF)
class AndroidHapticGuidanceControllerTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val vibrator = if (Build.VERSION.SDK_INT >= 31) {
        app.getSystemService(VibratorManager::class.java).defaultVibrator
    } else {
        app.getSystemService(Vibrator::class.java)
    }
    private val shadow = Shadow.extract<RecordingVibratorShadow>(vibrator)
    private val controller = AndroidHapticGuidanceController(app)

    @Before
    fun setUp() {
        shadowOf(app).grantPermissions(VIBRATE)
        shadow.setHasVibrator(true)
        shadow.primitives = listOf(
            PRIMITIVE_CLICK, PRIMITIVE_LOW_TICK, PRIMITIVE_TICK,
            PRIMITIVE_QUICK_RISE, PRIMITIVE_QUICK_FALL, PRIMITIVE_THUD, PRIMITIVE_SPIN,
        )
    }

    @Test
    fun `alignment and detent enforce independent cooldowns`() {
        controller.onTargetAlignedLock()
        assertPulses(pulse(PRIMITIVE_QUICK_RISE, 0.45f), pulse(PRIMITIVE_CLICK, 0.95f, 28), pulse(PRIMITIVE_THUD, 0.55f, 22))
        vibrator.cancel()
        controller.onCardinalDetent()
        assertPulses(pulse(PRIMITIVE_TICK, 0.45f))

        advance(179)
        controller.onCardinalDetent(isNorth = true)
        assertFalse(shadow.isVibrating)
        advance(1)
        controller.onCardinalDetent(isNorth = true)
        assertPulses(pulse(PRIMITIVE_TICK, 0.55f), pulse(PRIMITIVE_CLICK, 0.85f, 30))

        // Same-frame dial tick must not cancel the north detent.
        vibrator.cancel()
        controller.onDialTick()
        assertFalse(shadow.isVibrating)

        advance(1_019)
        controller.onTargetAlignedLock()
        assertFalse(shadow.isVibrating)
        advance(1)
        controller.onTargetAlignedLock()
        assertTrue(shadow.isVibrating)
    }

    @Test
    fun `unsupported primitives are substituted in place and capability lookup is cached`() {
        assertEquals(0, shadow.infoQueries)
        shadow.primitives = listOf(PRIMITIVE_CLICK, PRIMITIVE_LOW_TICK, PRIMITIVE_TICK)
        controller.onTargetArrived()
        assertPulses(
            pulse(PRIMITIVE_TICK, 0.55f), pulse(PRIMITIVE_CLICK, 0.80f, 45),
            pulse(PRIMITIVE_TICK, 0.70f, 55), pulse(PRIMITIVE_CLICK, 1f, 60), pulse(PRIMITIVE_LOW_TICK, 0.75f, 35),
        )
        val lookupCount = shadow.infoQueries
        assertTrue(lookupCount > 0)
        assertEquals(VibrationAttributes.USAGE_TOUCH, (shadow.vibrationAttributesFromLastVibration as VibrationAttributes).usage)

        shadow.primitives = emptyList()
        controller.onMysteryHide()
        assertPulses(pulse(PRIMITIVE_LOW_TICK, 0.45f), pulse(PRIMITIVE_LOW_TICK, 0.30f, 24))
        assertEquals(lookupCount, shadow.infoQueries)
    }

    @Test
    fun `click-only hardware uses second substitutions and falls back when a step cannot compose`() {
        shadow.primitives = listOf(PRIMITIVE_CLICK)
        controller.onTargetAlignedLock()
        assertPulses(pulse(PRIMITIVE_CLICK, 0.45f), pulse(PRIMITIVE_CLICK, 0.95f, 28), pulse(PRIMITIVE_CLICK, 0.55f, 22))

        controller.onMysteryHide()
        assertTrue(shadow.isVibrating)
        assertTrue(shadow.primitiveSegmentsInPrimitiveEffects.isEmpty())
        assertArrayEquals(longArrayOf(24, 24, 20), shadow.pattern)
    }

    @Test
    fun `intensity scales and clamps pulses and preview ignores both normal mute controls`() {
        controller.onPackDownloadComplete()
        assertPulses(pulse(PRIMITIVE_SPIN, 0.55f), pulse(PRIMITIVE_CLICK, 0.88f, 45))

        controller.setIntensity(HapticIntensity.SUBTLE)
        controller.onPackDownloadComplete()
        assertPulses(pulse(PRIMITIVE_SPIN, 0.3575f), pulse(PRIMITIVE_CLICK, 0.572f, 45))

        controller.setIntensity(HapticIntensity.CRISP)
        controller.onPackDownloadComplete()
        assertPulses(pulse(PRIMITIVE_SPIN, 0.6875f), pulse(PRIMITIVE_CLICK, 1f, 45))

        vibrator.cancel()
        controller.setIntensity(HapticIntensity.OFF)
        controller.onPackDownloadComplete()
        assertFalse(shadow.isVibrating)

        controller.setEnabled(false)
        controller.onIntensityPreview(HapticIntensity.SUBTLE)
        assertPulses(pulse(PRIMITIVE_TICK, 0.338f), pulse(PRIMITIVE_TICK, 0.494f, 40))
        // Rapid preview within 120ms cooldown is suppressed.
        vibrator.cancel()
        controller.onIntensityPreview(HapticIntensity.CRISP)
        assertFalse(shadow.isVibrating)
        advance(120)
        controller.onIntensityPreview(HapticIntensity.OFF)
        assertFalse(shadow.isVibrating)

        controller.setEnabled(true)
        controller.onPackDownloadComplete()
        assertFalse(shadow.isVibrating)
        controller.setIntensity(HapticIntensity.BALANCED)
        controller.onPackDownloadComplete()
        assertPulses(pulse(PRIMITIVE_SPIN, 0.55f), pulse(PRIMITIVE_CLICK, 0.88f, 45))
    }

    @Test
    fun `short ticks and page settle each enforce their own cooldown`() {
        assertCooldown(45, controller::onDialTick, pulse(PRIMITIVE_LOW_TICK, 0.24f))
        assertCooldown(60, controller::onTargetStep, pulse(PRIMITIVE_TICK, 0.48f))
        assertCooldown(40, controller::onSoftTap, pulse(PRIMITIVE_LOW_TICK, 0.32f))
        assertCooldown(120, controller::onPageSettle, pulse(PRIMITIVE_THUD, 0.35f))
    }

    @Test
    fun `proximity heartbeat is bounded grows stronger and speeds up as distance closes`() {
        for (invalidDistance in listOf(25.0, 24.9, 150.1, Double.NaN, Double.POSITIVE_INFINITY)) {
            controller.onTargetApproachPulse(invalidDistance)
            assertFalse(shadow.isVibrating)
        }
        controller.onTargetApproachPulse(150.0)
        assertPulses(pulse(PRIMITIVE_LOW_TICK, 0.32f), pulse(PRIMITIVE_TICK, 0.28f, 75))
        advance(3_399)
        controller.onTargetApproachPulse(150.0)
        assertFalse(shadow.isVibrating)
        advance(1)
        controller.onTargetApproachPulse(150.0)
        assertTrue(shadow.isVibrating)

        advance(1_499)
        controller.onTargetApproachPulse(30.0)
        assertFalse(shadow.isVibrating)
        advance(1)
        controller.onTargetApproachPulse(30.0)
        assertPulses(pulse(PRIMITIVE_LOW_TICK, 0.608f), pulse(PRIMITIVE_TICK, 0.5392f, 75))
        advance(1_500)
        controller.onTargetApproachPulse(30.0)
        assertTrue(shadow.isVibrating)
    }

    @Test
    fun `switch and mystery events have distinct rising and falling signatures`() {
        controller.onSwitchToggle(checked = true)
        assertPulses(pulse(PRIMITIVE_LOW_TICK, 0.38f), pulse(PRIMITIVE_CLICK, 0.62f, 20))
        controller.onSwitchToggle(checked = false)
        assertPulses(pulse(PRIMITIVE_CLICK, 0.45f), pulse(PRIMITIVE_LOW_TICK, 0.28f, 20))
        controller.onMysteryReveal()
        assertPulses(
            pulse(PRIMITIVE_LOW_TICK, 0.45f), pulse(PRIMITIVE_QUICK_RISE, 0.68f, 36), pulse(PRIMITIVE_CLICK, 0.92f, 42),
        )
        controller.onMysteryHide()
        assertPulses(pulse(PRIMITIVE_QUICK_FALL, 0.45f), pulse(PRIMITIVE_LOW_TICK, 0.30f, 24))
        controller.onUnitToggle()
        assertPulses(pulse(PRIMITIVE_TICK, 0.52f), pulse(PRIMITIVE_TICK, 0.76f, 40))
    }

    @Test
    fun `calibration and error signatures stay distinct and arrival protects its fanfare`() {
        controller.onCalibrationComplete()
        assertPulses(
            pulse(PRIMITIVE_QUICK_RISE, 0.58f), pulse(PRIMITIVE_CLICK, 0.85f, 42), pulse(PRIMITIVE_THUD, 0.52f, 50),
        )
        controller.onErrorFeedback()
        assertPulses(pulse(PRIMITIVE_THUD, 0.70f), pulse(PRIMITIVE_QUICK_FALL, 0.65f, 65))

        // Arrival holds off ambient ticks for 420ms so the fanfare completes.
        controller.onTargetArrived()
        assertTrue(shadow.isVibrating)
        vibrator.cancel()
        controller.onDialTick()
        controller.onCardinalDetent(isNorth = true)
        controller.onTargetApproachPulse(50.0)
        assertFalse(shadow.isVibrating)
        advance(420)
        controller.onDialTick()
        assertTrue(shadow.isVibrating)
    }

    @Test
    @Config(sdk = [31])
    fun `api 31 uses compositions with legacy audio attributes`() {
        controller.onTargetAlignedLock()
        assertPulses(pulse(PRIMITIVE_QUICK_RISE, 0.45f), pulse(PRIMITIVE_CLICK, 0.95f, 28), pulse(PRIMITIVE_THUD, 0.55f, 22))
    }

    @Test
    fun `disabled missing permission and missing hardware are no ops`() {
        shadowOf(app).denyPermissions(VIBRATE)
        controller.onCategorySelect()
        controller.onIntensityPreview(HapticIntensity.CRISP)
        assertFalse(shadow.isVibrating)

        shadowOf(app).grantPermissions(VIBRATE)
        controller.setEnabled(false)
        controller.onCategorySelect()
        assertFalse(shadow.isVibrating)

        controller.setEnabled(true)
        shadow.setHasVibrator(false)
        controller.onCategorySelect()
        controller.onIntensityPreview(HapticIntensity.CRISP)
        assertFalse(shadow.isVibrating)

        shadow.setHasVibrator(true)
        controller.onCategorySelect()
        assertPulses(pulse(PRIMITIVE_CLICK, 0.60f))
    }

    @Test
    fun `playback failures are guarded and do not consume the cooldown`() {
        shadow.playbackFailure = SecurityException()
        controller.onDialTick()
        assertFalse(shadow.isVibrating)
        shadow.playbackFailure = UnsupportedOperationException()
        controller.onDialTick()
        assertFalse(shadow.isVibrating)
        shadow.playbackFailure = null
        controller.onDialTick()
        assertPulses(pulse(PRIMITIVE_LOW_TICK, 0.24f))
    }

    @Test
    @Config(sdk = [26, 30])
    fun `legacy motors get non-repeating waveforms with scaled amplitudes and preserved pauses`() {
        controller.setIntensity(HapticIntensity.SUBTLE)
        controller.onMysteryReveal()
        assertWaveform(75, 0, 113, 0, 152)
        controller.setIntensity(HapticIntensity.BALANCED)
        controller.onMysteryReveal()
        assertWaveform(115, 0, 173, 0, 235)
        controller.setIntensity(HapticIntensity.CRISP)
        controller.onMysteryReveal()
        assertWaveform(143, 0, 217, 0, 255)
        assertEquals(0, shadow.infoQueries)
    }

    private fun assertWaveform(vararg amplitudes: Int) {
        assertTrue(shadow.isVibrating)
        assertArrayEquals(longArrayOf(20, 36, 28, 42, 25), shadow.pattern)
        assertEquals(-1, shadow.repeat)
        val effect = checkNotNull(shadow.lastLegacyEffect)
        assertArrayEquals(amplitudes, ReflectionHelpers.callInstanceMethod<IntArray>(effect, "getAmplitudes"))
    }

    private fun assertCooldown(millis: Long, play: () -> Unit, expected: PrimitiveEffect) {
        play()
        assertPulses(expected)
        advance(millis - 1)
        play()
        assertFalse(shadow.isVibrating)
        advance(1)
        play()
        assertPulses(expected)
    }

    private fun assertPulses(vararg expected: PrimitiveEffect) {
        assertTrue(shadow.isVibrating)
        val actual = shadow.primitiveSegmentsInPrimitiveEffects
        assertEquals(expected.size, actual.size)
        expected.zip(actual).forEach { (want, got) ->
            assertEquals(want.id, got.id)
            assertEquals(want.scale, got.scale, 0.0001f)
            assertEquals(want.delay, got.delay)
        }
    }

    private fun pulse(id: Int, scale: Float, delay: Int = 0) = PrimitiveEffect(id, scale, delay)

    private fun advance(millis: Long) {
        vibrator.cancel()
        ShadowSystemClock.advanceBy(Duration.ofMillis(millis))
    }

    // Robolectric 4.14 shadows areAllPrimitivesSupported, but the batched query uses VibratorInfo.
    @Implements(className = "android.os.SystemVibrator", isInAndroidSdk = false)
    class RecordingVibratorShadow : ShadowSystemVibrator() {
        var primitives = emptyList<Int>()
        var infoQueries = 0
        var lastLegacyEffect: VibrationEffect? = null
        var playbackFailure: RuntimeException? = null

        @Implementation(minSdk = 31)
        protected fun getInfo(): @ClassName("android.os.VibratorInfo") Any {
            infoQueries++
            val intType = Integer.TYPE
            val builderClass = Class.forName("android.os.VibratorInfo\$Builder")
            val builder = builderClass.getConstructor(intType).newInstance(1)
            val composeEffects = Class.forName("android.hardware.vibrator.IVibrator")
                .getField("CAP_COMPOSE_EFFECTS").getInt(null)
            builderClass.getMethod("setCapabilities", java.lang.Long.TYPE).invoke(builder, composeEffects.toLong())
            val support = builderClass.getMethod("setSupportedPrimitive", intType, intType)
            for (id in primitives) support.invoke(builder, id, 20)
            return builderClass.getMethod("build").invoke(builder)
        }

        @Implementation(minSdk = 29, maxSdk = 30)
        override fun vibrate(
            uid: Int,
            packageName: String,
            effect: VibrationEffect,
            reason: String?,
            attributes: AudioAttributes?,
        ) {
            // The API 26 shadow's four-argument overload also forwards here.
            lastLegacyEffect = effect
            super.vibrate(uid, packageName, effect, reason, attributes)
        }

        @Implementation(minSdk = 31)
        override fun vibrate(
            uid: Int,
            packageName: String,
            @ClassName("android.os.VibrationEffect") effect: Any,
            reason: String?,
            @ClassName("android.os.VibrationAttributes") attributes: Any,
        ) {
            playbackFailure?.let { throw it }
            super.vibrate(uid, packageName, effect, reason, attributes)
        }
    }
}
