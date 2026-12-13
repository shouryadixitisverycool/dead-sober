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

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                when (event.sensor.type) {
                    Sensor.TYPE_ROTATION_VECTOR -> SensorManager.getRotationMatrixFromVector(matrix, event.values)
                    Sensor.TYPE_ACCELEROMETER, Sensor.TYPE_MAGNETIC_FIELD -> {
                        if (event.sensor.type == Sensor.TYPE_ACCELEROMETER) {
                            event.values.copyInto(gravity, endIndex = 3)
                            hasGravity = true
                        } else {
                            event.values.copyInto(magnetic, endIndex = 3)
                            hasMagnetic = true
                        }
                        if (!hasGravity || !hasMagnetic ||
                            !SensorManager.getRotationMatrix(matrix, null, gravity, magnetic)
                        ) return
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
                if (previous != null && event.timestamp <= previous.timestampNanos) return
                val raw = magneticHeading(oriented, previous?.rawHeadingDegrees)
                val dt = if (previous == null) 0f else (event.timestamp - previous.timestampNanos) * 1e-9f
                val reading = CompassReading(
                    headingDegrees = spring.step(raw, dt),
                    rawHeadingDegrees = raw,
                    magneticDeclinationDegrees = 0f,
                    isTrueNorth = false,
                    pitchDegrees = degrees(atan2(-oriented[7], oriented[8])),
                    rollDegrees = degrees(asin((-oriented[6]).coerceIn(-1f, 1f))),
                    accuracy = accuracy,
                    timestampNanos = event.timestamp,
                )
                lastReading = reading
                trySend(reading)
            }

            private fun remap(x: Int, y: Int): FloatArray {
                SensorManager.remapCoordinateSystem(matrix, x, y, remappedMatrix)
                return remappedMatrix
            }

            override fun onAccuracyChanged(sensor: Sensor, status: Int) {
                // In fallback mode, magnetic accuracy is what determines compass confidence.
                if (sensor.type == Sensor.TYPE_ACCELEROMETER) return
                val updated = when (status) {
                    SensorManager.SENSOR_STATUS_ACCURACY_HIGH -> SensorAccuracy.HIGH
                    SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM -> SensorAccuracy.MEDIUM
                    SensorManager.SENSOR_STATUS_ACCURACY_LOW -> SensorAccuracy.LOW
                    else -> SensorAccuracy.UNRELIABLE
                }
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

        val usingRotationVector = register(rotationVector)
        val usingFallback = !usingRotationVector && accelerometer != null && magnetometer != null &&
            register(accelerometer) && register(magnetometer)
        if (!usingRotationVector && !usingFallback) {
            sensorManager?.unregisterListener(listener)
            trySend(defaultReading(hasHardware = false))
            close()
        }
        awaitClose {
            if (usingRotationVector || usingFallback) sensorManager?.unregisterListener(listener)
        }
    }.buffer(Channel.CONFLATED)

    private fun defaultReading(hasHardware: Boolean, heading: Float = 0f) = CompassReading(
        headingDegrees = heading,
        rawHeadingDegrees = heading,
        magneticDeclinationDegrees = 0f,
        isTrueNorth = false,
        pitchDegrees = 0f,
        rollDegrees = 0f,
        accuracy = SensorAccuracy.UNRELIABLE,
        hasCompassHardware = hasHardware,
        timestampNanos = SystemClock.elapsedRealtimeNanos(),
    )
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
