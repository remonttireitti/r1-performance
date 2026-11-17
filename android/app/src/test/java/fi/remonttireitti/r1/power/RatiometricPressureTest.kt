package fi.remonttireitti.r1.power

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Ratiometrisen paineen kaava: jako supistuu, vika- ja nollausrajat pitävät.
 */
class RatiometricPressureTest {

    @Test
    fun `zero and full scale follow the 10 to 90 percent curve`() {
        assertEquals(0.0, RatiometricPressure.barFromRatio(0.10), 1e-9)
        assertEquals(45.0, RatiometricPressure.barFromRatio(0.90), 1e-9)
        assertEquals(22.5, RatiometricPressure.barFromRatio(0.50), 1e-9)
    }

    @Test
    fun `divider cancels when both voltages are scaled by two thirds`() {
        val supply = 5.0
        val sensor = 2.5
        val gain = RatiometricPressure.DIVIDER_GAIN
        val ratio = (sensor * gain) / (supply * gain)
        assertEquals(0.5, ratio, 1e-12)
        assertEquals(22.5, RatiometricPressure.barFromRatio(ratio), 1e-9)
        assertEquals(supply, RatiometricPressure.supplyVolts(supply * gain), 1e-9)
    }

    @Test
    fun `offset is applied and the result is clamped`() {
        assertEquals(0.2, RatiometricPressure.barFromRatio(0.10, offsetBar = 0.2), 1e-9)
        assertEquals(
            RatiometricPressure.CLAMP_MIN_BAR,
            RatiometricPressure.barFromRatio(0.05),
            1e-9,
        )
        assertEquals(
            RatiometricPressure.CLAMP_MAX_BAR,
            RatiometricPressure.barFromRatio(0.95, offsetBar = 10.0),
            1e-9,
        )
        assertTrue(RatiometricPressure.unclampedBar(0.05) < RatiometricPressure.CLAMP_MIN_BAR)
    }

    @Test
    fun `ratio and supply outside the window are faults`() {
        assertTrue(RatiometricPressure.ratioFault(0.049))
        assertTrue(RatiometricPressure.ratioFault(0.951))
        assertFalse(RatiometricPressure.ratioFault(0.05))
        assertFalse(RatiometricPressure.ratioFault(0.95))
        assertTrue(RatiometricPressure.supplyFault(4.49))
        assertTrue(RatiometricPressure.supplyFault(5.51))
        assertFalse(RatiometricPressure.supplyFault(5.0))
    }

    @Test
    fun `zero is accepted only within half a bar of atmosphere`() {
        assertTrue(RatiometricPressure.zeroAccepted(0.0))
        assertTrue(RatiometricPressure.zeroAccepted(0.5))
        assertTrue(RatiometricPressure.zeroAccepted(-0.5))
        assertFalse(RatiometricPressure.zeroAccepted(0.51))
        assertFalse(RatiometricPressure.zeroAccepted(-2.0))
    }
}
