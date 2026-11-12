package fi.remonttireitti.r1.measurement

import fi.remonttireitti.r1.cop.CopCalculator
import fi.remonttireitti.r1.cop.RefrigerantProperties
import fi.remonttireitti.r1.cop.RefrigerantTables
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

/**
 * Käsin syötettyjen sähköarvojen testit.
 *
 * Sähköarvot voi antaa suoraan (kW) tai antaa virran, jännitteen ja
 * tehokerroin, jolloin teho arvioidaan:
 *  - 1 vaihe: P = U · I · cos φ
 *  - 3 vaihe, pääjännite (400 V): P = √3 · U · I · cos φ
 *  - 3 vaihe, vaihejännite (230 V): P = 3 · U · I · cos φ
 *
 * Sama logiikka on web-käyttöliittymässä ja PC-mittausasemassa.
 */
class MeasurementEngineManualElectricalTest {

    private fun engine(): MeasurementEngine =
        MeasurementEngine(CopCalculator(RefrigerantProperties(RefrigerantTables())))

    @Test
    fun `manual amperes estimate the power in three phase`() {
        val engine = engine()
        engine.setSupplyPhase(SupplyPhase.ThreePhase)
        engine.setManualElectrical(null, 12.0, 400.0, 1.0)

        // P = √3 * 400 V * 12 A * cos fi 1 = 8,3138 kW.
        assertEquals(8.3138438, engine.effectivePowerKw(engine.state.value)!!, 1e-6)
    }

    @Test
    fun `three phase with phase voltage uses the phase count`() {
        val engine = engine()
        engine.setSupplyPhase(SupplyPhase.ThreePhase)
        engine.setManualElectrical(null, 10.0, 230.0, 1.0)

        // P = 3 * 230 V * 10 A * cos fi 1 = 6,90 kW.
        assertEquals(6.9, engine.effectivePowerKw(engine.state.value)!!, 1e-9)
    }

    @Test
    fun `manual amperes use the phase default voltage when voltage is missing`() {
        val engine = engine()
        engine.setSupplyPhase(SupplyPhase.SinglePhase)
        engine.setManualElectrical(null, 10.0, null, null)

        // Oletustehokerroin 0,85: 230 V * 10 A * 0,85 = 1,955 kW.
        assertEquals(1.955, engine.effectivePowerKw(engine.state.value)!!, 1e-9)
    }

    @Test
    fun `manual power factor lowers the estimated power`() {
        val engine = engine()
        engine.setSupplyPhase(SupplyPhase.ThreePhase)
        engine.setManualElectrical(null, 10.0, 400.0, 0.9)

        // √3 * 400 V * 10 A * 0,9 = 6,2354 kW.
        assertEquals(6.2353829, engine.effectivePowerKw(engine.state.value)!!, 1e-6)
    }

    @Test
    fun `manual values beat the project values`() {
        val engine = engine()
        engine.setSupplyPhase(SupplyPhase.SinglePhase)
        engine.setProjectValues(
            ProjectManualValues(
                sensors = SensorSnapshot(),
                electricalPowerKw = 9.0,
                electricalCurrentA = 20.0,
            ),
        )
        engine.setManualElectrical(null, 10.0, 230.0, 1.0)

        assertEquals(2.3, engine.effectivePowerKw(engine.state.value)!!, 1e-9)
    }

    @Test
    fun `manual amperes calculate the COP from the measured heat output`() {
        val engine = engine()
        engine.setSupplyPhase(SupplyPhase.ThreePhase)
        engine.setHighPressureMeasured(false)
        engine.updateSensors(
            SensorSnapshot(
                evapAirInC = 20.0,
                evapAirOutC = 8.0,
                evapAirFlowM3h = 1000.0,
            ),
        )
        engine.setManualElectrical(null, 12.0, 400.0, 1.0)

        val state = engine.state.value
        assertNotNull(state.evapCapacityKw)
        assertNotNull(state.sideCop)
        // COP = lämpöteho / sähköteho.
        assertEquals(state.evapCapacityKw!! / 8.3138438, state.sideCop!!, 1e-6)
    }

    @Test
    fun `clearing the manual values removes the estimated power`() {
        val engine = engine()
        engine.setManualElectrical(null, 12.0, 400.0, 1.0)
        assertNotNull(engine.effectivePowerKw(engine.state.value))

        engine.setManualElectrical(null, null, null, null)
        org.junit.Assert.assertNull(engine.effectivePowerKw(engine.state.value))
    }
}
