package fi.remonttireitti.r1.power

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * UDP-paketin ja nollauskomennon jäsentäminen.
 *
 * Tehokentät pysyvät ennallaan, vaikka viestissä on painekenttiä.
 */
class Esp32ProtocolTest {

    private val power = """
        {"p":12.340,"tp":12.340,"p1":4.100,"p2":4.120,"p3":4.120,
         "u1":231.0,"u2":229.5,"u3":230.8,
         "i1":18.20,"i2":17.90,"i3":18.40,
         "pf1":0.94,"pf2":0.93,"pf3":0.94,"e":145230}
    """.trimIndent()

    @Test
    fun `power packet is unchanged and has no pressure`() {
        val telemetry = Esp32Protocol.parseTelemetry(power)!!
        assertEquals(12.340, telemetry.electrical!!.totalPowerKw, 1e-9)
        assertEquals(4.100, telemetry.electrical.powerL1Kw, 1e-9)
        assertEquals(145230.0, telemetry.electrical.energyWh, 1e-9)
        assertNull(telemetry.pressure)
        assertEquals(12.340, PowerMeterUdpClient().parse(power)!!.powerKw, 1e-9)
    }

    @Test
    fun `pressure fields do not replace power`() {
        val body = power.trimEnd().removeSuffix("}") +
            ""","p_low":2.150,"p_high":18.400,"v_supply":5.02,
            "fault_low":0,"fault_high":0,"fault_supply":0,"zeroed":0,"zero_at":0}"""
        val telemetry = Esp32Protocol.parseTelemetry(body)!!
        assertEquals(12.340, telemetry.electrical!!.totalPowerKw, 1e-9)
        assertEquals(2.150, telemetry.pressure!!.lowBarG!!, 1e-9)
        assertEquals(18.400, telemetry.pressure.highBarG!!, 1e-9)
        assertEquals(5.02, telemetry.pressure.supplyVolts!!, 1e-9)
        assertFalse(telemetry.pressure.zeroed)
        assertNull(telemetry.pressure.zeroAtEpochSeconds)
    }

    @Test
    fun `pressure-only packet does not invent electrical power`() {
        val body = """
            {"v_supply":5.012,"ratio_low":0.1382,"ratio_high":0.4271,
             "fault_low":0,"fault_high":0,"fault_supply":0,
             "offset_low":-0.12,"offset_high":0.04,"zeroed":1,"zero_at":1731840000,
             "p_low":2.150,"p_high":18.400}
        """.trimIndent()
        val telemetry = Esp32Protocol.parseTelemetry(body)!!
        assertNull(telemetry.electrical)
        assertEquals(2.150, telemetry.pressure!!.usableLowBarG!!, 1e-9)
        assertEquals(18.400, telemetry.pressure.usableHighBarG!!, 1e-9)
        assertTrue(telemetry.pressure.zeroed)
        assertEquals(1_731_840_000L, telemetry.pressure.zeroAtEpochSeconds)
        assertEquals(-0.12, telemetry.pressure.offsetLowBar!!, 1e-9)
    }

    @Test
    fun `faulted channel and bad supply are not usable pressures`() {
        val body = """
            {"p_low":1.0,"p_high":20.0,"v_supply":3.2,
             "fault_low":1,"fault_high":0,"fault_supply":1}
        """.trimIndent()
        val pressure = Esp32Protocol.parseTelemetry(body)!!.pressure!!
        assertTrue(pressure.lowFault)
        assertTrue(pressure.supplyFault)
        assertNull(pressure.usableLowBarG)
        assertNull(pressure.usableHighBarG)
    }

    @Test
    fun `unused high-channel fault does not drop the service-port pressure`() {
        val body = """
            {"p_low":25.3,"p_high":null,"v_supply":4.88,
             "ratio_low":0.5493,"ratio_high":0.012,
             "fault_low":0,"fault_high":1,"fault_supply":0}
        """.trimIndent()
        val pressure = Esp32Protocol.parseTelemetry(body)!!.pressure!!
        assertFalse(pressure.lowFault)
        assertTrue(pressure.highFault)
        assertFalse(pressure.supplyFault)
        assertEquals(25.3, pressure.usableLowBarG!!, 1e-9)
        assertNull(pressure.usableHighBarG)
    }

    @Test
    fun `missing pressure is computed from the ratio when the channel is healthy`() {
        val body = """{"ratio_low":0.5,"fault_low":0,"fault_supply":0,"offset_low":0.0}"""
        val pressure = Esp32Protocol.parseTelemetry(body)!!.pressure!!
        assertEquals(22.5, pressure.lowBarG!!, 1e-9)
    }

    @Test
    fun `zero command and acknowledgements parse`() {
        assertEquals("""{"cmd":"zero","t":1731840000}""", Esp32Protocol.zeroCommand(1_731_840_000L))

        val ok = Esp32Protocol.parseZeroAck(
            """{"cmd":"zero","ok":1,"offset_low":-0.12,"offset_high":0.04,"zero_at":1731840000}""",
        )!!
        assertTrue(ok.ok)
        assertFalse(ok.rejected)
        assertEquals(-0.12, ok.offsetLowBar!!, 1e-9)
        assertEquals(0.04, ok.offsetHighBar!!, 1e-9)
        assertEquals(1_731_840_000L, ok.zeroAtEpochSeconds)

        val rejected = Esp32Protocol.parseZeroAck(
            """{"cmd":"zero","ok":0,"err":"pressure","fault_low":1,"fault_high":0,"fault_supply":0}""",
        )!!
        assertFalse(rejected.ok)
        assertTrue(rejected.rejected)
        assertEquals("pressure", rejected.error)

        assertNull(Esp32Protocol.parseZeroAck("""{"zeroed":1,"zero_at":10}"""))
        assertNull(Esp32Protocol.parseZeroAck("ei json"))
        assertNull(Esp32Protocol.parseTelemetry("ei json"))
    }

    @Test
    fun `temperature fields are parsed and a missing sensor is null not zero`() {
        val body = """
            {"v_supply":5.012,"ratio_low":0.1382,"ratio_high":0.4271,
             "fault_low":0,"fault_high":0,"fault_supply":0,
             "p_low":2.150,"p_high":18.400,
             "t_suction":8.25,"t_discharge":78.10,"t_expansion":6.50,"t_liquid":null,
             "t_evap_in":7.10,"t_evap_out":4.20,"t_cond_in":30.00,"t_cond_out":null}
        """.trimIndent()
        val pressure = Esp32Protocol.parseTelemetry(body)!!.pressure!!
        assertEquals(8.25, pressure.tSuctionC!!, 1e-9)
        assertEquals(78.10, pressure.tDischargeC!!, 1e-9)
        assertEquals(6.50, pressure.tExpansionOutC!!, 1e-9)
        assertNull(pressure.tLiquidC)
        assertEquals(7.10, pressure.tEvapInC!!, 1e-9)
        assertEquals(4.20, pressure.tEvapOutC!!, 1e-9)
        assertEquals(30.00, pressure.tCondInC!!, 1e-9)
        assertNull(pressure.tCondOutC)
        assertEquals(2.150, pressure.usableLowBarG!!, 1e-9)
    }

    @Test
    fun `old pressure packet without temperature keys stays valid and temps are absent`() {
        val body = """
            {"v_supply":5.012,"ratio_low":0.1382,"ratio_high":0.4271,
             "fault_low":0,"fault_high":0,"fault_supply":0,
             "offset_low":-0.12,"offset_high":0.04,"zeroed":1,"zero_at":1731840000,
             "p_low":2.150,"p_high":18.400}
        """.trimIndent()
        val pressure = Esp32Protocol.parseTelemetry(body)!!.pressure!!
        assertEquals(2.150, pressure.usableLowBarG!!, 1e-9)
        assertNull(pressure.tSuctionC)
        assertNull(pressure.tDischargeC)
        assertNull(pressure.tExpansionOutC)
        assertNull(pressure.tLiquidC)
        assertNull(pressure.tEvapInC)
        assertNull(pressure.tEvapOutC)
        assertNull(pressure.tCondInC)
        assertNull(pressure.tCondOutC)
    }

    @Test
    fun `zero celsius is a valid temperature`() {
        val body = """{"p_low":1.0,"t_suction":0.0,"t_discharge":0,"t_evap_in":0}"""
        val pressure = Esp32Protocol.parseTelemetry(body)!!.pressure!!
        assertEquals(0.0, pressure.tSuctionC!!, 1e-9)
        assertEquals(0.0, pressure.tDischargeC!!, 1e-9)
        assertEquals(0.0, pressure.tEvapInC!!, 1e-9)
    }
}
