package fi.remonttireitti.r1.testo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Lähiverkon skannauksen testit.
 *
 * Skannaus on varavaihtoehto, jolla Testo Smart -palvelin löytyy, jos
 * discovery-broadcast ei tule verkon läpi.
 */
class TestoNetworkScannerTest {

    @Test
    fun `creates candidates for local subnet`() {
        val candidates = TestoNetworkScanner.candidates("192.168.1.42")

        assertEquals(254, candidates.size)
        assertEquals("192.168.1.1", candidates.first())
        assertEquals("192.168.1.254", candidates.last())
    }

    @Test
    fun `keeps prefix of local address`() {
        val candidates = TestoNetworkScanner.candidates("10.4.178.7")

        assertTrue(candidates.all { it.startsWith("10.4.178.") })
        assertEquals("10.4.178.254", candidates.last())
    }

    @Test
    fun `returns empty list for invalid address`() {
        assertTrue(TestoNetworkScanner.candidates("").isEmpty())
        assertTrue(TestoNetworkScanner.candidates("192.168.1").isEmpty())
        assertTrue(TestoNetworkScanner.candidates("not-an-ip").isEmpty())
        assertTrue(TestoNetworkScanner.candidates("192.168.1.x").isEmpty())
    }
}
