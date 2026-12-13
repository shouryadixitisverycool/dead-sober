package dev.trueproof.feature.compass

import androidx.lifecycle.viewModelScope
import app.cash.turbine.test
import dev.trueproof.core.model.CompassEngine
import dev.trueproof.core.model.CompassReading
import dev.trueproof.core.model.DataFreshness
import dev.trueproof.core.model.DemoCity
import dev.trueproof.core.model.DistanceUnit
import dev.trueproof.core.model.GeoMath
import dev.trueproof.core.model.GeoPoint
import dev.trueproof.core.model.HapticGuidanceController
import dev.trueproof.core.model.HapticIntensity
import dev.trueproof.core.model.LocationEngine
import dev.trueproof.core.model.LocationReading
import dev.trueproof.core.model.OfflinePackManager
import dev.trueproof.core.model.OfflineRegionPack
import dev.trueproof.core.model.OfflineStorageStats
import dev.trueproof.core.model.OpeningStatus
import dev.trueproof.core.model.Poi
import dev.trueproof.core.model.PoiCategory
import dev.trueproof.core.model.PoiQueryResult
import dev.trueproof.core.model.PoiRepository
import dev.trueproof.core.model.PreferencesRepository
import dev.trueproof.core.model.RankedPoi
import dev.trueproof.core.model.SensorAccuracy
import dev.trueproof.core.model.SyncProgress
import dev.trueproof.core.model.ThemeMode
import dev.trueproof.core.model.UserPreferences
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CompassViewModelTest {
    private val compass = FakeCompass()
    private val location = FakeLocation()
    private val haptics = FakeHaptics()
    private val pois = FakePois()
    private val packs = FakePacks()
    private val prefs = FakePreferences()
    private lateinit var vm: CompassViewModel
    private val state get() = vm.uiState.value

    private fun scenario(
        active: Boolean = true,
        engine: CompassEngine = compass,
        block: suspend TestScope.() -> Unit,
    ) = runTest {
        vm = CompassViewModel(engine, location, haptics, pois, packs, prefs, StandardTestDispatcher(testScheduler))
        try {
            if (active) vm.setActive(true)
            runCurrent()
            block()
        } finally {
            vm.viewModelScope.cancel()
        }
    }

    @Test
    fun sensorsAndNetworkWaitForFirstResume() = scenario(active = false) {
        assertEquals(1, pois.seeds)
        assertEquals(0, compass.readings.subscriptionCount.value)
        assertEquals(0, location.locations.subscriptionCount.value)
        assertTrue(pois.refreshes.isEmpty())
        assertTrue(packs.prefetches.isEmpty())
        vm.setActive(true)
        runCurrent()
        assertEquals(1, compass.readings.subscriptionCount.value)
        assertEquals(1, location.locations.subscriptionCount.value)
        assertEquals(1, pois.refreshes.size)
    }

    @Test
    fun seedAndFirstFixLockNearestAndUseShortestTurnAcrossNorth() = scenario {
        vm.uiState.test {
            val initial = awaitItem()
            assertEquals(1, pois.seeds)
            assertEquals(1L, initial.target?.poi?.id)
            assertEquals(350f, initial.headingDegrees)
            assertEquals(10f, initial.targetBearingDegrees)
            assertEquals(20f, initial.relativeBearingDegrees)
            assertFalse(initial.isTargetRevealed)
            assertEquals(origin, compass.declination)
            assertEquals(listOf(origin to false), pois.refreshes)
            assertEquals(listOf(origin), packs.prefetches)
            compass.turn(378f)
            runCurrent()
            assertEquals(-8f, awaitItem().relativeBearingDegrees)
        }
    }

    @Test
    fun dialTakesShortPathAcrossBothSeamsAfterMultipleTurns() {
        assertEquals(361f, nextDialAngle(359f, 1f))
        assertEquals(-1f, nextDialAngle(1f, 359f))
        assertEquals(901f, nextDialAngle(899f, -179f))
        assertEquals(-901f, nextDialAngle(-899f, 179f))
    }

    @Test
    fun stepperWrapsBothWaysAndEachNewTargetStartsHidden() = scenario {
        vm.uiState.test {
            awaitItem()
            vm.toggleReveal()
            assertTrue(awaitItem().isTargetRevealed)
            assertEquals(1, haptics.reveals)
            vm.toggleReveal()
            assertFalse(awaitItem().isTargetRevealed)
            assertEquals(1, haptics.reveals)
            vm.toggleReveal()
            assertTrue(awaitItem().isTargetRevealed)
            assertEquals(2, haptics.reveals)
            assertEquals(1, haptics.mysteryHides)
            vm.selectPreviousTarget()
            val previous = awaitItem()
            assertEquals(2L, previous.target?.poi?.id)
            assertFalse(previous.isTargetRevealed)
            vm.selectNextTarget()
            assertEquals(1L, awaitItem().target?.poi?.id)
            vm.selectNextTarget()
            assertEquals(2L, awaitItem().target?.poi?.id)
            vm.selectTarget(1)
            assertEquals(1L, awaitItem().target?.poi?.id)
            vm.selectTarget(404)
            expectNoEvents()
            assertEquals(3, haptics.targetSteps)
            assertEquals(1, haptics.categories)
            assertEquals(1, haptics.mysteryHides)
            assertEquals(0, haptics.softTaps)
        }
    }

    @Test
    fun singleSpotHasNoStepperFeedback() = scenario {
        pois.spots.value = listOf(spot(1, 80.0))
        runCurrent()
        vm.selectNextTarget()
        vm.selectPreviousTarget()
        assertEquals(0, haptics.targetSteps)
    }

    @Test
    fun reorderedResultsKeepLockAndRevealUntilSpotDisappears() = scenario {
        vm.selectTarget(2)
        vm.toggleReveal()
        pois.spots.value = listOf(spot(2, 61.0), spot(1, 90.0))
        runCurrent()
        assertEquals(0, state.targetIndex)
        assertTrue(state.isTargetRevealed)
        pois.spots.value = listOf(spot(1, 90.0))
        runCurrent()
        assertFalse(state.isTargetRevealed)
        assertEquals(1L, state.target?.poi?.id)
    }

    @Test
    fun distanceTogglePersistsBothDirections() = scenario {
        vm.toggleDistanceUnit()
        runCurrent()
        assertEquals(DistanceUnit.METRIC, prefs.preferences.value.distanceUnit)
        vm.toggleDistanceUnit()
        runCurrent()
        assertEquals(DistanceUnit.IMPERIAL, prefs.preferences.value.distanceUnit)
        assertEquals(DistanceUnit.IMPERIAL, state.preferences.distanceUnit)
        assertEquals(2, haptics.unitToggles)
        assertEquals(0, haptics.softTaps)
    }

    @Test
    fun alignmentEntersAtEightAndHoldsThroughTwelveDegrees() = scenario {
        // Both spots are at 10 degrees.
        compass.turn(1.9f)
        runCurrent()
        assertFalse(state.isAligned)
        for (degrees in listOf(2f, 2.1f, 1.9f, 2.1f, 358f, 18f, 18.1f, 22f)) {
            compass.turn(degrees)
            runCurrent()
            assertTrue(state.isAligned)
            assertEquals(1, haptics.locks)
        }
        compass.turn(22.1f)
        runCurrent()
        assertFalse(state.isAligned)
        compass.turn(18f)
        runCurrent()
        assertTrue(state.isAligned)
        assertEquals(2, haptics.locks)
        compass.turn(20f)
        runCurrent()
        assertTrue(state.isAligned)
        vm.selectNextTarget()
        assertFalse(state.isAligned)
        assertEquals(2, haptics.locks)
    }

    @Test
    fun cardinalDetentsCountCrossingsNotDeparturesAndReplaceOrdinaryTicks() = scenario {
        for (degrees in listOf(359f, 0f, 4f, 356f, 1f, 91f, 180f, 274f, 269f)) {
            compass.turn(degrees)
            runCurrent()
        }
        assertEquals(3, haptics.northDetents)
        assertEquals(4, haptics.cardinalDetents)
        assertEquals(0, haptics.dialTicks)
    }

    @Test
    fun bezelTicksOnLandingOrCrossingEveryNonCardinalMarkInBothDirections() = scenario {
        var ticks = 0
        for (degrees in (345 downTo 0 step 15) + (15..360 step 15)) {
            compass.turn(degrees.toFloat())
            runCurrent()
            if (degrees % 90 != 0) ticks++
            assertEquals("At $degrees degrees", ticks, haptics.dialTicks)
        }
        assertEquals(2, haptics.northDetents)
        assertEquals(6, haptics.cardinalDetents)
        for (degrees in listOf(14.9f, 15.1f, 19f, 15f, 14.9f)) {
            compass.turn(degrees)
            runCurrent()
        }
        assertEquals(ticks + 2, haptics.dialTicks)
    }

    @Test
    fun dialJitterPlaysOnceUntilMoreThanThreeDegreesAway() = scenario(active = false) {
        compass.turn(29.8f)
        vm.setActive(true)
        runCurrent()
        for (degrees in listOf(30.2f, 29.8f, 30.2f, 33f, 29.8f)) {
            compass.turn(degrees)
            runCurrent()
        }
        assertEquals(1, haptics.dialTicks)
        compass.turn(26.9f)
        runCurrent()
        compass.turn(30f)
        runCurrent()
        assertEquals(2, haptics.dialTicks)
    }

    @Test
    fun northJitterStraddlingZeroPlaysOnceUntilOutsideTheBand() = scenario {
        for (degrees in listOf(359.8f, 0.2f, 359.8f, 0.2f, 3f, 359.8f)) {
            compass.turn(degrees)
            runCurrent()
        }
        assertEquals(1, haptics.northDetents)
        compass.turn(356.9f)
        runCurrent()
        compass.turn(0.2f)
        runCurrent()
        assertEquals(2, haptics.northDetents)
        assertEquals(0, haptics.dialTicks)
    }

    @Test
    fun changingNorthReferenceResetsTheBaselineWithoutDetents() = scenario {
        compass.readings.value = compass.readings.value.copy(headingDegrees = 14f, isTrueNorth = false)
        runCurrent()
        compass.readings.value = compass.readings.value.copy(headingDegrees = 16f, isTrueNorth = true)
        runCurrent()
        assertEquals(0, haptics.northDetents)
        assertEquals(0, haptics.dialTicks)
        compass.turn(14f)
        runCurrent()
        assertEquals(1, haptics.dialTicks)
    }

    @Test
    fun newLockGetsGraceEvenInsideTheApproachConeAndGpsFixesDoNotPostponeIt() = scenario {
        advanceTimeBy(250)
        compass.turn(10f)
        runCurrent()
        assertEquals(1, haptics.locks)
        advanceTimeBy(200)
        pois.spots.value = listOf(spot(1, 37.0))
        advanceTimeBy(100)
        assertTrue(haptics.approachPulses.isEmpty())
        runCurrent()
        assertEquals(listOf(37.0), haptics.approachPulses)
        pois.spots.value = listOf(spot(1, 37.0), spot(2, 37.0))
        runCurrent()
        vm.selectNextTarget()
        advanceTimeBy(300)
        assertEquals(2, haptics.locks)
        assertEquals(listOf(37.0), haptics.approachPulses)
        runCurrent()
        assertEquals(listOf(37.0, 37.0), haptics.approachPulses)
    }

    @Test
    fun approachUsesTwentyDegreeConeAndStopsWhenTurnedAwayOrPaused() = scenario {
        // 350° to 10° across north is exactly 20°, outside the tighter lock-on cone.
        assertFalse(state.isAligned)
        advanceTimeBy(300)
        assertTrue(haptics.approachPulses.isEmpty())
        runCurrent()
        assertEquals(listOf(38.4), haptics.approachPulses)
        advanceTimeBy(1_000)
        assertTrue(haptics.approachPulses.size > 1)
        compass.turn(349.9f)
        runCurrent()
        haptics.approachPulses.clear()
        advanceTimeBy(4_000)
        compass.turn(30.1f)
        runCurrent()
        assertTrue(haptics.approachPulses.isEmpty())
        compass.turn(30f)
        advanceTimeBy(300)
        runCurrent()
        assertEquals(listOf(38.4), haptics.approachPulses)
        vm.setActive(false)
        advanceTimeBy(4_000)
        assertEquals(listOf(38.4), haptics.approachPulses)
        vm.setActive(true)
        advanceTimeBy(300)
        runCurrent()
        assertEquals(listOf(38.4, 38.4), haptics.approachPulses)
    }

    @Test
    fun approachRespectsDistanceLimitsArrivalHysteresisAndTargetLoss() = scenario {
        compass.turn(10f)
        runCurrent()
        haptics.approachPulses.clear()
        for (meters in listOf(150.01, 150.0, 25.0001, 25.0, 18.0, 45.0)) {
            pois.spots.value = listOf(spot(1, meters))
            advanceTimeBy(300)
            runCurrent()
        }
        assertTrue(state.hasArrived)
        advanceTimeBy(4_000)
        assertEquals(listOf(150.0, 25.0001), haptics.approachPulses)
        pois.spots.value = listOf(spot(1, 45.1))
        advanceTimeBy(300)
        runCurrent()
        pois.spots.value = emptyList()
        advanceTimeBy(4_000)
        assertEquals(listOf(150.0, 25.0001, 45.1), haptics.approachPulses)
    }

    @Test
    fun restoredCalibrationDialogIgnoresFirstHighReading() = scenario(active = false) {
        vm.onCalibrationSheetOpenChanged(true)
        vm.setActive(true)
        runCurrent()
        assertEquals(SensorAccuracy.HIGH, state.compassReading?.accuracy)
        assertEquals(0, haptics.calibrationCompletes)
    }

    @Test
    fun calibrationOnlyCompletesOnRisingHighAccuracyWhileOpen() = scenario {
        fun accuracy(value: SensorAccuracy) {
            compass.readings.value = compass.readings.value.copy(accuracy = value)
            runCurrent()
        }
        accuracy(SensorAccuracy.LOW)
        accuracy(SensorAccuracy.HIGH)
        vm.onCalibrationSheetOpenChanged(true)
        compass.turn(351f)
        runCurrent()
        assertEquals(0, haptics.calibrationCompletes)
        accuracy(SensorAccuracy.MEDIUM)
        accuracy(SensorAccuracy.HIGH)
        compass.turn(352f)
        runCurrent()
        assertEquals(1, haptics.calibrationCompletes)
        vm.onCalibrationSheetOpenChanged(false)
        accuracy(SensorAccuracy.LOW)
        accuracy(SensorAccuracy.HIGH)
        assertEquals(1, haptics.calibrationCompletes)
    }

    @Test
    fun arrivalHoldsThroughFortyFiveAndResetsForAnotherDoor() = scenario {
        fun distance(meters: Double) {
            pois.spots.value = listOf(spot(1, meters), spot(2, 30.0))
            runCurrent()
        }
        distance(25.1)
        assertFalse(state.hasArrived)
        for (meters in listOf(25.0, 30.0, 45.0)) {
            distance(meters)
            assertTrue(state.hasArrived)
            assertEquals(1, haptics.arrivals)
        }
        distance(45.01)
        assertFalse(state.hasArrived)
        distance(22.0)
        assertEquals(2, haptics.arrivals)
        vm.selectNextTarget()
        assertFalse(state.hasArrived)
        vm.selectPreviousTarget()
        assertTrue(state.hasArrived)
        assertEquals(3, haptics.arrivals)
    }

    @Test
    fun returningFromDemoAtSameLocationReusesLiveRefreshAnchor() = scenario {
        vm.setDemoModeEnabled(true)
        runCurrent()
        assertTrue(state.location?.isSimulated == true)
        vm.setDemoModeEnabled(false)
        runCurrent()
        assertEquals(origin, state.location?.point)
        assertEquals(1L, state.target?.poi?.id)
        assertEquals(listOf(origin to false), pois.refreshes)
        assertEquals(listOf(origin), packs.prefetches)
    }

    @Test
    fun demoNeedsNoPermissionAndDoesNotRefreshOrPrefetch() {
        location.granted = false
        prefs.preferences.value = UserPreferences(demoModeEnabled = true)
        scenario {
            assertEquals(cities.first().point, state.location?.point)
            assertEquals(cities.first().point, location.simulated)
            assertTrue(state.canSimulateHeading)
            vm.onSimulateHeadingDrag(-1f)
            runCurrent()
            assertEquals(359f, state.headingDegrees)
            assertEquals(359f, compass.simulated)
            vm.setDemoCity("second")
            runCurrent()
            assertEquals(cities.last().point, state.location?.point)
            assertEquals(359f, state.headingDegrees)
            assertTrue(pois.refreshes.isEmpty())
            assertTrue(packs.prefetches.isEmpty())
            assertNull(compass.declination)
            vm.setDemoModeEnabled(false)
            runCurrent()
            assertNull(compass.simulated)
            assertNull(location.simulated)
            assertNull(state.target)
        }
    }

    @Test
    fun dragIgnoredOnRealCompassAndEnabledWithoutHardware() = scenario {
        vm.onSimulateHeadingDrag(30f)
        assertNull(compass.simulated)
        compass.readings.value = compass.readings.value.copy(hasCompassHardware = false)
        runCurrent()
        vm.onSimulateHeadingDrag(390f)
        runCurrent()
        assertEquals(30f, state.headingDegrees)
        assertEquals(30f, compass.simulated)
    }

    @Test
    fun openNowAndCategoryRequeryWithoutNetworkRefresh() = scenario {
        vm.toggleOpenNowOnly()
        runCurrent()
        assertEquals(listOf(2L), state.nearby.map { it.poi.id })
        vm.selectCategory(PoiCategory.COFFEE)
        runCurrent()
        assertEquals(1, haptics.categories)
        assertEquals(3L, state.target?.poi?.id)
        assertEquals(PoiCategory.COFFEE, state.preferences.selectedCategory)
        assertTrue(state.preferences.openNowOnly)
        assertEquals(1, pois.refreshes.size)
    }

    @Test
    fun unchangedSpotKeepsRevealAndArrivalWhenFilterChanges() = scenario {
        pois.spots.value = listOf(spot(2, 18.0))
        runCurrent()
        vm.toggleReveal()
        vm.toggleOpenNowOnly()
        runCurrent()
        assertTrue(state.isTargetRevealed)
        assertTrue(state.hasArrived)
        assertEquals(1, haptics.arrivals)
    }

    @Test
    fun failedQueryAfterMoveClearsOldGuidanceAndArrival() = scenario {
        pois.spots.value = listOf(spot(1, 10.0))
        compass.turn(10f)
        runCurrent()
        vm.toggleReveal()
        assertTrue(state.hasArrived)
        assertTrue(state.isAligned)
        val newOrigin = GeoPoint(0.001, 0.0)
        pois.failingOrigin = newOrigin
        location.move(newOrigin)
        runCurrent()
        assertEquals(newOrigin, state.location?.point)
        assertEquals(DataFreshness.EMPTY, state.queryResult?.freshness)
        assertNull(state.target)
        assertFalse(state.hasArrived)
        assertFalse(state.isAligned)
        assertFalse(state.isTargetRevealed)
        assertTrue(state.errorMessage.orEmpty().contains("nearby"))
    }

    @Test
    fun slowFailedRefreshDoesNotBlockCachedGuidance() {
        val response = CompletableDeferred<Result<Int>>()
        pois.pendingRefresh = response
        scenario {
            assertTrue(state.isRefreshing)
            compass.turn(10f)
            runCurrent()
            assertTrue(state.isAligned)
            response.complete(Result.failure(IllegalStateException("Offline")))
            runCurrent()
            assertFalse(state.isRefreshing)
            assertEquals(1L, state.target?.poi?.id)
            assertTrue(state.errorMessage.orEmpty().contains("refresh"))
            vm.dismissError()
            assertNull(state.errorMessage)
        }
    }

    @Test
    fun refreshUsesCumulativeMovementAndRespectsWifiPreference() = scenario {
        vm.setAutoPrefetchOnWifi(false)
        runCurrent()
        location.move(GeoPoint(0.01, 0.0))
        runCurrent()
        assertEquals(1, pois.refreshes.size)
        val far = GeoPoint(0.014, 0.0)
        location.move(far)
        runCurrent()
        assertEquals(listOf(origin to false, far to false), pois.refreshes)
        assertEquals(listOf(origin), packs.prefetches)
        assertEquals(far, compass.declination)
        vm.refreshNearby()
        runCurrent()
        assertEquals(far to true, pois.refreshes.last())
    }

    @Test
    fun packFeedbackSkipsReplayedStatusCacheHitsAndRepeatedTerminalStates() {
        packs.syncProgress.value = SyncProgress.Completed(10, fromCache = false)
        scenario {
            fun progress(value: SyncProgress) {
                packs.syncProgress.value = value
                runCurrent()
            }
            progress(SyncProgress.Completed(20, fromCache = true))
            assertEquals(0, haptics.packCompletes)
            progress(SyncProgress.Downloading("Here", 0.9f, "Saving"))
            progress(SyncProgress.Completed(30, fromCache = false))
            progress(SyncProgress.Completed(31, fromCache = false))
            assertEquals(1, haptics.packCompletes)
            progress(SyncProgress.Failed("Offline", true))
            progress(SyncProgress.Failed("Still offline", false))
            assertEquals(1, haptics.errors)
            progress(SyncProgress.Idle)
            progress(SyncProgress.Failed("Offline", false))
            assertEquals(2, haptics.errors)
        }
    }

    @Test
    fun packsUseCurrentCenterAndReportProgressStorageAndDeletion() = scenario {
        vm.uiState.test {
            awaitItem()
            packs.syncProgress.value = SyncProgress.Downloading("Here", 0.5f, "Saving tiles")
            runCurrent()
            assertEquals(packs.syncProgress.value, awaitItem().syncProgress)
            for (radius in listOf(5, 15, 30)) {
                vm.downloadPack(radius)
                runCurrent()
                val pack = expectMostRecentItem().storageStats.packs.last()
                assertEquals(origin, pack.center)
                assertEquals(radius, pack.radiusKm)
            }
            vm.deletePack("15")
            runCurrent()
            assertEquals(listOf("5", "30"), awaitItem().storageStats.packs.map { it.id })
            vm.clearCache()
            runCurrent()
            assertTrue(awaitItem().storageStats.packs.isEmpty())
            assertEquals(5, haptics.softTaps)
        }
    }

    @Test
    fun permissionGrantStartsUpdatesAndRevocationDropsTarget() {
        location.granted = false
        scenario {
            assertNull(state.target)
            location.granted = true
            vm.refreshPermissions()
            runCurrent()
            assertEquals(1L, state.target?.poi?.id)
            location.granted = false
            vm.refreshPermissions()
            runCurrent()
            assertNull(state.target)
            assertNull(state.location)
        }
    }

    @Test
    fun intensityPreviewsImmediatelyAndPersistsBothSettingsEvenWhenStartingOff() {
        prefs.preferences.value = UserPreferences(hapticGuidanceEnabled = false, hapticIntensity = HapticIntensity.OFF)
        scenario {
            assertFalse(haptics.active)
            assertEquals(HapticIntensity.OFF, haptics.lastIntensity)
            assertTrue(haptics.approachPulses.isEmpty())
            val levels = listOf(HapticIntensity.SUBTLE, HapticIntensity.BALANCED, HapticIntensity.CRISP)
            for ((index, level) in levels.withIndex()) {
                vm.setHapticIntensity(level)
                assertEquals(levels.take(index + 1), haptics.intensityPreviews)
                runCurrent()
                assertEquals(level, prefs.preferences.value.hapticIntensity)
                assertTrue(prefs.preferences.value.hapticGuidanceEnabled)
                assertTrue(haptics.active)
                assertEquals(level, haptics.lastIntensity)
            }
            vm.setHapticIntensity(HapticIntensity.OFF)
            runCurrent()
            assertEquals(levels, haptics.intensityPreviews)
            assertFalse(haptics.active)
            assertEquals(HapticIntensity.OFF, haptics.lastIntensity)
            assertFalse(state.preferences.hapticGuidanceEnabled)
            assertEquals(HapticIntensity.OFF, state.preferences.hapticIntensity)
            haptics.approachPulses.clear()
            advanceTimeBy(4_000)
            assertTrue(haptics.approachPulses.isEmpty())
        }
    }

    @Test
    fun legacyToggleKeepsConfiguredStrengthOrEnablesBalancedWithoutPreview() = scenario {
        prefs.preferences.value = UserPreferences(hapticIntensity = HapticIntensity.CRISP)
        runCurrent()
        assertEquals(HapticIntensity.CRISP, haptics.lastIntensity)
        vm.setHapticGuidanceEnabled(true)
        runCurrent()
        assertEquals(HapticIntensity.CRISP, state.preferences.hapticIntensity)
        vm.setHapticGuidanceEnabled(false)
        runCurrent()
        assertEquals(HapticIntensity.OFF, haptics.lastIntensity)
        vm.setHapticGuidanceEnabled(true)
        runCurrent()
        assertEquals(HapticIntensity.BALANCED, haptics.lastIntensity)
        assertTrue(haptics.active)
        assertTrue(haptics.intensityPreviews.isEmpty())
    }

    @Test
    fun rapidOpenNowTapsFlipPersistedValueAndReportBothDirections() = scenario {
        vm.toggleOpenNowOnly()
        vm.toggleOpenNowOnly()
        runCurrent()
        assertFalse(prefs.preferences.value.openNowOnly)
        assertFalse(state.preferences.openNowOnly)
        assertEquals(listOf(true, false), haptics.switchToggles)
    }

    @Test
    fun switchesReportDirectionAndSelectionsTapOnce() = scenario {
        vm.toggleOpenNowOnly()
        runCurrent()
        vm.setOpenNowOnly(false)
        vm.setMysteryModeDefault(false)
        vm.setDynamicColorEnabled(false)
        vm.setTrueNorthEnabled(false)
        vm.setDemoModeEnabled(true)
        vm.setAutoPrefetchOnWifi(false)
        runCurrent()
        assertEquals(listOf(true, false, false, false, false, true, false), haptics.switchToggles)
        assertEquals(0, haptics.softTaps)
        vm.setThemeMode(ThemeMode.LIGHT)
        vm.setDemoCity("second")
        vm.onSoftTap()
        assertEquals(3, haptics.softTaps)
    }

    @Test
    fun settingsReachEnginesAndRevealedDefaultFollowsNextLock() = scenario {
        vm.setTrueNorthEnabled(false)
        vm.setHapticGuidanceEnabled(false)
        vm.setMysteryModeDefault(false)
        vm.setDynamicColorEnabled(false)
        vm.setThemeMode(ThemeMode.AMOLED)
        runCurrent()
        assertFalse(compass.trueNorth)
        assertFalse(haptics.active)
        assertFalse(state.preferences.dynamicColorEnabled)
        assertEquals(ThemeMode.AMOLED, state.preferences.themeMode)
        assertTrue(state.isTargetRevealed)
        vm.toggleReveal()
        vm.selectNextTarget()
        assertTrue(state.isTargetRevealed)
    }

    @Test
    fun pausingReleasesSensorFlowsAndResumeCatchesUp() = scenario {
        vm.setActive(false)
        runCurrent()
        assertEquals(0, compass.readings.subscriptionCount.value)
        assertEquals(0, location.locations.subscriptionCount.value)
        compass.turn(112f)
        vm.setActive(true)
        runCurrent()
        assertEquals(112f, state.headingDegrees)
        assertEquals(0, haptics.northDetents)
        assertEquals(0, haptics.cardinalDetents)
        assertEquals(0, haptics.dialTicks)
        assertEquals(1, pois.refreshes.size)
    }

    @Test
    fun resumeWaitsForAFreshHeadingBeforePulsingOrCheckingCrossings() {
        val delayed = object : CompassEngine by compass {
            override val readings = MutableSharedFlow<CompassReading>()
        }
        scenario(engine = delayed) {
            val sample = compass.readings.value
            delayed.readings.emit(sample)
            advanceTimeBy(301)
            assertEquals(listOf(38.4), haptics.approachPulses)
            vm.setActive(false)
            runCurrent()
            vm.setActive(true)
            advanceTimeBy(4_000)
            assertNull(state.compassReading)
            assertEquals(listOf(38.4), haptics.approachPulses)
            delayed.readings.emit(sample.copy(headingDegrees = 14f))
            advanceTimeBy(301)
            assertEquals(0, haptics.northDetents)
            assertEquals(0, haptics.dialTicks)
            assertEquals(listOf(38.4, 38.4), haptics.approachPulses)
            delayed.readings.emit(sample.copy(headingDegrees = 16f))
            runCurrent()
            assertEquals(1, haptics.dialTicks)
        }
    }
}

private val origin = GeoPoint(0.0, 0.0)
private val cities = listOf(
    DemoCity("nyc_east_village", "New York", "East Village", GeoPoint(40.73, -73.98)),
    DemoCity("second", "London", "Soho", GeoPoint(51.51, -0.13)),
)

private fun spot(id: Long, distance: Double, category: PoiCategory = PoiCategory.LIQUOR_STORE) = RankedPoi(
    Poi(id, "Spot $id", category, origin), distance, 10f,
    if (id == 1L) OpeningStatus.CLOSED else OpeningStatus.OPEN, GeoMath.walkingMinutesEstimate(distance),
)

private class FakeCompass : CompassEngine {
    override val readings = MutableStateFlow(CompassReading(350f, 350f, 0f, true, 0f, 0f, SensorAccuracy.HIGH))
    var declination: GeoPoint? = null
    var simulated: Float? = null
    var trueNorth = true
    fun turn(degrees: Float) { readings.value = readings.value.copy(headingDegrees = degrees) }
    override fun updateLocationForDeclination(point: GeoPoint) { declination = point }
    override fun setTrueNorthEnabled(enabled: Boolean) { trueNorth = enabled }
    override fun setSimulatedHeading(degrees: Float?) {
        simulated = degrees
        turn(degrees ?: 350f)
    }
}

private class FakeLocation : LocationEngine {
    var granted = true
    var simulated: GeoPoint? = null
    override val locations = MutableStateFlow(LocationReading(origin, 2f, provider = "gps", timestampEpochMs = 1))
    fun move(point: GeoPoint) { locations.value = locations.value.copy(point = point, isSimulated = simulated != null) }
    override fun getLastKnownLocation() = locations.value
    override fun hasLocationPermission() = granted
    override fun setSimulatedLocation(point: GeoPoint?) {
        simulated = point
        move(point ?: origin)
    }
}

private class FakeHaptics : HapticGuidanceController {
    var active = true
    var locks = 0
    var dialTicks = 0
    var northDetents = 0
    var cardinalDetents = 0
    val approachPulses = mutableListOf<Double>()
    var reveals = 0
    var mysteryHides = 0
    var arrivals = 0
    var categories = 0
    var targetSteps = 0
    var unitToggles = 0
    val switchToggles = mutableListOf<Boolean>()
    var softTaps = 0
    var packCompletes = 0
    var calibrationCompletes = 0
    var errors = 0
    val intensityPreviews = mutableListOf<HapticIntensity>()
    var lastIntensity: HapticIntensity? = null

    override fun setEnabled(enabled: Boolean) { active = enabled }
    override fun setIntensity(intensity: HapticIntensity) { lastIntensity = intensity }
    override fun onIntensityPreview(intensity: HapticIntensity) { intensityPreviews += intensity }
    override fun onTargetAlignedLock() { locks++ }
    override fun onDialTick() { dialTicks++ }
    override fun onCardinalDetent() = onCardinalDetent(isNorth = false)
    override fun onCardinalDetent(isNorth: Boolean) {
        if (isNorth) northDetents++ else cardinalDetents++
    }
    override fun onTargetApproachPulse(distanceMeters: Double) { approachPulses += distanceMeters }
    override fun onMysteryReveal() { reveals++ }
    override fun onMysteryHide() { mysteryHides++ }
    override fun onTargetArrived() { arrivals++ }
    override fun onCategorySelect() { categories++ }
    override fun onTargetStep() { targetSteps++ }
    override fun onUnitToggle() { unitToggles++ }
    override fun onSwitchToggle(checked: Boolean) { switchToggles += checked }
    override fun onSoftTap() { softTaps++ }
    override fun onPackDownloadComplete() { packCompletes++ }
    override fun onCalibrationComplete() { calibrationCompletes++ }
    override fun onErrorFeedback() { errors++ }
}

private class FakePreferences : PreferencesRepository {
    override val preferences = MutableStateFlow(UserPreferences())
    override suspend fun update(transform: (UserPreferences) -> UserPreferences) {
        preferences.value = transform(preferences.value)
    }
}

private class FakePois : PoiRepository {
    var seeds = 0
    var failingOrigin: GeoPoint? = null
    var pendingRefresh: CompletableDeferred<Result<Int>>? = null
    val refreshes = mutableListOf<Pair<GeoPoint, Boolean>>()
    val spots = MutableStateFlow(listOf(spot(1, 38.4), spot(2, 80.0), spot(3, 45.0, PoiCategory.COFFEE)))
    override suspend fun ensureSeedLoaded() { seeds++ }
    override fun availableDemoCities() = cities
    override fun observeNearestPois(
        origin: GeoPoint,
        category: PoiCategory,
        openNowOnly: Boolean,
        radiusMeters: Double,
        limit: Int,
    ) = spots.map { all ->
        check(origin != failingOrigin) { "Query failed" }
        val matching = all.filter { it.poi.category == category && (!openNowOnly || it.openingStatus == OpeningStatus.OPEN) }
        PoiQueryResult(matching, DataFreshness.CACHED_FRESH, false, null)
    }

    override suspend fun refreshNearby(origin: GeoPoint, radiusMeters: Double, forceNetwork: Boolean): Result<Int> {
        refreshes += origin to forceNetwork
        return pendingRefresh?.await() ?: Result.success(spots.value.size)
    }
}

private class FakePacks : OfflinePackManager {
    override val storageStats = MutableStateFlow(OfflineStorageStats(0, 0, 0, 1000, emptyList()))
    override val syncProgress = MutableStateFlow<SyncProgress>(SyncProgress.Idle)
    val prefetches = mutableListOf<GeoPoint>()
    override fun scheduleBackgroundPrefetch(origin: GeoPoint) { prefetches += origin }
    override suspend fun enforceStorageBudget(budgetMb: Int) = Unit
    override suspend fun downloadRegionPack(name: String, center: GeoPoint, radiusKm: Int): Result<OfflineRegionPack> {
        val pack = OfflineRegionPack(radiusKm.toString(), name, center, radiusKm, 5, 100, 0, 1000)
        storageStats.value = storageStats.value.copy(packs = storageStats.value.packs + pack)
        return Result.success(pack)
    }
    override suspend fun deletePack(packId: String) {
        storageStats.value = storageStats.value.copy(packs = storageStats.value.packs.filterNot { it.id == packId })
    }
    override suspend fun clearAllCachedData() {
        storageStats.value = storageStats.value.copy(packs = emptyList())
    }
}
