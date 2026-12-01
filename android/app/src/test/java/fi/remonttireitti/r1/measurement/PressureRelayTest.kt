package fi.remonttireitti.r1.measurement

import fi.remonttireitti.r1.testo.TestoChannelKeys
import fi.remonttireitti.r1.testo.TestoLiveParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Teston ja ESP32:n paineen valinta.
 */
class PressureRelayTest {

    private val probes = TestoLiveParser.parse(
        """
        {
          "1": {"DeviceId":"T549i","Serial":"1","PressureT549i":"18.4bar"},
          "2": {"DeviceId":"T115i","Serial":"2","Temperature":"10°C"}
        }
        """.trimIndent(),
    ).probes

    private val testo = SensorSnapshot(pLowBarG = 3.2, pHighBarG = 18.4, tSuctionC = 10.0)

    @Test
    fun `549i is a configured high pressure probe`() {
        val roles = PressureRelay.configuredRoles(probes, emptyMap())
        assertEquals(setOf(ProbeRole.HighPressure), roles)
    }

    @Test
    fun `explicit low role replaces the guess`() {
        val roles = mapOf(TestoChannelKeys.key("1", "PressureT549i") to ProbeRole.LowPressure)
        val configured = PressureRelay.configuredRoles(probes, roles)
        assertEquals(setOf(ProbeRole.LowPressure), configured)
    }

    @Test
    fun `without testo pressure the esp32 values are used`() {
        val choice = PressureRelay.merge(
            testo = SensorSnapshot(tSuctionC = 8.0),
            configured = emptySet(),
            source = PressureSource.Testo,
            espConnected = true,
            espLowBarG = 2.1,
            espHighBarG = 16.0,
        )
        assertEquals(2.1, choice.sensors.pLowBarG!!, 1e-9)
        assertEquals(16.0, choice.sensors.pHighBarG!!, 1e-9)
        assertEquals(8.0, choice.sensors.tSuctionC!!, 1e-9)
        assertEquals("ESP32", choice.lowLabel)
        assertEquals("ESP32", choice.highLabel)
    }

    @Test
    fun `configured testo channel wins and the other side comes from esp32`() {
        val choice = PressureRelay.merge(
            testo = testo,
            configured = setOf(ProbeRole.HighPressure),
            source = PressureSource.Testo,
            espConnected = true,
            espLowBarG = 2.1,
            espHighBarG = 30.0,
        )
        assertEquals(2.1, choice.sensors.pLowBarG!!, 1e-9)
        assertEquals(18.4, choice.sensors.pHighBarG!!, 1e-9)
        assertEquals("ESP32", choice.lowLabel)
        assertEquals("Testo", choice.highLabel)
    }

    @Test
    fun `esp32 source overrides testo when probes are present`() {
        val choice = PressureRelay.merge(
            testo = testo,
            configured = setOf(ProbeRole.LowPressure, ProbeRole.HighPressure),
            source = PressureSource.Esp32,
            espConnected = true,
            espLowBarG = 4.0,
            espHighBarG = 22.0,
        )
        assertEquals(4.0, choice.sensors.pLowBarG!!, 1e-9)
        assertEquals(22.0, choice.sensors.pHighBarG!!, 1e-9)
        assertEquals("ESP32", choice.lowLabel)
        assertTrue(choice.sensors.tSuctionC == 10.0)
    }

    @Test
    fun `disconnected esp32 does not fill a missing testo channel`() {
        val choice = PressureRelay.merge(
            testo = testo.copy(pLowBarG = null),
            configured = setOf(ProbeRole.HighPressure),
            source = PressureSource.Testo,
            espConnected = false,
            espLowBarG = 2.1,
            espHighBarG = 30.0,
        )
        assertNull(choice.sensors.pLowBarG)
        assertEquals(18.4, choice.sensors.pHighBarG!!, 1e-9)
        assertEquals("", choice.lowLabel)
    }

    @Test
    fun `esp32 temperatures fill points that testo does not measure`() {
        val choice = PressureRelay.merge(
            testo = SensorSnapshot(tSuctionC = 8.0, pLowBarG = 3.0),
            configured = emptySet(),
            source = PressureSource.Testo,
            espConnected = true,
            espLowBarG = 2.1,
            espHighBarG = 16.0,
            espSuctionC = 9.5,
            espDischargeC = 78.0,
            espExpansionOutC = 6.5,
            espLiquidC = 32.0,
        )
        assertEquals(9.5, choice.sensors.tSuctionC!!, 1e-9)
        assertEquals(78.0, choice.sensors.tDischargeC!!, 1e-9)
        assertEquals(6.5, choice.sensors.tExpansionOutC!!, 1e-9)
        assertEquals(32.0, choice.sensors.tLiquidC!!, 1e-9)
        assertEquals("ESP32", choice.suctionLabel)
        assertEquals("ESP32", choice.dischargeLabel)
        assertEquals("ESP32", choice.expansionLabel)
        assertEquals("ESP32", choice.liquidLabel)
    }

    @Test
    fun `configured testo temperature wins and a missing esp32 temp does not clear testo`() {
        val choice = PressureRelay.merge(
            testo = SensorSnapshot(tSuctionC = 10.0, tDischargeC = 70.0, tLiquidC = 30.0),
            configured = emptySet(),
            source = PressureSource.Testo,
            espConnected = true,
            espLowBarG = 2.1,
            espHighBarG = 16.0,
            temperatureRoles = setOf(ProbeRole.SuctionTemperature),
            espSuctionC = 1.0,
            espDischargeC = 78.0,
            espLiquidC = null,
        )
        assertEquals(10.0, choice.sensors.tSuctionC!!, 1e-9)
        assertEquals(78.0, choice.sensors.tDischargeC!!, 1e-9)
        assertEquals(30.0, choice.sensors.tLiquidC!!, 1e-9)
        assertNull(choice.sensors.tExpansionOutC)
        assertEquals("Testo", choice.suctionLabel)
        assertEquals("ESP32", choice.dischargeLabel)
        assertEquals("", choice.liquidLabel)
    }

    @Test
    fun `esp32 medium temperatures fill liquid points that testo does not measure`() {
        val choice = PressureRelay.merge(
            testo = SensorSnapshot(evapInC = 8.0),
            configured = emptySet(),
            source = PressureSource.Testo,
            espConnected = true,
            espLowBarG = 2.1,
            espHighBarG = 16.0,
            espEvapInC = 7.1,
            espEvapOutC = 4.2,
            espCondInC = 30.0,
            espCondOutC = 35.5,
        )
        assertEquals(7.1, choice.sensors.evapInC!!, 1e-9)
        assertEquals(4.2, choice.sensors.evapOutC!!, 1e-9)
        assertEquals(30.0, choice.sensors.condInC!!, 1e-9)
        assertEquals(35.5, choice.sensors.condOutC!!, 1e-9)
        assertEquals("ESP32", choice.evapInLabel)
        assertEquals("ESP32", choice.condOutLabel)
    }

    @Test
    fun `indoor coil temperatures are relayed like other temperatures`() {
        val choice = PressureRelay.merge(
            testo = SensorSnapshot(ilpIndoorCoilStartC = 36.5, ilpIndoorCoilEndC = 37.5),
            configured = emptySet(),
            source = PressureSource.Testo,
            espConnected = false,
            espLowBarG = null,
            espHighBarG = null,
        )
        assertEquals(36.5, choice.sensors.ilpIndoorCoilStartC!!, 1e-9)
        assertEquals(37.5, choice.sensors.ilpIndoorCoilEndC!!, 1e-9)

        // ESP32:n arvo täyttää saman pisteen, kun Testo ei mittaa sitä.
        val fromEsp = PressureRelay.merge(
            testo = SensorSnapshot(),
            configured = emptySet(),
            source = PressureSource.Testo,
            espConnected = true,
            espLowBarG = 2.1,
            espHighBarG = 16.0,
            espIlpIndoorCoilStartC = 38.5,
            espIlpIndoorCoilEndC = 39.5,
        )
        assertEquals(38.5, fromEsp.sensors.ilpIndoorCoilStartC!!, 1e-9)
        assertEquals(39.5, fromEsp.sensors.ilpIndoorCoilEndC!!, 1e-9)
    }

    @Test
    fun `configured testo medium temperature wins and missing esp32 does not clear testo`() {
        val choice = PressureRelay.merge(
            testo = SensorSnapshot(evapInC = 8.0, evapOutC = 4.0, evapAirInC = 12.0),
            configured = emptySet(),
            source = PressureSource.Testo,
            espConnected = true,
            espLowBarG = 2.1,
            espHighBarG = 16.0,
            temperatureRoles = setOf(ProbeRole.EvapInTemperature),
            espEvapInC = 1.0,
            espEvapOutC = 5.5,
            espEvapAirInC = 11.0,
            espCondInC = null,
        )
        assertEquals(8.0, choice.sensors.evapInC!!, 1e-9)
        assertEquals(5.5, choice.sensors.evapOutC!!, 1e-9)
        assertEquals(11.0, choice.sensors.evapAirInC!!, 1e-9)
        assertNull(choice.sensors.condInC)
        assertEquals("Testo", choice.evapInLabel)
        assertEquals("ESP32", choice.evapOutLabel)
    }
}
