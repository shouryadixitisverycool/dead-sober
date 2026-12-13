package dev.trueproof.core.sensors

import dev.trueproof.core.model.GeoMath.shortestAngularDeltaDegrees
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class AngularSpringSolverTest {
    @Test
    fun `crosses north along the short arc in both directions`() {
        for ((start, target) in listOf(359f to 1f, 1f to 359f)) {
            val spring = AngularSpringSolver()
            spring.reset(start)
            val direction = shortestAngularDeltaDegrees(start, target) / 2f
            var previous = start
            repeat(120) {
                val next = spring.step(target, 1f / 120f)
                val movement = shortestAngularDeltaDegrees(previous, next) * direction
                assertTrue("Wrong direction at $previous -> $next", movement >= -0.0001f)
                assertTrue("Left the short arc at $next", abs(shortestAngularDeltaDegrees(start, next)) <= 2.001f)
                assertTrue(next >= 0f && next < 360f)
                previous = next
            }
            assertEquals(0f, shortestAngularDeltaDegrees(previous, target), 0.001f)
        }
    }

    @Test
    fun `starts at the first valid sample and converges without overshoot`() {
        val spring = AngularSpringSolver()
        assertEquals(37f, spring.step(397f, 0f), 0f)
        var previous = 37f
        repeat(60) {
            val next = spring.step(47f, 1f / 60f)
            assertTrue("Expected a monotonic step toward 47°, got $previous -> $next", next in previous..47f)
            previous = next
        }
        assertEquals(47f, previous, 0.001f)
    }

    @Test
    fun `stationary jitter below four tenths of a degree does not move the needle`() {
        val spring = AngularSpringSolver()
        spring.reset(0f)
        repeat(100) {
            val jitter = if (it % 2 == 0) 359.61f else 0.39f
            assertEquals(0f, spring.step(jitter, 1f / 60f), 0f)
        }
    }

    @Test
    fun `a fast turn advances on the first frame and nearly settles in a quarter second`() {
        for (frameRate in listOf(60, 120)) {
            val spring = AngularSpringSolver()
            spring.reset(10f)
            assertTrue(spring.step(130f, 1f / frameRate) > 10f)
            repeat(frameRate / 4 - 1) { spring.step(130f, 1f / frameRate) }
            assertTrue(spring.headingDegrees in 125f..130f)
        }
    }

    @Test
    fun `invalid samples and elapsed times leave a valid state`() {
        val spring = AngularSpringSolver()
        spring.reset(45f)
        assertEquals(45f, spring.step(Float.NaN, 0.02f), 0f)
        assertEquals(45f, spring.step(90f, -1f), 0f)
        assertEquals(45f, spring.step(90f, Float.POSITIVE_INFINITY), 0f)
        assertTrue(spring.step(90f, 0.02f) > 45f)
    }
}
