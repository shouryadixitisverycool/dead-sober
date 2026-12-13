package dev.trueproof.core.sensors

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ArrivalDetectorTest {
    @Test
    fun `arrival enters at 25 meters and exits only beyond 45 meters`() {
        val detector = ArrivalDetector()
        assertFalse(detector.update(1L, 25.01))
        assertTrue(detector.update(1L, 25.0))
        assertTrue(detector.update(1L, 40.0))
        assertTrue(detector.update(1L, 45.0))
        assertFalse(detector.update(1L, 45.01))
        assertFalse(detector.update(1L, 30.0))
        assertTrue(detector.update(1L, 24.9))
    }

    @Test
    fun `changing targets or clearing guidance drops the prior arrival`() {
        val detector = ArrivalDetector()
        assertTrue(detector.update(1L, 10.0))
        assertFalse(detector.update(2L, 30.0))
        assertTrue(detector.update(3L, 20.0))
        assertFalse(detector.update(null, 0.0))
        assertFalse(detector.update(3L, 35.0))
    }

    @Test
    fun `invalid distance samples do not toggle arrival`() {
        val detector = ArrivalDetector()
        assertFalse(detector.update(1L, -1.0))
        assertTrue(detector.update(1L, 10.0))
        assertTrue(detector.update(1L, Double.NaN))
        assertFalse(detector.update(2L, Double.NaN))
    }
}
