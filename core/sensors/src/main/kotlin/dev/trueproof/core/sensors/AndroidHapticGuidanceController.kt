package dev.trueproof.core.sensors

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.VibrationEffect.Composition.PRIMITIVE_CLICK
import android.os.VibrationEffect.Composition.PRIMITIVE_LOW_TICK
import android.os.VibrationEffect.Composition.PRIMITIVE_TICK
import android.os.Vibrator
import android.os.VibratorManager
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import dev.trueproof.core.model.HapticGuidanceController

class AndroidHapticGuidanceController(context: Context) : HapticGuidanceController {
    private val appContext = context.applicationContext
    private var enabled = true
    private var lastLockMillis: Long? = null
    private var lastDetentMillis: Long? = null

    @Synchronized
    override fun setEnabled(enabled: Boolean) {
        this.enabled = enabled
    }

    @Synchronized
    override fun onTargetAlignedLock() {
        val now = SystemClock.elapsedRealtime()
        if (lastLockMillis?.let { now - it < 1_200L } == true) return
        if (play(Signature.LOCK)) lastLockMillis = now
    }

    @Synchronized
    override fun onCardinalDetent() {
        val now = SystemClock.elapsedRealtime()
        if (lastDetentMillis?.let { now - it < 180L } == true) return
        if (play(Signature.DETENT)) lastDetentMillis = now
    }

    @Synchronized
    override fun onMysteryReveal() {
        play(Signature.REVEAL)
    }

    @Synchronized
    override fun onTargetArrived() {
        play(Signature.ARRIVAL)
    }

    @Synchronized
    override fun onCategorySelect() {
        play(Signature.CATEGORY)
    }

    // Vibration is optional for consumers of the library, so check the host's permission here.
    @SuppressLint("MissingPermission")
    private fun play(signature: Signature): Boolean {
        if (!enabled ||
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.VIBRATE) !=
            PackageManager.PERMISSION_GRANTED
        ) return false
        return try {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                appContext.getSystemService(VibratorManager::class.java)?.defaultVibrator
            } else {
                appContext.getSystemService(Vibrator::class.java)
            }
            if (vibrator == null || !vibrator.hasVibrator()) return false

            val composition = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                signature.composition(vibrator)
            } else {
                null
            }
            val effect = composition ?: signature.fallback()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                vibrator.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(effect)
            }
            true
        } catch (_: SecurityException) {
            false
        } catch (_: UnsupportedOperationException) {
            false
        }
    }

    private class Pulse(val primitive: Int, val scale: Float, val delayMs: Int = 0)

    // The primitive IDs are compile-time constants and only reach the vibrator via composition().
    @SuppressLint("InlinedApi")
    private enum class Signature(
        val pulses: Array<Pulse>,
        val timings: LongArray,
        val amplitudes: IntArray,
    ) {
        LOCK(
            arrayOf(Pulse(PRIMITIVE_TICK, 0.55f), Pulse(PRIMITIVE_CLICK, 1f, 35)),
            longArrayOf(0, 20, 33, 25),
            intArrayOf(0, 120, 0, 255),
        ),
        DETENT(arrayOf(Pulse(PRIMITIVE_TICK, 0.35f)), longArrayOf(20), intArrayOf(100)),
        REVEAL(
            arrayOf(Pulse(PRIMITIVE_LOW_TICK, 0.55f), Pulse(PRIMITIVE_LOW_TICK, 0.85f, 65)),
            longArrayOf(0, 20, 65, 28),
            intArrayOf(0, 120, 0, 200),
        ),
        ARRIVAL(
            arrayOf(
                Pulse(PRIMITIVE_CLICK, 0.65f),
                Pulse(PRIMITIVE_TICK, 0.8f, 48),
                Pulse(PRIMITIVE_CLICK, 1f, 55),
            ),
            longArrayOf(0, 22, 48, 20, 55, 34),
            intArrayOf(0, 150, 0, 185, 0, 255),
        ),
        CATEGORY(arrayOf(Pulse(PRIMITIVE_CLICK, 0.5f)), longArrayOf(20), intArrayOf(140)),
        ;

        @RequiresApi(Build.VERSION_CODES.R)
        @SuppressLint("WrongConstant") // Every ID in the spread array comes from a PRIMITIVE_* constant above.
        fun composition(vibrator: Vibrator): VibrationEffect? {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S && pulses.any { it.primitive == PRIMITIVE_LOW_TICK }) {
                return null
            }
            if (!vibrator.areAllPrimitivesSupported(*pulses.map { it.primitive }.toIntArray())) return null
            return VibrationEffect.startComposition().apply {
                for (pulse in pulses) addPrimitive(pulse.primitive, pulse.scale, pulse.delayMs)
            }.compose()
        }

        fun fallback(): VibrationEffect = if (timings.size == 1) {
            VibrationEffect.createOneShot(timings[0], amplitudes[0])
        } else {
            VibrationEffect.createWaveform(timings, amplitudes, -1)
        }
    }
}
