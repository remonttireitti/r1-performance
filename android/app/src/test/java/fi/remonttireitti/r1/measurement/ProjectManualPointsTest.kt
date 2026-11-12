package fi.remonttireitti.r1.measurement

import fi.remonttireitti.r1.cop.CopCalculator
import fi.remonttireitti.r1.cop.RefrigerantProperties
import fi.remonttireitti.r1.cop.RefrigerantTables
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Projektin käsinsyötettyjen arvojen testit.
 *
 * Projektin arvot täydentävät antureita: arvoa käytetään vain, kun mittarilta
 * ei tule lukemaa. Käyttäjän sovellukseen syöttämä arvo voittaa projektin
 * arvon.
 */
class ProjectManualPointsTest {

    private fun engine(): MeasurementEngine =
        MeasurementEngine(CopCalculator(RefrigerantProperties(RefrigerantTables())))

    @Test
    fun `web point keys map to the measurement points`() {
        val values = projectManualValues(
            mapOf(
                "p_low_barg" to 3.2,
                "t_suction_c" to 5.5,
                "t_suction_line_c" to 7.4,
                "evap_flow" to 12.0,
                "evap_airflow_m3h" to 900.0,
            ),
        )

        assertEquals(3.2, values.sensors.pLowBarG!!, 1e-9)
        assertEquals(5.5, values.sensors.tSuctionC!!, 1e-9)
        assertEquals(7.4, values.sensors.tSuctionLineC!!, 1e-9)
        assertEquals(12.0, values.sensors.evapWaterFlowLpm!!, 1e-9)
        assertEquals(900.0, values.sensors.evapAirFlowM3h!!, 1e-9)
    }

    @Test
    fun `electrical power is converted from watts to kilowatts`() {
        val values = projectManualValues(mapOf("electrical_power_w" to 12500.0))

        assertEquals(12.5, values.electricalPowerKw!!, 1e-9)
    }

    @Test
    fun `project value fills the missing measurement`() {
        val engine = engine()
        val values = projectManualValues(mapOf("p_low_barg" to 3.2))
        engine.setProjectSensors(values.sensors, values.electricalPowerKw)

        assertEquals(3.2, engine.effectiveSensors(engine.state.value).pLowBarG!!, 1e-9)
    }

    @Test
    fun `the measured value wins over the project one`() {
        val engine = engine()
        val values = projectManualValues(mapOf("p_low_barg" to 3.2))
        engine.setProjectSensors(values.sensors, values.electricalPowerKw)
        engine.updateSensors(SensorSnapshot(pLowBarG = 2.0))

        assertEquals(2.0, engine.effectiveSensors(engine.state.value).pLowBarG!!, 1e-9)
    }

    @Test
    fun `the manual value wins over the project one`() {
        val engine = engine()
        val values = projectManualValues(mapOf("p_low_barg" to 3.2))
        engine.setProjectSensors(values.sensors, values.electricalPowerKw)
        engine.setManualSensor(ManualSensorKey.LowPressure, 2.5)

        assertEquals(2.5, engine.effectiveSensors(engine.state.value).pLowBarG!!, 1e-9)
    }

    @Test
    fun `project power is used when no meter is connected`() {
        val engine = engine()
        val values = projectManualValues(mapOf("electrical_power_w" to 12500.0))
        engine.setProjectSensors(values.sensors, values.electricalPowerKw)

        assertEquals(12.5, engine.effectivePowerKw(engine.state.value)!!, 1e-9)
    }

    @Test
    fun `the manual power wins over the project one`() {
        val engine = engine()
        val values = projectManualValues(mapOf("electrical_power_w" to 12500.0))
        engine.setProjectSensors(values.sensors, values.electricalPowerKw)
        engine.setManualPowerKw(9.0)

        assertEquals(9.0, engine.effectivePowerKw(engine.state.value)!!, 1e-9)
    }

    @Test
    fun `project values are not sent as a measurement`() {
        val engine = engine()
        val values = projectManualValues(mapOf("electrical_power_w" to 12500.0))
        engine.setProjectSensors(values.sensors, values.electricalPowerKw)

        assertNull(engine.measuredPowerKw(engine.state.value))
    }
}
