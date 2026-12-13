package dev.deadsober.core.sensors

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.os.Build
import android.os.SystemClock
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
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import dev.deadsober.core.model.HapticGuidanceController
import dev.deadsober.core.model.HapticIntensity
import kotlin.math.roundToInt
import kotlin.math.roundToLong

class AndroidHapticGuidanceController(context: Context) : HapticGuidanceController {
    private val appContext = context.applicationContext
    // Both lazy values are only accessed from synchronized playback.
    private val vibrator by lazy(LazyThreadSafetyMode.NONE) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            appContext.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            appContext.getSystemService(Vibrator::class.java)
        }
    }
    private val substitutions by lazy(LazyThreadSafetyMode.NONE) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            vibrator?.let(::detectSubstitutions).orEmpty()
        } else {
            emptyMap()
        }
    }
    private var enabled = true
    private var intensity = HapticIntensity.BALANCED
    private val lastPlayed = mutableMapOf<Cooldown, Long>()
    private var arrivalHoldUntilMs = 0L

    @Synchronized
    override fun setEnabled(enabled: Boolean) {
        this.enabled = enabled
    }

    @Synchronized
    override fun setIntensity(intensity: HapticIntensity) {
        this.intensity = intensity
    }

    override fun onTargetAlignedLock() {
        play(Signature.LOCK)
    }

    override fun onDialTick() {
        play(Signature.DIAL_TICK)
    }

    override fun onCardinalDetent() = onCardinalDetent(isNorth = false)

    override fun onCardinalDetent(isNorth: Boolean) {
        play(if (isNorth) Signature.NORTH_DETENT else Signature.CARDINAL_DETENT)
    }

    override fun onTargetApproachPulse(distanceMeters: Double) {
        if (!(distanceMeters > APPROACH_MIN_METERS && distanceMeters <= APPROACH_MAX_METERS)) return
        val proximity = ((APPROACH_MAX_METERS - distanceMeters) / (APPROACH_MAX_METERS - APPROACH_MIN_METERS)).toFloat()
        play(Signature.APPROACH_PULSE, proximity = proximity)
    }

    override fun onMysteryReveal() {
        play(Signature.REVEAL)
    }

    override fun onMysteryHide() {
        play(Signature.HIDE)
    }

    override fun onTargetArrived() {
        play(Signature.ARRIVAL)
    }

    override fun onCategorySelect() {
        play(Signature.CATEGORY)
    }

    override fun onTargetStep() {
        play(Signature.TARGET_STEP)
    }

    override fun onUnitToggle() {
        play(Signature.UNIT_TOGGLE)
    }

    override fun onSwitchToggle(checked: Boolean) {
        play(if (checked) Signature.SWITCH_ON else Signature.SWITCH_OFF)
    }

    override fun onSoftTap() {
        play(Signature.SOFT_TAP)
    }

    override fun onPageSettle() {
        play(Signature.PAGE_SETTLE)
    }

    override fun onPackDownloadComplete() {
        play(Signature.PACK_COMPLETE)
    }

    override fun onCalibrationComplete() {
        play(Signature.CALIBRATION_COMPLETE)
    }

    override fun onErrorFeedback() {
        play(Signature.ERROR)
    }

    override fun onIntensityPreview(intensity: HapticIntensity) {
        play(Signature.UNIT_TOGGLE, previewIntensity = intensity, overrideCooldown = Cooldown.PREVIEW)
    }

    // Vibration is optional for consumers of the library, so check the host's permission here.
    @Synchronized
    @SuppressLint("MissingPermission")
    private fun play(
        signature: Signature,
        proximity: Float = 0f,
        previewIntensity: HapticIntensity? = null,
        overrideCooldown: Cooldown? = null,
    ) {
        val playbackIntensity = previewIntensity ?: intensity
        if (playbackIntensity == HapticIntensity.OFF || (!enabled && previewIntensity == null) ||
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.VIBRATE) !=
            PackageManager.PERMISSION_GRANTED
        ) return

        val cooldown = overrideCooldown ?: signature.cooldown
        val now = SystemClock.elapsedRealtime()
        if (signature.isAmbient && now < arrivalHoldUntilMs) return
        if (cooldown != null) {
            val last = lastPlayed[cooldown]
            if (last != null && now - last < cooldown.intervalMs(proximity)) return
        }
        try {
            val motor = vibrator ?: return
            if (!motor.hasVibrator()) return

            val composition = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                try {
                    signature.composition(substitutions, playbackIntensity.scale, proximity)
                } catch (_: UnsupportedOperationException) {
                    null
                }
            } else null
            val effect = composition ?: signature.waveform(playbackIntensity.scale, proximity)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                motor.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH))
            } else {
                @Suppress("DEPRECATION")
                motor.vibrate(effect, LEGACY_TOUCH_ATTRIBUTES)
            }
            if (cooldown != null) {
                lastPlayed[cooldown] = now
                if (cooldown == Cooldown.CARDINAL) {
                    lastPlayed[Cooldown.DIAL] = now
                }
            }
            if (signature == Signature.ARRIVAL) {
                arrivalHoldUntilMs = now + ARRIVAL_HOLD_MS
            }
        } catch (_: SecurityException) {
            // Permission may be revoked after the check.
        } catch (_: UnsupportedOperationException) {
            // Some vibrator services cannot play effects even when a motor is reported.
        }
    }

    @RequiresApi(Build.VERSION_CODES.S)
    @SuppressLint("WrongConstant") // IDs come from the PRIMITIVE_* constants.
    private fun detectSubstitutions(vibrator: Vibrator): Map<Primitive, Primitive?> {
        val primitives = Primitive.entries
        val supported = try {
            val results = vibrator.arePrimitivesSupported(*primitives.map { it.id }.toIntArray())
            primitives.filterIndexed { index, _ -> results[index] }.toSet()
        } catch (_: UnsupportedOperationException) {
            return emptyMap()
        }
        return primitives.associateWith { primitive ->
            if (primitive in supported) primitive else primitive.fallbacks().firstOrNull { it in supported }
        }
    }

    @SuppressLint("InlinedApi")
    private enum class Primitive(val id: Int, val durationMs: Long) {
        CLICK(PRIMITIVE_CLICK, 25),
        TICK(PRIMITIVE_TICK, 20),
        LOW_TICK(PRIMITIVE_LOW_TICK, 20),
        QUICK_RISE(PRIMITIVE_QUICK_RISE, 28),
        QUICK_FALL(PRIMITIVE_QUICK_FALL, 24),
        THUD(PRIMITIVE_THUD, 30),
        SPIN(PRIMITIVE_SPIN, 25),
        ;

        fun fallbacks(): List<Primitive> = when (this) {
            CLICK -> listOf(TICK, LOW_TICK)
            TICK -> listOf(LOW_TICK, CLICK)
            LOW_TICK -> listOf(TICK, CLICK)
            QUICK_RISE -> listOf(TICK, CLICK)
            QUICK_FALL -> listOf(LOW_TICK, TICK)
            THUD -> listOf(LOW_TICK, CLICK)
            SPIN -> listOf(QUICK_RISE, TICK, CLICK)
        }
    }

    private class Pulse(
        val primitive: Primitive,
        private val strength: Float,
        val delayMs: Int = 0,
        private val nearStrength: Float = strength,
    ) {
        fun scaledStrength(scale: Float, proximity: Float): Float =
            (strength + (nearStrength - strength) * proximity) * scale
    }

    private enum class Cooldown(private val farMs: Long, private val nearMs: Long = farMs) {
        DIAL(45),
        CARDINAL(180),
        LOCK(1_200),
        APPROACH(farMs = 3_400, nearMs = 1_421), // 1,500 ms at 30 m.
        TARGET_STEP(60),
        SOFT_TAP(40),
        PAGE_SETTLE(120),
        PREVIEW(120),
        ;

        fun intervalMs(proximity: Float): Long = farMs - ((farMs - nearMs) * proximity).roundToLong()
    }

    private enum class Signature(
        private vararg val pulses: Pulse,
        val cooldown: Cooldown? = null,
        val isAmbient: Boolean = false,
    ) {
        DIAL_TICK(Pulse(Primitive.LOW_TICK, 0.24f), cooldown = Cooldown.DIAL, isAmbient = true),
        CARDINAL_DETENT(Pulse(Primitive.TICK, 0.45f), cooldown = Cooldown.CARDINAL, isAmbient = true),
        NORTH_DETENT(
            Pulse(Primitive.TICK, 0.55f),
            Pulse(Primitive.CLICK, 0.85f, 30),
            cooldown = Cooldown.CARDINAL,
            isAmbient = true,
        ),
        LOCK(
            Pulse(Primitive.QUICK_RISE, 0.45f),
            Pulse(Primitive.CLICK, 0.95f, 28),
            Pulse(Primitive.THUD, 0.55f, 22),
            cooldown = Cooldown.LOCK,
        ),
        APPROACH_PULSE(
            Pulse(Primitive.LOW_TICK, 0.32f, nearStrength = 0.62f),
            Pulse(Primitive.TICK, 0.28f, 75, nearStrength = 0.55f),
            cooldown = Cooldown.APPROACH,
            isAmbient = true,
        ),
        REVEAL(
            Pulse(Primitive.LOW_TICK, 0.45f),
            Pulse(Primitive.QUICK_RISE, 0.68f, 36),
            Pulse(Primitive.CLICK, 0.92f, 42),
        ),
        HIDE(
            Pulse(Primitive.QUICK_FALL, 0.45f),
            Pulse(Primitive.LOW_TICK, 0.30f, 24),
        ),
        ARRIVAL(
            Pulse(Primitive.QUICK_RISE, 0.55f),
            Pulse(Primitive.CLICK, 0.80f, 45),
            Pulse(Primitive.TICK, 0.70f, 55),
            Pulse(Primitive.CLICK, 1.0f, 60),
            Pulse(Primitive.THUD, 0.75f, 35),
        ),
        CATEGORY(Pulse(Primitive.CLICK, 0.60f)),
        TARGET_STEP(Pulse(Primitive.TICK, 0.48f), cooldown = Cooldown.TARGET_STEP),
        UNIT_TOGGLE(
            Pulse(Primitive.TICK, 0.52f),
            Pulse(Primitive.TICK, 0.76f, 40),
        ),
        SWITCH_ON(
            Pulse(Primitive.LOW_TICK, 0.38f),
            Pulse(Primitive.CLICK, 0.62f, 20),
        ),
        SWITCH_OFF(
            Pulse(Primitive.CLICK, 0.45f),
            Pulse(Primitive.LOW_TICK, 0.28f, 20),
        ),
        SOFT_TAP(Pulse(Primitive.LOW_TICK, 0.32f), cooldown = Cooldown.SOFT_TAP),
        PAGE_SETTLE(Pulse(Primitive.THUD, 0.35f), cooldown = Cooldown.PAGE_SETTLE),
        PACK_COMPLETE(
            Pulse(Primitive.SPIN, 0.55f),
            Pulse(Primitive.CLICK, 0.88f, 45),
        ),
        CALIBRATION_COMPLETE(
            Pulse(Primitive.QUICK_RISE, 0.58f),
            Pulse(Primitive.CLICK, 0.85f, 42),
            Pulse(Primitive.THUD, 0.52f, 50),
        ),
        ERROR(
            Pulse(Primitive.THUD, 0.70f),
            Pulse(Primitive.QUICK_FALL, 0.65f, 65),
        ),
        ;

        @RequiresApi(Build.VERSION_CODES.S)
        @SuppressLint("WrongConstant") // Substitutions can only contain supported PRIMITIVE_* IDs.
        fun composition(
            substitutions: Map<Primitive, Primitive?>,
            intensityScale: Float,
            proximity: Float,
        ): VibrationEffect? {
            val composition = VibrationEffect.startComposition()
            for (pulse in pulses) {
                val primitive = substitutions[pulse.primitive] ?: return null
                val scale = pulse.scaledStrength(intensityScale, proximity).coerceIn(0.15f, 1f)
                composition.addPrimitive(primitive.id, scale, pulse.delayMs)
            }
            return composition.compose()
        }

        fun waveform(intensityScale: Float, proximity: Float): VibrationEffect {
            val timings = LongArray(pulses.size * 2 - 1)
            val amplitudes = IntArray(timings.size)
            for ((index, pulse) in pulses.withIndex()) {
                val step = index * 2
                if (index > 0) timings[step - 1] = pulse.delayMs.toLong()
                timings[step] = pulse.primitive.durationMs
                amplitudes[step] = (pulse.scaledStrength(intensityScale, proximity) * 255)
                    .roundToInt().coerceIn(35, 255)
            }
            return VibrationEffect.createWaveform(timings, amplitudes, -1)
        }
    }

    private companion object {
        const val APPROACH_MIN_METERS = 25.0
        const val APPROACH_MAX_METERS = 150.0
        const val ARRIVAL_HOLD_MS = 420L
        val LEGACY_TOUCH_ATTRIBUTES: AudioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
    }
}
