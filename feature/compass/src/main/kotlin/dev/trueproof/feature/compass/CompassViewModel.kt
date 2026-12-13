package dev.trueproof.feature.compass

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dev.trueproof.core.model.CompassEngine
import dev.trueproof.core.model.CompassReading
import dev.trueproof.core.model.DataFreshness
import dev.trueproof.core.model.DistanceUnit
import dev.trueproof.core.model.GeoMath
import dev.trueproof.core.model.GeoPoint
import dev.trueproof.core.model.HapticGuidanceController
import dev.trueproof.core.model.HapticIntensity
import dev.trueproof.core.model.LocationEngine
import dev.trueproof.core.model.LocationReading
import dev.trueproof.core.model.OfflinePackManager
import dev.trueproof.core.model.PoiCategory
import dev.trueproof.core.model.PoiQueryResult
import dev.trueproof.core.model.PoiRepository
import dev.trueproof.core.model.PreferencesRepository
import dev.trueproof.core.model.SensorAccuracy
import dev.trueproof.core.model.SyncProgress
import dev.trueproof.core.model.ThemeMode
import dev.trueproof.core.model.UserPreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor

/** All guidance transitions run on the UI dispatcher, including the edges that trigger haptics. */
class CompassViewModel(
    private val compassEngine: CompassEngine,
    private val locationEngine: LocationEngine,
    private val hapticController: HapticGuidanceController,
    private val poiRepository: PoiRepository,
    private val offlinePackManager: OfflinePackManager,
    private val preferencesRepository: PreferencesRepository,
    dispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
) : ViewModel(CoroutineScope(SupervisorJob() + dispatcher)) {
    private val mutableState = MutableStateFlow(
        CompassUiState(
            demoCities = poiRepository.availableDemoCities(),
            hasLocationPermission = locationEngine.hasLocationPermission(),
            syncProgress = offlinePackManager.syncProgress.value,
        ),
    )
    val uiState: StateFlow<CompassUiState> = mutableState.asStateFlow()
    private var state: CompassUiState
        get() = mutableState.value
        set(value) { mutableState.value = value }

    private var configured = false
    private var active = false
    private var calibrationOpen = false
    private var lastDetentMark: Float? = null
    private var sensors: Job? = null
    private var query: Job? = null
    private var lastRefresh: GeoPoint? = null
    private var refreshJob: Job? = null
    private val seed = runAction("Couldn't load the demo spots.") { poiRepository.ensureSeedLoaded() }

    init {
        runAction("Couldn't read your settings.") {
            preferencesRepository.preferences.collect(::applyPreferences)
        }
        runAction("Couldn't check storage.") {
            offlinePackManager.storageStats.collect { state = state.copy(storageStats = it) }
        }
        viewModelScope.launch {
            offlinePackManager.syncProgress.collect { progress ->
                val previous = state.syncProgress
                state = state.copy(syncProgress = progress)
                if (progress is SyncProgress.Completed && !progress.fromCache &&
                    (previous !is SyncProgress.Completed || previous.fromCache)
                ) {
                    hapticController.onPackDownloadComplete()
                } else if (progress is SyncProgress.Failed && previous !is SyncProgress.Failed) {
                    hapticController.onErrorFeedback()
                }
            }
        }
    }

    private fun applyPreferences(prefs: UserPreferences) {
        val old = state.preferences
        val first = !configured
        val modeChanged = first || old.demoModeEnabled != prefs.demoModeEnabled
        val cityChanged = prefs.demoModeEnabled && old.demoCityId != prefs.demoCityId
        val categoryChanged = old.selectedCategory != prefs.selectedCategory
        hapticController.setEnabled(prefs.hapticGuidanceEnabled)
        hapticController.setIntensity(prefs.hapticIntensity)
        if (first || old.trueNorthEnabled != prefs.trueNorthEnabled) {
            compassEngine.setTrueNorthEnabled(prefs.trueNorthEnabled)
        }
        configured = true
        state = state.copy(
            preferences = prefs,
            isTargetRevealed = if (first || old.mysteryModeDefault != prefs.mysteryModeDefault) {
                !prefs.mysteryModeDefault
            } else state.isTargetRevealed,
        )
        if (modeChanged || cityChanged) {
            sensors?.cancel()
            clearLocation()
            if (modeChanged) {
                resetHeading()
                compassEngine.setSimulatedHeading(if (prefs.demoModeEnabled) 0f else null)
            }
            locationEngine.setSimulatedLocation(state.demoCity?.point)
            startSensors()
        } else {
            // An open spot can survive a filter change. Don't fire a second arrival or hide it again.
            if (categoryChanged || old.openNowOnly != prefs.openNowOnly) observeNearby(reset = categoryChanged)
            if (!old.autoPrefetchOnWifi && prefs.autoPrefetchOnWifi && !prefs.demoModeEnabled) {
                state.location?.let { prefetch(it.point) }
            }
        }
    }

    internal fun setActive(enabled: Boolean) {
        active = enabled
        if (enabled) {
            refreshPermissions()
            if (sensors == null) startSensors()
        } else {
            sensors?.cancel()
            sensors = null
            query?.cancel()
            resetHeading()
        }
    }

    private fun resetHeading() {
        lastDetentMark = null
        state = state.copy(compassReading = null, isAligned = false)
    }

    fun refreshPermissions() {
        val granted = locationEngine.hasLocationPermission()
        if (granted == state.hasLocationPermission) return
        state = state.copy(hasLocationPermission = granted)
        if (!granted) lastRefresh = null
        if (!state.preferences.demoModeEnabled) {
            sensors?.cancel()
            clearLocation()
            startSensors()
        }
    }

    private fun clearLocation() {
        query?.cancel()
        refreshJob?.cancel()
        guide(state.copy(location = null, queryResult = null, targetIndex = 0, isRefreshing = false))
    }

    private fun startSensors() {
        if (!active || !configured) return
        sensors = viewModelScope.launch {
            launch { compassEngine.readings.collect(::onReading) }
            launch { observeApproach() }
            val city = state.demoCity
            val previous = state.location?.point
            if (city != null) {
                onLocation(
                    LocationReading(
                        city.point, 0f, provider = "demo", timestampEpochMs = System.currentTimeMillis(), isSimulated = true,
                    ),
                )
            } else if (state.hasLocationPermission && !state.preferences.demoModeEnabled) {
                locationEngine.getLastKnownLocation()?.let(::onLocation)
            }
            // A changed fix already started its query in onLocation.
            if (previous != null && previous == state.location?.point) observeNearby()
            if (state.hasLocationPermission || city != null) locationEngine.locations.collect(::onLocation)
        }
    }

    private suspend fun observeApproach() {
        // Restart for a new target or lock, not every GPS fix. Frequent fixes must not starve the pulse.
        uiState.map { current ->
            current.target?.takeIf { target ->
                current.preferences.hapticGuidanceEnabled && current.compassReading != null &&
                    !current.hasArrived && target.distanceMeters > 25.0 && target.distanceMeters <= 150.0 &&
                    abs(current.relativeBearingDegrees) <= 20f
            }?.let { it.poi.id to current.isAligned }
        }.distinctUntilChanged().collectLatest { approach ->
            if (approach == null) return@collectLatest
            delay(300L) // Let the lock-on pattern finish before starting the heartbeat.
            while (active) {
                val target = state.target ?: break
                hapticController.onTargetApproachPulse(target.distanceMeters)
                delay(250)
            }
        }
    }

    private fun onLocation(reading: LocationReading) {
        if (reading.isSimulated != state.preferences.demoModeEnabled) return
        if (reading.isSimulated && reading.point != state.demoCity?.point) return
        val point = reading.point
        val moved = point != state.location?.point
        state = state.copy(location = reading)
        if (!moved) return
        observeNearby()
        if (reading.isSimulated) return
        compassEngine.updateLocationForDeclination(point)
        val previous = lastRefresh
        if (previous == null || GeoMath.haversineMeters(previous, point) > 1_500.0) {
            lastRefresh = point
            refresh(point, force = false)
            if (state.preferences.autoPrefetchOnWifi) prefetch(point)
        }
    }

    private fun observeNearby(reset: Boolean = false) {
        query?.cancel()
        if (reset) guide(state.copy(queryResult = null, targetIndex = 0))
        val origin = state.location?.point ?: return
        if (!active) return
        val prefs = state.preferences
        query = runAction("Couldn't load nearby spots. Try refreshing.") {
            seed.join()
            var receivedResult = false
            flow {
                emitAll(poiRepository.observeNearestPois(origin, prefs.selectedCategory, prefs.openNowOnly))
            }.catch { error ->
                // Until the first emission, the visible guidance belongs to the previous query.
                if (!receivedResult && error !is CancellationException) {
                    emit(PoiQueryResult(emptyList(), DataFreshness.EMPTY, false, null))
                }
                throw error
            }.collect { result ->
                receivedResult = true
                // A new GPS fix can reorder the list. Keep following the same door.
                val locked = state.target?.poi?.id
                val index = result.items.indexOfFirst { it.poi.id == locked }.coerceAtLeast(0)
                guide(state.copy(queryResult = result, targetIndex = index))
            }
        }
    }

    private fun onReading(reading: CompassReading) {
        if (!active || !reading.headingDegrees.isFinite()) return
        val previous = state.compassReading
        val next = state.copy(compassReading = reading)
        if (previous != null && previous.isTrueNorth == reading.isTrueNorth) {
            checkDetent(state.headingDegrees, next.headingDegrees)
        } else {
            lastDetentMark = null
        }
        if (calibrationOpen && !next.canSimulateHeading && previous != null &&
            previous.accuracy != SensorAccuracy.HIGH && reading.accuracy == SensorAccuracy.HIGH
        ) {
            hapticController.onCalibrationComplete()
        }
        guide(next)
    }

    private fun checkDetent(from: Float, to: Float) {
        val end = from + GeoMath.shortestAngularDeltaDegrees(from, to)
        // A fast turn can cross several marks in one sample. North takes priority, then other cardinals.
        val mark = crossedMark(from, end, 360f) ?: crossedMark(from, end, 90f) ?: crossedMark(from, end, 15f)
        if (mark != null && mark != lastDetentMark) {
            lastDetentMark = mark
            if (mark % 90f == 0f) hapticController.onCardinalDetent(isNorth = mark == 0f)
            else hapticController.onDialTick()
        }
        // Re-arm after leaving the band, including when a single sample overshoots it.
        lastDetentMark?.let {
            if (abs(GeoMath.shortestAngularDeltaDegrees(it, to)) > 3f) lastDetentMark = null
        }
    }

    fun onCalibrationSheetOpenChanged(open: Boolean) {
        calibrationOpen = open
    }

    fun onSoftTap() = hapticController.onSoftTap()

    private fun guide(next: CompassUiState) {
        val changed = state.target?.poi?.id != next.target?.poi?.id
        val wasAligned = !changed && state.isAligned
        val aligned = next.target != null && next.compassReading != null &&
            abs(next.relativeBearingDegrees) <= if (wasAligned) 12f else 8f
        val wasArrived = !changed && state.hasArrived
        val arrived = next.target?.distanceMeters?.let { it <= if (wasArrived) 45.0 else 25.0 } ?: false
        if (aligned && !wasAligned) hapticController.onTargetAlignedLock()
        if (arrived && !wasArrived) hapticController.onTargetArrived()
        state = if (changed || aligned != next.isAligned || arrived != next.hasArrived) {
            next.copy(
                isTargetRevealed = if (changed) !next.preferences.mysteryModeDefault else next.isTargetRevealed,
                isAligned = aligned,
                hasArrived = arrived,
            )
        } else next
    }

    fun selectNextTarget() = step(1)
    fun selectPreviousTarget() = step(-1)

    private fun step(delta: Int) {
        val count = state.nearby.size
        if (count <= 1) return
        hapticController.onTargetStep()
        guide(state.copy(targetIndex = (state.targetIndex + delta).mod(count)))
    }

    fun selectTarget(poiId: Long) {
        val index = state.nearby.indexOfFirst { it.poi.id == poiId }
        if (index < 0) return
        hapticController.onCategorySelect()
        guide(state.copy(targetIndex = index))
    }

    fun toggleReveal() {
        if (state.target == null) return
        state = state.copy(isTargetRevealed = !state.isTargetRevealed)
        if (state.isTargetRevealed) hapticController.onMysteryReveal() else hapticController.onMysteryHide()
    }

    /** Absolute simulated heading, in degrees clockwise from north. */
    fun onSimulateHeadingDrag(degrees: Float) {
        if (!state.canSimulateHeading || !degrees.isFinite()) return
        val heading = GeoMath.normalizeAngle360(degrees)
        val reading = state.compassReading ?: CompassReading(0f, 0f, 0f, false, 0f, 0f, SensorAccuracy.HIGH)
        onReading(reading.copy(headingDegrees = heading, rawHeadingDegrees = heading))
        compassEngine.setSimulatedHeading(heading)
    }

    fun selectCategory(category: PoiCategory) {
        hapticController.onCategorySelect()
        update { it.copy(selectedCategory = category) }
    }

    fun toggleDistanceUnit() {
        hapticController.onUnitToggle()
        update {
            it.copy(distanceUnit = if (it.distanceUnit == DistanceUnit.IMPERIAL) DistanceUnit.METRIC else DistanceUnit.IMPERIAL)
        }
    }

    fun setHapticIntensity(intensity: HapticIntensity) {
        if (intensity != HapticIntensity.OFF) hapticController.onIntensityPreview(intensity)
        update { it.copy(hapticIntensity = intensity, hapticGuidanceEnabled = intensity != HapticIntensity.OFF) }
    }

    fun setHapticGuidanceEnabled(enabled: Boolean) = update {
        val intensity = when {
            !enabled -> HapticIntensity.OFF
            it.hapticGuidanceEnabled && it.hapticIntensity != HapticIntensity.OFF -> it.hapticIntensity
            else -> HapticIntensity.BALANCED
        }
        it.copy(hapticGuidanceEnabled = enabled, hapticIntensity = intensity)
    }

    fun setThemeMode(mode: ThemeMode) {
        onSoftTap()
        update { it.copy(themeMode = mode) }
    }

    fun setDemoCity(id: String) {
        onSoftTap()
        update { it.copy(demoCityId = id) }
    }

    fun toggleOpenNowOnly() {
        runAction("Couldn't save that setting.") {
            var enabled = false
            preferencesRepository.update {
                enabled = !it.openNowOnly
                it.copy(openNowOnly = enabled)
            }
            hapticController.onSwitchToggle(enabled)
        }
    }

    fun setOpenNowOnly(enabled: Boolean) = switch(enabled) { it.copy(openNowOnly = enabled) }
    fun setDynamicColorEnabled(enabled: Boolean) = switch(enabled) { it.copy(dynamicColorEnabled = enabled) }
    fun setMysteryModeDefault(enabled: Boolean) = switch(enabled) { it.copy(mysteryModeDefault = enabled) }
    fun setTrueNorthEnabled(enabled: Boolean) = switch(enabled) { it.copy(trueNorthEnabled = enabled) }
    fun setDemoModeEnabled(enabled: Boolean) = switch(enabled) { it.copy(demoModeEnabled = enabled) }
    fun setAutoPrefetchOnWifi(enabled: Boolean) = switch(enabled) { it.copy(autoPrefetchOnWifi = enabled) }

    private fun switch(enabled: Boolean, transform: (UserPreferences) -> UserPreferences) {
        hapticController.onSwitchToggle(enabled)
        update(transform)
    }

    private fun update(transform: (UserPreferences) -> UserPreferences) {
        runAction("Couldn't save that setting.") { preferencesRepository.update(transform) }
    }

    fun refreshNearby() {
        val point = state.location?.point ?: return
        onSoftTap()
        refresh(point, force = true)
    }

    private fun refresh(point: GeoPoint, force: Boolean) {
        refreshJob?.cancel()
        refreshJob = runAction("Couldn't refresh nearby spots. Check your connection.") {
            state = state.copy(isRefreshing = true)
            try {
                poiRepository.refreshNearby(point, forceNetwork = force).getOrThrow()
                if (force && query?.isActive != true) observeNearby()
            } finally {
                // A cancelled request must not clear its replacement's progress indicator.
                if (currentCoroutineContext().isActive) state = state.copy(isRefreshing = false)
            }
        }
    }

    private fun prefetch(point: GeoPoint) {
        runAction("Couldn't schedule a Wi-Fi update.") { offlinePackManager.scheduleBackgroundPrefetch(point) }
    }

    fun downloadPack(radiusKm: Int) {
        val point = state.location?.point ?: return
        if (radiusKm !in listOf(5, 15, 30) || state.isDownloading) return
        onSoftTap()
        val name = state.demoCity?.name ?: "%.3f, %.3f".format(java.util.Locale.US, point.latitude, point.longitude)
        runAction("Couldn't save this area. Check your connection and try again.") {
            state = state.copy(isDownloading = true, errorMessage = null)
            try {
                offlinePackManager.downloadRegionPack(name, point, radiusKm).getOrThrow()
            } finally {
                state = state.copy(isDownloading = false)
            }
        }
    }

    fun deletePack(packId: String) {
        onSoftTap()
        runAction("Couldn't delete that pack.") { offlinePackManager.deletePack(packId) }
    }

    fun clearCache() {
        onSoftTap()
        runAction("Couldn't clear the cache.") { offlinePackManager.clearAllCachedData() }
    }

    fun dismissError() { state = state.copy(errorMessage = null) }

    private fun runAction(message: String, block: suspend () -> Unit) = viewModelScope.launch {
        try {
            block()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            state = state.copy(errorMessage = message)
        }
    }

    companion object {
        fun factory(
            compassEngine: CompassEngine,
            locationEngine: LocationEngine,
            hapticController: HapticGuidanceController,
            poiRepository: PoiRepository,
            offlinePackManager: OfflinePackManager,
            preferencesRepository: PreferencesRepository,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                CompassViewModel(
                    compassEngine, locationEngine, hapticController, poiRepository, offlinePackManager, preferencesRepository,
                )
            }
        }
    }
}

// Count landing on a mark, not leaving it, in either direction along the unwrapped arc.
private fun crossedMark(from: Float, end: Float, step: Float): Float? {
    val mark = if (end > from) floor(end / step) * step else ceil(end / step) * step
    val crossed = if (end > from) mark > from else mark < from
    return if (crossed) GeoMath.normalizeAngle360(mark) else null
}
