package fi.remonttireitti.r1.power

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * ESP32-mittasalkun UDP-viestin jäsentämisen testit.
 *
 * Mittasalkku lähettää saman JSON-viestin BLE:n kautta ja UDP:n kautta,
 * joten molemmilla kuljetuksilla on sama muoto.
 */
class PowerMeterUdpClientTest {

    @Test
    fun `parses full measurement payload`() {
        val json = """
            {"p":12.340,"tp":12.340,
             "p1":4.100,"p2":4.120,"p3":4.120,
             "u1":231.0,"u2":229.5,"u3":230.8,
             "i1":18.20,"i2":17.90,"i3":18.40,
             "pf1":0.94,"pf2":0.93,"pf3":0.94,
             "e":145230}
        """.trimIndent()

        val reading = PowerMeterUdpClient().parse(json)!!

        assertEquals(12.340, reading.powerKw, 1e-9)
        assertEquals(12.340, reading.totalPowerKw, 1e-9)
        assertEquals(4.100, reading.powerL1Kw, 1e-9)
        assertEquals(4.120, reading.powerL3Kw, 1e-9)
        assertEquals(231.0, reading.voltageL1, 1e-9)
        assertEquals(18.20, reading.currentL1, 1e-9)
        assertEquals(0.94, reading.powerFactorL1, 1e-9)
        assertEquals(145230.0, reading.energyWh, 1e-9)
    }

    @Test
    fun `three phase uses total power and single phase uses phase one`() {
        val json = """{"p":12.0,"tp":12.0,"p1":3.5,"p2":4.0,"p3":4.5}"""
        val reading = PowerMeterUdpClient().parse(json)!!

        assertEquals(12.0, reading.effectivePowerKw(threePhase = true), 1e-9)
        assertEquals(3.5, reading.effectivePowerKw(threePhase = false), 1e-9)
    }

    @Test
    fun `falls back to p when tp is missing`() {
        val reading = PowerMeterUdpClient().parse("""{"p":5.5,"p1":5.5}""")!!
        assertEquals(5.5, reading.totalPowerKw, 1e-9)
    }

    @Test
    fun `returns null for malformed payload`() {
        assertNull(PowerMeterUdpClient().parse("not json"))
        assertNull(PowerMeterUdpClient().parse(""))
    }

    @Test
    fun `missing fields default to zero`() {
        val reading = PowerMeterUdpClient().parse("""{"p":1.0}""")!!
        assertEquals(0.0, reading.voltageL1, 1e-9)
        assertEquals(0.0, reading.energyWh, 1e-9)
    }
}
