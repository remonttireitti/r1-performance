package fi.remonttireitti.r1.measurement

import fi.remonttireitti.r1.testo.TestoChannelKeys
import fi.remonttireitti.r1.testo.TestoLiveParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Anturiroolien lähetyksen testit.
 *
 * Laite on oman anturinsa roolin tietokanta: rooli lähetetään pilveen
 * mittausavaimena, jotta verkkokäyttöliittymä näyttää saman roolin
 * heti roolin vaihtuessa sovelluksessa.
 */
class ProbeRolesTest {

    private val probes = TestoLiveParser.parse(
        """
        {
          "1": {"DeviceId":"T549i","Serial":"1","PressureT549i":"12,45bar"},
          "2": {"DeviceId":"T405i","Serial":"2","Velocity":"2,5m/s"},
          "3": {"DeviceId":"T115i","Serial":"3","Temperature":"21,4°C"}
        }
        """.trimIndent(),
    ).probes

    @Test
    fun `rooli muunnetaan mittausavaimeksi`() {
        assertEquals("t_discharge_c", ProbeRoles.payloadKey(ProbeRole.DischargeTemperature))
        assertEquals("p_low_barg", ProbeRoles.payloadKey(ProbeRole.LowPressure))
        assertEquals("electrical_power_w", ProbeRoles.payloadKey(ProbeRole.ElectricalPower))
        assertNull(ProbeRoles.payloadKey(ProbeRole.None))
        assertNull(ProbeRoles.payloadKey(ProbeRole.AirVelocity))
    }

    @Test
    fun `roolit lahdetaan yksi per anturi`() {
        val roles = mapOf(
            TestoChannelKeys.key("3", "Temperature") to ProbeRole.DischargeTemperature,
        )

        val reports = ProbeRoles.reports(probes.filter { it.serial == "3" }, roles)

        assertEquals(1, reports.size)
        assertEquals("T115i", reports[0].model)
        assertEquals("3", reports[0].serial)
        assertEquals("t_discharge_c", reports[0].role)
    }

    @Test
    fun `ilman omaa mittausavainta olevaa roolia ei laheteta`() {
        val roles = mapOf(
            TestoChannelKeys.key("2", "Velocity") to ProbeRole.AirVelocity,
            TestoChannelKeys.key("3", "Temperature") to ProbeRole.Humidity,
        )

        val reports = ProbeRoles.reports(probes.filter { it.serial == "2" || it.serial == "3" }, roles)

        assertTrue(reports.isEmpty())
    }

    @Test
    fun `oletuspaineen rooli lahdetaan mukaan`() {
        val reports = ProbeRoles.reports(probes, emptyMap())

        assertEquals(1, reports.size)
        assertEquals("p_high_barg", reports[0].role)
        assertEquals("1", reports[0].serial)
    }

    @Test
    fun `uudet kylmapiirin pisteet kayttavat omia mittausavaimia`() {
        assertEquals(
            "t_expansion_out_c",
            ProbeRoles.payloadKey(ProbeRole.ExpansionOutTemperature),
        )
        assertEquals("t_suction_c", ProbeRoles.payloadKey(ProbeRole.SuctionTemperature))
        assertEquals("evap_coil_c", ProbeRoles.payloadKey(ProbeRole.EvapCoilTemperature))
        assertEquals("cond_coil_c", ProbeRoles.payloadKey(ProbeRole.CondCoilTemperature))
    }

    @Test
    fun `sisakennon antureilla on omat mittausavaimet`() {
        // T7/T8 ovat normaaleja anturirooleja muille laitetyypeille, joten
        // niillä on omat verkkokäyttöliittymän mittausavaimensa.
        val keys = ProbeRole.entries.mapNotNull { ProbeRoles.payloadKey(it) }

        assertTrue(keys.contains("ilp_t7_indoor_coil_start_c"))
        assertTrue(keys.contains("ilp_t8_indoor_coil_end_c"))
        assertEquals(
            "ilp_t7_indoor_coil_start_c",
            ProbeRoles.payloadKey(ProbeRole.IlpIndoorCoilStartTemperature),
        )
        assertEquals(
            "ilp_t8_indoor_coil_end_c",
            ProbeRoles.payloadKey(ProbeRole.IlpIndoorCoilEndTemperature),
        )
    }
}
