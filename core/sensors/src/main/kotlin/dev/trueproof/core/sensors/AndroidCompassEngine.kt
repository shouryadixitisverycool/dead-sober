package dev.trueproof.core.sensors

import android.content.Context
import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Display
import android.view.Surface
import dev.trueproof.core.model.CompassEngine
import dev.trueproof.core.model.CompassReading
import dev.trueproof.core.model.GeoPoint
import dev.trueproof.core.model.SensorAccuracy
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlin.math.asin
import kotlin.math.atan2

@OptIn(ExperimentalCoroutinesApi::class)
class AndroidCompassEngine(context: Context) : CompassEngine {
    private val appContext = context.applicationContext
    private val sensorManager = appContext.getSystemService(SensorManager::class.java)
    private val display by lazy {
        appContext.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY)
    }
    private val rotationVector by lazy { sensorManager?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR) }
    private val accelerometer by lazy { sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) }
    private val magnetometer by lazy { sensorManager?.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD) }
    private val simulatedHeading = MutableStateFlow<Float?>(null)
    private val trueNorthEnabled = MutableStateFlow(true)
    private val declinationLocation = MutableStateFlow<GeoPoint?>(null)

    private val declination = combine(trueNorthEnabled, declinationLocation) { enabled, point ->
        if (enabled && point != null) {
            GeomagneticField(
                point.latitude.toFloat(),
                point.longitude.toFloat(),
                (point.altitudeMeters ?: 0.0).toFloat(),
                System.currentTimeMillis(),
            ).declination
        } else {
            null
        }
    }

    override val readings: Flow<CompassReading> = simulatedHeading.flatMapLatest { heading ->
        if (heading != null) {
            flowOf(
                defaultReading(
                    hasHardware = rotationVector != null || (accelerometer != null && magnetometer != null),
                    heading = heading,
                    accuracy = SensorAccuracy.HIGH,
                ),
            )
        } else {
            liveReadings().combine(declination) { reading, correction ->
                if (correction == null || !reading.hasCompassHardware) reading
                else reading.copy(
                    headingDegrees = normalizeHeading(reading.headingDegrees + correction),
                    magneticDeclinationDegrees = correction,
                    isTrueNorth = true,
                )
            }
        }
    }.buffer(Channel.CONFLATED)

    override fun updateLocationForDeclination(point: GeoPoint) {
        if (point.latitude in -90.0..90.0 && point.longitude in -180.0..180.0 &&
            point.altitudeMeters?.toFloat()?.isFinite() != false
        ) {
            declinationLocation.value = point
        }
    }

    override fun setTrueNorthEnabled(enabled: Boolean) {
        trueNorthEnabled.value = enabled
    }

    override fun setSimulatedHeading(degrees: Float?) {
        if (degrees == null || degrees.isFinite()) {
            simulatedHeading.value = degrees?.let(::normalizeHeading)
        }
    }

    private fun liveReadings(): Flow<CompassReading> = callbackFlow {
        val matrix = FloatArray(9)
        val remappedMatrix = FloatArray(9)
        val gravity = FloatArray(3)
        val magnetic = FloatArray(3)
        val spring = AngularSpringSolver()
        var hasGravity = false
        var hasMagnetic = false
        var accuracy = SensorAccuracy.UNRELIABLE
        var lastReading: CompassReading? = null
        var lastAccelTimestampNanos = 0L
        var lastMagTimestampNanos = 0L

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val timestamp = event.timestamp
                val nowNanos = SystemClock.elapsedRealtimeNanos()
                if (timestamp <= 0L || (nowNanos > 0L && timestamp - nowNanos > MAX_FUTURE_TIMESTAMP_DRIFT_NANOS)) {
                    return
                }

                when (event.sensor.type) {
                    Sensor.TYPE_ROTATION_VECTOR -> {
                        val previous = lastReading
                        if (previous != null && timestamp <= previous.timestampNanos) return
                        updateAccuracyFromStatus(event.accuracy)
                        SensorManager.getRotationMatrixFromVector(matrix, event.values)
                    }
                    Sensor.TYPE_ACCELEROMETER -> {
                        if (timestamp <= lastAccelTimestampNanos) return
                        lastAccelTimestampNanos = timestamp
                        if (!hasGravity) {
                            event.values.copyInto(gravity, endIndex = 3)
                            hasGravity = true
                        } else {
                            for (i in 0..2) {
                                gravity[i] = GRAVITY_LPF_ALPHA * gravity[i] + (1f - GRAVITY_LPF_ALPHA) * event.values[i]
                            }
                        }
                        if (!hasMagnetic || !SensorManager.getRotationMatrix(matrix, null, gravity, magnetic)) return
                    }
                    Sensor.TYPE_MAGNETIC_FIELD -> {
                        if (timestamp <= lastMagTimestampNanos) return
                        lastMagTimestampNanos = timestamp
                        updateAccuracyFromStatus(event.accuracy)
                        event.values.copyInto(magnetic, endIndex = 3)
                        hasMagnetic = true
                        if (!hasGravity || !SensorManager.getRotationMatrix(matrix, null, gravity, magnetic)) return
                    }
                    else -> return
                }

                val oriented = when (display?.rotation) {
                    Surface.ROTATION_90 -> remap(SensorManager.AXIS_Y, SensorManager.AXIS_MINUS_X)
                    Surface.ROTATION_180 -> remap(SensorManager.AXIS_MINUS_X, SensorManager.AXIS_MINUS_Y)
                    Surface.ROTATION_270 -> remap(SensorManager.AXIS_MINUS_Y, SensorManager.AXIS_X)
                    else -> matrix
                }
                val previous = lastReading
                val raw = magneticHeading(oriented, previous?.rawHeadingDegrees)
                val dt = if (previous == null || timestamp <= previous.timestampNanos) {
                    0f
                } else {
                    (timestamp - previous.timestampNanos) * 1e-9f
                }
                val reading = CompassReading(
                    headingDegrees = spring.step(raw, dt),
                    rawHeadingDegrees = raw,
                    magneticDeclinationDegrees = 0f,
                    isTrueNorth = false,
                    pitchDegrees = degrees(atan2(-oriented[7], oriented[8])),
                    rollDegrees = degrees(asin((-oriented[6]).coerceIn(-1f, 1f))),
                    accuracy = accuracy,
                    timestampNanos = maxOf(timestamp, previous?.timestampNanos ?: 0L),
                )
                lastReading = reading
                trySend(reading)
            }

            private fun updateAccuracyFromStatus(status: Int) {
                val mapped = mapSensorAccuracy(status)
                if (mapped != SensorAccuracy.UNRELIABLE || accuracy == SensorAccuracy.UNRELIABLE) {
                    accuracy = mapped
                }
            }

            private fun remap(x: Int, y: Int): FloatArray =
                if (SensorManager.remapCoordinateSystem(matrix, x, y, remappedMatrix)) {
                    remappedMatrix
                } else {
                    matrix
                }

            override fun onAccuracyChanged(sensor: Sensor, status: Int) {
                // In fallback mode, magnetic accuracy is what determines compass confidence.
                if (sensor.type == Sensor.TYPE_ACCELEROMETER) return
                val updated = mapSensorAccuracy(status)
                if (accuracy == updated) return
                accuracy = updated
                lastReading?.copy(accuracy = updated)?.let {
                    lastReading = it
                    trySend(it)
                }
            }
        }

        val handler = Handler(Looper.getMainLooper())
        fun register(sensor: Sensor?): Boolean {
            if (sensor == null) return false
            return try {
                sensorManager?.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_GAME, handler) == true
            } catch (_: SecurityException) {
                false
            }
        }

        try {
            val usingRotationVector = register(rotationVector)
            val usingFallback = !usingRotationVector && accelerometer != null && magnetometer != null &&
                register(accelerometer) && register(magnetometer)
            if (!usingRotationVector && !usingFallback) {
                sensorManager?.unregisterListener(listener)
                trySend(defaultReading(hasHardware = false))
                close()
                return@callbackFlow
            }
            awaitClose()
        } finally {
            sensorManager?.unregisterListener(listener)
        }
    }.buffer(Channel.CONFLATED)

    private fun defaultReading(
        hasHardware: Boolean,
        heading: Float = 0f,
        accuracy: SensorAccuracy = SensorAccuracy.UNRELIABLE,
    ) = CompassReading(
        headingDegrees = heading,
        rawHeadingDegrees = heading,
        magneticDeclinationDegrees = 0f,
        isTrueNorth = false,
        pitchDegrees = 0f,
        rollDegrees = 0f,
        accuracy = accuracy,
        hasCompassHardware = hasHardware,
        timestampNanos = SystemClock.elapsedRealtimeNanos(),
    )

    private companion object {
        const val MAX_FUTURE_TIMESTAMP_DRIFT_NANOS = 5_000_000_000L
        const val GRAVITY_LPF_ALPHA = 0.8f

        fun mapSensorAccuracy(status: Int): SensorAccuracy = when (status) {
            SensorManager.SENSOR_STATUS_ACCURACY_HIGH -> SensorAccuracy.HIGH
            SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM -> SensorAccuracy.MEDIUM
            SensorManager.SENSOR_STATUS_ACCURACY_LOW -> SensorAccuracy.LOW
            else -> SensorAccuracy.UNRELIABLE
        }
    }
}

/**
 * Remap forward to up × screen-right. It points along the top edge when flat and out of the
 * back of the phone when upright, with no axis switch at 45° or singularity at 90° pitch.
 */
internal fun magneticHeading(matrix: FloatArray, previous: Float?): Float {
    val rightEast = matrix[0]
    val rightNorth = matrix[3]
    if (rightEast * rightEast + rightNorth * rightNorth < 0.0025f) {
        // The right edge is nearly vertical. Keep the last heading until it can be resolved.
        return previous ?: normalizeHeading(degrees(atan2(matrix[1], matrix[4])))
    }
    return normalizeHeading(degrees(atan2(-rightNorth, rightEast)))
}

private fun degrees(radians: Float): Float = Math.toDegrees(radians.toDouble()).toFloat()
