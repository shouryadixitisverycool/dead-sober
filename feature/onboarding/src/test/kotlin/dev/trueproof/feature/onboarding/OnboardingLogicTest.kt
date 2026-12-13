package dev.trueproof.feature.onboarding

import dev.trueproof.core.model.DemoCity
import dev.trueproof.core.model.DistanceUnit
import dev.trueproof.core.model.GeoPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OnboardingLogicTest {

    private val cities = listOf(
        DemoCity("nyc_east_village", "NYC East Village", "", GeoPoint(40.7265, -73.9815)),
        DemoCity("london_soho", "London Soho", "", GeoPoint(51.5136, -0.1365)),
    )

    @Test
    fun `primary action advances until the last page`() {
        for (page in 0 until OnboardingPage.LastIndex) {
            assertEquals(PrimaryAction.Advance, primaryActionFor(page, hasLocationPermission = false))
            assertEquals(PrimaryAction.Advance, primaryActionFor(page, hasLocationPermission = true))
        }
    }

    @Test
    fun `last page asks for permission, then finishes once granted`() {
        val last = OnboardingPage.LastIndex
        assertEquals(PrimaryAction.RequestPermission, primaryActionFor(last, hasLocationPermission = false))
        assertEquals(PrimaryAction.FinishLive, primaryActionFor(last, hasLocationPermission = true))
    }

    @Test
    fun `labels match the action and shrink on narrow phones`() {
        assertEquals("Show me how", primaryActionLabel(0, PrimaryAction.Advance))
        assertEquals("Next", primaryActionLabel(1, PrimaryAction.Advance))
        assertEquals("Allow location & start", primaryActionLabel(3, PrimaryAction.RequestPermission))
        assertEquals("Allow location", primaryActionLabel(3, PrimaryAction.RequestPermission, compact = true))
        assertEquals("Point me there", primaryActionLabel(3, PrimaryAction.FinishLive, compact = true))
    }

    @Test
    fun `back and skip visibility`() {
        assertFalse(canGoBack(0))
        assertTrue(canGoBack(1))
        assertTrue(canSkip(0))
        assertTrue(canSkip(OnboardingPage.LastIndex - 1))
        assertFalse(canSkip(OnboardingPage.LastIndex))
    }

    @Test
    fun `permanently denied location sends people to settings`() {
        val last = OnboardingPage.LastIndex
        assertEquals(PrimaryAction.OpenSettings, primaryActionFor(last, hasLocationPermission = false, locationPermanentlyDenied = true))
        // A grant (say, after a trip to settings) beats a stale denied flag.
        assertEquals(PrimaryAction.FinishLive, primaryActionFor(last, hasLocationPermission = true, locationPermanentlyDenied = true))
        // Earlier pages are unaffected.
        assertEquals(PrimaryAction.Advance, primaryActionFor(1, hasLocationPermission = false, locationPermanentlyDenied = true))
        assertEquals("Open settings", primaryActionLabel(last, PrimaryAction.OpenSettings))
        assertEquals("Open settings", primaryActionLabel(last, PrimaryAction.OpenSettings, compact = true))
    }

    @Test
    fun `launch eyebrow follows permission state`() {
        assertEquals("LAST STEP", launchEyebrow(hasLocationPermission = false, locationPermanentlyDenied = false))
        assertEquals("LOCATION IS OFF", launchEyebrow(hasLocationPermission = false, locationPermanentlyDenied = true))
        assertEquals("YOU'RE ALL SET", launchEyebrow(hasLocationPermission = true, locationPermanentlyDenied = true))
    }

    @Test
    fun `demo city keeps a valid pick, falls back to the first, and is null when there are none`() {
        assertEquals("london_soho", resolveDemoCity(cities, "london_soho")?.id)
        assertEquals("nyc_east_village", resolveDemoCity(cities, "atlantis")?.id)
        assertNull(resolveDemoCity(emptyList(), "nyc_east_village"))
    }

    @Test
    fun `touch angle is compass style, zero up and clockwise`() {
        assertEquals(0f, angleFromCenterDegrees(0f, -10f), 0.01f)
        assertEquals(90f, angleFromCenterDegrees(10f, 0f), 0.01f)
        assertEquals(180f, angleFromCenterDegrees(0f, 10f), 0.01f)
        assertEquals(270f, angleFromCenterDegrees(-10f, 0f), 0.01f)
        assertEquals(45f, angleFromCenterDegrees(10f, -10f), 0.01f)
        assertEquals(0f, angleFromCenterDegrees(0f, 0f), 0.01f)
    }

    @Test
    fun `needle takes the short way across north`() {
        // At 350, a finger at 10 should move the needle +20, not -340.
        assertEquals(370f, nextNeedleAngle(350f, 10f), 0.01f)
        // Unbounded angles keep accumulating after several turns.
        assertEquals(710f, nextNeedleAngle(730f, 350f), 0.01f)
        assertEquals(-30f, nextNeedleAngle(10f, 330f), 0.01f)
    }

    @Test
    fun `aiming at 24 from 380 stays on the same winding`() {
        // 380 is 20 on the dial. The old code stored rest as 24 and swayed the needle 356 degrees back.
        assertEquals(384f, nextNeedleAngle(380f, 24f), 0.01f)

        val dial = CompassDialState(target = 0f)
        // Drag clockwise once round and past north: 90, 180, 270, 350, then 20 and 24.
        listOf(90f, 180f, 270f, 350f, 20f, 24f).forEach { dial.retarget(it) }
        assertEquals(384f, dial.rest, 0.01f)
        val (high, low) = dial.swayTargets()
        assertEquals(388f, high, 0.01f)
        assertEquals(380f, low, 0.01f)
    }

    @Test
    fun `accessibility nudges turn the same aim the gestures use`() {
        val dial = CompassDialState(target = 350f)
        assertEquals(365f, dial.nudgeBy(CompassDialState.AccessibilityStepDegrees), 0.01f)
        assertEquals(350f, dial.nudgeBy(-CompassDialState.AccessibilityStepDegrees), 0.01f)
        // A touch at 10 after nudging past north keeps winding forward rather than back.
        dial.nudgeBy(15f)
        assertEquals(370f, dial.retarget(10f), 0.01f)
    }

    @Test
    fun `drag state pauses and releases cleanly`() {
        val dial = CompassDialState(target = 42f)
        dial.beginDrag()
        assertTrue(dial.dragging)
        dial.endInteraction()
        assertFalse(dial.dragging)
        assertEquals(1, dial.interactions)
    }

    @Test
    fun `spoken heading reads naturally`() {
        assertEquals("42 degrees, northeast", spokenHeading(42f, aligned = false))
        assertEquals("0 degrees, north, locked on", spokenHeading(359.8f, aligned = true))
        assertEquals("225 degrees, southwest", spokenHeading(-135f, aligned = false))
    }

    @Test
    fun `alignment tolerance wraps around 360`() {
        assertTrue(isAligned(42f, 42f))
        assertTrue(isAligned(49f, 42f))
        assertFalse(isAligned(51f, 42f))
        assertTrue(isAligned(722f, 2f))
        assertTrue(isAligned(356f, 2f))
    }

    @Test
    fun `cardinal and heading formatting`() {
        assertEquals("N", cardinalFor(0f))
        assertEquals("N", cardinalFor(359f))
        assertEquals("NE", cardinalFor(42f))
        assertEquals("E", cardinalFor(90f))
        assertEquals("SW", cardinalFor(-135f))
        assertEquals("042°", formatHeading(42.3f))
        assertEquals("000°", formatHeading(359.7f))
        assertEquals("270°", formatHeading(-90f))
    }

    @Test
    fun `sample spot subtitle follows the chosen unit`() {
        assertEquals("126 ft · 1 min walk", sampleSpotSubtitle(DistanceUnit.IMPERIAL))
        assertEquals("38 m · 1 min walk", sampleSpotSubtitle(DistanceUnit.METRIC))
    }

    @Test
    fun `unit toggle labels`() {
        assertEquals("FT / MI", DistanceUnit.IMPERIAL.toggleLabel())
        assertEquals("M / KM", DistanceUnit.METRIC.toggleLabel())
    }
}
