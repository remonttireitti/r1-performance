package fi.remonttireitti.r1.measurement

import fi.remonttireitti.r1.cop.CopCalculator
import fi.remonttireitti.r1.cop.RefrigerantProperties
import fi.remonttireitti.r1.cop.RefrigerantTables
import fi.remonttireitti.r1.testo.ChannelKind
import fi.remonttireitti.r1.testo.TestoLiveParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Sähkötehon lähteiden testit.
 *
 * Lähde valitaan käyttäjän valinnasta: ESP32-mittasalkku tai Testo.
 * 1-vaiheessa mitattu vaihe on koko koneen teho, 3-vaiheessa Testo mittaa
 * vain yhden vaiheen ja kokonaisteho arvioidaan kolminkertaisena.
 */
class MeasurementEngineElectricalTest {

    private fun engine(): MeasurementEngine =
        MeasurementEngine(CopCalculator(RefrigerantProperties(RefrigerantTables())))

    @Test
    fun `testo source uses the measured phase power as is in single phase`() {
        val engine = engine()
        engine.setElectricalSource(ElectricalSource.Testo)
        engine.setSupplyPhase(SupplyPhase.SinglePhase)
        engine.updateSensors(SensorSnapshot(electricalPowerKw = 2.5))

        assertEquals(2.5, engine.effectivePowerKw(engine.state.value)!!, 1e-9)
        assertEquals(2.5, engine.measuredPowerKw(engine.state.value)!!, 1e-9)
        assertTrue(!engine.electricalPhaseEstimate(engine.state.value))
    }

    @Test
    fun `testo source multiplies the phase power by three in three phase`() {
        val engine = engine()
        engine.setElectricalSource(ElectricalSource.Testo)
        engine.setSupplyPhase(SupplyPhase.ThreePhase)
        engine.updateSensors(SensorSnapshot(electricalPowerKw = 2.5))

        // Testo mittaa yhden vaiheen: kokonaisteho on 3 x vaiheen teho.
        assertEquals(7.5, engine.effectivePowerKw(engine.state.value)!!, 1e-9)
        assertEquals(7.5, engine.measuredPowerKw(engine.state.value)!!, 1e-9)
        assertTrue(engine.electricalPhaseEstimate(engine.state.value))
    }

    @Test
    fun `testo phase power is calculated from current voltage and power factor`() {
        val engine = engine()
        engine.setElectricalSource(ElectricalSource.Testo)
        engine.setSupplyPhase(SupplyPhase.SinglePhase)
        engine.updateSensors(
            SensorSnapshot(
                electricalCurrentA = 10.0,
                electricalVoltageV = 230.0,
                electricalPowerFactor = 0.9,
            ),
        )

        // P = U * I * cos fi = 230 * 10 * 0,9 = 2070 W = 2,07 kW.
        assertEquals(2.07, engine.effectivePowerKw(engine.state.value)!!, 1e-9)
    }

    @Test
    fun `manual and airflow estimate are not sent as measurements`() {
        val engine = engine()
        engine.setElectricalSource(ElectricalSource.Manual)
        engine.setSupplyPhase(SupplyPhase.SinglePhase)
        engine.setManualPowerKw(2.5)
        engine.updateSensors(SensorSnapshot(electricalPowerKw = 2.5))

        assertEquals(2.5, engine.effectivePowerKw(engine.state.value)!!, 1e-9)
        // Käsiarvo ei ole mittaus, joten sitä ei lähetetä näytteenä.
        assertNull(engine.measuredPowerKw(engine.state.value))
    }

    @Test
    fun `esp32 source uses the meter total in three phase`() {
        val engine = engine()
        engine.setElectricalSource(ElectricalSource.Esp32)
        engine.setSupplyPhase(SupplyPhase.ThreePhase)
        engine.updateElectrical(
            ThreePhaseElectrical(
                powerKw = 6.0,
                voltageL1 = 230.0,
                voltageL2 = 230.0,
                voltageL3 = 230.0,
                currentL1 = 9.0,
                currentL2 = 9.0,
                currentL3 = 9.0,
                powerFactorL1 = 0.9,
                powerFactorL2 = 0.9,
                powerFactorL3 = 0.9,
                totalPowerKw = 6.0,
                energyWh = 0.0,
            ),
        )

        assertEquals(6.0, engine.effectivePowerKw(engine.state.value)!!, 1e-9)
        assertTrue(!engine.electricalPhaseEstimate(engine.state.value))
    }

    @Test
    fun `clamp channels are separated from dc clamp and power factor`() {
        assertEquals(ChannelKind.Current, TestoLiveParser.kindOf("ClampCurrentAC"))
        assertEquals(ChannelKind.DirectCurrent, TestoLiveParser.kindOf("ClampCurrentDC"))
        assertEquals(ChannelKind.PowerFactor, TestoLiveParser.kindOf("PowerFactor"))
        assertEquals(ChannelKind.Power, TestoLiveParser.kindOf("Power"))
    }

    @Test
    fun `dc clamp channel cannot take the ac current role`() {
        assertTrue(ProbeRole.ElectricalCurrent.accepts(ChannelKind.Current))
        assertTrue(!ProbeRole.ElectricalCurrent.accepts(ChannelKind.DirectCurrent))
        assertTrue(ProbeRole.None.accepts(ChannelKind.DirectCurrent))
    }
}
