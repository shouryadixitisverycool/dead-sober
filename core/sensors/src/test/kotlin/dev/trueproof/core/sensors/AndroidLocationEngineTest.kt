package dev.trueproof.core.sensors

import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.app.Application
import android.content.Intent
import android.location.Location
import android.location.LocationManager
import android.location.LocationManager.FUSED_PROVIDER
import android.location.LocationManager.GPS_PROVIDER
import android.location.LocationManager.NETWORK_PROVIDER
import android.location.LocationManager.PASSIVE_PROVIDER
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import app.cash.turbine.test
import dev.trueproof.core.model.GeoPoint
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@ConscryptMode(ConscryptMode.Mode.OFF)
class AndroidLocationEngineTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val permissions = shadowOf(app)
    private val providers = shadowOf(app.getSystemService(LocationManager::class.java))

    @Test
    fun `demo location emits immediately without permission or a provider listener`() = runTest {
        permissions.denyPermissions(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)
        val engine = AndroidLocationEngine(app)
        assertFalse(engine.hasLocationPermission())
        assertNull(engine.getLastKnownLocation())

        engine.locations.test {
            runCurrent()
            expectNoEvents()
            val first = GeoPoint(51.5, -0.12, 10.0)
            engine.setSimulatedLocation(first)
            val reading = awaitItem()
            assertEquals(first, reading.point)
            assertEquals("demo", reading.provider)
            assertTrue(reading.isSimulated)
            assertEquals(reading, engine.getLastKnownLocation())

            val second = GeoPoint(40.0, -74.0)
            engine.setSimulatedLocation(second)
            assertEquals(second, awaitItem().point)
            assertNoLiveRequests()

            engine.setSimulatedLocation(null)
            runCurrent()
            expectNoEvents()
            assertNull(engine.getLastKnownLocation())
        }
    }

    @Test
    fun `coarse permission is enough for location but does not register GPS`() = runTest {
        permissions.denyPermissions(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)
        permissions.grantPermissions(ACCESS_COARSE_LOCATION)
        enable(GPS_PROVIDER, NETWORK_PROVIDER)
        providers.setProviderEnabled(FUSED_PROVIDER, false)
        cache(fix(NETWORK_PROVIDER, latitude = 52.0))

        val engine = AndroidLocationEngine(app)
        assertTrue(engine.hasLocationPermission())
        engine.locations.test {
            assertEquals(NETWORK_PROVIDER, awaitItem().provider)
            assertTrue(providers.getLocationRequests(GPS_PROVIDER).isEmpty())
            assertEquals(1, providers.getLocationRequests(NETWORK_PROVIDER).size)
        }
        assertNoLiveRequests()
    }

    @Test
    fun `last known location favors accuracy among recent fixes across all providers`() = runTest {
        permissions.grantPermissions(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)
        enable(GPS_PROVIDER, NETWORK_PROVIDER, FUSED_PROVIDER)
        cache(fix(GPS_PROVIDER, ageMillis = 180_000, accuracyMeters = 1f))
        cache(fix(FUSED_PROVIDER, ageMillis = 1_000, accuracyMeters = 20f))
        cache(fix(NETWORK_PROVIDER, accuracyMeters = 60f))
        cache(
            fix(PASSIVE_PROVIDER, ageMillis = 6_000, accuracyMeters = 8f).apply {
                altitude = 17.0
                speed = 3f
            },
        )

        val engine = AndroidLocationEngine(app)
        val cached = requireNotNull(engine.getLastKnownLocation())
        assertEquals(PASSIVE_PROVIDER, cached.provider)
        assertEquals(8f, cached.accuracyMeters, 0f)
        assertEquals(17.0, cached.point.altitudeMeters)
        assertEquals(3f, cached.speedMetersPerSecond)

        engine.locations.test {
            assertEquals(cached, awaitItem())
            val request = providers.getLocationRequests(FUSED_PROVIDER).single()
            assertEquals(2_000L, request.intervalMillis)
            assertEquals(3f, request.minUpdateDistanceMeters, 0f)
            assertTrue(providers.getLocationRequests(GPS_PROVIDER).isEmpty())
            providers.simulateLocation(fix(FUSED_PROVIDER, latitude = 48.0))
            shadowOf(Looper.getMainLooper()).idle()
            val live = awaitItem()
            assertEquals(FUSED_PROVIDER, live.provider)
            assertEquals(48.0, live.point.latitude, 0.0)
            assertFalse(live.isSimulated)
        }
        assertNoLiveRequests()
    }

    @Test
    fun `provider changes fall back from fused to GPS and demo mode releases requests`() = runTest {
        permissions.grantPermissions(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)
        enable(GPS_PROVIDER, FUSED_PROVIDER, NETWORK_PROVIDER)
        val engine = AndroidLocationEngine(app)
        engine.locations.test {
            runCurrent()
            assertEquals(1, providers.getLocationRequests(FUSED_PROVIDER).size)

            providers.setProviderEnabled(FUSED_PROVIDER, false)
            announceProviderChange()
            assertTrue(providers.getLocationRequests(FUSED_PROVIDER).isEmpty())
            assertEquals(1, providers.getLocationRequests(GPS_PROVIDER).size)

            providers.setProviderEnabled(FUSED_PROVIDER, true)
            announceProviderChange()
            assertEquals(1, providers.getLocationRequests(FUSED_PROVIDER).size)
            assertTrue(providers.getLocationRequests(GPS_PROVIDER).isEmpty())

            engine.setSimulatedLocation(GeoPoint(1.0, 2.0))
            assertTrue(awaitItem().isSimulated)
            assertNoLiveRequests()
        }
    }

    @Test
    fun `granting permission after collection starts immediately activates live updates`() = runTest {
        permissions.denyPermissions(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)
        enable(FUSED_PROVIDER, GPS_PROVIDER, NETWORK_PROVIDER)
        cache(fix(FUSED_PROVIDER, latitude = 40.73))
        val engine = AndroidLocationEngine(app)

        engine.locations.test {
            runCurrent()
            expectNoEvents()
            assertNoLiveRequests()

            permissions.grantPermissions(ACCESS_FINE_LOCATION)
            assertTrue(engine.hasLocationPermission())
            runCurrent()

            val cached = awaitItem()
            assertEquals(40.73, cached.point.latitude, 0.0)
            assertEquals(1, providers.getLocationRequests(FUSED_PROVIDER).size)

            providers.simulateLocation(fix(FUSED_PROVIDER, latitude = 40.74))
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(40.74, awaitItem().point.latitude, 0.0)
        }
        assertNoLiveRequests()
    }

    private fun assertNoLiveRequests() {
        for (provider in listOf(GPS_PROVIDER, FUSED_PROVIDER, NETWORK_PROVIDER, PASSIVE_PROVIDER)) {
            assertTrue(providers.getLocationRequests(provider).isEmpty())
        }
    }

    @Suppress("DEPRECATION")
    private fun cache(location: Location) {
        providers.setLastKnownLocation(requireNotNull(location.provider), location)
    }

    private fun enable(vararg names: String) {
        providers.setLocationEnabled(true)
        names.forEach { providers.setProviderEnabled(it, true) }
    }

    private fun announceProviderChange() {
        app.sendBroadcast(Intent(LocationManager.PROVIDERS_CHANGED_ACTION))
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun fix(
        name: String,
        ageMillis: Long = 0,
        accuracyMeters: Float = 12f,
        latitude: Double = 51.0,
    ): Location = Location(name).apply {
        this.latitude = latitude
        longitude = -0.1
        accuracy = accuracyMeters
        time = System.currentTimeMillis() - ageMillis
    }
}
