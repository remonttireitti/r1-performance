package fi.remonttireitti.r1.measurement

import fi.remonttireitti.r1.cop.CopCalculator
import fi.remonttireitti.r1.cop.RefrigerantProperties
import fi.remonttireitti.r1.cop.RefrigerantTables
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Ilmapuolen ilmamäärän käsinsyöttö.
 *
 * Ilmamäärän arvo on klikattava ja avaa käsinsyötön oikealla avaimella:
 * `evap_airflow_m3h` / `cond_airflow_m3h` ja nestepuolella `evap_flow` /
 * `cond_flow`. Avaimet ovat samat kuin verkkokäyttöliittymässä, jotta sama
 * käsinarvo toimii kaikissa sovelluksissa.
 */
class ManualAirflowInputTest {

    private fun engine(): MeasurementEngine =
        MeasurementEngine(CopCalculator(RefrigerantProperties(RefrigerantTables())))

    @Test
    fun `air flow manual keys match the web keys`() {
        assertEquals("evap_airflow_m3h", ManualSensorKey.EvapAirFlow.payloadKey)
        assertEquals("cond_airflow_m3h", ManualSensorKey.CondAirFlow.payloadKey)
        assertEquals("evap_flow", ManualSensorKey.EvapWaterFlow.payloadKey)
        assertEquals("cond_flow", ManualSensorKey.CondWaterFlow.payloadKey)
    }

    @Test
    fun `air flow manual value reaches the sensor snapshot`() {
        val snapshot = ManualSensorKey.EvapAirFlow.apply(SensorSnapshot(), 600.0)

        assertEquals(600.0, snapshot.evapAirFlowM3h!!, 1e-9)
        assertEquals(600.0, ManualSensorKey.EvapAirFlow.read(snapshot)!!, 1e-9)

        val cond = ManualSensorKey.CondAirFlow.apply(SensorSnapshot(), 450.0)
        assertEquals(450.0, cond.condAirFlowM3h!!, 1e-9)

        val water = ManualSensorKey.EvapWaterFlow.apply(SensorSnapshot(), 12.5)
        assertEquals(12.5, water.evapWaterFlowLpm!!, 1e-9)
    }

    @Test
    fun `manual air flow is used in the cooling capacity`() {
        val engine = engine()
        engine.setManualSensor(ManualSensorKey.EvapAirFlow, 600.0)
        engine.updateSensors(
            SensorSnapshot(
                evapAirInC = 24.0,
                evapAirOutC = 14.0,
                electricalPowerKw = 1.0,
            ),
        )

        // 600 m3/h x 1,2 kg/m3 / 3600 x 1,005 kJ/(kg*K) x 10 K = 2,01 kW.
        assertEquals(2.01, engine.state.value.evapCapacityKw!!, 0.02)
    }

    @Test
    fun `ilp shows the indoor air flow of the current mode`() {
        assertEquals(
            listOf(ProbeRole.AirVolumeFlow),
            IlpOperatingMode.airflowRoles(ilp = true, heating = false, evapAir = true, condAir = true),
        )
        assertEquals(
            listOf(ProbeRole.CondAirVolumeFlow),
            IlpOperatingMode.airflowRoles(ilp = true, heating = true, evapAir = true, condAir = true),
        )
    }

    @Test
    fun `other air sides show the flow of each air side`() {
        assertEquals(
            listOf(ProbeRole.AirVolumeFlow, ProbeRole.CondAirVolumeFlow),
            IlpOperatingMode.airflowRoles(ilp = false, heating = false, evapAir = true, condAir = true),
        )
        assertEquals(
            listOf(ProbeRole.AirVolumeFlow),
            IlpOperatingMode.airflowRoles(ilp = false, heating = false, evapAir = true, condAir = false),
        )
        assertEquals(
            emptyList<ProbeRole>(),
            IlpOperatingMode.airflowRoles(ilp = false, heating = false, evapAir = false, condAir = false),
        )
    }

    @Test
    fun `air flow value is read from the matching sensor field`() {
        val sensors = SensorSnapshot(evapAirFlowM3h = 3200.0, condAirFlowM3h = 3100.0)

        assertEquals(3200.0, SensorStatus.valueOf(ProbeRole.AirVolumeFlow, sensors)!!, 1e-9)
        assertEquals(3100.0, SensorStatus.valueOf(ProbeRole.CondAirVolumeFlow, sensors)!!, 1e-9)
        assertNull(SensorStatus.valueOf(ProbeRole.WaterFlow, sensors))
    }
}
