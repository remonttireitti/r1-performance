package fi.remonttireitti.r1.testo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Testo Smart -sovelluksen discovery-viestien jäsentämisen testit.
 *
 * Discovery-viesti on se kanava, jolla tabletti löytää iPhone 16:n,
 * jossa Testo Smart pyörii.
 */
class TestoDiscoveryTest {

    @Test
    fun `parses discovery broadcast`() {
        val raw = """
            {"AppVersion":"33.1.0","DeviceId":"SmartProbesApp","FirmwareVersion":"",
             "HttpServerIPv4":"192.168.178.34","HttpServerPort":53956,"Serial":"1804289383"}
        """.trimIndent()

        val info = TestoDiscovery.parse(raw)

        assertNotNull(info)
        assertEquals("192.168.178.34", info!!.host)
        assertEquals("33.1.0", info.appVersion)
        assertEquals("SmartProbesApp", info.deviceId)
        assertEquals("1804289383", info.serial)
    }

    @Test
    fun `returns null when host is missing`() {
        val raw = """{"AppVersion":"33.1.0","DeviceId":"SmartProbesApp"}"""

        assertNull(TestoDiscovery.parse(raw))
    }

    @Test
    fun `returns null for malformed json`() {
        assertNull(TestoDiscovery.parse("not json"))
        assertNull(TestoDiscovery.parse(""))
    }

    @Test
    fun `ignores empty host`() {
        val raw = """{"HttpServerIPv4":"  ","AppVersion":"33.1.0"}"""

        assertNull(TestoDiscovery.parse(raw))
    }

    @Test
    fun `validates ipv4 addresses`() {
        assertTrue(TestoDiscovery.isValidIpv4("192.168.178.34"))
        assertTrue(TestoDiscovery.isValidIpv4("10.0.0.1"))
        assertTrue(TestoDiscovery.isValidIpv4(" 192.168.1.1 "))

        assertFalse(TestoDiscovery.isValidIpv4("192.168.178"))
        assertFalse(TestoDiscovery.isValidIpv4("192.168.178.300"))
        assertFalse(TestoDiscovery.isValidIpv4("192.168.178.x"))
        assertFalse(TestoDiscovery.isValidIpv4(""))
    }

    @Test
    fun `live broadcast has same format as http endpoint`() {
        // Teston live values -broadcast (:53957) ja HTTP /api/data/live
        // käyttävät samaa JSON-muotoa, joten sama jäsentäjä toimii molemmissa.
        val broadcast = """{"40123456":{"DeviceId":"T115i","Humidity":"45.3%RH","Serial":"40123456","Temperature":"21.4°C"},"AppVersion":"33.1.0"}"""

        val data = TestoLiveParser.parse(broadcast)

        assertEquals(1, data.probes.size)
        assertEquals("33.1.0", data.appVersion)
        assertEquals(21.4, TestoLiveParser.temperatureC(data.probes.first())!!, 1e-9)
    }
}
