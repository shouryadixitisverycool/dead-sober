package dev.trueproof.core.sensors

import android.content.Context
import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.hardware.SensorManager
import androidx.test.core.app.ApplicationProvider
import app.cash.turbine.test
import dev.trueproof.core.model.GeoMath.normalizeAngle360
import dev.trueproof.core.model.GeoPoint
import dev.trueproof.core.model.SensorAccuracy
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.robolectric.shadows.SensorEventBuilder
import org.robolectric.shadows.ShadowSensor
import kotlin.math.cos
import kotlin.math.sin

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@ConscryptMode(ConscryptMode.Mode.OFF)
class AndroidCompassEngineTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val sensors = shadowOf(context.getSystemService(SensorManager::class.java))

    @Test
    fun `missing hardware emits a safe reading and still supports demo headings`() = runTest {
        val engine = AndroidCompassEngine(context)
        engine.readings.test {
            val default = awaitItem()
            assertFalse(default.hasCompassHardware)
            assertFalse(default.isTrueNorth)
            assertEquals(0f, default.headingDegrees, 0f)
            assertEquals(SensorAccuracy.UNRELIABLE, default.accuracy)

            engine.setSimulatedHeading(-1f)
            val demo = awaitItem()
            assertEquals(359f, demo.headingDegrees, 0f)
            assertEquals(359f, demo.rawHeadingDegrees, 0f)
            assertEquals(SensorAccuracy.HIGH, demo.accuracy)
            assertFalse(demo.hasCompassHardware)

            engine.setSimulatedHeading(721f)
            assertEquals(1f, awaitItem().headingDegrees, 0f)
            engine.setSimulatedHeading(null)
            assertFalse(awaitItem().hasCompassHardware)
        }
    }

    @Test
    fun `demo mode unregisters live sensors and clearing it resumes live readings`() = runTest {
        val rotation = addSensor(Sensor.TYPE_ROTATION_VECTOR)
        val engine = AndroidCompassEngine(context)
        engine.setSimulatedHeading(92f)
        engine.readings.test {
            assertEquals(92f, awaitItem().headingDegrees, 0f)
            assertTrue(sensors.listeners.isEmpty())

            engine.setSimulatedHeading(null)
            runCurrent()
            sendRotation(rotation)
            assertEquals(0f, awaitItem().headingDegrees, 0f)
            assertEquals(1, sensors.listeners.size)

            engine.setSimulatedHeading(48f)
            assertEquals(48f, awaitItem().headingDegrees, 0f)
            assertTrue(sensors.listeners.isEmpty())

            engine.setSimulatedHeading(null)
            runCurrent()
            assertEquals(1, sensors.listeners.size)
        }
        assertTrue(sensors.listeners.isEmpty())
    }

    @Test
    fun `declination changes reissue the current reading without a sensor callback`() = runTest {
        val rotation = addSensor(Sensor.TYPE_ROTATION_VECTOR)
        val engine = AndroidCompassEngine(context)
        engine.readings.test {
            runCurrent()
            sendRotation(rotation)
            val magnetic = awaitItem()
            assertFalse(magnetic.isTrueNorth)

            for (point in listOf(GeoPoint(37.78, -122.41, 12.0), GeoPoint(42.36, -71.06))) {
                engine.updateLocationForDeclination(point)
                val corrected = awaitItem()
                val declination = GeomagneticField(
                    point.latitude.toFloat(),
                    point.longitude.toFloat(),
                    (point.altitudeMeters ?: 0.0).toFloat(),
                    System.currentTimeMillis(),
                ).declination
                assertTrue(corrected.isTrueNorth)
                assertEquals(declination, corrected.magneticDeclinationDegrees, 0.001f)
                assertEquals(normalizeAngle360(declination), corrected.headingDegrees, 0.001f)
                assertEquals(magnetic.rawHeadingDegrees, corrected.rawHeadingDegrees, 0f)
            }

            engine.setTrueNorthEnabled(false)
            assertEquals(magnetic, awaitItem())
        }
    }

    @Test
    fun `tilting through 45 and 90 degrees does not flip the rotation vector heading`() = runTest {
        val rotation = addSensor(Sensor.TYPE_ROTATION_VECTOR)
        val engine = AndroidCompassEngine(context)
        engine.readings.test {
            runCurrent()
            val yaw = Math.toRadians(-90.0) / 2.0
            for ((index, tilt) in listOf(0.0, 40.0, 50.0, 89.0, 90.0, 110.0).withIndex()) {
                val pitch = Math.toRadians(tilt) / 2.0
                send(
                    rotation,
                    (index + 1) * 20_000_000L,
                    (cos(yaw) * sin(pitch)).toFloat(),
                    (sin(yaw) * sin(pitch)).toFloat(),
                    (sin(yaw) * cos(pitch)).toFloat(),
                    (cos(yaw) * cos(pitch)).toFloat(),
                )
                val reading = awaitItem()
                assertEquals(90f, reading.rawHeadingDegrees, 0.001f)
                assertEquals(-tilt.toFloat(), reading.pitchDegrees, 0.001f)
            }
        }
    }

    @Test
    fun `accelerometer and magnetometer fallback emits only after both samples and tracks accuracy`() = runTest {
        val gravity = addSensor(Sensor.TYPE_ACCELEROMETER)
        val magnetic = addSensor(Sensor.TYPE_MAGNETIC_FIELD)
        AndroidCompassEngine(context).readings.test {
            runCurrent()
            val listener = sensors.listeners.single()
            assertTrue(sensors.hasListener(listener, gravity))
            assertTrue(sensors.hasListener(listener, magnetic))
            send(gravity, 10_000_000L, 0f, 0f, 9.81f)
            expectNoEvents()
            send(magnetic, 20_000_000L, 0f, 30f, 0f)
            assertEquals(0f, awaitItem().rawHeadingDegrees, 0.001f)

            for ((status, expected) in listOf(
                SensorManager.SENSOR_STATUS_ACCURACY_LOW to SensorAccuracy.LOW,
                SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM to SensorAccuracy.MEDIUM,
                SensorManager.SENSOR_STATUS_ACCURACY_HIGH to SensorAccuracy.HIGH,
                SensorManager.SENSOR_STATUS_UNRELIABLE to SensorAccuracy.UNRELIABLE,
            )) {
                listener.onAccuracyChanged(magnetic, status)
                assertEquals(expected, awaitItem().accuracy)
            }
        }
        assertTrue(sensors.listeners.isEmpty())
    }

    @Test
    fun `failed registration reports unavailable hardware`() = runTest {
        addSensor(Sensor.TYPE_ROTATION_VECTOR)
        addSensor(Sensor.TYPE_ACCELEROMETER)
        addSensor(Sensor.TYPE_MAGNETIC_FIELD)
        sensors.setForceListenersToFail(true)
        AndroidCompassEngine(context).readings.test {
            assertFalse(awaitItem().hasCompassHardware)
        }
        assertTrue(sensors.listeners.isEmpty())
    }

    @Test
    fun `malformed future or negative timestamps are dropped without freezing live readings`() = runTest {
        val rotation = addSensor(Sensor.TYPE_ROTATION_VECTOR)
        val engine = AndroidCompassEngine(context)
        engine.readings.test {
            runCurrent()
            send(rotation, -50L, 0f, 0f, 0f, 1f)
            send(rotation, Long.MAX_VALUE, 0f, 0f, 0f, 1f)
            expectNoEvents()

            send(rotation, 20_000_000L, 0f, 0f, 0f, 1f)
            assertEquals(0f, awaitItem().headingDegrees, 0.001f)

            send(rotation, Long.MAX_VALUE, 0f, 0f, 0.7071f, 0.7071f)
            expectNoEvents()

            val yaw = Math.toRadians(-90.0) / 2.0
            send(rotation, 40_000_000L, 0f, 0f, sin(yaw).toFloat(), cos(yaw).toFloat())
            assertEquals(90f, awaitItem().rawHeadingDegrees, 0.1f)
        }
    }

    private fun addSensor(type: Int): Sensor = ShadowSensor.newInstance(type).also(sensors::addSensor)

    private fun sendRotation(sensor: Sensor) = send(sensor, 20_000_000L, 0f, 0f, 0f, 1f)

    private fun send(sensor: Sensor, timestamp: Long, vararg values: Float) {
        val event = SensorEventBuilder.newBuilder().setSensor(sensor).setTimestamp(timestamp).setValues(values).build()
        sensors.sendSensorEventToListeners(event, sensor)
    }
}
