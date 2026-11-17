package fi.remonttireitti.r1.ui

import fi.remonttireitti.r1.power.Esp32Protocol
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZoneOffset

/**
 * ESP32-paineen suomenkieliset tilatekstit.
 */
class PressureCopyTest {

    @Test
    fun `zero label uses day month and time or says it is not zeroed`() {
        assertEquals("Ei nollattu", pressureZeroLabel(false, 1_731_840_000L, ZoneOffset.UTC))
        assertEquals("Ei nollattu", pressureZeroLabel(true, null, ZoneOffset.UTC))
        assertEquals("Ei nollattu", pressureZeroLabel(true, 0L, ZoneOffset.UTC))
        assertEquals(
            "Nollattu 17.11. 10:40",
            pressureZeroLabel(true, 1_731_840_000L, ZoneOffset.UTC),
        )
    }

    @Test
    fun `card status shows connection supply and fault`() {
        assertEquals("Ei yhteyttä", espPressureStatus(null, false))
        val healthy = Esp32Protocol.Esp32Pressure(
            lowBarG = 2.0,
            highBarG = 18.0,
            supplyVolts = 5.02,
            ratioLow = 0.14,
            ratioHigh = 0.42,
            lowFault = false,
            highFault = false,
            supplyFault = false,
            offsetLowBar = 0.0,
            offsetHighBar = 0.0,
            zeroed = false,
            zeroAtEpochSeconds = null,
        )
        assertEquals("Yhdistetty · 5,02 V", espPressureStatus(healthy, true))
        assertEquals("Ei vikaa", espPressureFaultText(healthy))
        assertEquals("Syöttöjännite: 5,02 V", espSupplyText(5.02))
        val fault = healthy.copy(lowFault = true, supplyFault = true, supplyVolts = 3.1)
        assertEquals("Vika", espPressureStatus(fault, true))
        assertEquals("Vika: matalapaine, syöttöjännite", espPressureFaultText(fault))
    }
}
