package fi.remonttireitti.r1.measurement

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Ilmapuolen kosteuspisteet mittausnäkymässä.
 *
 * Säännöt ovat samat kuin verkkokäyttöliittymän piirikaaviossa: ILP:lla oma
 * sääntö (jäähdytyksessä sisäilman tulo ja lähtö sekä ulkoilman tulo,
 * lämmityksessä vain ulkoilman tulo) ja muilla ilmapuolilla vain ne pisteet,
 * joista on arvo.
 */
class IlpHumidityVisibilityTest {

    @Test
    fun `ilp cooling shows indoor inlet and outlet and outdoor inlet`() {
        val roles = IlpOperatingMode.humidityRoles(
            ilp = true,
            heating = false,
            evapInPct = 50.0,
            evapOutPct = 80.0,
            condInPct = 60.0,
            condOutPct = null,
        )

        assertEquals(
            listOf(
                ProbeRole.EvapAirInHumidity,
                ProbeRole.EvapAirOutHumidity,
                ProbeRole.CondAirInHumidity,
            ),
            roles,
        )
    }

    @Test
    fun `ilp heating shows only the outdoor inlet`() {
        val roles = IlpOperatingMode.humidityRoles(
            ilp = true,
            heating = true,
            evapInPct = 50.0,
            evapOutPct = 80.0,
            condInPct = 60.0,
            condOutPct = 70.0,
        )

        assertEquals(listOf(ProbeRole.EvapAirInHumidity), roles)
    }

    @Test
    fun `other air sides show only the points that have a value`() {
        assertEquals(
            listOf(ProbeRole.EvapAirInHumidity, ProbeRole.EvapAirOutHumidity),
            IlpOperatingMode.humidityRoles(
                ilp = false,
                heating = false,
                evapInPct = 45.0,
                evapOutPct = 82.0,
                condInPct = null,
                condOutPct = null,
            ),
        )
        assertEquals(
            listOf(ProbeRole.CondAirInHumidity),
            IlpOperatingMode.humidityRoles(
                ilp = false,
                heating = false,
                evapInPct = null,
                evapOutPct = null,
                condInPct = 60.0,
                condOutPct = null,
            ),
        )
        assertEquals(
            emptyList<ProbeRole>(),
            IlpOperatingMode.humidityRoles(
                ilp = false,
                heating = false,
                evapInPct = null,
                evapOutPct = null,
                condInPct = null,
                condOutPct = null,
            ),
        )
    }

    @Test
    fun `humidity values are read from the matching sensor fields`() {
        val sensors = SensorSnapshot(
            evapAirInHumidityPct = 50.0,
            evapAirOutHumidityPct = 80.0,
            condAirInHumidityPct = 60.0,
            condAirOutHumidityPct = 70.0,
        )

        assertEquals(50.0, SensorStatus.valueOf(ProbeRole.EvapAirInHumidity, sensors)!!, 1e-9)
        assertEquals(80.0, SensorStatus.valueOf(ProbeRole.EvapAirOutHumidity, sensors)!!, 1e-9)
        assertEquals(60.0, SensorStatus.valueOf(ProbeRole.CondAirInHumidity, sensors)!!, 1e-9)
        assertEquals(70.0, SensorStatus.valueOf(ProbeRole.CondAirOutHumidity, sensors)!!, 1e-9)
    }
}
