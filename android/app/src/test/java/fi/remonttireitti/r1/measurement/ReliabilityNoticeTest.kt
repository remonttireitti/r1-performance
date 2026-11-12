package fi.remonttireitti.r1.measurement

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Antureiden luotettavuusilmoituksen testit.
 *
 * R1 Mittarissa lämpötilat mitataan Testo-antureilla, joten ilmoitus näytetään
 * vasta, kun lämpötila-anturi on yhdistetty.
 */
class ReliabilityNoticeTest {

    @Test
    fun `ilmoitus näkyy kun lämpötila-anturi on yhdistetty`() {
        val roles = mapOf(
            "T115i#1" to ProbeRole.SuctionTemperature,
            "PZEM#1" to ProbeRole.ElectricalPower,
        )
        val sensors = SensorSnapshot(tSuctionC = 7.1)
        assertTrue(ReliabilityNotice.testoTemperatureConnected(roles, sensors))
    }

    @Test
    fun `ilmoista ei näy kun lämpötila-anturilta ei ole lukemaa`() {
        val roles = mapOf("T115i#1" to ProbeRole.SuctionTemperature)
        assertFalse(ReliabilityNotice.testoTemperatureConnected(roles, SensorSnapshot()))
        assertFalse(ReliabilityNotice.testoTemperatureConnected(emptyMap(), SensorSnapshot(tSuctionC = 7.1)))
    }

    @Test
    fun `paine ja sähkö eivät aiheuta ilmoitusta`() {
        val roles = mapOf(
            "PZEM#1" to ProbeRole.LowPressure,
            "PZEM#2" to ProbeRole.ElectricalPower,
        )
        val sensors = SensorSnapshot(pLowBarG = 4.2, electricalPowerKw = 2.5)
        assertFalse(ReliabilityNotice.testoTemperatureConnected(roles, sensors))
    }

    @Test
    fun `ilmoitus kertoo luotettavuuden`() {
        assertTrue(ReliabilityNotice.TESTO.contains("80 %"))
    }
}
