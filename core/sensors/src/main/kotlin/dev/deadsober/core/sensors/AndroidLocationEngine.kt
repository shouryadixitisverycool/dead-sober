package dev.deadsober.core.sensors

import android.Manifest
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import androidx.core.content.ContextCompat
import dev.deadsober.core.model.GeoPoint
import dev.deadsober.core.model.LocationEngine
import dev.deadsober.core.model.LocationReading
import kotlinx.coroutines.Dispatchers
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
import kotlinx.coroutines.flow.flowOn

@OptIn(ExperimentalCoroutinesApi::class)
class AndroidLocationEngine(context: Context) : LocationEngine {
    private val appContext = context.applicationContext
    private val manager = appContext.getSystemService(LocationManager::class.java)
    private val simulatedLocation = MutableStateFlow<LocationReading?>(null)
    private val permissionEpoch = MutableStateFlow(0)
    @Volatile
    private var lastKnownPermission = false

    override val locations: Flow<LocationReading> = combine(simulatedLocation, permissionEpoch) { reading, _ ->
        reading
    }.flatMapLatest { reading ->
        if (reading == null) liveLocations() else flowOf(reading)
    }.buffer(Channel.CONFLATED)

    override fun hasLocationPermission(): Boolean {
        val granted = hasPermission(Manifest.permission.ACCESS_FINE_LOCATION) ||
            hasPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
        if (granted && !lastKnownPermission) {
            lastKnownPermission = true
            permissionEpoch.value += 1
        } else if (!granted) {
            lastKnownPermission = false
        }
        return granted
    }

    fun refreshPermissions() {
        val granted = hasPermission(Manifest.permission.ACCESS_FINE_LOCATION) ||
            hasPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
        lastKnownPermission = granted
        permissionEpoch.value += 1
    }

    override fun getLastKnownLocation(): LocationReading? =
        simulatedLocation.value ?: bestLastKnownLocation()?.toReading()

    override fun setSimulatedLocation(point: GeoPoint?) {
        simulatedLocation.value = point?.let {
            LocationReading(
                point = it,
                accuracyMeters = 0f,
                provider = "demo",
                timestampEpochMs = System.currentTimeMillis(),
                isSimulated = true,
            )
        }
    }

    private fun hasPermission(permission: String): Boolean =
        ContextCompat.checkSelfPermission(appContext, permission) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    private fun bestLastKnownLocation(): Location? {
        val service = manager ?: return null
        if (!hasLocationPermission()) return null
        val nowElapsed = SystemClock.elapsedRealtime()
        val nowEpoch = System.currentTimeMillis()
        fun ageMillis(location: Location): Long {
            val elapsedNanos = location.elapsedRealtimeNanos
            if (elapsedNanos > 0L) {
                val elapsedMs = elapsedNanos / 1_000_000L
                if (elapsedMs > nowElapsed + MAX_FUTURE_CLOCK_SKEW_MS) return Long.MAX_VALUE / 2L
                return (nowElapsed - elapsedMs).coerceAtLeast(0L)
            }
            val fixTime = location.time
            if (fixTime <= 0L || fixTime > nowEpoch + MAX_FUTURE_CLOCK_SKEW_MS) {
                return Long.MAX_VALUE / 2L
            }
            return (nowEpoch - fixTime).coerceAtLeast(0L)
        }

        val cached = CACHED_PROVIDERS.mapNotNull { provider ->
            providerCall { service.getLastKnownLocation(provider) }
        }
        val newestAge = cached.minOfOrNull(::ageMillis) ?: return null
        // Prefer accuracy among comparably recent fixes, but never let a stale GPS fix win.
        return cached.asSequence().filter { ageMillis(it) - newestAge <= RECENT_FIX_WINDOW_MS }
            .minWithOrNull(compareBy(Location::knownAccuracy).thenBy(::ageMillis))
    }

    @SuppressLint("MissingPermission")
    private fun liveLocations(): Flow<LocationReading> = callbackFlow {
        val service = manager
        if (service == null || !hasLocationPermission()) {
            close()
            return@callbackFlow
        }
        bestLastKnownLocation()?.let { trySend(it.toReading()) }

        // Registration, provider changes and callbacks all run on the main looper.
        var activeProvider: String? = null
        var activeListener: LocationListener? = null

        fun removeActiveListener() {
            activeListener?.let { providerCall { service.removeUpdates(it) } }
            activeListener = null
            activeProvider = null
        }

        fun selectProvider() {
            for (provider in LIVE_PROVIDERS) {
                if (!hasLocationPermission()) break
                if (provider == LocationManager.GPS_PROVIDER &&
                    !hasPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                ) continue
                if (providerCall { service.isProviderEnabled(provider) } != true) continue
                if (activeProvider == provider) return

                val listener = object : LocationListener {
                    override fun onLocationChanged(location: Location) {
                        if (activeListener === this) trySend(location.toReading())
                    }

                    // Required by LocationListener on Android 26–29.
                    override fun onProviderEnabled(provider: String) = Unit
                    override fun onProviderDisabled(provider: String) = Unit

                    @Deprecated("Required until API 30")
                    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
                }
                val registered = providerCall {
                    service.requestLocationUpdates(provider, 2_000L, 3f, listener, Looper.getMainLooper())
                    true
                } == true
                if (registered) {
                    removeActiveListener()
                    activeListener = listener
                    activeProvider = provider
                    return
                }
            }
            removeActiveListener()
        }

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.action == LocationManager.PROVIDERS_CHANGED_ACTION) selectProvider()
            }
        }
        var receiverRegistered = false
        try {
            receiverRegistered = providerCall {
                ContextCompat.registerReceiver(
                    appContext,
                    receiver,
                    IntentFilter(LocationManager.PROVIDERS_CHANGED_ACTION),
                    ContextCompat.RECEIVER_NOT_EXPORTED,
                )
                true
            } == true
            selectProvider()
            awaitClose()
        } finally {
            removeActiveListener()
            if (receiverRegistered) appContext.unregisterReceiver(receiver)
        }
    }.buffer(Channel.CONFLATED).flowOn(Dispatchers.Main.immediate)

    private companion object {
        const val RECENT_FIX_WINDOW_MS = 30_000L
        const val MAX_FUTURE_CLOCK_SKEW_MS = 60_000L
        // Some devices provide fused location through LocationManager even before API 31.
        const val FUSED_PROVIDER = "fused"
        val LIVE_PROVIDERS = listOf(FUSED_PROVIDER, LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
        val CACHED_PROVIDERS = LIVE_PROVIDERS + LocationManager.PASSIVE_PROVIDER
    }
}

private inline fun <T> providerCall(block: () -> T): T? = try {
    block()
} catch (_: SecurityException) {
    null
} catch (_: IllegalArgumentException) {
    null
}

private fun Location.knownAccuracy(): Float =
    if (hasAccuracy() && accuracy.isFinite() && accuracy >= 0f) accuracy else Float.POSITIVE_INFINITY

private fun Location.toReading() = LocationReading(
    point = GeoPoint(latitude, longitude, altitude.takeIf { hasAltitude() }),
    accuracyMeters = knownAccuracy(),
    speedMetersPerSecond = speed.takeIf { hasSpeed() },
    provider = provider.orEmpty(),
    timestampEpochMs = time,
)
