package fi.remonttireitti.r1.measurement

import fi.remonttireitti.r1.cop.CopCalculator
import fi.remonttireitti.r1.cop.RefrigerantProperties
import fi.remonttireitti.r1.cop.RefrigerantTables
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Käsinsyötettyjen arvojen testit.
 *
 * Käsinarvo täydentää anturin: sitä käytetään vain, kun anturi ei lähetä
 * lukemaa. Anturin arvo on aina ensisijainen.
 */
class ManualSensorTest {

    private fun engine(): MeasurementEngine =
        MeasurementEngine(CopCalculator(RefrigerantProperties(RefrigerantTables())))

    @Test
    fun `manual value fills the missing measurement`() {
        val merged = ManualSensorKey.merge(
            measured = SensorSnapshot(tSuctionC = 5.0),
            manual = SensorSnapshot(pLowBarG = 3.2),
        )

        assertEquals(5.0, merged.tSuctionC!!, 1e-9)
        assertEquals(3.2, merged.pLowBarG!!, 1e-9)
    }

    @Test
    fun `measured value wins over the manual one`() {
        val merged = ManualSensorKey.merge(
            measured = SensorSnapshot(tSuctionC = 5.0),
            manual = SensorSnapshot(tSuctionC = 99.0),
        )

        assertEquals(5.0, merged.tSuctionC!!, 1e-9)
    }

    @Test
    fun `manual pressure reaches the calculation`() {
        val engine = engine()
        engine.updateSensors(SensorSnapshot(pHighBarG = 25.0))
        assertNull(engine.effectiveSensors(engine.state.value).pLowBarG)

        engine.setManualSensor(ManualSensorKey.LowPressure, 3.0)

        assertEquals(3.0, engine.effectiveSensors(engine.state.value).pLowBarG!!, 1e-9)
        assertEquals(3.0, engine.state.value.manualSensors.pLowBarG!!, 1e-9)
    }

    @Test
    fun `the measured pressure wins over the manual one in the engine`() {
        val engine = engine()
        engine.setManualSensor(ManualSensorKey.LowPressure, 3.0)
        engine.updateSensors(SensorSnapshot(pLowBarG = 2.0))

        assertEquals(2.0, engine.effectiveSensors(engine.state.value).pLowBarG!!, 1e-9)
    }

    @Test
    fun `clearing the manual value removes it`() {
        val engine = engine()
        engine.setManualSensor(ManualSensorKey.Suction, 7.0)
        assertEquals(7.0, engine.state.value.manualSensors.tSuctionC!!, 1e-9)

        engine.setManualSensor(ManualSensorKey.Suction, null)
        assertNull(engine.state.value.manualSensors.tSuctionC)
    }
}
