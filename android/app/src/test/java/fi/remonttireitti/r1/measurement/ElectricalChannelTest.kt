package fi.remonttireitti.r1.measurement

import fi.remonttireitti.r1.cop.CopCalculator
import fi.remonttireitti.r1.cop.RefrigerantProperties
import fi.remonttireitti.r1.cop.RefrigerantTables
import fi.remonttireitti.r1.data.R1PayloadMapper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Sähkömittarin mittauskanava.
 *
 * Shelly Pro 3EM mittaa vaiheet erikseen, mutta 1-vaihetilanteessa vain
 * vaiheen C/L3 lukema on mittaus. Muut vaiheet voidaan näyttää. 3-vaihe-
 * tilanteessa kanava ei vaikuta, sillä vaiheet summataan.
 */
class ElectricalChannelTest {

    private fun engine(): MeasurementEngine =
        MeasurementEngine(CopCalculator(RefrigerantProperties(RefrigerantTables())))

    private fun meter(): ThreePhaseElectrical = ThreePhaseElectrical(
        powerKw = 6.0,
        voltageL1 = 231.0,
        voltageL2 = 230.0,
        voltageL3 = 229.0,
        currentL1 = 9.0,
        currentL2 = 8.0,
        currentL3 = 7.0,
        powerFactorL1 = 0.91,
        powerFactorL2 = 0.92,
        powerFactorL3 = 0.93,
        totalPowerKw = 6.0,
        energyWh = 0.0,
        powerL1Kw = 1.0,
        powerL2Kw = 2.0,
        powerL3Kw = 3.0,
    )

    @Test
    fun `single phase uses the selected channel power`() {
        val engine = engine()
        engine.setElectricalSource(ElectricalSource.Shelly)
        engine.setSupplyPhase(SupplyPhase.SinglePhase)
        engine.setElectricalChannel(3)
        engine.updateElectrical(meter())

        assertEquals(3.0, engine.measuredPowerKw(engine.state.value)!!, 1e-9)
    }

    @Test
    fun `single phase defaults to channel three`() {
        val engine = engine()
        engine.setElectricalSource(ElectricalSource.Shelly)
        engine.setSupplyPhase(SupplyPhase.SinglePhase)
        engine.setElectricalChannel(null)
        engine.updateElectrical(meter())

        // Oletus on C/L3, koska kompressori on yleensä kytketty vaiheeseen C.
        assertEquals(3, engine.measurementChannel(engine.state.value))
        assertEquals(3.0, engine.measuredPowerKw(engine.state.value)!!, 1e-9)
    }

    @Test
    fun `single phase Shelly always uses channel three even if another channel is selected`() {
        val engine = engine()
        engine.setElectricalSource(ElectricalSource.Shelly)
        engine.setSupplyPhase(SupplyPhase.SinglePhase)
        engine.updateElectrical(meter())

        // Projektin vanha oletuskanava 1 ei saa syrjäyttää C/L3-mittausta:
        // 1-vaiheisessa koneessa Shelly saa syötön vain liittimestä C.
        engine.setElectricalChannel(1)
        assertEquals(3, engine.measurementChannel(engine.state.value))
        assertEquals(3.0, engine.measuredPowerKw(engine.state.value)!!, 1e-9)

        engine.setElectricalChannel(2)
        assertEquals(3, engine.measurementChannel(engine.state.value))
        assertEquals(3.0, engine.measuredPowerKw(engine.state.value)!!, 1e-9)
    }

    @Test
    fun `single phase ESP32 still follows the selected channel`() {
        val engine = engine()
        engine.setElectricalSource(ElectricalSource.Esp32)
        engine.setSupplyPhase(SupplyPhase.SinglePhase)
        engine.updateElectrical(meter())

        engine.setElectricalChannel(1)
        assertEquals(1, engine.measurementChannel(engine.state.value))
        assertEquals(1.0, engine.measuredPowerKw(engine.state.value)!!, 1e-9)

        engine.setElectricalChannel(2)
        assertEquals(2.0, engine.measuredPowerKw(engine.state.value)!!, 1e-9)
    }

    @Test
    fun `three phase sums the phases and the channel does not matter`() {
        val engine = engine()
        engine.setElectricalSource(ElectricalSource.Shelly)
        engine.setSupplyPhase(SupplyPhase.ThreePhase)
        engine.updateElectrical(meter())

        engine.setElectricalChannel(1)
        assertEquals(6.0, engine.measuredPowerKw(engine.state.value)!!, 1e-9)

        engine.setElectricalChannel(3)
        assertEquals(6.0, engine.measuredPowerKw(engine.state.value)!!, 1e-9)
    }

    @Test
    fun `payload sends the selected channel values in single phase`() {
        val payload = R1PayloadMapper.buildPayload(
            sensors = SensorSnapshot(),
            electricalPowerKw = 3.0,
            supplyPhaseUsesThreeMeters = false,
            electrical = meter(),
            electricalSource = ElectricalSource.Shelly,
            electricalChannel = 3,
        )

        assertEquals(3000.0, payload["electrical_power_w"]!!, 1e-9)
        assertEquals(7.0, payload["electrical_current_a"]!!, 1e-9)
        assertEquals(229.0, payload["electrical_voltage_v"]!!, 1e-9)
        assertEquals(0.93, payload["electrical_power_factor"]!!, 1e-9)
        assertEquals(3.0, payload["_status_electrical_channel"]!!, 1e-9)
    }

    @Test
    fun `three phase payload does not announce a channel`() {
        val payload = R1PayloadMapper.buildPayload(
            sensors = SensorSnapshot(),
            electricalPowerKw = 6.0,
            supplyPhaseUsesThreeMeters = true,
            electrical = meter(),
            electricalSource = ElectricalSource.Shelly,
            electricalChannel = 3,
        )

        assertFalse(payload.containsKey("_status_electrical_channel"))
        assertEquals(6000.0, payload["electrical_power_w"]!!, 1e-9)
    }

    @Test
    fun `channel values are read from the matching phase`() {
        val meter = meter()

        assertEquals(1.0, meter.channelPowerKw(1), 1e-9)
        assertEquals(2.0, meter.channelPowerKw(2), 1e-9)
        assertEquals(3.0, meter.channelPowerKw(3), 1e-9)
        assertEquals(231.0, meter.channelVoltageV(1), 1e-9)
        assertEquals(229.0, meter.channelVoltageV(3), 1e-9)
        assertEquals(9.0, meter.channelCurrentA(1), 1e-9)
        assertEquals(7.0, meter.channelCurrentA(3), 1e-9)
        assertEquals(0.91, meter.channelPowerFactor(1), 1e-9)
        assertEquals(0.93, meter.channelPowerFactor(3), 1e-9)
    }

    @Test
    fun `testo source is not a phase meter so no channel is sent`() {
        val payload = R1PayloadMapper.buildPayload(
            sensors = SensorSnapshot(),
            electricalPowerKw = 2.5,
            supplyPhaseUsesThreeMeters = false,
            electrical = meter(),
            electricalSource = ElectricalSource.Testo,
            electricalChannel = 3,
        )

        assertTrue(!payload.containsKey("_status_electrical_channel"))
    }
}
