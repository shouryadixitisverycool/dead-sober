package dev.deadsober.feature.onboarding

import dev.deadsober.core.model.DemoCity
import dev.deadsober.core.model.DistanceUnit
import dev.deadsober.core.model.GeoPoint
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
    fun `primary labels stay short`() {
        assertEquals("Next", primaryActionLabel(PrimaryAction.Advance))
        assertEquals("Allow location", primaryActionLabel(PrimaryAction.RequestPermission))
        assertEquals("Start", primaryActionLabel(PrimaryAction.FinishLive))
    }

    @Test
    fun `pages run hero, pour, mystery, launch with no offline step`() {
        assertEquals(
            listOf("Hero", "Pour", "Mystery", "Launch"),
            OnboardingPage.entries.map { it.name },
        )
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
        assertEquals("Settings", primaryActionLabel(PrimaryAction.OpenSettings))
    }

    @Test
    fun `launch headline and footnote follow permission state`() {
        assertEquals("Lock your bearing.", launchTitle(hasLocationPermission = false, locationPermanentlyDenied = false))
        assertEquals("Location is off.", launchTitle(hasLocationPermission = false, locationPermanentlyDenied = true))
        // A grant beats a stale denied flag.
        assertEquals("Lock your bearing.", launchTitle(hasLocationPermission = true, locationPermanentlyDenied = true))

        assertEquals("On-device GPS only.", launchFootnote(hasLocationPermission = false, locationPermanentlyDenied = false))
        assertNull(launchFootnote(hasLocationPermission = false, locationPermanentlyDenied = true))
        assertNull(launchFootnote(hasLocationPermission = true, locationPermanentlyDenied = false))
    }

    @Test
    fun `unit toggle has spoken names for TalkBack`() {
        assertEquals("Feet and miles", DistanceUnit.IMPERIAL.spokenLabel())
        assertEquals("Meters and kilometers", DistanceUnit.METRIC.spokenLabel())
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

    // region Dial haptics

    private val clockwise = DetentProgress.startingAt(0f, 1)

    @Test
    fun `no detent while the needle stays between two steps`() {
        assertEquals(DialHaptic.None, dialDetentBetween(31f, 44.9f))
        assertEquals(DialHaptic.None, dialDetentBetween(44.9f, 31f))
        assertEquals(DialHaptic.None, dialDetentBetween(20f, 20f))
    }

    @Test
    fun `a plain 15 degree step ticks in both directions`() {
        assertEquals(DialHaptic.Tick, dialDetentBetween(14f, 16f))
        assertEquals(DialHaptic.Tick, dialDetentBetween(16f, 14f))
        assertEquals(DialHaptic.Tick, dialDetentBetween(44f, 45f))
        assertEquals(DialHaptic.Tick, dialDetentBetween(45f, 44f))
    }

    @Test
    fun `east south and west play a cardinal detent, not a tick`() {
        assertEquals(DialHaptic.Cardinal, dialDetentBetween(89f, 91f))
        assertEquals(DialHaptic.Cardinal, dialDetentBetween(181f, 179f))
        assertEquals(DialHaptic.Cardinal, dialDetentBetween(269.5f, 270.5f))
    }

    @Test
    fun `north is its own detent in both directions and on any winding`() {
        assertEquals(DialHaptic.North, dialDetentBetween(359f, 361f))
        assertEquals(DialHaptic.North, dialDetentBetween(1f, -1f))
        assertEquals(DialHaptic.North, dialDetentBetween(-1f, 1f))
        assertEquals(DialHaptic.North, dialDetentBetween(719f, 721f))
        assertEquals(DialHaptic.North, dialDetentBetween(-361f, -359f))
    }

    @Test
    fun `a flick across several detents plays only the strongest`() {
        assertEquals(DialHaptic.Tick, dialDetentBetween(10f, 50f))
        assertEquals(DialHaptic.Cardinal, dialDetentBetween(70f, 130f))
        assertEquals(DialHaptic.North, dialDetentBetween(300f, 400f))
        assertEquals(DialHaptic.North, dialDetentBetween(400f, 300f))
    }

    @Test
    fun `lock latches inside 8 degrees and lets go only past 12`() {
        val target = HeroTargetBearing
        assertFalse(nextLockState(locked = false, needleDegrees = 31f, targetDegrees = target))
        assertTrue(nextLockState(locked = false, needleDegrees = 34f, targetDegrees = target))
        assertTrue(nextLockState(locked = false, needleDegrees = 50f, targetDegrees = target))
        assertFalse(nextLockState(locked = false, needleDegrees = 51f, targetDegrees = target))

        // Inside the hysteresis band the latch keeps whatever state it had.
        assertTrue(nextLockState(locked = true, needleDegrees = 53f, targetDegrees = target))
        assertTrue(nextLockState(locked = true, needleDegrees = 30f, targetDegrees = target))
        assertFalse(nextLockState(locked = false, needleDegrees = 53f, targetDegrees = target))

        assertFalse(nextLockState(locked = true, needleDegrees = 54.5f, targetDegrees = target))
        assertFalse(nextLockState(locked = true, needleDegrees = 29.5f, targetDegrees = target))
    }

    @Test
    fun `lock wraps across north`() {
        assertTrue(nextLockState(locked = false, needleDegrees = 355f, targetDegrees = 2f))
        assertTrue(nextLockState(locked = true, needleDegrees = 711f, targetDegrees = 2f))
        assertFalse(nextLockState(locked = true, needleDegrees = 349f, targetDegrees = 2f))
    }

    @Test
    fun `entering the cone plays the lock instead of the detent it crossed`() {
        // 29 -> 35 crosses the 30 degree detent and enters the cone at 34.
        val frame = nextDialFrame(29f, 35f, wasLocked = false, targetDegrees = HeroTargetBearing, progress = clockwise)
        assertTrue(frame.locked)
        assertEquals(DialHaptic.Lock, frame.haptic)
    }

    @Test
    fun `the dial stays quiet while locked, even across a detent`() {
        val frame = nextDialFrame(44f, 46f, wasLocked = true, targetDegrees = HeroTargetBearing, progress = clockwise)
        assertTrue(frame.locked)
        assertEquals(DialHaptic.None, frame.haptic)
        // The detent still counts as played.
        assertEquals(3, frame.progress.mark)
    }

    @Test
    fun `leaving the lock is silent, then detents resume`() {
        val leave = nextDialFrame(53f, 55f, wasLocked = true, targetDegrees = HeroTargetBearing, progress = clockwise)
        assertFalse(leave.locked)
        assertEquals(DialHaptic.None, leave.haptic)

        val tick = nextDialFrame(59f, 61f, wasLocked = false, targetDegrees = HeroTargetBearing, progress = leave.progress)
        assertFalse(tick.locked)
        assertEquals(DialHaptic.Tick, tick.haptic)
    }

    @Test
    fun `a needle wobbling at the edge of the cone locks once`() {
        var locked = false
        var previous = 30f
        var progress = DetentProgress.startingAt(previous, 1)
        var locks = 0
        for (needle in listOf(33f, 35f, 33f, 31f, 34f, 32f, 35f)) {
            val frame = nextDialFrame(previous, needle, locked, HeroTargetBearing, progress)
            if (frame.haptic == DialHaptic.Lock) locks++
            locked = frame.locked
            progress = frame.progress
            previous = needle
        }
        assertEquals(1, locks)
        assertTrue(locked)
    }

    @Test
    fun `dial state only reports haptics while someone is steering`() {
        val state = CompassDialState(HeroTargetBearing)
        // Intro sweep from 0 into the cone: no steering, so silent, but the lock still latches.
        assertEquals(DialHaptic.None, state.onNeedleFrame(20f))
        assertEquals(DialHaptic.None, state.onNeedleFrame(42f))
        assertTrue(state.aligned.value)

        state.retarget(100f)
        // Still inside the 12 degree release band, so crossing 45 stays quiet.
        assertEquals(DialHaptic.None, state.onNeedleFrame(53f))
        assertEquals(DialHaptic.None, state.onNeedleFrame(55f))
        assertFalse(state.aligned.value)
        assertEquals(DialHaptic.Tick, state.onNeedleFrame(61f))
        assertEquals(DialHaptic.Cardinal, state.onNeedleFrame(92f))

        state.settle()
        assertEquals(DialHaptic.None, state.onNeedleFrame(106f))
    }

    @Test
    fun `a tap to east plays east once through spring overshoot and rebound`() {
        val state = CompassDialState(HeroTargetBearing)
        state.onNeedleFrame(HeroTargetBearing)
        state.retarget(90f)
        // Underdamped spring: past 90, back below it, then creeping over it a second time.
        val frames = listOf(60f, 80f, 89f, 93f, 96f, 94f, 91f, 88.5f, 89.4f, 90.3f, 90f)
        val played = frames.map(state::onNeedleFrame).filter { it != DialHaptic.None }
        assertEquals(listOf(DialHaptic.Tick, DialHaptic.Tick, DialHaptic.Cardinal), played)
    }

    @Test
    fun `a new tap replays a detent the last gesture already played`() {
        val state = CompassDialState(HeroTargetBearing)
        state.onNeedleFrame(HeroTargetBearing)
        state.retarget(90f)
        listOf(70f, 93f, 88f).forEach(state::onNeedleFrame)

        state.retarget(120f)
        assertEquals(DialHaptic.Cardinal, state.onNeedleFrame(91f))
    }

    @Test
    fun `a drag that turns back plays the detent it recrosses`() {
        val state = CompassDialState(HeroTargetBearing)
        state.onNeedleFrame(HeroTargetBearing)
        state.beginDrag()
        state.retarget(80f)
        state.retarget(100f)
        assertEquals(DialHaptic.Tick, state.onNeedleFrame(70f))
        assertEquals(DialHaptic.Cardinal, state.onNeedleFrame(95f))

        state.retarget(85f) // finger reverses
        assertEquals(DialHaptic.Cardinal, state.onNeedleFrame(87f))
    }

    @Test
    fun `counterclockwise overshoot plays each detent once`() {
        val progress = DetentProgress.startingAt(100f, -1)
        var p = progress
        val played = mutableListOf<DialHaptic>()
        var previous = 100f
        for (needle in listOf(92f, 86f, 89f, 91f, 88f)) {
            val step = advanceDetents(previous, needle, p)
            if (step.haptic != DialHaptic.None) played += step.haptic
            p = step.progress
            previous = needle
        }
        assertEquals(listOf(DialHaptic.Cardinal), played)
    }

    @Test
    fun `idle sway cannot break a lock held inside the release band`() {
        val state = CompassDialState(HeroTargetBearing)
        state.onNeedleFrame(HeroTargetBearing)
        assertTrue(state.aligned.value)

        state.retarget(HeroTargetBearing + 10f)
        state.onNeedleFrame(HeroTargetBearing + 10f)
        assertTrue(state.aligned.value)

        state.settle()
        state.onNeedleFrame(HeroTargetBearing + 10f + CompassDialState.SwayDegrees)
        assertTrue(state.aligned.value)
        state.onNeedleFrame(HeroTargetBearing + 10f - CompassDialState.SwayDegrees)
        assertTrue(state.aligned.value)

        // A person turning it away still breaks it.
        state.retarget(HeroTargetBearing + 40f)
        state.onNeedleFrame(HeroTargetBearing + 20f)
        assertFalse(state.aligned.value)
    }

    // endregion
}
